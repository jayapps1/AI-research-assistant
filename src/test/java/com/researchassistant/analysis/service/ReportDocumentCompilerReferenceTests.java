package com.researchassistant.analysis.service;

import com.researchassistant.analysis.entity.CitationStyle;
import com.researchassistant.analysis.entity.ResearchReport;
import com.researchassistant.analysis.entity.ResearchReportCitation;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ReportDocumentCompilerReferenceTests {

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
