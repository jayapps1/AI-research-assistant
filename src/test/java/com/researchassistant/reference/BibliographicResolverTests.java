package com.researchassistant.reference;
import com.researchassistant.reference.metadata.*;
import com.researchassistant.document.metadata.*;
import com.researchassistant.reference.entity.ReferenceType;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class BibliographicResolverTests {
 CitationMetadata input(){return new CitationMetadata(ReferenceType.REPORT,"Evaluation of community transport access",CitationMetadata.parseAuthors("Mensah, Ama"),2024,null,null,null,null,null,null,null);}
 BibliographicMetadata candidate(String title,String author,int year,String doi){return new BibliographicMetadata(title,author,year,null,null,null,null,null,null,doi,null,null,null,"REPORT",null,"CROSSREF",1);}
 @Test void titleLookupRequiresOneMatchingIdentityAndPreservesRawCandidates(){var provider=mock(BibliographicMetadataProvider.class);when(provider.available()).thenReturn(true);when(provider.name()).thenReturn("Crossref");var correct=candidate(input().title(),"Mensah, Ama",2024,"10.1000/correct");var wrong=candidate("Marine biodiversity research measurements","Jones, Anna",2011,"10.1000/wrong");when(provider.candidates(any())).thenReturn(List.of(wrong,correct));var resolver=new BibliographicMetadataResolver(List.of(provider));var result=resolver.resolve(input());assertThat(result.status()).isEqualTo("VERIFIED");assertThat(result.metadata().doi()).isEqualTo("10.1000/correct");assertThat(wrong.title()).isEqualTo("Marine biodiversity research measurements");}
 @Test void ambiguousWorksAreNotAutomaticallyApplied(){var provider=mock(BibliographicMetadataProvider.class);when(provider.available()).thenReturn(true);when(provider.name()).thenReturn("Crossref");when(provider.candidates(any())).thenReturn(List.of(candidate(input().title(),"Mensah, Ama",2024,"10.1000/a"),candidate(input().title(),"Mensah, Ama",2024,"10.1000/b")));var result=new BibliographicMetadataResolver(List.of(provider)).resolve(input());assertThat(result.status()).isEqualTo("NEEDS_REVIEW");assertThat(result.metadata()).isEqualTo(input());}
 @Test void providerUnavailabilityRetainsEvidenceAndMetadata(){var result=new BibliographicMetadataResolver(List.of()).resolve(input());assertThat(result.status()).isEqualTo("PROVIDER_UNAVAILABLE");assertThat(result.metadata()).isEqualTo(input());}

 @Test void publisherCanVerifyWithoutDoiOnlyWhenTitleAuthorsYearAndVenueAgree(){
  var provider=mock(BibliographicMetadataProvider.class);when(provider.available()).thenReturn(true);when(provider.name()).thenReturn("Publisher");
  var seed=new CitationMetadata(ReferenceType.JOURNAL_ARTICLE,input().title(),input().authors(),2024,"Journal of Transport",null,null,null,null,null,"https://publisher.example/article");
  var record=new BibliographicMetadata(seed.title(),"Mensah, Ama",2024,"Journal of Transport",null,"Community Press",null,null,null,null,null,null,seed.url(),"JOURNAL_ARTICLE",null,"PUBLISHER",.95);
  when(provider.candidates(any())).thenReturn(List.of(record));
  var result=new BibliographicMetadataResolver(List.of(provider)).resolve(seed);
  assertThat(result.status()).isEqualTo("VERIFIED");assertThat(result.metadata().doi()).isNull();assertThat(result.source()).startsWith("VERIFIED:");
 }
}
