package com.researchassistant.analysis.service;

import com.researchassistant.analysis.entity.ReportChapterType;
import com.researchassistant.analysis.entity.ReportSectionType;
import com.researchassistant.analysis.entity.ResearchReport;
import com.researchassistant.analysis.entity.ResearchReportChapter;
import com.researchassistant.analysis.entity.ResearchReportSection;
import com.researchassistant.common.storage.ObjectStorageService;
import com.researchassistant.common.storage.StorageObjectCategory;
import com.researchassistant.common.storage.StorageObjectEntity;
import com.researchassistant.common.storage.StorageObjectMetadataService;
import com.researchassistant.common.storage.StoredObject;
import com.researchassistant.evidence.entity.ProjectEvidence;
import com.researchassistant.evidence.repository.ProjectEvidenceRepository;
import com.researchassistant.evidence.service.ProjectEvidenceNumberingService;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.workspace.entity.Workspace;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AcademicGeneratedFigureServiceTest {

    private ProjectEvidenceRepository evidenceRepository;
    private ProjectEvidenceNumberingService numberingService;
    private StorageObjectMetadataService metadataService;
    private ObjectStorageService objectStorageService;
    private AcademicGeneratedFigureService service;

    @BeforeEach
    void setUp() {
        evidenceRepository = mock(ProjectEvidenceRepository.class);
        numberingService = mock(ProjectEvidenceNumberingService.class);
        metadataService = mock(StorageObjectMetadataService.class);
        objectStorageService = mock(ObjectStorageService.class);
        service = new AcademicGeneratedFigureService(evidenceRepository, numberingService, metadataService, objectStorageService);

        StorageObjectEntity pending = storageObject(UUID.randomUUID());
        StorageObjectEntity available = storageObject(UUID.randomUUID());
        when(metadataService.createPending(any(), any(), any(), eq(StorageObjectCategory.IMAGE), anyString(), anyString(), anyString(), anyString(), any(Long.class), any()))
                .thenReturn(pending);
        when(metadataService.markAvailable(eq(pending.getId()), any(StoredObject.class))).thenReturn(available);
        when(objectStorageService.store(anyString(), any(InputStream.class), eq("image/png")))
                .thenReturn(new StoredObject("generated.png", 100, "sha"));
        when(evidenceRepository.save(any(ProjectEvidence.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(numberingService.computeDynamicLabelsForReport(any())).thenReturn(Map.of());
        when(numberingService.resolveLabel(any(ProjectEvidence.class), any())).thenReturn("Figure 2.1");
    }

    @Test
    void keepsProseOnlySectionWhenNoFigureIsJustified() {
        ResearchReportSection section = section(ReportSectionType.LITERATURE_REVIEW);

        var result = service.process(section, "Academic prose without a generated figure.", user());

        assertThat(result.markdown()).isEqualTo("Academic prose without a generated figure.");
        assertThat(result.figures()).isEmpty();
        verify(evidenceRepository, never()).save(any(ProjectEvidence.class));
    }

    @Test
    void persistsGroundedLiteratureFigureAndInsertsStructuredReferences() {
        ResearchReportSection section = section(ReportSectionType.LITERATURE_REVIEW);
        String markdown = """
                The reviewed studies identify related planning factors.

                ```academic_figure
                {"figureType":"CONCEPTUAL_SYNTHESIS","title":"Wi-Fi planning synthesis","caption":"Conceptual relationship among Wi-Fi planning factors","definitionType":"MERMAID","definition":"flowchart LR\\nA[Access point placement] --> B[Coverage quality]\\nC[Interference] --> B","evidenceIds":["E1"],"description":"access point placement and interference jointly shape coverage quality"}
                ```

                The synthesis supports the review argument.
                """;

        var result = service.process(section, markdown, user());

        assertThat(result.figures()).hasSize(1);
        assertThat(result.markdown()).contains("[[figure:");
        assertThat(result.markdown()).contains("[[figure-ref:");
        assertThat(result.markdown()).contains("access point placement and interference jointly shape coverage quality.");
        assertThat(result.markdown()).doesNotContain("Figure 2.1");
        verify(evidenceRepository).save(any(ProjectEvidence.class));
    }

    @Test
    void dropsResultsHeatmapWhenNoDatasetOrResultEvidenceExists() {
        ResearchReportSection section = section(ReportSectionType.RESULTS);
        when(evidenceRepository.findAllByReportIdOrderByDisplayOrderAscCreatedAtAsc(section.getChapter().getReport().getId()))
                .thenReturn(List.of());
        String markdown = """
                Findings are discussed in prose.

                ```academic_figure
                {"figureType":"HEATMAP","title":"Coverage heatmap","caption":"Measured RSSI coverage heatmap","definitionType":"MERMAID","definition":"flowchart LR\\nA[Zone A] --> B[Strong signal]","evidenceIds":[],"description":"fake measured signal coverage"}
                ```
                """;

        var result = service.process(section, markdown, user());

        assertThat(result.figures()).isEmpty();
        assertThat(result.markdown()).doesNotContain("[[figure:");
        assertThat(result.markdown()).doesNotContain("Coverage heatmap");
        verify(evidenceRepository, never()).save(any(ProjectEvidence.class));
    }

    private ResearchReportSection section(ReportSectionType type) {
        User owner = user();
        Workspace workspace = new Workspace();
        workspace.setId(UUID.randomUUID());
        workspace.setName("Workspace");
        workspace.setOwner(owner);

        ResearchProject project = new ResearchProject();
        project.setId(UUID.randomUUID());
        project.setTitle("Radio Frequency Coverage Analysis and Optimization of Wi-Fi Access Points on TTU Campus");
        project.setWorkspace(workspace);

        ResearchReport report = new ResearchReport();
        report.setId(UUID.randomUUID());
        report.setTitle(project.getTitle());
        report.setProject(project);
        report.setCreatedBy(owner);

        ResearchReportChapter chapter = new ResearchReportChapter();
        chapter.setId(UUID.randomUUID());
        chapter.setReport(report);
        chapter.setType(ReportChapterType.LITERATURE_REVIEW);
        chapter.setChapterNumber(2);
        chapter.setTitle("Chapter Two: Literature Review");

        ResearchReportSection section = new ResearchReportSection();
        section.setId(UUID.randomUUID());
        section.setChapter(chapter);
        section.setType(type);
        section.setHeading(type == ReportSectionType.RESULTS ? "Results" : "Literature Review");
        section.setSectionNumber("2.1");
        return section;
    }

    private StorageObjectEntity storageObject(UUID id) {
        StorageObjectEntity object = new StorageObjectEntity();
        object.setId(id);
        object.setStorageKey("figures/" + id + ".png");
        object.setStoredFilename(id + ".png");
        object.setOriginalFilename(id + ".png");
        object.setMediaType("image/png");
        return object;
    }

    private User user() {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("student@example.test");
        return user;
    }
}
