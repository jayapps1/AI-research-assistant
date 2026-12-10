package com.researchassistant.reference.metadata;
import com.researchassistant.document.metadata.*;
import org.springframework.stereotype.Service;
import java.util.*;
/** Providers return raw candidates. Matching happens before any input/candidate field merge. */
@Service
public class BibliographicMetadataResolver {
 public record Resolution(CitationMetadata metadata,String source,String status,String message){}
 private final List<BibliographicMetadataProvider> providers;
 private record Cached(Resolution result,long expires){}
 private final Map<String,Cached> cache=new java.util.concurrent.ConcurrentHashMap<>();
 public BibliographicMetadataResolver(List<BibliographicMetadataProvider> providers){this.providers=List.copyOf(providers);}
 public Resolution resolve(CitationMetadata input){
  String cacheKey=input.toString();var cached=cache.get(cacheKey);
  if(cached!=null&&cached.expires()>System.currentTimeMillis())return cached.result();
  var result=lookup(input);if(cache.size()>200)cache.clear();cache.put(cacheKey,new Cached(result,System.currentTimeMillis()+300000));return result;
 }
 private Resolution lookup(CitationMetadata input){
  var matches=new LinkedHashMap<String,Resolution>();boolean available=false,mismatch=false;
  for(var provider:providers)if(provider.available()){
   available=true;
   try{
    var candidates=provider.candidates(input.toBibliographic("INPUT",0));
    if(candidates==null)continue;
    for(var raw:candidates){
     var candidate=CitationMetadata.from(raw);String wanted=ReferenceMetadataQuality.normalizeDoi(input.doi());
     if(!wanted.isBlank()&&!wanted.equals(ReferenceMetadataQuality.normalizeDoi(candidate.doi()))){mismatch=true;continue;}
     var match=BibliographicIdentity.compare(input,candidate);
     if(match==BibliographicIdentity.Match.MISMATCH){mismatch=true;continue;}
     if(match!=BibliographicIdentity.Match.MATCH||!ReferenceMetadataQuality.assess(candidate,"DOI:"+provider.name(),1,Map.of()).citationReady())continue;
     String key=ReferenceMetadataQuality.normalizeDoi(candidate.doi());
     if(key.isBlank())key=BibliographicIdentity.tokens(candidate.title()).stream().sorted().toList()+":"+candidate.year()+":"+candidate.authors();
     boolean verified=!input.authors().isEmpty()&&input.year()!=null&&(!ReferenceMetadataQuality.normalizeDoi(candidate.doi()).isBlank()||candidate.url()!=null&&candidate.containerTitle()!=null);
     matches.putIfAbsent(key,new Resolution(verified?candidate:candidate.withDoi(null),(verified?(candidate.doi()==null?"VERIFIED:":"DOI:"):"RESOLVED:")+provider.name(),verified?"VERIFIED":"RESOLVED","Bibliographic identity matches a scholarly candidate."));
    }
   }catch(RuntimeException ignored){/* An unavailable metadata service must not destroy readable evidence. */}
  }
  if(matches.size()==1)return matches.values().iterator().next();
  return new Resolution(input,"UNCONFIRMED",available?"NEEDS_REVIEW":"PROVIDER_UNAVAILABLE",!available?"Scholarly metadata lookup is unavailable. Import a citation record or edit manually.":matches.size()>1?"Multiple plausible works require user review.":mismatch?"Candidate identity conflicts with the supplied work; no candidate was applied.":"No unambiguous authoritative match is available; keep the source and review metadata.");
 }
}
