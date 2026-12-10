package com.researchassistant.reference.metadata;

import com.researchassistant.reference.dto.ReferenceDtos.*;
import com.researchassistant.reference.entity.*;
import com.researchassistant.document.metadata.BibliographicMetadata;
import java.util.*;

/** Bibliographic values only: never PDF bytes, chunks, embeddings or evidence readiness. */
public record CitationMetadata(ReferenceType type,String title,List<AuthorRequest> authors,Integer year,
        String containerTitle,String publisher,String volume,String issue,String pages,String doi,String url) {
    public CitationMetadata { authors=authors==null?List.of():List.copyOf(authors); }
    public CitationMetadata withUrl(String value){return new CitationMetadata(type,title,authors,year,containerTitle,publisher,volume,issue,pages,doi,value);}
    public CitationMetadata withDoi(String value){return new CitationMetadata(type,title,authors,year,containerTitle,publisher,volume,issue,pages,value,url);}
    public BibliographicMetadata toBibliographic(String source,double confidence){return new BibliographicMetadata(title,authors.stream().map(a->a.literalName()!=null?a.literalName():Objects.toString(a.familyName(),"")+", "+Objects.toString(a.givenName(),"")).collect(java.util.stream.Collectors.joining("; ")),year,type==ReferenceType.CONFERENCE_PAPER?null:containerTitle,type==ReferenceType.CONFERENCE_PAPER?containerTitle:null,publisher,volume,issue,pages,doi,null,null,url,type==null?null:type.name(),null,source,confidence);}
    public static CitationMetadata from(ReferenceEntry e,List<ReferenceAuthor> authors) {
        return new CitationMetadata(e.getType(),e.getTitle(),authors.stream().map(a->new AuthorRequest(a.getFamilyName(),a.getGivenName(),a.getMiddleName(),a.getSuffix(),a.getLiteralName(),a.isCorporateAuthor(),a.getOrcid(),a.getRole())).toList(),
                e.getPublicationYear(),e.getContainerTitle(),e.getPublisher(),e.getVolume(),e.getIssue(),e.getPages(),e.getDoi(),e.getUrl());
    }
    public static CitationMetadata from(CreateReferenceRequest r) {
        return new CitationMetadata(r.type(),r.title(),r.authors(),r.publicationYear(),r.containerTitle(),r.publisher(),r.volume(),r.issue(),r.pages(),r.doi(),r.url());
    }
    public static CitationMetadata from(BibliographicMetadata m) {
        ReferenceType type=ReferenceType.OTHER;
        try { if(m.sourceType()!=null)type=ReferenceType.valueOf(m.sourceType()); }catch(IllegalArgumentException ignored) { }
        return new CitationMetadata(type,m.title(),parseAuthors(m.authors()),m.publicationYear(),m.journal()!=null?m.journal():m.conference(),m.publisher(),m.volume(),m.issue(),m.pages(),m.doi(),m.url());
    }
    public static List<AuthorRequest> parseAuthors(String text) {
        if(text==null||text.isBlank())return List.of();
        String clean=text.replaceAll("\\s+[a-z](?:\\s*,\\s*[a-z])*(?:\\s*,)?\\s*[*]*\\s*(?:,|;|$)","; ").replaceAll("https?://orcid\\.org/[\\dX-]+","").replaceAll("[\u2070-\u2079\u00b9\u00b2\u00b3*\u2020\u2021]","")
                .replaceAll("(?<=\\p{L})\\d{1,2}\\b","").trim();
        var names=new ArrayList<String>();
        for(String block:clean.split(";|\\s*&\\s*|(?i)\\s+and\\s+")) {
            var parts=block.split(",\\s*");
            // Given-name-first lists have several complete names separated by commas.
            if(parts.length>1&&Arrays.stream(parts).allMatch(v->v.trim().split("\\s+").length>=2))names.addAll(Arrays.asList(parts));
            else names.add(block);
        }
        return names.stream().map(String::trim).filter(s->!s.isBlank()&&!s.contains("@")&&!s.matches("(?i).*\\b(?:department|faculty|engineering)\\b.*")).map(name->{
            boolean corporate=name.matches("(?i).*(?:organization|organisation|university|institute|ministry|agency|association|committee).*" )||name.matches("[A-Z]{2,5}");
            if(corporate)return new AuthorRequest(null,null,null,null,name,true,null,AuthorRole.AUTHOR);
            String family=name,given=null;
            if(name.contains(",")){var parts=name.split(",",2);family=parts[0].trim();given=parts[1].trim();}
            else if(name.contains(" ")){int last=name.lastIndexOf(' ');String end=name.substring(last+1);
                if(end.matches("[A-Z]\\.?")){family=name.substring(0,last);given=end;}
                else {family=end;given=name.substring(0,last);}}
            return new AuthorRequest(family,given,null,null,null,false,null,AuthorRole.AUTHOR);
        }).toList();
    }
}
