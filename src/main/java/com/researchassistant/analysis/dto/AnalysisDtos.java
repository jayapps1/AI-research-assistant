package com.researchassistant.analysis.dto;

import com.researchassistant.analysis.entity.*;
import com.researchassistant.common.enums.ContentOrigin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class AnalysisDtos {
    private AnalysisDtos() {}

    public record CreateAnalysisRunRequest(UUID objectiveId, UUID questionId, UUID hypothesisId, UUID datasetId,
                                           AnalysisRun.QualitativeSourceType qualitativeSourceType,
                                           UUID qualitativeSourceReference, @NotBlank String title,
                                           @NotNull AnalysisRun.AnalysisType analysisType,
                                           String methodDescription, String parametersJson) {}
    public record CompleteAnalysisRunRequest(@NotBlank String summary, String resultPayloadJson, String limitations, ContentOrigin generatedBy) {}

    public record CreateFindingRequest(UUID objectiveId, UUID questionId, UUID hypothesisId,
                                       @NotEmpty List<UUID> analysisResultIds,
                                       @NotNull ResearchFindingType type, @NotBlank String title,
                                       @NotBlank String findingText, String evidenceSummary,
                                       String resultValueSnapshot, @Positive Integer displayOrder,
                                       ContentOrigin origin) {}
    public record UpdateFindingRequest(UUID objectiveId, UUID questionId, UUID hypothesisId, ResearchFindingType type,
                                       String title, String findingText, String evidenceSummary,
                                       String resultValueSnapshot, Integer displayOrder, ContentOrigin origin) {}
    public record GenerateFindingRequest(@NotNull UUID objectiveId, UUID questionId, UUID hypothesisId,
                                         @NotEmpty List<UUID> analysisResultIds, String instructions) {}
    public record GeneratedDraftResponse(
            String draftText,
            List<UUID> sourceIds,
            String safetyPolicy,
            List<com.researchassistant.rag.dto.response.CitationResponse> citations,
            com.researchassistant.rag.dto.response.RetrievalSummaryResponse retrievalSummary,
            OffsetDateTime savedAt,
            UUID previewQueryId,
            String draftContentJson,
            List<com.researchassistant.academic.artifact.SectionArtifactService.Outcome> artifacts
    ) {
        public GeneratedDraftResponse(String draftText,List<UUID> sourceIds,String safetyPolicy,List<com.researchassistant.rag.dto.response.CitationResponse> citations,com.researchassistant.rag.dto.response.RetrievalSummaryResponse retrievalSummary,OffsetDateTime savedAt,UUID previewQueryId) {
            this(draftText,sourceIds,safetyPolicy,citations,retrievalSummary,savedAt,previewQueryId,null,List.of());
        }
        public GeneratedDraftResponse(String draftText, List<UUID> sourceIds, String safetyPolicy,
                List<com.researchassistant.rag.dto.response.CitationResponse> citations,
                com.researchassistant.rag.dto.response.RetrievalSummaryResponse retrievalSummary, OffsetDateTime savedAt) {
            this(draftText, sourceIds, safetyPolicy, citations, retrievalSummary, savedAt, null);
        }
    }
    public record SaveGeneratedPreviewRequest(@NotNull UUID queryId, @NotNull @jakarta.validation.constraints.Min(0) Integer expectedRevision) {}
    public record SectionGenerationChild(UUID id, String sectionNumber, String title, SectionSemanticPurpose semanticPurpose,
                                         SectionGenerationPolicy generationPolicy, boolean hasChildren, boolean hasContent) {}
    public record SectionGenerationCapabilities(SectionSemanticPurpose semanticPurpose, SectionGenerationPolicy generationPolicy,
                                                boolean requiresSourceRetrieval, List<String> generationBasis,
                                                String hierarchyRole, List<SectionGenerationChild> children,
                                                boolean parentIntroductionAllowed, int eligibleSubsectionCount,
                                                boolean objectiveRepairAvailable, int revisionNumber, String contentReviewMessage, String documentType,
                                                com.researchassistant.analysis.service.AcademicSectionGuidanceRegistry.AcademicSectionGuidanceDto guidance,
                                                List<com.researchassistant.academic.artifact.CommandDefinitionRegistry.CommandDefinition> supportedCommands) {}
    public record SubsectionDraftResponse(UUID sectionId, String title, int expectedRevision, GeneratedDraftResponse draft,
                                         String errorCode, String errorMessage) {}
    public record RepairSectionHierarchyRequest(@NotNull @jakarta.validation.constraints.Min(0) Integer expectedRevision) {}
    public record HierarchyRepairResponse(UUID recoverySnapshotId, List<SectionResponse> sections) {}

    public record CreateDiscussionRequest(String title, @NotBlank String discussionText, String relationToLiterature,
                                          String implications, String limitations, @Positive Integer displayOrder,
                                          ContentOrigin origin) {}
    public record UpdateDiscussionRequest(String title, String discussionText, String relationToLiterature,
                                          String implications, String limitations, DiscussionStatus status,
                                          Integer displayOrder, ContentOrigin origin) {}

    public record CreateConclusionRequest(UUID objectiveId, UUID questionId, ResearchConclusionType type,
                                          @NotEmpty List<UUID> findingIds, String title,
                                          @NotBlank String conclusionText, String scopeNote,
                                          @Positive Integer displayOrder, ContentOrigin origin) {}
    public record UpdateConclusionRequest(UUID objectiveId, UUID questionId, ResearchConclusionType type,
                                          List<UUID> findingIds, String title, String conclusionText,
                                          String scopeNote, Integer displayOrder, ContentOrigin origin) {}

    public record CreateRecommendationRequest(ResearchRecommendationType type, String title,
                                              @NotBlank String recommendationText, String targetAudience,
                                              RecommendationPriority priority, List<UUID> findingIds,
                                              List<UUID> conclusionIds, String rationale,
                                              @Positive Integer displayOrder, ContentOrigin origin) {}
    public record UpdateRecommendationRequest(ResearchRecommendationType type, String title, String recommendationText,
                                              String targetAudience, RecommendationPriority priority,
                                              List<UUID> findingIds, List<UUID> conclusionIds,
                                              String rationale, Integer displayOrder, ContentOrigin origin) {}

    public record CreateReportRequest(@NotBlank String title, ResearchReportType type, UUID templateId,
                                      String institutionName, String departmentName, String authorName,
                                      String supervisorName, String degreeProgram, Integer submissionYear,
                                      CitationStyle citationStyle, ContentOrigin origin) {}
    public record UpdateReportRequest(String title, UUID templateId, String institutionName, String departmentName, String authorName,
                                      String supervisorName, String degreeProgram, Integer submissionYear,
                                      CitationStyle citationStyle) {}
    public record CreateChapterRequest(ReportChapterType type, @NotBlank String title,
                                       Integer chapterNumber, @Positive Integer displayOrder,
                                       Boolean required, Boolean systemDefined) {}
    public record UpdateChapterRequest(ReportChapterType type, String title, Integer chapterNumber,
                                       Integer displayOrder, Boolean required, Boolean systemDefined) {}
    public record CreateSectionRequest(ReportSectionType type, @NotBlank String heading, String content,
                                       String contentJson, String plainText, ReportSectionStatus status,
                                       @Positive Integer displayOrder, ContentOrigin origin,
                                       String sourceArtifactType, UUID sourceArtifactId,
                                       UUID parentSectionId, String sectionNumber,
                                       Boolean required, Boolean systemDefined, Boolean aiEnabled) {}
    public record UpdateSectionRequest(ReportSectionType type, String heading, String content, String contentJson,
                                       String plainText, ReportSectionStatus status, Integer displayOrder,
                                       ContentOrigin origin, Boolean sourceOutOfDate,
                                       UUID parentSectionId, String sectionNumber,
                                       Boolean required, Boolean systemDefined, Boolean aiEnabled) {}
    public record ReorderItem(UUID id, int displayOrder, UUID parentId) {}
    public record ReorderStructureRequest(List<ReorderItem> chapters, List<ReorderItem> sections) {}
    public record UpdateReportSettingsRequest(Boolean includeUncitedReferences, String literatureMatrixInclusion,
                                             CitationStyle citationStyle, ResearchReportType documentType) {
        public UpdateReportSettingsRequest(Boolean includeUncitedReferences, String literatureMatrixInclusion, CitationStyle citationStyle) {
            this(includeUncitedReferences, literatureMatrixInclusion, citationStyle, null);
        }
    }
    public record SaveLiteratureMatrixRequest(String title, String markdownTable, String matrixDataJson) {}
    public record LiteratureMatrixResponse(UUID id, UUID projectId, String title, String markdownTable,
                                          String matrixDataJson, OffsetDateTime updatedAt) {
        public static LiteratureMatrixResponse from(com.researchassistant.literature.entity.LiteratureMatrix matrix) {
            return new LiteratureMatrixResponse(matrix.getId(), matrix.getProject().getId(), matrix.getTitle(),
                    matrix.getMarkdownTable(), matrix.getMatrixDataJson(), matrix.getUpdatedAt() != null ? matrix.getUpdatedAt() : matrix.getCreatedAt());
        }
    }
    public record SectionStructureResponse(UUID id, UUID chapterId, UUID parentSectionId, String sectionNumber,
                                           ReportSectionType type, String heading, ReportSectionStatus status,
                                           int displayOrder, boolean required, boolean systemDefined, boolean aiEnabled,
                                           boolean manuallyEdited, int revisionNumber,
                                           SectionSemanticPurpose semanticPurpose,
                                           SectionGenerationPolicy generationPolicy,
                                           List<SectionStructureResponse> subsections) {}
    public record ChapterStructureResponse(UUID id, UUID reportId, ReportChapterType type, String title,
                                           Integer chapterNumber, int displayOrder, boolean required, boolean systemDefined,
                                           List<SectionStructureResponse> sections) {}
    public record ReportStructureResponse(UUID reportId, UUID projectId, String title, ResearchReportType type,
                                          CitationStyle citationStyle, boolean includeUncitedReferences,
                                          String literatureMatrixInclusion,
                                          TemplateSource activeTemplateSource,
                                          UUID activeGuidelineId,
                                          int activeTemplateVersion,
                                          List<ChapterStructureResponse> chapters) {
        public ReportStructureResponse(UUID reportId, UUID projectId, String title, ResearchReportType type,
                                       CitationStyle citationStyle, boolean includeUncitedReferences,
                                       String literatureMatrixInclusion,
                                       List<ChapterStructureResponse> chapters) {
            this(reportId, projectId, title, type, citationStyle, includeUncitedReferences,
                    literatureMatrixInclusion, TemplateSource.SKILITE_DEFAULT, null, 1, chapters);
        }
    }
    public record GenerateSectionRequest(List<UUID> documentIds, String generationType, UUID targetNodeId,
                                         String targetNodeTitle, String sourceScope, String instructions,
                                         Integer evidenceLimit, String applyMode, List<UUID> visualReferenceIds) {
        public GenerateSectionRequest(List<UUID> documentIds, String generationType, UUID targetNodeId,
                String targetNodeTitle, String sourceScope, String instructions, Integer evidenceLimit, String applyMode) {
            this(documentIds, generationType, targetNodeId, targetNodeTitle, sourceScope, instructions, evidenceLimit, applyMode, List.of());
        }
    }
    public record UpdateTitlePageDetailsRequest(
            String title, String authorName, String studentId, String institutionName,
            String departmentName, String degreeProgram, String supervisorName,
            String academicYear, Integer submissionYear
    ) {}
    public record DeterministicRepairResponse(
            int repairedSectionsCount, List<String> repairedSectionTitles, String message
    ) {}
    public record PrepareFinalDocumentRequest(Boolean refresh) {}
    public record UpdateFinalDocumentRequest(String contentJson, String plainText, ReportDocumentVersionStatus status) {}

    public record AnalysisRunResponse(UUID id, UUID projectId, UUID objectiveId, UUID questionId, UUID hypothesisId,
                                      UUID datasetId, AnalysisRun.QualitativeSourceType qualitativeSourceType,
                                      UUID qualitativeSourceReference, String title,
                                      AnalysisRun.AnalysisType analysisType, AnalysisRun.Status status,
                                      OffsetDateTime startedAt, OffsetDateTime completedAt) {
        public static AnalysisRunResponse from(AnalysisRun run) {
            return new AnalysisRunResponse(run.getId(), run.getProject().getId(), AnalysisDtos.id(run.getObjective()), AnalysisDtos.id(run.getQuestion()),
                    AnalysisDtos.id(run.getHypothesis()), AnalysisDtos.id(run.getDataset()), run.getQualitativeSourceType(), run.getQualitativeSourceReference(),
                    run.getTitle(), run.getAnalysisType(), run.getStatus(), run.getStartedAt(), run.getCompletedAt());
        }
    }
    public record AnalysisResultResponse(UUID id, UUID analysisRunId, UUID projectId, String summary, String resultPayloadJson,
                                         String limitations, ContentOrigin generatedBy, OffsetDateTime createdAt, ResultProvenance provenance, UUID datasetRevisionId, AnalysisResult.ResultOrigin resultOrigin) {
        public static AnalysisResultResponse from(AnalysisResult result) {
            return new AnalysisResultResponse(result.getId(), result.getAnalysisRun().getId(), result.getProject().getId(),
                    result.getSummary(), result.getResultPayloadJson(), result.getLimitations(), result.getGeneratedBy(), result.getCreatedAt(),
                    new ResultProvenance(AnalysisDtos.id(result.getAnalysisRun().getDataset()),result.getAnalysisRun().getId(),result.getAnalysisRun().getAnalysisType(),result.getParametersSnapshot(),result.getDatasetObservedUpdatedAt(),result.getDatasetRecordCount(),result.getDatasetVariableCount(),result.getDatasetRevisionId()==null?"Legacy result ? immutable dataset revision was not captured.":"Immutable content-addressed dataset snapshot"),result.getDatasetRevisionId(),result.getResultOrigin());
        }
    }
    public record ResultProvenance(UUID datasetId,UUID analysisRunId,AnalysisRun.AnalysisType analysisType,String parameters,
        OffsetDateTime datasetObservedUpdatedAt,Long recordCount,Integer variableCount,String snapshotPolicy) {}
    public record FindingResponse(UUID id, UUID projectId, UUID objectiveId, UUID questionId, UUID hypothesisId,
                                  List<UUID> analysisResultIds, ResearchFindingType type, ResearchFindingStatus status,
                                  String title, String findingText, String evidenceSummary, String resultValueSnapshot,
                                  ContentOrigin origin, int displayOrder, int revisionNumber, OffsetDateTime updatedAt) {
        public static FindingResponse from(ResearchFinding finding) {
            List<UUID> resultIds = finding.getAnalysisResults().stream().map(AnalysisResult::getId).toList();
            if (resultIds.isEmpty() && finding.getAnalysisResult() != null) resultIds = List.of(finding.getAnalysisResult().getId());
            return new FindingResponse(finding.getId(), finding.getProject().getId(), AnalysisDtos.id(finding.getObjective()), AnalysisDtos.id(finding.getQuestion()),
                    AnalysisDtos.id(finding.getHypothesis()), resultIds, finding.getType(), finding.getStatus(), finding.getTitle(),
                    finding.getFindingText(), finding.getEvidenceSummary(), finding.getResultValueSnapshot(), finding.getOrigin(),
                    finding.getDisplayOrder(), finding.getRevisionNumber(), finding.getUpdatedAt());
        }
    }
    public record DiscussionResponse(UUID id, UUID projectId, UUID findingId, String title, String discussionText,
                                     DiscussionStatus status, ContentOrigin origin, int displayOrder,
                                     int revisionNumber, OffsetDateTime updatedAt) {
        public static DiscussionResponse from(FindingDiscussion discussion) {
            return new DiscussionResponse(discussion.getId(), discussion.getProject().getId(), discussion.getFinding().getId(),
                    discussion.getTitle(), discussion.getDiscussionText(), discussion.getStatus(), discussion.getOrigin(),
                    discussion.getDisplayOrder(), discussion.getRevisionNumber(), discussion.getUpdatedAt());
        }
    }
    public record DiscussionEvidenceResponse(UUID id, UUID discussionId, UUID documentId, UUID documentVersionId,
                                             UUID pageId, UUID chunkId, UUID ragEvidenceId, String evidenceSnapshot,
                                             DiscussionEvidenceRelationship relationship, int citationOrdinal) {
        public static DiscussionEvidenceResponse from(DiscussionEvidence evidence) {
            return new DiscussionEvidenceResponse(evidence.getId(), evidence.getDiscussion().getId(), evidence.getDocument().getId(),
                    evidence.getDocumentVersion().getId(), AnalysisDtos.id(evidence.getPage()), AnalysisDtos.id(evidence.getChunk()), AnalysisDtos.id(evidence.getRagEvidence()),
                    evidence.getEvidenceSnapshot(), evidence.getRelationship(), evidence.getCitationOrdinal());
        }
    }
    public record ConclusionResponse(UUID id, UUID projectId, UUID objectiveId, UUID questionId, ResearchConclusionType type,
                                     List<UUID> findingIds, ResearchConclusionStatus status, String title,
                                     String conclusionText, int displayOrder, int revisionNumber) {
        public static ConclusionResponse from(ResearchConclusion conclusion) {
            return new ConclusionResponse(conclusion.getId(), conclusion.getProject().getId(), AnalysisDtos.id(conclusion.getObjective()),
                    AnalysisDtos.id(conclusion.getQuestion()), conclusion.getType(), conclusion.getFindings().stream().map(ResearchFinding::getId).toList(),
                    conclusion.getStatus(), conclusion.getTitle(), conclusion.getConclusionText(), conclusion.getDisplayOrder(),
                    conclusion.getRevisionNumber());
        }
    }
    public record RecommendationResponse(UUID id, UUID projectId, ResearchRecommendationType type, String title,
                                         String recommendationText, String targetAudience, RecommendationPriority priority,
                                         ResearchRecommendationStatus status, List<UUID> findingIds, List<UUID> conclusionIds,
                                         int displayOrder, int revisionNumber) {
        public static RecommendationResponse from(ResearchRecommendation recommendation) {
            return new RecommendationResponse(recommendation.getId(), recommendation.getProject().getId(), recommendation.getType(),
                    recommendation.getTitle(), recommendation.getRecommendationText(), recommendation.getTargetAudience(),
                    recommendation.getPriority(), recommendation.getStatus(),
                    recommendation.getFindings().stream().map(ResearchFinding::getId).toList(),
                    recommendation.getConclusions().stream().map(ResearchConclusion::getId).toList(),
                    recommendation.getDisplayOrder(), recommendation.getRevisionNumber());
        }
    }
    public record ReportResponse(UUID id, UUID projectId, UUID templateId, String templateName,
                                 TemplateSource activeTemplateSource, UUID activeGuidelineId, int activeTemplateVersion,
                                 String title, ResearchReportType type, ResearchReportStatus status,
                                 CitationStyle citationStyle, boolean includeUncitedReferences,
                                 String literatureMatrixInclusion, int revisionNumber, OffsetDateTime updatedAt) {
        public ReportResponse(UUID id, UUID projectId, UUID templateId, String templateName, String title,
                              ResearchReportType type, ResearchReportStatus status,
                              CitationStyle citationStyle, boolean includeUncitedReferences,
                              String literatureMatrixInclusion, int revisionNumber, OffsetDateTime updatedAt) {
            this(id, projectId, templateId, templateName, TemplateSource.SKILITE_DEFAULT, null, 1,
                    title, type, status, citationStyle, includeUncitedReferences,
                    literatureMatrixInclusion, revisionNumber, updatedAt);
        }

        public static ReportResponse from(ResearchReport report) {
            TemplateSource source = report.getActiveTemplateSource() != null
                    ? report.getActiveTemplateSource()
                    : (report.getProject() != null && report.getProject().getActiveTemplateSource() != null
                            ? report.getProject().getActiveTemplateSource()
                            : TemplateSource.SKILITE_DEFAULT);
            AcademicDocumentGuideline guideline = report.getActiveGuideline() != null
                    ? report.getActiveGuideline()
                    : (report.getProject() != null ? report.getProject().getActiveGuideline() : null);
            String effectiveTemplateName = source == TemplateSource.UPLOADED_INSTITUTION && guideline != null
                    ? (guideline.getOriginalFileName() != null ? guideline.getOriginalFileName() : "Uploaded Institution Template")
                    : source == TemplateSource.CUSTOM_BLANK
                            ? "Blank Report"
                            : (report.getTemplate() == null ? null : report.getTemplate().getName());
            return new ReportResponse(report.getId(), report.getProject().getId(),
                    source == TemplateSource.SKILITE_DEFAULT && report.getTemplate() != null ? report.getTemplate().getId() : null,
                    effectiveTemplateName,
                    source,
                    guideline == null ? null : guideline.getId(),
                    Math.max(1, report.getActiveTemplateVersion()),
                    report.getTitle(), com.researchassistant.analysis.service.AcademicDocumentPolicy.resolve(report),
                    report.getStatus(), report.getCitationStyle(),
                    report.isIncludeUncitedReferences(),
                    report.getLiteratureMatrixInclusion(),
                    report.getRevisionNumber(), report.getUpdatedAt());
        }
    }
    public record ChapterResponse(UUID id, UUID reportId, ReportChapterType type, String title, Integer chapterNumber,
                                  int displayOrder, boolean required, boolean systemDefined) {
        public static ChapterResponse from(ResearchReportChapter chapter) {
            return new ChapterResponse(chapter.getId(), chapter.getReport().getId(), chapter.getType(), chapter.getTitle(),
                    chapter.getChapterNumber(), chapter.getDisplayOrder(), chapter.isRequired(), chapter.isSystemDefined());
        }
    }
    public record SectionResponse(UUID id, UUID chapterId, UUID parentSectionId, String sectionNumber,
                                  ReportSectionType type, String heading, String content,
                                  String contentJson, String plainText, ReportSectionStatus status,
                                  int displayOrder, ContentOrigin origin, String sourceArtifactType, UUID sourceArtifactId,
                                  Integer sourceRevisionNumber, boolean sourceOutOfDate, boolean manuallyEdited,
                                  boolean required, boolean systemDefined, boolean aiEnabled,
                                  int revisionNumber,
                                  SectionSemanticPurpose semanticPurpose,
                                  SectionGenerationPolicy generationPolicy) {
        public static SectionResponse from(ResearchReportSection section) {
            return from(section, section.getContentJson(), section.getPlainText());
        }
        public static SectionResponse from(ResearchReportSection section, String contentJson, String plainText) {
            return new SectionResponse(section.getId(), section.getChapter().getId(),
                    section.getParentSection() != null ? section.getParentSection().getId() : null,
                    section.getSectionNumber(),
                    section.getType(), section.getHeading(),
                    com.researchassistant.analysis.service.ReportRichTextService.cleanCitationStatusText(section.getContent()), contentJson, plainText, section.getStatus(),
                    section.getDisplayOrder(), section.getOrigin(), section.getSourceArtifactType(),
                    section.getSourceArtifactId(), section.getSourceRevisionNumber(), section.isSourceOutOfDate(),
                    section.isManuallyEdited(), section.isRequired(), section.isSystemDefined(), section.isAiEnabled(),
                    section.getRevisionNumber(),
                    section.resolveSemanticPurpose(),
                    section.resolveGenerationPolicy());
        }
    }
    public record CitationResponse(UUID id, UUID sectionId, UUID documentId, UUID documentVersionId, UUID pageId, UUID chunkId,
                                   String documentCode, int citationOrdinal, String supportingTextSnapshot,
                                   UUID referenceId, UUID projectReferenceId) {
        public static CitationResponse from(ResearchReportCitation citation) {
            return new CitationResponse(citation.getId(), citation.getSection().getId(), citation.getDocument().getId(),
                    citation.getDocumentVersion().getId(), AnalysisDtos.id(citation.getPage()), AnalysisDtos.id(citation.getChunk()), citation.getDocumentCode(),
                    citation.getCitationOrdinal(), citation.getSupportingTextSnapshot(),
                    AnalysisDtos.id(citation.getReference()), AnalysisDtos.id(citation.getProjectReference()));
        }
    }
    public record ValidationIssue(String severity, String code, String message, UUID artifactId) {}
    public record ReportValidationResponse(List<ValidationIssue> errors, List<ValidationIssue> warnings, List<ValidationIssue> information) {}
    public record TraceabilityRow(UUID objectiveId, String objectiveText, UUID questionId, UUID hypothesisId,
                                  long analysisCount, long findingCount, long conclusionCount, long recommendationCount,
                                  List<String> warnings) {}
    public record TraceabilityMatrixResponse(UUID projectId, List<TraceabilityRow> rows, List<String> projectWarnings,
        com.researchassistant.intelligence.IntelligenceDtos.Traceability structured) {
        public TraceabilityMatrixResponse(UUID projectId,List<TraceabilityRow> rows,List<String> projectWarnings) {this(projectId,rows,projectWarnings,null);}
    }

    public record TemplateResponse(UUID id, String name, ResearchReportType type, String institution, String department,
                                    String supportedWorkspaceTypes,
                                    boolean systemTemplate, CitationStyle defaultCitationStyle, boolean citationStyleLocked,
                                    String description, String configurationJson) {
        public static TemplateResponse from(ResearchReportTemplate template) {
            return new TemplateResponse(template.getId(), template.getName(), template.getType(), template.getInstitution(),
                    template.getDepartment(), template.getSupportedWorkspaceTypes(), template.isSystemTemplate(), template.getDefaultCitationStyle(),
                    template.isCitationStyleLocked(), template.getDescription(), template.getConfigurationJson());
        }
    }

    public record SectionCapability(String sectionKey, String capabilityStatus, String description, boolean requiresData, boolean requiresFindings) {}
    public record SectionCapabilitiesResponse(UUID projectId, List<SectionCapability> capabilities) {}

    public record TableOfContentsSectionItem(String heading, String sectionNumber, Integer displayOrder,
                                             ReportSectionType type, List<TableOfContentsSectionItem> subsections) {}
    public record TableOfContentsItem(String title, Integer chapterNumber, Integer displayOrder, List<TableOfContentsSectionItem> sections) {}
    public record TableOfContentsResponse(UUID reportId, String reportTitle, List<TableOfContentsItem> chapters, String formattedMarkdown) {}
    public record FinalDocumentResponse(UUID id, UUID reportId, UUID projectId, int versionNumber, String title,
                                        ReportDocumentVersionStatus status, CitationStyle citationStyle,
                                        String contentJson, String plainText, int sourceReportRevisionNumber,
                                        int currentReportRevisionNumber, boolean stale,
                                        String sectionRevisionSnapshotJson, String referencesSnapshotJson,
                                        String templateSnapshotJson, OffsetDateTime updatedAt,
                                        com.researchassistant.template.formatting.ReportFormattingProfile.View formattingProfile) {
        public FinalDocumentResponse(UUID id, UUID reportId, UUID projectId, int versionNumber, String title,
                                     ReportDocumentVersionStatus status, CitationStyle citationStyle,
                                     String contentJson, String plainText, int sourceReportRevisionNumber,
                                     int currentReportRevisionNumber, boolean stale,
                                     String sectionRevisionSnapshotJson, String referencesSnapshotJson,
                                     String templateSnapshotJson, OffsetDateTime updatedAt) {
            this(id, reportId, projectId, versionNumber, title, status, citationStyle, contentJson, plainText,
                    sourceReportRevisionNumber, currentReportRevisionNumber, stale, sectionRevisionSnapshotJson,
                    referencesSnapshotJson, templateSnapshotJson, updatedAt, null);
        }
        public static FinalDocumentResponse from(ReportDocumentVersion version,String content,com.researchassistant.analysis.service.ReportRichTextService text) {
            var original=from(version);
            content=com.researchassistant.analysis.service.ReportRichTextService.cleanCitationStatusText(content);
            return new FinalDocumentResponse(original.id(),original.reportId(),original.projectId(),original.versionNumber(),original.title(),original.status(),original.citationStyle(),
                content,text.plainTextFromDocumentJson(content),original.sourceReportRevisionNumber(),original.currentReportRevisionNumber(),original.stale(),original.sectionRevisionSnapshotJson(),original.referencesSnapshotJson(),original.templateSnapshotJson(),original.updatedAt(),original.formattingProfile());
        }
        public static FinalDocumentResponse from(ReportDocumentVersion version) {
            ResearchReport report = version.getReport();
            return new FinalDocumentResponse(version.getId(), report.getId(), version.getProject().getId(),
                    version.getVersionNumber(), version.getTitle(), version.getStatus(), version.getCitationStyle(),
                    com.researchassistant.analysis.service.ReportRichTextService.cleanCitationStatusText(version.getContentJson()), com.researchassistant.analysis.service.ReportRichTextService.cleanCitationStatusText(version.getPlainText()), version.getSourceReportRevisionNumber(),
                    report.getRevisionNumber(), version.getSourceReportRevisionNumber() != report.getRevisionNumber(),
                    version.getSectionRevisionSnapshotJson(), version.getReferencesSnapshotJson(),
                    version.getTemplateSnapshotJson(), version.getUpdatedAt(),
                    com.researchassistant.template.formatting.ReportFormattingProfile.forReport(report).toView());
        }
    }

    private static UUID id(Object entity) {
        if (entity == null) return null;
        if (entity instanceof com.researchassistant.researchdesign.entity.ResearchObjective value) return value.getId();
        if (entity instanceof com.researchassistant.researchdesign.entity.ResearchQuestion value) return value.getId();
        if (entity instanceof com.researchassistant.researchdesign.entity.ResearchHypothesis value) return value.getId();
        if (entity instanceof com.researchassistant.dataset.model.ResearchDataset value) return value.getId();
        if (entity instanceof com.researchassistant.document.entity.DocumentPage value) return value.getId();
        if (entity instanceof com.researchassistant.document.entity.DocumentChunk value) return value.getId();
        if (entity instanceof com.researchassistant.rag.entity.RagQueryEvidence value) return value.getId();
        if (entity instanceof com.researchassistant.reference.entity.ReferenceEntry value) return value.getId();
        if (entity instanceof com.researchassistant.reference.entity.ProjectReference value) return value.getId();
        throw new IllegalArgumentException("Unsupported entity reference.");
    }
}
