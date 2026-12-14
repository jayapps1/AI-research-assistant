package com.researchassistant.projectwork;

import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.*;
import com.researchassistant.project.entity.*;
import com.researchassistant.project.dto.ProjectBriefDto;
import com.researchassistant.template.dto.TemplateIntelligence.Workflow;

public final class ProjectWorkDtos {
    private ProjectWorkDtos() {}
    public enum ModuleStatus { NOT_STARTED, IN_PROGRESS, READY_FOR_REVIEW, COMPLETE, COMPLETED_WITH_FAILURES, BLOCKED, MISSING_EVIDENCE }
    public enum RequirementType { FUNCTIONAL, NON_FUNCTIONAL, CONSTRAINT, ACTOR, USE_CASE }
    public enum Priority { LOW, MEDIUM, HIGH, CRITICAL }
    public enum RequirementStatus { PROPOSED, CONFIRMED, IMPLEMENTED, VERIFIED }
    public enum RecordKind { IMPLEMENTATION, TEST_CASE }
    public enum WorkStatus { PLANNED, IN_PROGRESS, IMPLEMENTED, VERIFIED, NOT_EXECUTED, PASSED, FAILED, BLOCKED }
    public enum TestType { UNIT, INTEGRATION, SYSTEM, USABILITY, PERFORMANCE, SECURITY, USER_ACCEPTANCE, OTHER }
    public record RequirementInput(@NotNull RequirementType type,@NotBlank @Size(max=255) String title,
        @Size(max=10000) String description,@NotNull Priority priority,@NotNull RequirementStatus status,
        @Size(max=255) String source,boolean required,@Size(max=100) List<@NotNull UUID> linkedObjectiveIds,Long expectedVersion) {}
    public record Requirement(UUID id,UUID projectId,String requirementCode,RequirementType type,String title,String description,
        Priority priority,RequirementStatus status,String source,boolean required,List<UUID> linkedObjectiveIds,
        long version,OffsetDateTime createdAt,OffsetDateTime updatedAt) {}
    public record WorkInput(@NotNull RecordKind kind,@NotBlank @Size(max=255) String title,@Size(max=10000) String description,
        @NotNull WorkStatus status,boolean required,@Size(max=255) String technology,@Size(max=10000) String implementationNotes,
        TestType testType,@Size(max=10000) String expectedResult,@Size(max=10000) String actualResult,
        UUID linkedRequirementId,UUID linkedObjectiveId,UUID linkedReportSectionId,
        @Size(max=100) List<@NotNull UUID> evidenceIds,Long expectedVersion) {}
    public record WorkRecord(UUID id,UUID projectId,String recordCode,RecordKind kind,String title,String description,
        WorkStatus status,boolean required,String technology,String implementationNotes,TestType testType,String expectedResult,
        String actualResult,UUID linkedRequirementId,UUID linkedObjectiveId,UUID linkedReportSectionId,List<UUID> evidenceIds,
        long version,OffsetDateTime createdAt,OffsetDateTime updatedAt) {}
    public record Action(String label,String targetRoute) {}
    public record Check(String key,String label,int completed,int total) {}
    public record ReportDestination(UUID reportId,UUID chapterId,UUID sectionId,String chapterTitle,String heading,
        String semanticPurpose,String status,boolean savedContent,String targetRoute) {}
    public record ModuleState(String key,String label,String description,String editor,int displayOrder,boolean required,
        ModuleStatus status,Integer completionPercent,int linkedEvidenceCount,List<ReportDestination> linkedReportSections,
        List<String> missingRequirements,List<Action> recommendedActions,List<String> capabilities,List<String> decisionLabels,List<Check> checks) {}
    public record EvidenceSummary(UUID id,String type,String caption,UUID sectionId,String reportDestination,boolean empirical,boolean available) {}
    public record DatasetSummary(UUID id,String name,String status,long records,long variables,String targetRoute) {}
    public record ChapterCoverage(UUID chapterId,String title,int requiredSections,int sectionsWithContent,Integer completionPercent) {}
    public record LegacyFact(String label,String value,String source) {}
    public record Objective(UUID id,String text) {}
    public record Identity(UUID projectId,String title,AcademicWorkspaceType workspaceType,AcademicProjectType projectType,
        String description,String aim,String researchType,String institution,String department,String programme,String supervisor,
        String academicYear,ProjectBriefDto brief) {}
    public record Summary(Identity project,boolean editable,UUID reportId,Workflow workflow,String workflowType,String overallStatus,Integer overallCompletion,
        List<String> activeStages,List<ModuleState> modules,List<EvidenceSummary> evidence,List<DatasetSummary> datasets,
        List<ChapterCoverage> reportCoverage,List<ReportDestination> reportSections,List<LegacyFact> legacyFacts,List<Objective> objectives,
        List<Requirement> requirements,List<WorkRecord> workRecords,long analysisRuns,long completedAnalysisRuns,List<String> warnings) {
        @com.fasterxml.jackson.annotation.JsonProperty("testingMetrics")
        public TestingPolicy.Metrics testingMetrics() {return TestingPolicy.metrics(workRecords,evidence);}
    }
}
