package com.researchassistant.document.metadata;

import com.researchassistant.document.entity.Document;
import com.researchassistant.document.entity.DocumentVersion;
import com.researchassistant.document.repository.DocumentPageRepository;
import com.researchassistant.document.repository.DocumentRepository;
import com.researchassistant.document.storage.DocumentStorageService;
import com.researchassistant.identity.entity.User;
import com.researchassistant.reference.service.ProjectReferenceRegistryService;
import com.researchassistant.reference.service.ReferenceNormalizationService;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.*;

class BibliographicMetadataExtractionServiceTest {

    @Test void bibliographyDoiAndDifferentResolvedWorkCannotReplacePdfIdentity() throws Exception {
        var pages=mock(DocumentPageRepository.class);var storage=mock(DocumentStorageService.class);
        var provider=mock(BibliographicMetadataProvider.class);when(provider.available()).thenReturn(true);
        when(provider.resolve(any())).thenReturn(java.util.Optional.of(new BibliographicMetadata("Marine biodiversity measurements","Jones, Anna",2011,null,null,null,null,null,null,"10.1234/other",null,null,null,"REPORT",null,"DOI:TEST",1)));
        var version=new DocumentVersion();version.setId(java.util.UUID.randomUUID());version.setStorageKey("fixture/source.pdf");version.setMimeType("application/pdf");
        byte[] bytes;
        try(var pdf=new org.apache.pdfbox.pdmodel.PDDocument();var output=new java.io.ByteArrayOutputStream()) {
            pdf.addPage(new org.apache.pdfbox.pdmodel.PDPage());pdf.getDocumentInformation().setTitle("Evaluation of community transport access");pdf.getDocumentInformation().setAuthor("Ama Mensah");
            pdf.getDocumentInformation().setCreationDate(new java.util.GregorianCalendar(2024,0,1));pdf.save(output);bytes=output.toByteArray();
        }
        when(storage.open(version.getStorageKey())).thenAnswer(call->new com.researchassistant.document.storage.DocumentStorageObject(new java.io.ByteArrayInputStream(bytes),bytes.length));
        var page=new com.researchassistant.document.entity.DocumentPage();page.setPageNumber(1);page.setTextContent("Evaluation of community transport access\nAma Mensah\n2024\nAbstract\nThe supplied study evaluates a defined community context.\nReferences\nJones (2011). Marine biodiversity measurements. https://doi.org/10.1234/other");
        when(pages.findAllByDocumentVersionIdOrderByPageNumber(version.getId())).thenReturn(List.of(page));
        var service=new BibliographicMetadataExtractionService(mock(DocumentRepository.class),pages,storage,new ReferenceNormalizationService(),mock(ProjectReferenceRegistryService.class),List.of(provider));
        var result=service.extractOnly(version);
        assertThat(result.title()).isEqualTo("Evaluation of community transport access");assertThat(result.doi()).isNull();
        verify(provider).resolve(argThat(seed->seed.doi()==null&&seed.title().contains("community transport")));
    }

    @Test
    void extractedBibliographicTitleDoesNotEraseDisplayTitle() throws Exception {
        Document document = new Document();
        document.setTitle("Digital Agriculture");
        DocumentVersion version = new DocumentVersion();
        version.setDocument(document);
        version.setUploadedBy(new User());
        BibliographicMetadata metadata = new BibliographicMetadata(
                "High Confidence Scholarly Title",
                "Ada Lovelace",
                2024,
                "Journal of Agricultural Systems",
                null,
                null,
                null,
                null,
                null,
                "10.1234/example",
                null,
                null,
                null,
                "JOURNAL_ARTICLE",
                null,
                "TEST",
                0.95d
        );

        BibliographicMetadataExtractionService service = new BibliographicMetadataExtractionService(
                mock(DocumentRepository.class),
                mock(DocumentPageRepository.class),
                mock(DocumentStorageService.class),
                mock(ReferenceNormalizationService.class),
                mock(ProjectReferenceRegistryService.class),
                List.of()
        );
        Method apply = BibliographicMetadataExtractionService.class
                .getDeclaredMethod("apply", DocumentVersion.class, BibliographicMetadata.class);
        apply.setAccessible(true);

        apply.invoke(service, version, metadata);

        assertThat(document.getTitle()).isEqualTo("Digital Agriculture");
        assertThat(document.getBibliographicTitle()).isEqualTo("High Confidence Scholarly Title");
    }

    @Test void actualRegressionExcerptKeepsMultilineTitleAllAuthorsAndRejectsCitedDoi() throws Exception {
        String text=new String(getClass().getResourceAsStream("/metadata/doc007-front-and-cited-excerpt.txt").readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
        var pages=mock(DocumentPageRepository.class);var version=new DocumentVersion();version.setId(java.util.UUID.randomUUID());
        var page=new com.researchassistant.document.entity.DocumentPage();page.setPageNumber(1);page.setTextContent(text);
        when(pages.findAllByDocumentVersionIdOrderByPageNumber(version.getId())).thenReturn(List.of(page));
        var service=new BibliographicMetadataExtractionService(mock(DocumentRepository.class),pages,mock(DocumentStorageService.class),new ReferenceNormalizationService(),mock(ProjectReferenceRegistryService.class),List.of());
        var local=service.extractOnly(version);
        assertThat(local.title()).isEqualTo(text.lines().limit(2).collect(java.util.stream.Collectors.joining(" ")));
        assertThat(com.researchassistant.reference.metadata.CitationMetadata.parseAuthors(local.authors())).hasSize(4);
        assertThat(local.authors()).contains("Karthick","Arulmurugan","Ravindar","Maithreyan").doesNotContain("Engineering","Institute");
        assertThat(local.publicationYear()).isEqualTo(2024);assertThat(local.doi()).isNull();
        assertThat(service.doiCandidates(version)).isNotEmpty().allMatch(c->!c.primaryEligible());
    }
    @Test void ieeeBannerDoesNotBecomeTitleAndLocalDoiRemainsPendingWithoutProvider() {
        var pages=mock(DocumentPageRepository.class);var version=new DocumentVersion();version.setId(java.util.UUID.randomUUID());
        var page=new com.researchassistant.document.entity.DocumentPage();page.setPageNumber(1);
        page.setTextContent("2024 IEEE International Conference on Transport\nCopyright \u00a9 2024 IEEE\nISBN 978-1-2345-6789-0\nEvaluation of community\ntransport access\nAma Mensah and John Smith\nUniversity of Example\nDOI: 10.1234/transport\nAbstract\nBody text.");
        when(pages.findAllByDocumentVersionIdOrderByPageNumber(version.getId())).thenReturn(List.of(page));
        var service=new BibliographicMetadataExtractionService(mock(DocumentRepository.class),pages,mock(DocumentStorageService.class),new ReferenceNormalizationService(),mock(ProjectReferenceRegistryService.class),List.of());
        var local=service.extractOnly(version);
        assertThat(local.title()).isEqualTo("Evaluation of community transport access");assertThat(local.conference()).contains("IEEE");
        assertThat(local.doi()).isNull();assertThat(local.source()).isEqualTo("PDF_DOI_PENDING");
    }

    @Test void userRejectedDoiCannotReturnEvenWhenProviderResolvesIt() {
        var pages=mock(DocumentPageRepository.class);var version=new DocumentVersion();version.setId(java.util.UUID.randomUUID());
        var page=new com.researchassistant.document.entity.DocumentPage();page.setPageNumber(1);page.setTextContent("Evaluation of community transport access\nAma Mensah\nCopyright 2024\nDOI: 10.1234/transport\nAbstract\nBody.");
        when(pages.findAllByDocumentVersionIdOrderByPageNumber(version.getId())).thenReturn(List.of(page));
        var provider=mock(BibliographicMetadataProvider.class);when(provider.available()).thenReturn(true);
        when(provider.resolve(any())).thenReturn(java.util.Optional.of(new BibliographicMetadata("Evaluation of community transport access","Ama Mensah",2024,null,null,null,null,null,null,"10.1234/transport",null,null,null,"REPORT",null,"DOI:TEST",1)));
        var service=new BibliographicMetadataExtractionService(mock(DocumentRepository.class),pages,mock(DocumentStorageService.class),new ReferenceNormalizationService(),mock(ProjectReferenceRegistryService.class),List.of(provider));
        var history=mock(com.researchassistant.reference.metadata.ReferenceMetadataHistory.class);when(history.userRejected(version,"10.1234/transport")).thenReturn(true);
        org.springframework.test.util.ReflectionTestUtils.setField(service,"history",history);
        assertThat(service.extractOnly(version).doi()).isNull();
        verify(history).userRejected(version,"10.1234/transport");
    }
}
