package com.researchassistant.document.metadata;
import com.researchassistant.document.entity.Document;
import com.researchassistant.document.service.*;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.service.*;
import com.researchassistant.reference.metadata.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class SourceCitationMetadataServiceTests {
 @Test void uploadImportsUseTheSameReviewWorkflowAndPreserveItsConfirmationGate(){
  var auth=mock(DocumentAuthorizationService.class);var registry=mock(ProjectReferenceRegistryService.class);var review=mock(ReferenceMetadataEnrichmentService.class);
  var user=new com.researchassistant.identity.entity.User();var document=new Document();var id=UUID.randomUUID();var link=new ProjectReference();link.setId(UUID.randomUUID());
  when(auth.requireDocumentEditor(id,user)).thenReturn(new DocumentAuthorizationContext(document,null));
  when(registry.ensureForDocument(document,null,user)).thenReturn(link);
  var service=new SourceCitationMetadataService(auth,registry,review);
  var proposal=UUID.randomUUID();var tree=new com.fasterxml.jackson.databind.ObjectMapper();
  var change=new ReferenceMetadataEnrichmentService.Change("title",tree.valueToTree("Old"),tree.valueToTree("Corrected"),"PDF","BIBTEX",false,true);
  when(review.preview(eq(link.getId()),eq(user),any())).thenReturn(new ReferenceMetadataEnrichmentService.Preview(proposal,null,null,"BIBTEX",List.of(change),null,false,List.of(),"SAME_PUBLICATION","DOI_UNKNOWN"));
  service.apply(id,user,new SourceCitationMetadataService.ImportMetadataRequest(ReferenceImportFormat.BIBTEX,"record",null));
  verify(review).apply(eq(link.getId()),eq(user),argThat(r->r.proposalId().equals(proposal)&&r.fields().equals(List.of("title"))&&!r.replaceStrongerMetadata()));
  reset(review);
  when(review.preview(eq(link.getId()),eq(user),any())).thenReturn(new ReferenceMetadataEnrichmentService.Preview(proposal,null,null,"BIBTEX",List.of(change),null,true,List.of(),"PROBABLE_MATCH","DOI_PENDING"));
  assertThatThrownBy(()->service.apply(id,user,new SourceCitationMetadataService.ImportMetadataRequest(ReferenceImportFormat.BIBTEX,"record",null))).hasMessageContaining("confirmation");
  verify(review,never()).apply(any(),any(),any());
 }
}
