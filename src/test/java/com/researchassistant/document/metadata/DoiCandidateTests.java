package com.researchassistant.document.metadata;
import com.researchassistant.reference.metadata.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
class DoiCandidateTests {
 @Test void frontMatterAndMetadataAreCandidatesNotAutomaticVerification(){
  assertThat(DoiCandidate.scan("DOI: 10.1234/front",1,false).getFirst().primaryEligible()).isTrue();
  assertThat(DoiCandidate.scan("10.1234/meta",0,true).getFirst().location()).isEqualTo(DoiCandidate.Location.METADATA_BLOCK);
 }
 @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.ValueSource(strings={"II. LITERATURE REVIEW","2. Related Work","References","Bibliography"})
 void citedContentHasVeryLowPrimaryConfidence(String heading){
  var candidates=DoiCandidate.scan(heading+"\nDOI: 10.1234/first\nhttps://doi.org/10.1234/second",1,false);
  assertThat(candidates).hasSize(2).allMatch(c->!c.primaryEligible()&&c.confidence()<.1);
 }
 @Test void titleAloneCannotEstablishPublicationIdentity(){
  var a=new CitationMetadata(null,"Evaluation of community transport access",List.of(),null,null,null,null,null,null,null,null);
  assertThat(BibliographicIdentity.compare(a,a)).isEqualTo(BibliographicIdentity.Match.UNCERTAIN);
 }
 @Test void authorSeparatorsInitialsAndAffiliationMarkersAreNormalized(){
  var authors=CitationMetadata.parseAuthors("Ada Lovelace\u00b9, Grace Hopper\u00b2 & Alan Turing and Mensah, A.");
  assertThat(authors).hasSize(4);assertThat(authors.get(0).familyName()).isEqualTo("Lovelace");assertThat(authors.get(3).familyName()).isEqualTo("Mensah");
 }
 @Test void publisherStructuredMetadataWithoutDoiIsACompleteCandidate(){
  String html="<meta name='citation_title' content='Evaluation of community transport access'><meta content='Ama Mensah' name='citation_author'><meta name='citation_publication_date' content='2024-01-01'><meta name='citation_journal_title' content='Journal of Transport'><meta name='citation_publisher' content='Community Press'>";
  var m=PublisherMetadataProvider.parse(html,"https://publisher.example/article").orElseThrow();
  assertThat(m.doi()).isNull();assertThat(m.authors()).isEqualTo("Ama Mensah");assertThat(m.publisher()).isEqualTo("Community Press");
  assertThat(PublisherMetadataProvider.parse("<h1>Title only</h1>","https://publisher.example/article")).isEmpty();
 }

 @Test void contradictoryPublicationTypesCannotBeAutomaticallyVerified(){
  var names=CitationMetadata.parseAuthors("Mensah, Ama");
  var a=new CitationMetadata(com.researchassistant.reference.entity.ReferenceType.JOURNAL_ARTICLE,"Evaluation of community transport access",names,2024,"Transport Studies",null,null,null,null,null,null);
  var b=new CitationMetadata(com.researchassistant.reference.entity.ReferenceType.BOOK,a.title(),names,2024,a.containerTitle(),null,null,null,null,null,null);
  assertThat(BibliographicIdentity.compare(a,b)).isEqualTo(BibliographicIdentity.Match.UNCERTAIN);
 }
}
