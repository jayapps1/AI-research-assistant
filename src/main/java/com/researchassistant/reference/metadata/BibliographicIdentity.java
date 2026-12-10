package com.researchassistant.reference.metadata;

import java.text.Normalizer;
import java.util.*;

/** Identifier resolution and identification of the uploaded work are separate decisions. */
public final class BibliographicIdentity {
    public enum Match { MATCH, MISMATCH, UNCERTAIN }
    public static Match compare(CitationMetadata source,CitationMetadata candidate) {
        var a=tokens(source.title());var b=tokens(candidate.title());
        double title=similarity(a,b);
        if(a.size()>=3&&b.size()>=3&&title<.40)return Match.MISMATCH;
        var authors=new HashSet<String>();source.authors().forEach(v->authors.addAll(tokens(authorIdentity(v))));
        var other=new HashSet<String>();candidate.authors().forEach(v->other.addAll(tokens(authorIdentity(v))));
        boolean authorKnown=!authors.isEmpty()&&!other.isEmpty();boolean author=similarity(authors,other)>0;
        boolean yearKnown=source.year()!=null&&candidate.year()!=null;
        boolean year=yearKnown&&Math.abs(source.year()-candidate.year())<=1;
        if(authorKnown&&!author&&yearKnown&&!year)return Match.MISMATCH;
        if(authorKnown&&!author||yearKnown&&!year)return Match.UNCERTAIN;
        if(source.type()!=null&&candidate.type()!=null&&source.type()!=com.researchassistant.reference.entity.ReferenceType.OTHER
                &&candidate.type()!=com.researchassistant.reference.entity.ReferenceType.OTHER&&source.type()!=candidate.type())return Match.UNCERTAIN;
        // Full container/publisher names can expose a conflicting identity. Short abbreviations
        // are inconclusive and do not justify rejecting otherwise matching source metadata.
        if(conflictingNames(source.containerTitle(),candidate.containerTitle())
                ||conflictingNames(source.publisher(),candidate.publisher()))return Match.UNCERTAIN;
        if(title>=.70&&(author||year))return Match.MATCH;
        // Title alone, even an exact one, cannot verify publication identity.
        return Match.UNCERTAIN;
    }
    private static String authorIdentity(com.researchassistant.reference.dto.ReferenceDtos.AuthorRequest v){
        if(Boolean.TRUE.equals(v.corporateAuthor()))return v.literalName();
        return tokens(v.familyName()).isEmpty()?v.givenName():v.familyName();
    }
    private static boolean conflictingNames(String left,String right){var a=tokens(left);var b=tokens(right);a.removeAll(Set.of("journal","international","proceedings","press","publishing","publisher"));b.removeAll(Set.of("journal","international","proceedings","press","publishing","publisher"));return a.size()>=2&&b.size()>=2&&Collections.disjoint(a,b);}
    public static Set<String> tokens(String raw) {
        var set=new HashSet<String>();String text=Normalizer.normalize(Objects.toString(raw,""),Normalizer.Form.NFKD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
        for(String word:text.split("[^\\p{L}\\p{N}]+"))if(word.length()>1&&!Set.of("the","and","of","for","in","on","to","an","unknown","author","reference","metadata","incomplete","pdf").contains(word))set.add(word);
        return set;
    }
    public static String relationship(CitationMetadata source,CitationMetadata candidate){
        var match=compare(source,candidate);
        if(match==Match.MATCH)return "SAME_PUBLICATION";
        if(match==Match.MISMATCH)return "DIFFERENT_PUBLICATION";
        return similarity(tokens(source.title()),tokens(candidate.title()))>=.55?"PROBABLE_MATCH":"AMBIGUOUS";
    }
    private static double similarity(Set<String> a,Set<String> b){if(a.isEmpty()||b.isEmpty())return 0;var both=new HashSet<>(a);both.retainAll(b);return both.size()/Math.sqrt((double)a.size()*b.size());}
}
