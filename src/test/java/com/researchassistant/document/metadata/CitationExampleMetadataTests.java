package com.researchassistant.document.metadata;
import com.researchassistant.document.entity.*;
import com.researchassistant.document.repository.*;
import com.researchassistant.document.storage.DocumentStorageService;
import com.researchassistant.reference.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class CitationExampleMetadataTests {
    BibliographicMetadata extract(String... pages) {
        var repository=mock(DocumentPageRepository.class);var version=new DocumentVersion();version.setId(UUID.randomUUID());
        var records=new ArrayList<DocumentPage>();for(int i=0;i<pages.length;i++){var page=new DocumentPage();page.setPageNumber(i+1);page.setTextContent(pages[i]);records.add(page);}
        when(repository.findAllByDocumentVersionIdOrderByPageNumber(version.getId())).thenReturn(records);
        var service=new BibliographicMetadataExtractionService(mock(DocumentRepository.class),repository,mock(DocumentStorageService.class),new ReferenceNormalizationService(),mock(ProjectReferenceRegistryService.class),List.of());
        return ReflectionTestUtils.invokeMethod(service,"extractFrontMatter",version);
    }
    @Test void publisherImprintWinsOverAnIntroductionCitationYear() {
        var result=extract("Logistics and Supply Chains in Agriculture and Food\nGirma Gebresenbet and Techane Bosona\nDepartment of Energy and Technology\n1. Introduction\nA cited study from 1995 discussed transport.","ISBN 978-953-51-0367-7\nPublished online 16, March, 2012\nPublished in print edition March, 2012");
        assertThat(result.publicationYear()).isEqualTo(2012);
    }
    @Test void wrappedLicenceDoesNotHideAnArticlesTitleAndMultipleAuthorLines() {
        var result=extract("Journal of Agriculture and Food Research 18 (2024) 101286\nAvailable online 8 July 2024\n2666-1543/? 2024 The Authors. Published by Elsevier B.V.\nnc-nd/4.0/).\nDigitalisation in agriculture: A scoping review of technologies in practice,\nchallenges, and opportunities for smallholder farmers in sub-saharan africa\nDennis Junior Choruma a,b,*, Tinashe Lindel Dirwai a,b, Munyaradzi Junia Mutenje c,\nMaysoun Mustafa d, Vimbayi Grace Petrova Chimonyo b,e, Inga Jacobs-Mata f,\nTafadzwanashe Mabhaudhi b,g,**\na International Water Management Institute\nAbstract");
        assertThat(result.title()).startsWith("Digitalisation in agriculture");assertThat(result.publicationYear()).isEqualTo(2024);
        assertThat(result.authors().split("; ")).hasSize(7);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"review-banner.txt","affiliation-markers.txt"})
    void actualFrontMatterCandidatesHavePlausibleIdentity(String resource) throws Exception {
        String text=new String(getClass().getResourceAsStream("/metadata/"+resource).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
        var result=extract(text);
        var assessment=com.researchassistant.reference.metadata.ReferenceMetadataQuality.assess(com.researchassistant.reference.metadata.CitationMetadata.from(result),"USER_CONFIRMED",1,Map.of());
        assertThat(assessment.citationReady()).as("Candidate=%s; issues=%s",result,assessment.issues()).isTrue();
    }
}
