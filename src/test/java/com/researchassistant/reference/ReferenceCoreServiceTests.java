package com.researchassistant.reference;

import com.researchassistant.analysis.entity.CitationStyle;
import com.researchassistant.reference.dto.ReferenceDtos.CitationContext;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.repository.ReferenceAuthorRepository;
import com.researchassistant.reference.service.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReferenceCoreServiceTests {

    @Test
    void canonicalReferenceRendersConsistentlyAcrossRequiredStyles() {
        var authors = mock(ReferenceAuthorRepository.class);
        var ref = new ReferenceEntry(); ref.setId(UUID.randomUUID()); ref.setTitle("Agricultural market access");
        ref.setType(ReferenceType.JOURNAL_ARTICLE); ref.setPublicationYear(2018); ref.setContainerTitle("Agricultural Systems");
        ref.setMetadataStatus(ReferenceMetadataStatus.COMPLETE);
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(ref.getId(),AuthorRole.AUTHOR)).thenReturn(List.of(author("Ridolfi","A",null,1),author("Smith","B",null,2),author("Jones","C",null,3)));
        var format = new CitationFormattingService(authors);
        assertThat(format.format(ref,CitationStyle.APA_7,CitationContext.IN_TEXT_PARENTHETICAL,4).text()).isEqualTo("(Ridolfi et al., 2018)");
        assertThat(format.format(ref,CitationStyle.HARVARD,CitationContext.IN_TEXT_PARENTHETICAL,4).text()).isEqualTo("(Ridolfi et al., 2018)");
        assertThat(format.format(ref,CitationStyle.IEEE,CitationContext.NUMERIC,4).text()).isEqualTo("[4]");
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(ref.getId(),AuthorRole.AUTHOR)).thenReturn(List.of(author("here.",null,null,1)));
        assertThat(format.format(ref,CitationStyle.APA_7,CitationContext.IN_TEXT_PARENTHETICAL,4).metadataComplete()).isFalse();
    }

    @Test
    void doiNormalizationHandlesCommonPrefixes() {
        ReferenceNormalizationService service = new ReferenceNormalizationService();

        assertThat(service.normalizeDoi("https://doi.org/10.1000/ABC")).isEqualTo("10.1000/abc");
        assertThat(service.normalizeDoi("doi:10.1000/ABC")).isEqualTo("10.1000/abc");
        assertThat(service.normalizeDoi("10.1000/ABC")).isEqualTo("10.1000/abc");
        assertThat(service.normalizeDoi(" DOI: https://doi.org/10.1000/ABC ")).isEqualTo("10.1000/abc");
        assertThat(service.normalizeDoi("doi.org/10.1000/ABC")).isEqualTo("10.1000/abc");
        assertThat(service.normalizeDoi("http://dx.doi.org/10.1000/ABC")).isEqualTo("10.1000/abc");
    }

    @Test
    void citationFormatterDoesNotInventMissingMetadata() {
        ReferenceAuthorRepository authors = mock(ReferenceAuthorRepository.class);
        ReferenceEntry entry = new ReferenceEntry();
        entry.setId(UUID.randomUUID());
        entry.setType(ReferenceType.JOURNAL_ARTICLE);
        entry.setTitle("Known title");
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(entry.getId(), AuthorRole.AUTHOR)).thenReturn(List.of());

        var citation = new CitationFormattingService(authors)
                .format(entry, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null);

        assertThat(citation.text()).isEmpty();
        assertThat(entry.getTitle()).isEqualTo("Known title");
        assertThat(citation.warnings()).contains("Missing author.", "Missing publication year.");
        assertThat(citation.metadataComplete()).isFalse();
    }

    @Test
    void apaFormatterFormatsTwoStructuredAuthorsAndCanonicalDoi() {
        ReferenceAuthorRepository authors = mock(ReferenceAuthorRepository.class);
        ReferenceEntry entry = new ReferenceEntry();
        entry.setId(UUID.randomUUID());
        entry.setType(ReferenceType.JOURNAL_ARTICLE);
        entry.setTitle("Access point placement and wireless coverage quality");
        entry.setContainerTitle("Wireless Networks");
        entry.setPublicationYear(2020);
        entry.setVolume("26");
        entry.setIssue("4");
        entry.setPages("101-120");
        entry.setDoi("doi:10.1000/ABC");
        entry.setNormalizedDoi("10.1000/abc");
        entry.setMetadataStatus(ReferenceMetadataStatus.COMPLETE);
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(entry.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(author("Palotás", "Árpád", "B.", 1), author("Lackner", "Maximilian", null, 2)));

        var citation = new CitationFormattingService(authors)
                .format(entry, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null);

        assertThat(citation.text()).contains("Palotás, Á. B., & Lackner, M. (2020).");
        assertThat(citation.text()).contains("Wireless Networks, 26(4), 101-120.");
        assertThat(citation.text()).contains("https://doi.org/10.1000/abc");
        assertThat(citation.text()).doesNotContain("& and");
        assertThat(citation.metadataComplete()).isTrue();
    }

    @Test
    void apaFormatterDoesNotTreatFilenameAsPublicationTitle() {
        ReferenceAuthorRepository authors = mock(ReferenceAuthorRepository.class);
        ReferenceEntry entry = new ReferenceEntry();
        entry.setId(UUID.randomUUID());
        entry.setType(ReferenceType.BOOK);
        entry.setTitle("fire2020.pdf");
        entry.setPublicationYear(2020);
        entry.setPublisher("Known Publisher");
        entry.setMetadataStatus(ReferenceMetadataStatus.PARTIAL);
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(entry.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(author("Of Fire", null, null, 1)));

        var citation = new CitationFormattingService(authors)
                .format(entry, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null);

        assertThat(citation.text()).isEmpty();
        assertThat(citation.text()).doesNotContain("fire2020.pdf");
        assertThat(citation.metadataComplete()).isFalse();
    }

    @Test
    void apaFormatterDoesNotTreatInternalCodeAsPublicationTitle() {
        ReferenceAuthorRepository authors = mock(ReferenceAuthorRepository.class);
        ReferenceEntry entry = new ReferenceEntry();
        entry.setId(UUID.randomUUID());
        entry.setType(ReferenceType.REPORT);
        entry.setTitle("equipment2009");
        entry.setPublicationYear(2009);
        entry.setMetadataStatus(ReferenceMetadataStatus.PARTIAL);
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(entry.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(author("Mensah", "Kofi", null, 1)));

        var citation = new CitationFormattingService(authors)
                .format(entry, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null);

        assertThat(citation.text()).isEmpty();
        assertThat(citation.text()).doesNotContain("equipment2009");
        assertThat(citation.warnings()).contains("Missing title.");
    }

    @Test
    void apaFormatterHandlesThreeAuthorsWithoutAmpersandRegression() {
        ReferenceAuthorRepository authors = mock(ReferenceAuthorRepository.class);
        ReferenceEntry entry = reference(ReferenceType.JOURNAL_ARTICLE, "Wi-Fi coverage modeling in campus environments", 2021);
        entry.setContainerTitle("Wireless Engineering Review");
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(entry.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(author("Adams", "Jane", null, 1), author("Bello", "Kofi", null, 2), author("Chen", "Li", null, 3)));

        var citation = new CitationFormattingService(authors)
                .format(entry, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null);

        assertThat(citation.text()).startsWith("Adams, J., Bello, K., & Chen, L. (2021).");
        assertThat(citation.text()).doesNotContain("& and");
    }

    @Test
    void apaFormatterHandlesCorporateAuthorBookReportWebAndChapter() {
        ReferenceAuthorRepository authors = mock(ReferenceAuthorRepository.class);
        ReferenceEntry book = reference(ReferenceType.BOOK, "Wireless network planning", 2019);
        book.setPublisher("Academic Press");
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(book.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(corporate("IEEE", 1)));

        var bookCitation = new CitationFormattingService(authors)
                .format(book, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null);

        assertThat(bookCitation.text()).isEqualTo("IEEE (2019). Wireless network planning. Academic Press.");

        ReferenceEntry chapter = reference(ReferenceType.BOOK_CHAPTER, "Access-point placement", 2020);
        chapter.setContainerTitle("Handbook of wireless design");
        chapter.setPages("10--22");
        chapter.setPublisher("Tech Books");
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(chapter.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(author("Mensah", "Ama", null, 1)));

        var chapterCitation = new CitationFormattingService(authors)
                .format(chapter, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null);

        assertThat(chapterCitation.text()).contains("In Handbook of wireless design (pp. 10-22). Tech Books.");

        ReferenceEntry report = reference(ReferenceType.REPORT, "Campus RF survey report", 2022);
        report.setInstitution("Technology Transfer Unit");
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(report.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(author("Owusu", "Kwame", null, 1)));
        assertThat(new CitationFormattingService(authors).format(report, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null).text())
                .contains("Technology Transfer Unit.");

        ReferenceEntry web = reference(ReferenceType.WEB_PAGE, "Wireless LAN design guidance", 2023);
        web.setContainerTitle("Networking Knowledge Base");
        web.setUrl("https://example.edu/wlan");
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(web.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(corporate("Cisco", 1)));
        assertThat(new CitationFormattingService(authors).format(web, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null).text())
                .contains("Networking Knowledge Base. https://example.edu/wlan");
    }

    @Test
    void apaFormatterHandlesConferenceThesisStandardAndNoDoi() {
        ReferenceAuthorRepository authors = mock(ReferenceAuthorRepository.class);
        CitationFormattingService formatter = new CitationFormattingService(authors);

        ReferenceEntry conference = reference(ReferenceType.CONFERENCE_PAPER, "Wireless signal planning for dense classrooms", 2024);
        conference.setConferenceName("International Conference on Campus Networks");
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(conference.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(author("Adeyemi", "Tola", null, 1)));
        assertThat(formatter.format(conference, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null).text())
                .isEqualTo("Adeyemi, T. (2024). Wireless signal planning for dense classrooms. International Conference on Campus Networks.");

        ReferenceEntry thesis = reference(ReferenceType.THESIS, "Access point optimization in lecture halls", 2021);
        thesis.setInstitution("Technical University");
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(thesis.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(author("Ndlovu", "Sipho", null, 1)));
        assertThat(formatter.format(thesis, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null).text())
                .doesNotContain("https://doi.org/")
                .contains("Technical University.");

        ReferenceEntry standard = reference(ReferenceType.STANDARD, "Wireless LAN medium access control specifications", 2020);
        standard.setPublisher("IEEE");
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(standard.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(corporate("IEEE", 1)));
        assertThat(formatter.format(standard, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null).text())
                .isEqualTo("IEEE (2020). Wireless LAN medium access control specifications. IEEE.");
    }

    @Test
    void apaFormatterFlagsMalformedTitleLikeAuthorButDoesNotPrintSourceDetailsPending() {
        ReferenceAuthorRepository authors = mock(ReferenceAuthorRepository.class);
        ReferenceEntry entry = reference(ReferenceType.JOURNAL_ARTICLE, "Source details pending", 2020);
        when(authors.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(entry.getId(), AuthorRole.AUTHOR))
                .thenReturn(List.of(author("and", "Layout Optimization of Wireless Access Point Placement using Greedy", null, 1)));

        var citation = new CitationFormattingService(authors)
                .format(entry, CitationStyle.APA_7, CitationContext.REFERENCE_LIST, null);

        assertThat(citation.text()).isEmpty();
        assertThat(citation.text()).doesNotContain("Source details pending");
        assertThat(citation.text()).doesNotContain("[Reference metadata incomplete");
        assertThat(citation.warnings()).contains("Missing or invalid author.", "Missing title.");
    }

    @Test
    void risImportAndExportPreserveMajorMetadata() {
        ReferenceInteroperabilityService service = new ReferenceInteroperabilityService(new ReferenceNormalizationService());
        String ris = """
                TY  - JOUR
                AU  - Mensah, Kofi
                PY  - 2025
                TI  - Adoption of AI in Research
                JO  - Journal of Research Systems
                DO  - https://doi.org/10.1000/example
                ER  -
                """;

        var parsed = service.parse(ReferenceImportFormat.RIS, ris);

        assertThat(parsed).hasSize(1);
        assertThat(parsed.getFirst().title()).isEqualTo("Adoption of AI in Research");
        assertThat(parsed.getFirst().authors()).hasSize(1);
        assertThat(parsed.getFirst().doi()).contains("10.1000/example");
    }

    @Test
    void bibtexImportHandlesBracedTitleAndMultipleAuthors() {
        ReferenceInteroperabilityService service = new ReferenceInteroperabilityService(new ReferenceNormalizationService());
        String bib = """
                @article{mensah2025,
                  title = {{AI} Adoption in Research},
                  author = {Mensah, Kofi and Owusu, Ama},
                  journal = {Journal of Research Systems},
                  year = {2025},
                  doi = {10.1000/example}
                }
                """;

        var parsed = service.parse(ReferenceImportFormat.BIBTEX, bib);

        assertThat(parsed).hasSize(1);
        assertThat(parsed.getFirst().title()).contains("AI");
        assertThat(parsed.getFirst().authors()).hasSize(2);
    }

    @Test
    void endnoteXmlRejectsDtdXxePayload() {
        ReferenceInteroperabilityService service = new ReferenceInteroperabilityService(new ReferenceNormalizationService());
        String xxe = """
                <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
                <xml><records><record><titles><title>&xxe;</title></titles></record></records></xml>
                """;

        assertThatThrownBy(() -> service.parse(ReferenceImportFormat.ENDNOTE_XML, xxe))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid or unsafe");
    }

    private ReferenceAuthor author(String family, String given, String middle, int order) {
        ReferenceAuthor author = new ReferenceAuthor();
        author.setFamilyName(family);
        author.setGivenName(given);
        author.setMiddleName(middle);
        author.setDisplayOrder(order);
        author.setSequence(order);
        author.setRole(AuthorRole.AUTHOR);
        return author;
    }

    private ReferenceAuthor corporate(String name, int order) {
        ReferenceAuthor author = new ReferenceAuthor();
        author.setLiteralName(name);
        author.setCorporateAuthor(true);
        author.setDisplayOrder(order);
        author.setSequence(order);
        author.setRole(AuthorRole.AUTHOR);
        return author;
    }

    private ReferenceEntry reference(ReferenceType type, String title, Integer year) {
        ReferenceEntry entry = new ReferenceEntry();
        entry.setId(UUID.randomUUID());
        entry.setType(type);
        entry.setTitle(title);
        entry.setPublicationYear(year);
        entry.setMetadataStatus(ReferenceMetadataStatus.COMPLETE);
        return entry;
    }
}
