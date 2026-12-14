package com.researchassistant.analysis.service;

import com.researchassistant.analysis.entity.CitationStyle;
import com.researchassistant.analysis.entity.ResearchReport;
import com.researchassistant.analysis.entity.ResearchReportCitation;
import com.researchassistant.analysis.entity.ResearchReportChapter;
import com.researchassistant.analysis.entity.ResearchReportSection;
import com.researchassistant.reference.entity.ProjectReference;
import com.researchassistant.reference.entity.ProjectReferenceStatus;
import com.researchassistant.analysis.repository.ResearchReportChapterRepository;
import com.researchassistant.analysis.repository.ResearchReportCitationRepository;
import com.researchassistant.analysis.repository.ResearchReportSectionRepository;
import com.researchassistant.literature.repository.LiteratureMatrixRepository;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.reference.dto.ReferenceDtos;
import com.researchassistant.reference.entity.ReferenceEntry;
import com.researchassistant.reference.entity.ReferenceMetadataStatus;
import com.researchassistant.reference.entity.ReferenceType;
import com.researchassistant.reference.repository.ProjectReferenceRepository;
import com.researchassistant.reference.service.CitationFormattingService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ReportDocumentCompilerReferenceTests {

    @Test
    void manualEditorCitationWithoutUploadedDocumentIsExportedAndValidated() {
        var fixture = new ManualCitationFixture();
        ReferenceEntry entry = reference("Manual book", 1989);
        ProjectReference link = fixture.link(entry);
        fixture.section.setContentJson(citationDocument(entry.getId(), link.getId(), entry.getId()));
        when(fixture.projectReferences.findById(link.getId())).thenReturn(Optional.of(link));
        when(fixture.projectReferences.findByProjectIdAndReferenceId(fixture.project.getId(), entry.getId()))
                .thenReturn(Optional.of(link));
        when(fixture.formatter.format(eq(link), eq(CitationStyle.APA_7), eq(ReferenceDtos.CitationContext.REFERENCE_LIST), eq(1)))
                .thenReturn(new ReferenceDtos.FormattedCitation("Author (1989). Manual book. Verified publisher.", List.of(), true));

        assertThat(fixture.compiler.referencedEntries(fixture.report)).containsOnlyKeys(entry.getId());
        var compiled = fixture.compiler.compile(fixture.report);
        assertThat(compiled.referenceCount()).isEqualTo(1);
        assertThat(compiled.markdown()).contains("Manual book. Verified publisher.");
        verify(fixture.citations, never()).save(any());
    }

    @Test
    void editorBindingsCannotAddForeignArchivedOrCitationDisabledReferences() {
        var fixture = new ManualCitationFixture();
        ProjectReference foreign = fixture.link(reference("Foreign", 2024));
        var otherProject = new ResearchProject(); otherProject.setId(UUID.randomUUID()); foreign.setProject(otherProject);
        ProjectReference archived = fixture.link(reference("Archived", 2024)); archived.setStatus(ProjectReferenceStatus.ARCHIVED);
        ProjectReference disabled = fixture.link(reference("Disabled", 2024)); disabled.setAvailableForCitation(false);
        for (ProjectReference link : List.of(foreign, archived, disabled)) {
            when(fixture.projectReferences.findById(link.getId())).thenReturn(Optional.of(link));
        }
        fixture.section.setContentJson(citationDocument(foreign.getId(), archived.getId(), disabled.getId()));
        assertThat(fixture.compiler.referencedEntries(fixture.report)).isEmpty();
    }

    @Test
    void emptySelectedScopeDoesNotIncludeManualOrLegacyCitationsFromOtherSections() {
        var fixture = new ManualCitationFixture();
        ReferenceEntry entry = reference("Unselected", 2024);
        ProjectReference link = fixture.link(entry);
        when(fixture.projectReferences.findById(link.getId())).thenReturn(Optional.of(link));
        fixture.section.setContentJson(citationDocument(link.getId()));
        var legacy = new ResearchReportCitation(); legacy.setSection(fixture.section); legacy.setReference(entry);
        when(fixture.citations.findAllBySectionChapterReportIdOrderByCitationOrdinalAsc(fixture.report.getId())).thenReturn(List.of(legacy));
        var scope = new ReportDocumentCompiler.DocumentCompilationScope(
                ReportDocumentCompiler.CompilationMode.SELECTED, Set.of(UUID.randomUUID()),
                true, true, true, true, true, true, true, ReportDocumentCompiler.ReferenceScope.CITED_IN_SELECTION);
        assertThat(fixture.compiler.compile(fixture.report, scope).referenceCount()).isZero();
    }

    @Test
    void manualCitationNumberingFollowsEditorOrderInsteadOfUuidOrder() {
        var fixture = new ManualCitationFixture();
        var first = fixture.link(reference("First", 2024));
        var second = fixture.link(reference("Second", 2024));
        when(fixture.projectReferences.findById(first.getId())).thenReturn(Optional.of(first));
        when(fixture.projectReferences.findById(second.getId())).thenReturn(Optional.of(second));
        fixture.section.setContentJson(citationDocument(second.getId(), first.getId(), second.getId()));
        assertThat(fixture.compiler.referencedEntries(fixture.report).keySet())
                .containsExactly(second.getReference().getId(), first.getReference().getId());
    }

    private String citationDocument(UUID... ids) {
        return "{\"type\":\"doc\",\"content\":[" + java.util.Arrays.stream(ids)
                .map(id -> "{\"type\":\"citation\",\"attrs\":{\"referenceId\":\"" + id + "\"}}")
                .collect(java.util.stream.Collectors.joining(",")) + "]}";
    }

    private static class ManualCitationFixture {
        final ResearchReportChapterRepository chapters = mock(ResearchReportChapterRepository.class);
        final ResearchReportSectionRepository sections = mock(ResearchReportSectionRepository.class);
        final ResearchReportCitationRepository citations = mock(ResearchReportCitationRepository.class);
        final ProjectReferenceRepository projectReferences = mock(ProjectReferenceRepository.class);
        final CitationFormattingService formatter = mock(CitationFormattingService.class);
        final ResearchProject project = new ResearchProject();
        final ResearchReport report = new ResearchReport();
        final ResearchReportSection section = new ResearchReportSection();
        final ReportDocumentCompiler compiler;
        ManualCitationFixture() {
            project.setId(UUID.randomUUID()); project.setTitle("Project");
            report.setId(UUID.randomUUID()); report.setProject(project); report.setTitle("Report"); report.setCitationStyle(CitationStyle.APA_7);
            var chapter = new ResearchReportChapter(); chapter.setId(UUID.randomUUID()); chapter.setDisplayOrder(1);
            section.setId(UUID.randomUUID()); section.setChapter(chapter); section.setDisplayOrder(1);
            when(sections.findAllByChapterReportId(report.getId())).thenReturn(List.of(section));
            var extractors = mock(DocumentStructureExtractors.class);
            when(extractors.extractFigures(any())).thenReturn(List.of()); when(extractors.extractTables(any())).thenReturn(List.of());
            when(extractors.renderListOfFiguresMarkdown(any())).thenReturn(""); when(extractors.renderListOfTablesMarkdown(any())).thenReturn("");
            compiler = new ReportDocumentCompiler(chapters, sections, citations, projectReferences,
                    mock(LiteratureMatrixRepository.class), new ReportRichTextService(), formatter, new TitlePageRenderer(), extractors);
        }
        ProjectReference link(ReferenceEntry entry) {
            var link = new ProjectReference(); link.setId(UUID.randomUUID()); link.setProject(project); link.setReference(entry); return link;
        }
    }

    @Test
    void fullCompilationDefaultsToCitedOnlyDeterministicBibliography() {
        ResearchReportChapterRepository chapters = mock(ResearchReportChapterRepository.class);
        ResearchReportSectionRepository sections = mock(ResearchReportSectionRepository.class);
        ResearchReportCitationRepository citations = mock(ResearchReportCitationRepository.class);
        ProjectReferenceRepository projectReferences = mock(ProjectReferenceRepository.class);
        LiteratureMatrixRepository literature = mock(LiteratureMatrixRepository.class);
        CitationFormattingService formatter = mock(CitationFormattingService.class);

        ResearchProject project = new ResearchProject();
        project.setId(UUID.randomUUID());
        project.setTitle("Project");
        ResearchReport report = new ResearchReport();
        report.setId(UUID.randomUUID());
        report.setProject(project);
        report.setTitle("Report");
        report.setCitationStyle(CitationStyle.APA_7);

        ReferenceEntry cited = reference("Cited source title", 2024);
        ReferenceEntry uncited = reference("Uncited source title", 2025);
        ResearchReportCitation citation = new ResearchReportCitation();
        citation.setReference(cited);
        citation.setCitationOrdinal(1);

        when(chapters.findAllByReportIdOrderByDisplayOrderAsc(report.getId())).thenReturn(List.of());
        when(sections.findAllByChapterReportId(report.getId())).thenReturn(List.of());
        when(citations.findAllBySectionChapterReportIdOrderByCitationOrdinalAsc(report.getId())).thenReturn(List.of(citation));
        when(projectReferences.findAllByProjectId(project.getId())).thenReturn(List.of());
        when(formatter.format(eq(cited), eq(CitationStyle.APA_7), eq(ReferenceDtos.CitationContext.REFERENCE_LIST), eq(1)))
                .thenReturn(new ReferenceDtos.FormattedCitation("Author, A. (2024). Cited source title.", List.of(), true));
        when(formatter.format(eq(uncited), any(), any(), any()))
                .thenReturn(new ReferenceDtos.FormattedCitation("Author, B. (2025). Uncited source title.", List.of(), true));

        DocumentStructureExtractors structureExtractors = mock(DocumentStructureExtractors.class);
        when(structureExtractors.extractFigures(any())).thenReturn(List.of());
        when(structureExtractors.extractTables(any())).thenReturn(List.of());
        when(structureExtractors.renderListOfFiguresMarkdown(any())).thenReturn("");
        when(structureExtractors.renderListOfTablesMarkdown(any())).thenReturn("");

        ReportDocumentCompiler compiler = new ReportDocumentCompiler(
                chapters,
                sections,
                citations,
                projectReferences,
                literature,
                new ReportRichTextService(),
                formatter,
                new TitlePageRenderer(),
                structureExtractors
        );

        var compiled = compiler.compile(report);

        assertThat(compiled.markdown()).contains("Cited source title");
        assertThat(compiled.markdown()).doesNotContain("Uncited source title");
        assertThat(compiled.referenceCount()).isEqualTo(1);
        verify(projectReferences, never()).findAllByProjectId(project.getId());
    }

    private ReferenceEntry reference(String title, Integer year) {
        ReferenceEntry entry = new ReferenceEntry();
        entry.setId(UUID.randomUUID());
        entry.setType(ReferenceType.JOURNAL_ARTICLE);
        entry.setTitle(title);
        entry.setPublicationYear(year);
        entry.setMetadataStatus(ReferenceMetadataStatus.COMPLETE);
        return entry;
    }
}
