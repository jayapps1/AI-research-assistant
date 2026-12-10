package com.researchassistant.reference;

import com.researchassistant.reference.metadata.*;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.repository.*;
import com.researchassistant.reference.service.*;
import com.researchassistant.document.metadata.*;
import com.researchassistant.document.repository.DocumentRepository;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.entity.ResearchProject;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import jakarta.persistence.EntityManager;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class ReferenceMetadataProviderTests {
    @Test void explicitDoiResolutionNormalizesIdentityAndDoesNotMutateOrReprocessPdf() {
        var lifecycle=mock(ProjectReferenceLifecycleService.class);var metadata=mock(ReferenceMetadataAssessmentService.class);
        var extraction=mock(BibliographicMetadataExtractionService.class);var jdbc=mock(JdbcTemplate.class);
        var user=new User();user.setId(UUID.randomUUID());var project=new ResearchProject();project.setId(UUID.randomUUID());
        var ref=new ReferenceEntry();ref.setId(UUID.randomUUID());ref.setTitle("Candidate title");ref.setMetadataSource("PDF_EXTRACTION");
        var link=new ProjectReference();link.setId(UUID.randomUUID());link.setProject(project);link.setReference(ref);
        when(lifecycle.resolve(link.getId(),user,true)).thenReturn(link);
        when(metadata.values(ref)).thenReturn(new CitationMetadata(ReferenceType.REPORT,"Resolved title",CitationMetadata.parseAuthors("Mensah, Ama"),2024,null,null,null,null,null,null,null));
        when(metadata.provenance(ref.getId())).thenReturn(Map.of());
        BibliographicMetadataProvider provider=mock(BibliographicMetadataProvider.class);when(provider.name()).thenReturn("TEST_PROVIDER");when(provider.available()).thenReturn(true);
        when(provider.resolve(any())).thenReturn(Optional.of(new BibliographicMetadata("Resolved title","Mensah, Ama",2024,null,null,"Research Press",null,null,null,"10.1000/paper",null,null,"https://example.org/paper","REPORT",null,"TEST_PROVIDER",.99)));
        var service=new ReferenceMetadataEnrichmentService(lifecycle,metadata,mock(ReferenceAuthorRepository.class),new ReferenceInteroperabilityService(new ReferenceNormalizationService()),List.of(provider),extraction,mock(DocumentRepository.class),jdbc,mock(EntityManager.class),mock(com.researchassistant.cache.CacheInvalidationService.class));
        var preview=service.preview(link.getId(),user,new ReferenceMetadataEnrichmentService.PreviewRequest("DOI"," https://doi.org/10.1000/PAPER ",null,null));
        assertThat(preview.source()).isEqualTo("DOI:TEST_PROVIDER");assertThat(preview.assessment().citationReady()).isTrue();assertThat(ref.getTitle()).isEqualTo("Candidate title");
        verify(provider).resolve(argThat(seed->seed.doi().equals("10.1000/paper")));verifyNoInteractions(extraction);
        when(provider.resolve(any())).thenReturn(Optional.of(new BibliographicMetadata("Community transport access evaluation",null,2024,null,null,null,null,null,null,"10.1000/paper",null,null,null,"REPORT",null,"TEST_PROVIDER",1)));
        var missingAuthors=service.preview(link.getId(),user,new ReferenceMetadataEnrichmentService.PreviewRequest("DOI","10.1000/paper",null,null));
        assertThat(missingAuthors.source()).isEqualTo("DOI_IDENTITY_UNCONFIRMED");
        when(metadata.values(ref)).thenReturn(new CitationMetadata(ReferenceType.REPORT,"Community transport access evaluation",CitationMetadata.parseAuthors("Mensah, Ama"),2024,null,null,null,null,null,null,null));
        when(provider.resolve(any())).thenReturn(Optional.of(new BibliographicMetadata("Marine species biodiversity measurements","Smith, Ben",2011,null,null,null,null,null,null,"10.1000/paper",null,null,null,"REPORT",null,"TEST_PROVIDER",1)));
        assertThatThrownBy(()->service.preview(link.getId(),user,new ReferenceMetadataEnrichmentService.PreviewRequest("DOI","10.1000/paper",null,null))).hasMessageContaining("DOI_IDENTITY_MISMATCH");
        assertThat(ref.getTitle()).isEqualTo("Candidate title");

        when(provider.resolve(any())).thenReturn(Optional.of(new BibliographicMetadata("Wrong identity","Mensah, Ama",2024,null,null,null,null,null,null,"10.1000/another",null,null,null,"REPORT",null,"TEST_PROVIDER",1)));
        assertThatThrownBy(()->service.preview(link.getId(),user,new ReferenceMetadataEnrichmentService.PreviewRequest("DOI","10.1000/paper",null,null))).hasMessageContaining("could not be verified");
    }
    @Test void pdfRescanProposesCandidatesButProtectsUserConfirmedFieldsAndUsesNoContentPipeline() {
        var lifecycle=mock(ProjectReferenceLifecycleService.class);var metadata=mock(ReferenceMetadataAssessmentService.class);
        var extraction=mock(BibliographicMetadataExtractionService.class);var jdbc=mock(JdbcTemplate.class);var docs=mock(DocumentRepository.class);
        var user=new User();user.setId(UUID.randomUUID());var project=new ResearchProject();project.setId(UUID.randomUUID());
        var ref=new ReferenceEntry();ref.setId(UUID.randomUUID());ref.setTitle("Confirmed title");ref.setMetadataSource("USER_CONFIRMED");
        var link=new ProjectReference();link.setId(UUID.randomUUID());link.setProject(project);link.setReference(ref);
        var doc=new com.researchassistant.document.entity.Document();doc.setId(UUID.randomUUID());var version=new com.researchassistant.document.entity.DocumentVersion();doc.setCurrentVersion(version);
        when(lifecycle.resolve(link.getId(),user,true)).thenReturn(link);when(docs.findById(doc.getId())).thenReturn(Optional.of(doc));
        when(jdbc.queryForList(contains("select distinct d.id"),eq(UUID.class),eq(ref.getId()),eq(project.getId()))).thenReturn(List.of(doc.getId()));
        when(metadata.values(ref)).thenReturn(new CitationMetadata(ReferenceType.REPORT,"Confirmed title",CitationMetadata.parseAuthors("Mensah, Ama"),2024,null,null,null,null,null,null,null));
        when(metadata.provenance(ref.getId())).thenReturn(Map.of("title","USER_CONFIRMED","authors","USER_CONFIRMED","year","USER_CONFIRMED"));
        when(extraction.extractLocalOnly(version)).thenReturn(new BibliographicMetadata("Extracted candidate","Other, Author",2023,null,null,null,null,null,null,null,null,null,null,"REPORT",null,"PDF_EXTRACTION",.9));
        var service=new ReferenceMetadataEnrichmentService(lifecycle,metadata,mock(ReferenceAuthorRepository.class),new ReferenceInteroperabilityService(new ReferenceNormalizationService()),List.of(),extraction,docs,jdbc,mock(EntityManager.class),mock(com.researchassistant.cache.CacheInvalidationService.class));
        var p=service.preview(link.getId(),user,new ReferenceMetadataEnrichmentService.PreviewRequest("PDF_RESCAN",null,null,null));
        assertThat(p.changes().stream().filter(c->Set.of("title","authors","year").contains(c.field()))).allMatch(c->c.protectedValue());
        assertThat(ref.getTitle()).isEqualTo("Confirmed title");verify(extraction).extractLocalOnly(version);verifyNoMoreInteractions(extraction);
    }

    @Test void matchedProviderOnlyOwnsFieldsItActuallySuppliedAndImportFieldsRemainAvailable() {
        var lifecycle=mock(ProjectReferenceLifecycleService.class);var metadata=mock(ReferenceMetadataAssessmentService.class);
        var user=new User();user.setId(UUID.randomUUID());var project=new ResearchProject();project.setId(UUID.randomUUID());
        var ref=new ReferenceEntry();ref.setId(UUID.randomUUID());ref.setMetadataSource("PDF_EXTRACTION");
        var link=new ProjectReference();link.setId(UUID.randomUUID());link.setProject(project);link.setReference(ref);
        when(lifecycle.resolve(link.getId(),user,true)).thenReturn(link);
        var core=new CitationMetadata(ReferenceType.REPORT,"Community transport access evaluation",CitationMetadata.parseAuthors("Mensah, Ama"),2024,null,null,null,null,null,null,null);
        when(metadata.values(ref)).thenReturn(core);when(metadata.provenance(ref.getId())).thenReturn(Map.of());
        var resolver=mock(BibliographicMetadataResolver.class);
        when(resolver.resolve(any())).thenReturn(new BibliographicMetadataResolver.Resolution(core,"VERIFIED:Publisher","VERIFIED","Matching publisher record"));
        var service=new ReferenceMetadataEnrichmentService(lifecycle,metadata,mock(ReferenceAuthorRepository.class),new ReferenceInteroperabilityService(new ReferenceNormalizationService()),List.of(),mock(BibliographicMetadataExtractionService.class),mock(DocumentRepository.class),mock(JdbcTemplate.class),mock(EntityManager.class),mock(com.researchassistant.cache.CacheInvalidationService.class));
        org.springframework.test.util.ReflectionTestUtils.setField(service,"resolver",resolver);
        var preview=service.preview(link.getId(),user,new ReferenceMetadataEnrichmentService.PreviewRequest("BIBTEX",null,"@techreport{paper,title={Community transport access evaluation},author={Mensah, Ama},year={2024},publisher={Imported Research Press}}",null));
        assertThat(preview.proposed().publisher()).isEqualTo("Imported Research Press");
        assertThat(preview.changes()).anySatisfy(c->{assertThat(c.field()).isEqualTo("publisher");assertThat(c.proposedSource()).isEqualTo("BIBTEX");});
        assertThat(preview.changes()).anySatisfy(c->{assertThat(c.field()).isEqualTo("title");assertThat(c.proposedSource()).isEqualTo("VERIFIED:Publisher");});
    }

}
