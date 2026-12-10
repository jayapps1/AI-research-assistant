package com.researchassistant.reference.metadata;

import com.researchassistant.reference.entity.*;
import java.net.URI;
import java.time.Year;
import java.util.*;

/** Conservative plausibility checks. No corrected author/title facts are invented. */
public final class ReferenceMetadataQuality {
    public record Issue(String field,String code,String message,String severity) {}
    public record Assessment(ReferenceMetadataStatus status,boolean citationReady,List<Issue> issues) {}
    public static Assessment assess(CitationMetadata m,String source,double confidence,Map<String,String> origins) {
        var issues=new ArrayList<Issue>();
        if(blank(m.title())||m.title().matches("(?i)REFERENCE_METADATA_INCOMPLETE|source details pending|untitled(?: reference)?"))missing(issues,"title","Title is missing.");
        else {
            if(fragment(m.title())||m.title().matches("(?i).+\\.(pdf|docx?|txt)$"))invalid(issues,"title","Title contains markup, a URL, or a filename.");
            if(m.title().matches("(?is).*\\b(?:available online|journal homepage|contents lists available|type equation here|microsoft word)\\b.*"))invalid(issues,"title","A page banner or application header appears to have been used as the title.");
            if(m.title().matches("(?is)^review\\s*[|:â€“-]?\\s*[a-z]+\\s+(?:19|20)\\d{2}\\s*$"))review(issues,"title","A dated review banner may have been used instead of the work's title.");
            if(m.title().matches("(?is)^\\s*(?:chapter\\s+\\d+|[\\[(]\\d+[\\])]|\\d+(?:\\.\\d+)*\\s+)[.: -]*.*"))review(issues,"title","Title may contain chapter or reference numbering.");
        }
        if(m.year()==null)missing(issues,"year","Publication year is missing.");
        else if(m.year()<1000||m.year()>Year.now().getValue()+1)invalid(issues,"year","Publication year is implausible.");
        if(m.authors().isEmpty())missing(issues,"authors","Author information is missing.");
        for(var a:m.authors()) {
            String family=Objects.toString(a.familyName(),"").trim();
            String name=String.join(" ",Objects.toString(a.givenName(),""),Objects.toString(a.middleName(),""),family,Objects.toString(a.literalName(),"")).trim();
            String lower=name.toLowerCase(Locale.ROOT).replaceAll("\\s+"," ");
            if(name.isBlank()||lower.matches("(?:author )?unknown(?: author)?|anonymous|pending|here\\.?"))missing(issues,"authors","Author information is unknown or a placeholder.");
            else if(fragment(name)||name.matches(".*[0-9;\\[\\]].*")||!Boolean.TRUE.equals(a.corporateAuthor())&&name.contains("&")||lower.matches(".*\\b(?:abstract|keywords|copyright|available online|research article|type equation here|received|accepted|published|journal homepage|contents lists available)\\b.*"))invalid(issues,"authors","Author text appears to contain document fragments or invalid tokenization.");
            else if(Boolean.TRUE.equals(a.corporateAuthor()) && (name.equals(name.toLowerCase(Locale.ROOT)) || name.matches("[A-Z]{4,}") && !blank(m.title()) && Arrays.stream(m.title().toUpperCase(Locale.ROOT).split("[^A-Z]+" )).anyMatch(w->w.equals(name))))review(issues,"authors","Corporate author spelling or heading extraction needs confirmation.");
            else if(!Boolean.TRUE.equals(a.corporateAuthor())) {
                String letters=family.replaceAll("[^\\p{L}]","");
                boolean titleWord=!blank(m.title())&&Arrays.stream(m.title().toLowerCase(Locale.ROOT).split("[^\\p{L}]+" )).anyMatch(w->w.equals(letters.toLowerCase(Locale.ROOT)));
                var nameTokens=BibliographicIdentity.tokens(name);var titleTokens=BibliographicIdentity.tokens(m.title());
                if(nameTokens.size()>=2&&titleTokens.containsAll(nameTokens))review(issues,"authors","Author words appear entirely within the title; confirm that a title fragment was not used as a person name.");
                boolean containerWord=!blank(m.containerTitle())&&BibliographicIdentity.tokens(m.containerTitle()).contains(letters.toLowerCase(Locale.ROOT));
                if(blank(a.givenName())&&(titleWord||containerWord))review(issues,"authors","An author token overlaps a title/publication heading and needs identity confirmation.");
                if((letters.length()>3&&family.equals(family.toUpperCase(Locale.ROOT))&&titleWord)
                        ||name.split("\\s+").length>7||lower.matches(".*\\b(?:of|using|for)\\b.*")&&name.split("\\s+").length>5)
                    invalid(issues,"authors","A heading or title fragment may have been interpreted as an author.");
                else if(letters.length()==1||letters.length()>2&&family.equals(family.toLowerCase(Locale.ROOT)))
                    review(issues,"authors","Author spelling or tokenization needs confirmation.");
                if(family.matches(".*[(){}<>].*"))invalid(issues,"authors","A broken header/name fragment appears in an author field.");
            }
        }
        if(m.type()==ReferenceType.JOURNAL_ARTICLE&&blank(m.containerTitle()))missing(issues,"containerTitle","Journal/container title is missing.");
        for(var item:Map.of("containerTitle",Objects.toString(m.containerTitle(),""),"publisher",Objects.toString(m.publisher(),"")).entrySet()) {
            String v=item.getValue();
            if(!v.isBlank()&&(fragment(v)||v.length()>255||v.split("\\s+").length>22||v.matches("(?is).*(?:this study|we found|the results|was conducted|participants were|received|accepted|journal homepage|contents lists available).*")))invalid(issues,item.getKey(),"Publication information appears to contain body text or markup.");
        }
        if(!blank(m.doi())&&!normalizeDoi(m.doi()).matches("10\\.\\d{4,9}/\\S+"))invalid(issues,"doi","DOI syntax is invalid.");
        if(!blank(m.url()))try {var u=URI.create(m.url());if(!Set.of("https","http").contains(u.getScheme())||u.getHost()==null)invalid(issues,"url","Source URL must be an absolute HTTP(S) URL.");}catch(IllegalArgumentException e){invalid(issues,"url","Source URL is invalid.");}
        for(var item:Map.of("volume",Objects.toString(m.volume(),""),"issue",Objects.toString(m.issue(),""),"pages",Objects.toString(m.pages(),"")).entrySet())
            if(!item.getValue().isBlank()&&(fragment(item.getValue())||item.getValue().length()>80||item.getValue().split("\\s+").length>6))invalid(issues,item.getKey(),"Volume, issue or page/article information is malformed.");
        var range=java.util.regex.Pattern.compile("^(\\d+)\\s*[-–]\\s*(\\d+)$").matcher(Objects.toString(m.pages(),""));
        if(range.matches())try{if(Long.parseLong(range.group(1))>Long.parseLong(range.group(2)))invalid(issues,"pages","Page range is reversed.");}catch(NumberFormatException ignored){invalid(issues,"pages","Page range is invalid.");}
        ReferenceMetadataStatus status;
        if(issues.stream().anyMatch(i->i.severity().equals("INVALID")))status=ReferenceMetadataStatus.INVALID;
        else if(issues.stream().anyMatch(i->i.severity().equals("MISSING")))status=ReferenceMetadataStatus.INCOMPLETE;
        else if(!issues.isEmpty())status=ReferenceMetadataStatus.NEEDS_REVIEW;
        else {
            var core=List.of("title","authors","year");
            boolean authoritative=core.stream().allMatch(f->authoritative(origins.getOrDefault(f,Objects.toString(source,""))));
            boolean confirmed=core.stream().allMatch(f->rank(origins.getOrDefault(f,Objects.toString(source,"")))>=80);
            status=authoritative?ReferenceMetadataStatus.VERIFIED:confirmed?ReferenceMetadataStatus.RESOLVED:ReferenceMetadataStatus.NEEDS_REVIEW;
            if(status==ReferenceMetadataStatus.NEEDS_REVIEW)review(issues,"metadata","Extracted bibliographic values need source confirmation.");
        }
        return new Assessment(status,status==ReferenceMetadataStatus.VERIFIED||status==ReferenceMetadataStatus.RESOLVED,List.copyOf(issues));
    }
    public static int rank(String source) {
        String s=Objects.toString(source,"").toUpperCase(Locale.ROOT);
        if(s.startsWith("UNVERIFIED:"))return 20;
        if(s.contains("USER_CONFIRMED"))return 100;
        if(s.startsWith("VERIFIED:"))return 95;
        if(s.startsWith("RESOLVED:"))return 85;
        if(s.equals("DOI")||s.startsWith("DOI:"))return 95;
        if(s.contains("+"))return 70; // mixed extracted signals are not proof of each individual field
        if(Set.of("RIS","BIBTEX","ENDNOTE_XML","ENDNOTE_TAGGED").contains(s))return 90;
        if(s.contains("CROSSREF")||s.contains("DATACITE"))return 95;
        if(s.contains("PUBLISHER")||s.contains("OPENALEX")||s.contains("REPOSITORY"))return 80;
        return 20;
    }
    public static boolean authoritative(String source) {int rank=rank(source);return !Objects.toString(source,"").startsWith("RESOLVED:")&&!Set.of("RIS","BIBTEX","ENDNOTE_XML","ENDNOTE_TAGGED").contains(Objects.toString(source,""))&&rank>=80&&rank<100;}
    public static boolean identityReady(CitationMetadata value){
        return assess(new CitationMetadata(ReferenceType.REPORT,value.title(),value.authors(),value.year(),null,null,null,null,null,null,null),"USER_CONFIRMED",1,Map.of()).citationReady();
    }
    public static boolean doiUrl(String url,String doi){
        if(url==null||doi==null)return false;
        try{var uri=java.net.URI.create(url);return Set.of("doi.org","dx.doi.org").contains(Objects.toString(uri.getHost(),"").toLowerCase(Locale.ROOT))&&uri.getPath()!=null&&normalizeDoi(uri.getPath().replaceFirst("^/","")).equals(normalizeDoi(doi));}catch(IllegalArgumentException invalid){return false;}
    }
    public static String normalizeDoi(String d){return Objects.toString(d,"").trim().replaceFirst("(?i)^doi:\\s*","").replaceFirst("(?i)^(?:https?://)?(?:dx\\.)?doi\\.org/","").trim().toLowerCase(Locale.ROOT);}
    private static boolean blank(String s){return s==null||s.isBlank();}
    private static boolean fragment(String s){return s!=null&&(s.matches("(?is).*<[^>]+>.*")||s.matches("(?is).*(?:https?://|www\\.|&(?:amp|lt|gt);).*"));}
    private static void missing(List<Issue> list,String field,String message){list.add(new Issue(field,"MISSING_METADATA",message,"MISSING"));}
    private static void invalid(List<Issue> list,String field,String message){list.add(new Issue(field,"INVALID_METADATA",message,"INVALID"));}
    private static void review(List<Issue> list,String field,String message){list.add(new Issue(field,"METADATA_REVIEW",message,"REVIEW"));}
}
