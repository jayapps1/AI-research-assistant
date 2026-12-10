package com.researchassistant.document.metadata;
import com.fasterxml.jackson.databind.*;
import com.researchassistant.reference.service.ReferenceNormalizationService;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
class ScholarlyCandidateIsolationTests {
 @Test void providersReturnRawWorkIdentityBeforeAnySeedMerge() throws Exception {
  var response=new ObjectMapper().readTree("{\"message\":{\"title\":[\"Different source work\"],\"DOI\":\"10.1000/other\",\"issued\":{\"date-parts\":[[2011]]}}}");
  var provider=new CrossrefMetadataProvider(new ReferenceNormalizationService(),true){@Override protected Optional<JsonNode> getJson(String url){return Optional.of(response);}};
  var seed=new BibliographicMetadata("Original source work","Mensah, Ama",2024,null,null,null,null,null,null,"10.1000/seed",null,null,null,"REPORT",null,"INPUT",1);
  var raw=provider.resolve(seed).orElseThrow();assertThat(raw.title()).isEqualTo("Different source work");assertThat(raw.authors()).isNull();assertThat(raw.doi()).isEqualTo("10.1000/other");
 }
 @Test void titleSearchProvidesMultipleCandidatesForDeterministicAmbiguityChecks() throws Exception {
  var response=new ObjectMapper().readTree("{\"message\":{\"items\":[{\"title\":[\"Candidate one\"]},{\"title\":[\"Candidate two\"]}]}}");
  var provider=new CrossrefMetadataProvider(new ReferenceNormalizationService(),true){@Override protected Optional<JsonNode> getJson(String url){assertThat(url).contains("rows=5");return Optional.of(response);}};
  var seed=new BibliographicMetadata("Input title",null,null,null,null,null,null,null,null,null,null,null,null,null,null,"INPUT",0);
  assertThat(provider.candidates(seed)).extracting(BibliographicMetadata::title).containsExactly("Candidate one","Candidate two");
 }
}
