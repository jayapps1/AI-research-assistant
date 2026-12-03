package com.researchassistant.document.metadata;
import com.researchassistant.document.entity.Document;
import com.researchassistant.document.service.*;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.service.*;
import com.researchassistant.security.audit.SecurityAuditService;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SourceCitationMetadataServiceTests {
    private final DocumentAuthorizationService auth=mock(DocumentAuthorizationService.class);
    private final ProjectReferenceRegistryService registry=mock(ProjectReferenceRegistryService.class);
    private final Document document=new Document();
    private final ReferenceEntry entry=new ReferenceEntry();
    private final com.researchassistant.identity.entity.User user=new com.researchassistant.identity.entity.User();
    private final UUID id=UUID.randomUUID();
    private SourceCitationMetadataService service(List<BibliographicMetadataProvider> providers) {
        document.setProject(new com.researchassistant.project.entity.ResearchProject());
        when(auth.requireDocumentEditor(id,user)).thenReturn(new DocumentAuthorizationContext(document,null));
        var link=new ProjectReference(); link.setReference(entry);
        when(registry.ensureForDocument(document,null,user)).thenReturn(link);
        return new SourceCitationMetadataService(auth,new ReferenceInteroperabilityService(new ReferenceNormalizationService()),registry,providers,mock(SecurityAuditService.class),mock(com.researchassistant.cache.CacheInvalidationService.class));
    }
    @Test void risImportAttachesStructuredMetadataToExistingSource() {
        service(List.of()).apply(id,user,new SourceCitationMetadataService.ImportMetadataRequest(ReferenceImportFormat.RIS,
            "TY  - JOUR\nTI  - Agricultural Market Access\nAU  - Ridolfi, A\nPY  - 2018\nJO  - Agricultural Systems\nER  - ",null));
        assertThat(document.getBibliographicTitle()).isEqualTo("Agricultural Market Access");
        assertThat(document.getPublicationYear()).isEqualTo(2018);
        assertThat(document.getBibliographicMetadataSource()).isEqualTo("RIS");
        verify(registry,times(2)).ensureForDocument(document,null,user);
    }
    @Test void bibtexImportIsNotDocumentContent() {
        service(List.of()).apply(id,user,new SourceCitationMetadataService.ImportMetadataRequest(ReferenceImportFormat.BIBTEX,
            "@article{market, title={Agricultural Market Access}, author={Ridolfi, A}, year={2018}, journal={Agricultural Systems}}",null));
        assertThat(document.getBibliographicTitle()).isEqualTo("Agricultural Market Access");
        assertThat(document.getBibliographicMetadataSource()).isEqualTo("BIBTEX");
    }
    @Test void doiUsesVerifiedProviderMetadata() {
        var provider=mock(BibliographicMetadataProvider.class); when(provider.available()).thenReturn(true);
        when(provider.resolve(any())).thenReturn(Optional.of(new BibliographicMetadata("Agricultural Market Access","Ridolfi",2018,"Agricultural Systems",null,null,null,null,null,"10.1000/market",null,null,null,"JOURNAL_ARTICLE",null,"CROSSREF",.99)));
        service(List.of(provider)).apply(id,user,new SourceCitationMetadataService.ImportMetadataRequest(null,null,"10.1000/market"));
        assertThat(document.getDoi()).isEqualTo("10.1000/market");
        assertThat(document.getBibliographicMetadataSource()).isEqualTo("DOI");
    }
    @Test void confirmedMetadataCannotBeOverwritten() {
        var service=service(List.of()); entry.setMetadataSource("USER_CONFIRMED");
        assertThatThrownBy(()->service.apply(id,user,new SourceCitationMetadataService.ImportMetadataRequest(null,null,"10.1000/market"))).hasMessageContaining("protected");
        assertThat(entry.getMetadataSource()).isEqualTo("USER_CONFIRMED");
    }
    @Test void unavailableDoiDoesNotFabricateDetails() {
        var service=service(List.of());
        assertThatThrownBy(()->service.apply(id,user,new SourceCitationMetadataService.ImportMetadataRequest(null,null,"10.1000/market"))).hasMessageContaining("could not be verified");
        assertThat(document.getBibliographicTitle()).isNull();
    }
}
