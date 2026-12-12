package com.researchassistant.intelligence;
import java.util.*;
import java.time.OffsetDateTime;
import jakarta.validation.constraints.*;
import com.researchassistant.projectwork.ProjectWorkDtos.DatasetSummary;
public final class IntelligenceDtos {
 private IntelligenceDtos() {}
 public enum Severity { BLOCKER, HIGH, MEDIUM, LOW, INFO }
 public enum EntityType { OBJECTIVE, QUESTION, HYPOTHESIS, REQUIREMENT, IMPLEMENTATION, TEST_CASE, DATASET, ANALYSIS_RUN, FINDING, DISCUSSION, CONCLUSION, RECOMMENDATION, EVIDENCE, REPORT_SECTION }
 public enum Relation { ADDRESSED_BY, IMPLEMENTED_BY, VERIFIED_BY, SUPPORTED_BY, ANALYZED_BY, SUPPORTS, USED_IN }
 public enum PlanStatus { NOT_STARTED, PLANNED, VALIDATION_REQUIRED, READY_TO_RUN, RUNNING, COMPLETED, INTERPRETATION_REQUIRED, FINDING_REQUIRED, COMPLETE, BLOCKED }
 public record LinkInput(@NotNull EntityType sourceType,@NotNull UUID sourceId,@NotNull EntityType targetType,@NotNull UUID targetId,@NotNull Relation relationshipType) {}
 public record Link(UUID id, EntityType sourceType,UUID sourceId,EntityType targetType,UUID targetId,Relation relationshipType) {}
 public record Node(EntityType type,UUID id,String label,String status) {}
 public record TraceRow(UUID objectiveId,String objective,List<Node> entities,List<String> warnings) {}
 public record Traceability(UUID projectId,List<TraceRow> rows,List<Link> links,List<Node> unlinkedEntities) {}
 public record Run(UUID id,UUID objectiveId,UUID datasetId,String title,String analysisType,String status,String parametersJson,OffsetDateTime executionTimestamp,int resultCount,int findingCount) {}
 public record ObjectiveAnalysis(UUID objectiveId,String objective,PlanStatus status,List<Run> runs,List<DatasetSummary> datasets,String targetRoute) {}
 public record AnalysisIntelligence(UUID projectId,String projectType,List<ObjectiveAnalysis> objectives,List<DatasetSummary> datasets,List<String> capabilities,List<String> warnings) {}
 public record Issue(String code,Severity severity,String title,String message,EntityType entityType,UUID entityId,String category,String recommendedAction,String targetRoute,boolean blocking) {}
 public record Category(String key,String label,Integer percent,boolean required,int requiredItems,int completedItems,List<String> missingItems,List<Issue> warnings) {}
 public record SectionReadiness(UUID sectionId,String heading,String status,List<String> prerequisites,String targetRoute) {}
 public record Action(String id,String code,Severity priority,String title,String description,String category,EntityType entityType,UUID entityId,String targetRoute,String actionType) {}
 public record Readiness(UUID projectId,Integer overallReadiness,Integer reportReadiness,List<Category> categories,List<Issue> issues,int blockingIssueCount,int warningCount,boolean readyForFinalization,List<SectionReadiness> sections,List<Action> nextActions,String calculation) {}
}
