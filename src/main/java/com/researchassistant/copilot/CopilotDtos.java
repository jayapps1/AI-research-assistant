package com.researchassistant.copilot;

import com.researchassistant.rag.scope.RetrievalScopeType;
import com.researchassistant.projectwork.ProjectWorkDtos.*;
import com.researchassistant.intelligence.IntelligenceDtos.*;
import com.researchassistant.template.dto.TemplateIntelligence;
import com.researchassistant.analysis.dto.AnalysisDtos.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;

public final class CopilotDtos {
    private CopilotDtos() {}
    public enum Area { OVERVIEW, PROJECT_WORK, ANALYSIS, REPORT, SOURCES, EVIDENCE }
    public enum ActionType { ASK, EXPLAIN_RESULTS, OPEN_SECTION_ASSISTANT, OPEN_EVIDENCE, OPEN_STUDIO, REVIEW_WORK, NEXT_ACTION }
    public record Selection(@NotNull Area area, @Size(max=80) String moduleKey,
        UUID objectiveId, UUID requirementId, UUID testCaseId, UUID datasetId, UUID analysisRunId,
        UUID findingId, UUID reportId, UUID chapterId, UUID sectionId,
        @Size(max=20) List<@NotNull UUID> evidenceIds,
        @Size(max=20) List<@NotNull UUID> documentIds, RetrievalScopeType sourceScope,
        Boolean includeSources) {
        public Selection { includeSources=Boolean.TRUE.equals(includeSources); }
    }
    public record Ask(@NotNull @Valid Selection context, UUID conversationId,
        @NotNull ActionType action, @NotBlank @Size(max=4000) String question) {}
    public record Identity(UUID projectId, UUID workspaceId, String title, String workspaceType,
        String projectType, UUID templateId, String templateName) {}
    public record DocumentOption(UUID id, String title) {}
    public record Fact(String label, String value, String provenance) {}
    public record EmpiricalResult(UUID resultId, UUID analysisRunId, UUID datasetId, String analysisType,
        String source, String parameters, String resultPayloadJson, String summary) {}
    public record TestSummary(int defined, int executed, int passed, int failed, int notExecuted, int withEvidence) {}
    public record Action(ActionType type, String label, boolean available, String unavailableReason,
        String targetRoute, boolean providerBacked) {}
    public record Context(Identity project, Selection selection, String contextLabel,
        Objective objective, List<Fact> facts, List<Requirement> requirements, List<WorkRecord> workRecords,
        TestSummary testing, List<DatasetSummary> datasets, List<EmpiricalResult> empiricalResults,
        List<EvidenceSummary> evidence, List<ReportDestination> reportDestinations,
        List<TemplateIntelligence.Section> templateRequirements, SectionReadiness sectionReadiness,
        Integer projectReadiness, Integer reportReadiness, List<com.researchassistant.intelligence.IntelligenceDtos.Action> nextBestActions,
        List<DocumentOption> availableDocuments, SectionGenerationCapabilities generationCapabilities,
        List<Action> actions, List<String> warnings, boolean sourcesChangedSinceSectionSave) {}
}
