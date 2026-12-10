package com.researchassistant.rag.citation;
import com.researchassistant.academic.quality.AcademicTextSimilarity;
import java.util.*;
import java.util.regex.Pattern;
/** Conservative passage support, distinct from bibliographic identity and topical retrieval similarity. */
public final class ClaimSupportValidator {
 public enum Status {SUPPORTED,PARTIALLY_SUPPORTED,UNCERTAIN,UNSUPPORTED}
 public record Result(Status status,String reason){}
 private static final AcademicTextSimilarity similarity=new AcademicTextSimilarity();
 public static Result assess(String claim,String evidence){if(claim==null||claim.isBlank()||evidence==null||evidence.isBlank())return new Result(Status.UNCERTAIN,"A claim and a source passage are both required.");String clean=claim.replaceAll("\\[E\\d+]|\\[\\[citation:[^]]+]]","").trim();if(clean.length()>30&&evidence.toLowerCase(Locale.ROOT).contains(clean.toLowerCase(Locale.ROOT)))return new Result(Status.SUPPORTED,"The source passage explicitly contains the claim.");
  var numbers=Pattern.compile("\\b(\\d+(?:\\.\\d+)?)\\s*(?:%(?!\\w)|percent\\b|participants?\\b|respondents?\\b|milliseconds?\\b|seconds?\\b)",Pattern.CASE_INSENSITIVE).matcher(clean);
  boolean quantitativeReview=false;
  while(numbers.find())if(!evidence.toLowerCase(Locale.ROOT).replaceAll("percent","%").replaceAll("\\s+","").contains(numbers.group().toLowerCase(Locale.ROOT).replaceAll("percent","%").replaceAll("\\s+",""))){if(!Pattern.compile("(?<![\\d.])"+Pattern.quote(numbers.group(1))+"(?![\\d.])").matcher(evidence).find())return new Result(Status.UNSUPPORTED,"A material quantitative claim is absent from the bound source passage.");quantitativeReview=true;}
  var location=Pattern.compile("\\b(?i:in|across|within)\\s+([A-Z][a-z]+(?:\\s+[A-Z][a-z]+){0,2})(?=[,.;]|\\s+(?i:shows?|reports?|has|have|is|are|was|were|experiences?|faces?|loses?))").matcher(clean);while(location.find()){String place=location.group(1);if(!evidence.toLowerCase(Locale.ROOT).contains(place.toLowerCase(Locale.ROOT)))return new Result(Status.UNSUPPORTED,"The bound passage does not establish the claim's stated context/location: "+place+".");}
  double score=similarity.score(clean,evidence);if(score<.12&&similarity.concepts(clean).size()>=4)return new Result(Status.UNSUPPORTED,"The claim and passage do not share sufficient substantive support.");
  if(quantitativeReview)return new Result(Status.PARTIALLY_SUPPORTED,"The numeric value appears, but its measurement/unit context needs review.");
  if(clean.matches("(?is).*\\b(?:all|every|always|never|proves?|guarantees?)\\b.*")&&!evidence.toLowerCase(Locale.ROOT).contains(clean.toLowerCase(Locale.ROOT)))return new Result(Status.PARTIALLY_SUPPORTED,"A strong universal/causal assertion exceeds the passage's explicit wording.");
  return new Result(score>=.7?Status.SUPPORTED:score>=.3?Status.PARTIALLY_SUPPORTED:Status.UNCERTAIN,score>=.7?"Substantial passage support; researcher review remains necessary.":"Some related concepts are present, but entailment is not established. Review the exact claim and source.");
 }
}
