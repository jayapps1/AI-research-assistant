package com.researchassistant.document.metadata;

import java.util.*;
import java.util.regex.Pattern;

/** A lexical DOI occurrence is evidence, never canonical publication identity. */
public record DoiCandidate(String doi, Location location, int page, int line, double confidence, boolean explicitLabel) {
    public enum Location { FRONT_MATTER, TITLE_PAGE, METADATA_BLOCK, HEADER, FOOTER, COPYRIGHT_BLOCK,
        ABSTRACT, BODY, LITERATURE_REVIEW, RELATED_WORK, REFERENCE_LIST, BIBLIOGRAPHY, CITED_WORK, UNKNOWN }
    private static final Pattern DOI=Pattern.compile("(?i)\\b10\\.\\d{4,9}/[-._;()/:A-Z0-9]+");
    public boolean primaryEligible(){return confidence>=.70;}
    public static List<DoiCandidate> scan(String text,int page,boolean metadata) {
        var result=new ArrayList<DoiCandidate>();
        Location section=metadata?Location.METADATA_BLOCK:page==1?Location.FRONT_MATTER:Location.UNKNOWN;
        int line=0;
        for(String raw:Objects.toString(text,"").split("\\R")) {
            line++;String clean=raw.trim();String heading=clean.replaceFirst("(?i)^(?:[IVX]+[.)]?|\\d+(?:\\.\\d+)*[.)]?)\\s+","").toLowerCase(Locale.ROOT);
            if(heading.matches("references?[:.]?|works cited[:.]?"))section=Location.REFERENCE_LIST;
            else if(heading.matches("bibliography[:.]?"))section=Location.BIBLIOGRAPHY;
            else if(heading.matches("(?:literature review|review of literature|literature survey)[:.]?"))section=Location.LITERATURE_REVIEW;
            else if(heading.matches("related work[s]?[:.]?"))section=Location.RELATED_WORK;
            else if(heading.startsWith("abstract"))section=Location.ABSTRACT;
            else if(heading.matches("introduction[:.]?|conclusion[s]?[:.]?|methodology[:.]?|results[:.]?|discussion[:.]?"))section=Location.BODY;
            var m=DOI.matcher(raw);
            while(m.find()) {
                Location where=section;
                boolean cited=Set.of(Location.REFERENCE_LIST,Location.BIBLIOGRAPHY,Location.LITERATURE_REVIEW,Location.RELATED_WORK).contains(section)
                        ||clean.matches(".*\\[\\d+\\].*")||clean.matches("(?i).*\\b(?:cited|citing|et al\\.)\\b.*");
                if(cited&&!Set.of(Location.REFERENCE_LIST,Location.BIBLIOGRAPHY,Location.LITERATURE_REVIEW,Location.RELATED_WORK).contains(section))where=Location.CITED_WORK;
                if(!cited&&clean.matches("(?i).*(?:copyright|\u00a9|all rights reserved).*"))where=Location.COPYRIGHT_BLOCK;
                boolean labelled=raw.substring(Math.max(0,m.start()-24),m.start()).matches("(?is).*(?:doi\\s*[:=]|doi\\.org/)\\s*$");
                double confidence=cited?.03:metadata?.85:where==Location.COPYRIGHT_BLOCK&&page==1?.72:where==Location.FRONT_MATTER&&line<45?(labelled?.82:.58):.12;
                String doi=m.group().replaceAll("[\\].,;:]+$","").toLowerCase(Locale.ROOT);
                result.add(new DoiCandidate(doi,where,page,line,confidence,labelled));
            }
        }
        return List.copyOf(result);
    }
}
