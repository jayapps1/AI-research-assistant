package com.researchassistant.analysis.service;

import com.researchassistant.analysis.dto.AnalysisDtos.GeneratedDraftResponse;
import com.researchassistant.analysis.dto.AnalysisDtos.GenerateSectionRequest;
import com.researchassistant.common.enums.ContentOrigin;
import com.researchassistant.analysis.entity.ReportSectionStatus;
import com.researchassistant.analysis.entity.ReportSectionType;
import com.researchassistant.analysis.entity.ResearchReport;
import com.researchassistant.analysis.entity.ResearchReportCitation;
import com.researchassistant.analysis.entity.ResearchReportSection;
import com.researchassistant.analysis.entity.SectionGenerationPolicy;
import com.researchassistant.analysis.entity.SectionSemanticPurpose;
import com.researchassistant.analysis.exception.InsufficientProjectEvidenceException;
import com.researchassistant.analysis.repository.AnalysisResultRepository;
import com.researchassistant.analysis.repository.AnalysisRunRepository;
import com.researchassistant.analysis.repository.ResearchConclusionRepository;
import com.researchassistant.analysis.repository.ResearchFindingRepository;
import com.researchassistant.analysis.repository.ResearchRecommendationRepository;
import com.researchassistant.analysis.repository.ResearchReportCitationRepository;
import com.researchassistant.analysis.repository.ResearchReportSectionRepository;
import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.document.entity.DocumentStatus;
import com.researchassistant.document.repository.DocumentRepository;
import com.researchassistant.identity.entity.User;
import com.researchassistant.literature.entity.LiteratureMatrix;
import com.researchassistant.literature.repository.LiteratureMatrixRepository;
import com.researchassistant.project.entity.AcademicProjectType;
import com.researchassistant.project.entity.AcademicWorkspaceType;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.rag.dto.request.SubmitRagQueryRequest;
import com.researchassistant.rag.dto.response.CitationResponse;
import com.researchassistant.rag.dto.response.GroundedAnswerResponse;
import com.researchassistant.rag.entity.RagQueryEvidence;
import com.researchassistant.rag.repository.RagQueryEvidenceRepository;
import com.researchassistant.rag.scope.RetrievalScopeType;
import com.researchassistant.rag.service.RagQueryService;
import com.researchassistant.reference.entity.ProjectReference;
import com.researchassistant.reference.service.ProjectReferenceRegistryService;
import com.researchassistant.security.audit.SecurityAuditEventType;
import com.researchassistant.security.audit.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Central academic section generation service.
 * Unified entry point for Report AI Draft and AI Assistant Generate.
 * Handles deterministic system nodes (0 AI calls, 0 credits), evidence gating,
 * purpose-specific prompt construction, and staged RAG generation.
 */
@Service
public class AcademicSectionGenerationService {

    private static final Logger log = LoggerFactory.getLogger(AcademicSectionGenerationService.class);

    private final AcademicSectionPromptService promptService;
    private final RagQueryService ragQueryService;
    private final ProjectAuthorizationService authorizationService;
    private final ResearchReportSectionRepository sectionRepository;
    private final AnalysisRunRepository runRepository;
    private final ResearchFindingRepository findingRepository;
    private final AnalysisResultRepository resultRepository;
    private final ResearchConclusionRepository conclusionRepository;
    private final ResearchRecommendationRepository recommendationRepository;
    private final DocumentRepository documentRepository;
    private final ResearchReportCitationRepository citationRepository;
    private final RagQueryEvidenceRepository ragEvidenceRepository;
    private final ProjectReferenceRegistryService referenceRegistryService;
    private final LiteratureMatrixRepository literatureMatrixRepository;
    private final ReportMarkdownRenderer markdownRenderer;
    private final ReportRichTextService richTextService;
    private final TransactionTemplate transactionTemplate;
    private final SecurityAuditService auditService;
    private final com.researchassistant.evidence.repository.ProjectEvidenceRepository evidenceRepository;
    private final com.researchassistant.evidence.service.ProjectEvidenceNumberingService numberingService;
    private final AcademicGeneratedFigureService generatedFigureService;

    public AcademicSectionGenerationService(
            AcademicSectionPromptService promptService,
            RagQueryService ragQueryService,
            ProjectAuthorizationService authorizationService,
            ResearchReportSectionRepository sectionRepository,
            AnalysisRunRepository runRepository,
            ResearchFindingRepository findingRepository,
            AnalysisResultRepository resultRepository,
            ResearchConclusionRepository conclusionRepository,
            ResearchRecommendationRepository recommendationRepository,
            DocumentRepository documentRepository,
            ResearchReportCitationRepository citationRepository,
            RagQueryEvidenceRepository ragEvidenceRepository,
            ProjectReferenceRegistryService referenceRegistryService,
            LiteratureMatrixRepository literatureMatrixRepository,
            ReportMarkdownRenderer markdownRenderer,
            ReportRichTextService richTextService,
            PlatformTransactionManager transactionManager,
            SecurityAuditService auditService
    ) {
        this(promptService, ragQueryService, authorizationService, sectionRepository,
                runRepository, findingRepository, resultRepository, conclusionRepository,
                recommendationRepository, documentRepository, citationRepository,
                ragEvidenceRepository, referenceRegistryService, literatureMatrixRepository,
                markdownRenderer, richTextService, transactionManager, auditService,
                null, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AcademicSectionGenerationService(
            AcademicSectionPromptService promptService,
            RagQueryService ragQueryService,
            ProjectAuthorizationService authorizationService,
            ResearchReportSectionRepository sectionRepository,
            AnalysisRunRepository runRepository,
            ResearchFindingRepository findingRepository,
            AnalysisResultRepository resultRepository,
            ResearchConclusionRepository conclusionRepository,
            ResearchRecommendationRepository recommendationRepository,
            DocumentRepository documentRepository,
            ResearchReportCitationRepository citationRepository,
            RagQueryEvidenceRepository ragEvidenceRepository,
            ProjectReferenceRegistryService referenceRegistryService,
            LiteratureMatrixRepository literatureMatrixRepository,
            ReportMarkdownRenderer markdownRenderer,
            ReportRichTextService richTextService,
            PlatformTransactionManager transactionManager,
            SecurityAuditService auditService,
            com.researchassistant.evidence.repository.ProjectEvidenceRepository evidenceRepository,
            com.researchassistant.evidence.service.ProjectEvidenceNumberingService numberingService,
            @org.springframework.beans.factory.annotation.Autowired(required = false) AcademicGeneratedFigureService generatedFigureService
    ) {
        this.promptService = promptService;
        this.ragQueryService = ragQueryService;
        this.authorizationService = authorizationService;
        this.sectionRepository = sectionRepository;
        this.runRepository = runRepository;
        this.findingRepository = findingRepository;
        this.resultRepository = resultRepository;
        this.conclusionRepository = conclusionRepository;
        this.recommendationRepository = recommendationRepository;
        this.documentRepository = documentRepository;
        this.citationRepository = citationRepository;
        this.ragEvidenceRepository = ragEvidenceRepository;
        this.referenceRegistryService = referenceRegistryService;
        this.literatureMatrixRepository = literatureMatrixRepository;
        this.markdownRenderer = markdownRenderer;
        this.richTextService = richTextService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.auditService = auditService;
        this.evidenceRepository = evidenceRepository;
        this.numberingService = numberingService;
        this.generatedFigureService = generatedFigureService;
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.rag.repository.GroundedAnswerRepository rawAnswerRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.rag.repository.AnswerCitationRepository answerCitationRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.rag.citation.UserFacingCitationRenderer citationRenderer;

    private String boundReportText(GroundedAnswerResponse response) {
        if (rawAnswerRepository == null) return response.answer();
        return transactionTemplate.execute(tx -> rawAnswerRepository.findByQueryId(response.queryId())
                .map(raw -> citationRenderer.renderBindings(raw.getAnswerText(),
                        answerCitationRepository.findAllByAnswerIdOrderByCitationOrdinalAsc(raw.getId())))
                .orElse(response.answer()));
    }

    public record AcademicSectionGenerationContext(
            UUID workspaceId,
            AcademicWorkspaceType workspaceType,
            UUID projectId,
            AcademicProjectType projectType,
            UUID reportId,
            UUID targetSectionId,
            ReportSectionType sectionType,
            SectionSemanticPurpose semanticPurpose,
            SectionGenerationPolicy generationPolicy,
            String sectionTitle,
            String parentSection,
            String chapterTitle,
            String projectTitle,
            String projectDescription,
            String researchAim,
            List<String> objectives,
            List<String> researchQuestions,
            String problemStatement,
            String studyArea,
            String researchType,
            String methodologySummary,
            int findingsCount,
            int analysisRunsCount,
            String templateRequirements,
            String selectedSourceScope,
            Set<UUID> selectedDocumentIds,
            String customInstructions,
            Integer evidenceLimit,
            String applyMode
    ) {}

    /**
     * Central generation execution method.
     */
    public GeneratedDraftResponse generate(AcademicSectionGenerationContext context, User user) {
        ResearchProject project = context.projectId() == null ? null : transactionTemplate.execute(tx ->
                authorizationService.requireProjectEditor(context.projectId(), user).project());
        if (context.targetSectionId() != null) {
            transactionTemplate.executeWithoutResult(tx -> {
                var target = sectionRepository.findWithChapterReportProjectById(context.targetSectionId())
                        .orElseThrow(() -> new ResourceNotFoundException("Report section not found."));
                if (!target.getChapter().getReport().getProject().getId().equals(context.projectId()))
                    throw new IllegalArgumentException("Section does not belong to the selected project.");
            });
        }
        var hierarchy = context.targetSectionId() == null ? new SectionGenerationHierarchy.View(List.of(), List.of(), false)
                : transactionTemplate.execute(tx -> hierarchyFor(sectionRepository.findWithChapterReportProjectById(context.targetSectionId()).orElseThrow()));
        hierarchy.requireGenerationAllowed();
        if (project != null && project.getAcademicProjectType() == AcademicProjectType.OTHER
                && (project.getDescription() == null || project.getDescription().trim().length() < 30)
                && (project.getProjectBrief() == null || project.getProjectBrief().getProposedSolution() == null
                    || project.getProjectBrief().getProposedSolution().trim().length() < 30)) {
            throw new IllegalArgumentException("Describe the nature of this project in its overview or brief before generation.");
        }

        SectionGenerationPolicy policy = context.generationPolicy() != null
                ? context.generationPolicy()
                : (context.semanticPurpose() != null ? context.semanticPurpose().defaultPolicy() : SectionGenerationPolicy.CONTEXTUAL_AI);
        SectionSemanticPurpose purpose = context.semanticPurpose() != null
                ? context.semanticPurpose()
                : SectionSemanticPurpose.CUSTOM;

        // 1. Evidence Gating
        if (policy == SectionGenerationPolicy.PROJECT_EVIDENCE_REQUIRED && context.projectId() != null) {
            validateEvidenceGating(context.projectId(), purpose);
        }

        // 2. User-Authored Front Matter validation
        if (policy == SectionGenerationPolicy.USER_AUTHORED_FRONT_MATTER) {
            if (context.customInstructions() == null || context.customInstructions().trim().isEmpty()) {
                throw new IllegalArgumentException(
                        context.sectionTitle() + " is a user-authored section. Please supply personal or contextual information in custom instructions to assist with drafting."
                );
            }
        }

        // 3. Build section-specific prompt and retrieval query
        List<AcademicSectionPromptService.StructuredFigureContext> figureContexts = new ArrayList<>();
        if (evidenceRepository != null && context.targetSectionId() != null) {
            List<com.researchassistant.evidence.entity.ProjectEvidence> evidenceList =
                    evidenceRepository.findAllBySectionIdOrderByDisplayOrderAscCreatedAtAsc(context.targetSectionId());
            Map<UUID, String> labels = numberingService != null && context.projectId() != null
                    ? numberingService.computeDynamicLabelsForProject(context.projectId())
                    : Map.of();
            for (com.researchassistant.evidence.entity.ProjectEvidence e : evidenceList) {
                String label = labels.getOrDefault(e.getId(), e.getFigureLabel() != null ? e.getFigureLabel() : "Figure");
                figureContexts.add(new AcademicSectionPromptService.StructuredFigureContext(
                        e.getId(),
                        label,
                        e.getCaption(),
                        e.getEvidenceType().name(),
                        e.getDescription(),
                        e.getAiVisualAnalysis(),
                        e.getMetadataJson()
                ));
            }
        }

        AcademicSectionPromptService.SectionGenerationContext promptContext = new AcademicSectionPromptService.SectionGenerationContext(
                project == null ? context.workspaceType() : project.getWorkspaceType(),
                project == null ? context.projectType() : project.getAcademicProjectType(),
                "REPORT",
                context.chapterTitle(),
                context.targetSectionId(),
                context.sectionType(),
                purpose,
                policy,
                context.sectionTitle(),
                context.parentSection(),
                context.projectTitle(),
                context.projectDescription(),
                context.researchAim(),
                context.objectives(),
                context.researchQuestions(),
                context.problemStatement(),
                context.studyArea(),
                context.researchType(),
                context.methodologySummary(),
                context.findingsCount(),
                context.analysisRunsCount(),
                context.templateRequirements(),
                context.customInstructions(),
                promptService.requiresSourceRetrieval(purpose, policy) ? context.selectedSourceScope() : "NONE",
                figureContexts
        );

        String prompt = promptService.build(promptContext, hierarchy.container()) + hierarchy.contract() + persistentBrief(project) + approvedContext(context);
        String retrievalQuery = promptService.buildRetrievalQuery(promptContext);
        if (project != null && project.getProjectBrief() != null) {
            var brief = project.getProjectBrief();
            retrievalQuery += " " + java.util.Objects.toString(brief.getProblemBeingAddressed(), "")
                    + " " + java.util.Objects.toString(brief.getProjectContext(), "");
        }

        // 4. Source Scope selection
        Set<UUID> documentIds = promptService.requiresSourceRetrieval(promptContext) ? resolveDocumentScope(context, policy) : Set.of();

        SubmitRagQueryRequest ragRequest = new SubmitRagQueryRequest(
                prompt,
                documentIds.isEmpty() ? RetrievalScopeType.PROJECT_ALL_DOCUMENTS : RetrievalScopeType.SELECTED_DOCUMENTS,
                documentIds.isEmpty() ? null : documentIds,
                context.evidenceLimit() == null || context.evidenceLimit() <= 0 ? 10 : context.evidenceLimit(),
                retrievalQuery
        );

        // 5. Staged Literature Review vs standard project RAG
        GroundedAnswerResponse answer = (purpose == SectionSemanticPurpose.LITERATURE_REVIEW)
                ? ragQueryService.submitLiteratureReviewForProject(
                        context.projectId(),
                        user,
                        ragRequest,
                        "Generate " + context.sectionTitle()
                )
                : !promptService.requiresSourceRetrieval(promptContext)
                ? ragQueryService.submitProjectContext(context.projectId(), user, ragRequest, "Generate " + context.sectionTitle())
                : ragQueryService.submitForProject(
                        context.projectId(),
                        user,
                        ragRequest,
                        "Generate " + context.sectionTitle()
                );

        String mode = context.applyMode() != null && !context.applyMode().isBlank()
                ? context.applyMode().toUpperCase(Locale.ROOT)
                : "REPLACE";

        if ("PREVIEW".equals(mode) || context.targetSectionId() == null) {
            return new GeneratedDraftResponse(
                    richTextService.documentJsonToRenderedMarkdown(richTextService.markdownToDocumentJson(normalizeGeneratedBody(context.targetSectionId(), context.sectionTitle(), boundReportText(answer)))),
                    answer.citations() != null ? answer.citations().stream().map(CitationResponse::documentId).distinct().toList() : List.of(),
                    "PREVIEW",
                    answer.citations(),
                    answer.retrievalSummary(),
                    OffsetDateTime.now(),
                    answer.queryId()
            );
        } else if ("APPEND".equals(mode)) {
            return persistGeneratedSectionAppend(context.targetSectionId(), answer, user);
        } else {
            return persistGeneratedSection(context.targetSectionId(), answer, user);
        }
    }

    public com.researchassistant.analysis.dto.AnalysisDtos.SectionGenerationCapabilities capabilities(UUID sectionId, User user) {
        return transactionTemplate.execute(tx -> {
            var section = sectionRepository.findWithChapterReportProjectById(sectionId).orElseThrow(() -> new ResourceNotFoundException("Report section not found."));
            authorizationService.requireProjectEditor(section.getChapter().getReport().getProject().getId(), user);
            var hierarchy = hierarchyFor(section);
            var children = hierarchy.children().stream().map(child -> new com.researchassistant.analysis.dto.AnalysisDtos.SectionGenerationChild(child.getId(), child.getSectionNumber(), child.getHeading(),
                    child.resolveSemanticPurpose(), child.resolveGenerationPolicy(), sectionRepository.countByParentSectionId(child.getId()) > 0, SectionGenerationHierarchy.hasBody(child))).toList();
            boolean repair = !SectionGenerationHierarchy.objectiveRepairPlan(section, hierarchy, richTextService).isEmpty()
                    && citationRepository.findAllBySectionIdOrderByCitationOrdinalAsc(sectionId).isEmpty()
                    && hierarchy.children().stream().allMatch(child -> sectionRepository.countByParentSectionId(child.getId()) == 0);
            return new com.researchassistant.analysis.dto.AnalysisDtos.SectionGenerationCapabilities(section.resolveSemanticPurpose(), section.resolveGenerationPolicy(),
                    promptService.requiresSourceRetrieval(section.resolveSemanticPurpose(), section.resolveGenerationPolicy()), promptService.generationBasis(section.resolveSemanticPurpose()),
                    hierarchy.container() ? "STRUCTURAL_CONTAINER" : "LEAF", children, hierarchy.container() && hierarchy.introductionAllowed(), eligibleSubsections(section).size(), repair, section.getRevisionNumber(),
                    hierarchy.container() && SectionGenerationHierarchy.hasBody(section) && !repair ? "Existing parent content is preserved. Review it manually before moving or replacing subsection content." : null);
        });
    }

    private SectionGenerationHierarchy.View hierarchyFor(ResearchReportSection section) {
        return SectionGenerationHierarchy.inspect(section, sectionRepository::findAllByParentSectionIdOrderByDisplayOrderAsc);
    }

    public List<com.researchassistant.analysis.dto.AnalysisDtos.SectionGenerationChild> eligibleSubsections(UUID parentId, User user) {
        return transactionTemplate.execute(tx -> {
            var parent = sectionRepository.findWithChapterReportProjectById(parentId).orElseThrow(() -> new ResourceNotFoundException("Report section not found."));
            authorizationService.requireProjectEditor(parent.getChapter().getReport().getProject().getId(), user);
            if (!parent.isAiEnabled() || parent.resolveGenerationPolicy() == SectionGenerationPolicy.DETERMINISTIC)
                throw new IllegalArgumentException("AI subsection generation is disabled for this section.");
            var hierarchy = hierarchyFor(parent); // validate actual relationships before traversing
            if (SectionGenerationHierarchy.hasBody(parent) && !hierarchy.introductionAllowed())
                throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                        "Review or repair existing parent content before generating its subsections. The parent body will not be deleted automatically.");
            return eligibleSubsections(parent).stream().map(child -> new com.researchassistant.analysis.dto.AnalysisDtos.SectionGenerationChild(child.getId(), child.getSectionNumber(), child.getHeading(), child.resolveSemanticPurpose(), child.resolveGenerationPolicy(), false, false)).toList();
        });
    }

    private List<ResearchReportSection> eligibleSubsections(ResearchReportSection parent) {
        if (!parent.isAiEnabled() || parent.resolveGenerationPolicy() == SectionGenerationPolicy.DETERMINISTIC) return List.of();
        var eligible = new ArrayList<ResearchReportSection>();
        for (var child : sectionRepository.findAllByParentSectionIdOrderByDisplayOrderAsc(parent.getId())) {
            if (sectionRepository.countByParentSectionId(child.getId()) > 0) eligible.addAll(eligibleSubsections(child));
            else if (child.isAiEnabled() && child.resolveGenerationPolicy() != SectionGenerationPolicy.DETERMINISTIC
                    && !SectionGenerationHierarchy.hasBody(child) && !child.isManuallyEdited()) eligible.add(child);
        }
        return eligible;
    }

    private String normalizeGeneratedBody(UUID sectionId, String heading, String raw) {
        String normalized = markdownRenderer.normalizeSectionMarkdown(heading, raw);
        if (sectionId != null) transactionTemplate.executeWithoutResult(tx -> {
            var section = sectionRepository.findWithChapterReportProjectById(sectionId).orElseThrow(() -> new ResourceNotFoundException("Report section not found."));
            SectionGenerationHierarchy.validateBody(section, hierarchyFor(section), normalized);
        });
        return normalized;
    }

    public GeneratedDraftResponse savePreview(UUID sectionId, User user, com.researchassistant.analysis.dto.AnalysisDtos.SaveGeneratedPreviewRequest request) {
        return transactionTemplate.execute(tx -> {
            var section = sectionRepository.findByIdForUpdate(sectionId).orElseThrow(() -> new ResourceNotFoundException("Report section not found."));
            var projectId = section.getChapter().getReport().getProject().getId();
            authorizationService.requireProjectEditor(projectId, user);
            if (section.resolveGenerationPolicy() == SectionGenerationPolicy.DETERMINISTIC) throw new IllegalArgumentException("Deterministic sections cannot accept an AI preview.");
            if (section.getRevisionNumber() != request.expectedRevision()) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT, "Section changed since preview. Reopen the assistant before saving.");
            var stored = rawAnswerRepository.findByQueryId(request.queryId()).orElseThrow(() -> new ResourceNotFoundException("Generated preview not found."));
            if (!stored.getQuery().getConversation().getProject().getId().equals(projectId)) throw new IllegalArgumentException("Preview belongs to a different project.");
            if (stored.getStatus() != com.researchassistant.rag.entity.GroundedAnswerStatus.VERIFIED) throw new IllegalArgumentException("Only a successfully generated preview can be saved.");
            var answer = ragQueryService.get(request.queryId(), user); // authorizes ownership; retrieval only, never AI
            return persistGeneratedSection(sectionId, answer, user, true);
        });
    }

    private String persistentBrief(ResearchProject project) {
        if (project == null) return "";
        StringBuilder out = new StringBuilder("\nPERSISTENT PROJECT UNDERSTANDING (planned context, not scholarly or completion evidence):\n");
        out.append("Title: ").append(project.getTitle()).append("\nOverview: ").append(project.getDescription()).append("\n");
        var brief = com.researchassistant.project.dto.ProjectBriefDto.from(project.getProjectBrief());
        if (brief != null) out.append(brief).append("\n");
        return out.toString();
    }

    private String approvedContext(AcademicSectionGenerationContext context) {
        if (context.reportId() == null) return "";
        return transactionTemplate.execute(tx -> {
            StringBuilder out = new StringBuilder("\nAPPROVED SECTION CLAIM AWARENESS: Preserve established facts; avoid repeating these claims/statistics/definitions verbatim. Reusing a source is permitted.\n");
            sectionRepository.findAllByReportIdOrderByChapterDisplayOrderAscDisplayOrderAsc(context.reportId()).stream()
                    .filter(s -> s.getChapter().getReport().getProject().getId().equals(context.projectId()))
                    .filter(s -> s.getStatus() == ReportSectionStatus.ACCEPTED)
                    .filter(s -> !s.getId().equals(context.targetSectionId()))
                    .limit(8).forEach(s -> {
                        String text = s.getPlainText() != null ? s.getPlainText() : s.getContent();
                        if (text != null) out.append(s.getHeading()).append(": ").append(text.substring(0, Math.min(1100, text.length()))).append("\n");
                    });
            return out.toString();
        });
    }

    private void validateEvidenceGating(UUID projectId, SectionSemanticPurpose purpose) {
        long evidenceCount = evidenceRepository != null ? evidenceRepository.countByProjectId(projectId) : 0;
        if (purpose == SectionSemanticPurpose.TESTING) {
            long runs = runRepository.countByProjectId(projectId);
            long tests = evidenceRepository == null ? 0 : evidenceRepository.findAllByProjectIdAndEvidenceTypeOrderByDisplayOrderAscCreatedAtAsc(
                    projectId, com.researchassistant.evidence.entity.EvidenceType.TEST_RESULT).size();
            if (runs == 0 && tests == 0) {
                throw new InsufficientProjectEvidenceException(
                        "Testing section generation requires actual test execution records, analysis runs, or project test evidence. Please record test runs or upload test evidence before generating this section."
                );
            }
        } else if (purpose == SectionSemanticPurpose.FINDINGS) {
            long findings = findingRepository.countByProjectId(projectId);
            long results = resultRepository.countByProjectId(projectId);
            if (findings == 0 && results == 0 && evidenceCount == 0) {
                throw new InsufficientProjectEvidenceException(
                        "Findings section generation requires actual analysis results, research findings, or project evidence. Please record analysis results, findings, or figures first."
                );
            }
        } else if (purpose == SectionSemanticPurpose.DISCUSSION) {
            long findings = findingRepository.countByProjectId(projectId);
            if (findings == 0 && evidenceCount == 0) {
                throw new InsufficientProjectEvidenceException(
                        "Discussion section requires actual empirical findings or project evidence to interpret. Please record research findings or evidence first."
                );
            }
        } else if (purpose == SectionSemanticPurpose.CONCLUSIONS) {
            long conclusions = conclusionRepository.countByProjectId(projectId);
            long findings = findingRepository.countByProjectId(projectId);
            if (conclusions == 0 && findings == 0 && evidenceCount == 0) {
                throw new InsufficientProjectEvidenceException(
                        "Conclusions section requires actual findings, conclusions, or project evidence. Please record findings or evidence first."
                );
            }
        }
    }

    private Set<UUID> resolveDocumentScope(AcademicSectionGenerationContext context, SectionGenerationPolicy policy) {
        if ("SELECTED_DOCUMENTS".equals(context.selectedSourceScope())
                && (context.selectedDocumentIds() == null || context.selectedDocumentIds().isEmpty())) {
            throw new IllegalArgumentException("Select at least one research source for selected-source generation.");
        }
        Set<UUID> documentIds;
        if (policy == SectionGenerationPolicy.SOURCE_GROUNDED_AI) {
            documentIds = context.selectedDocumentIds() == null
                    ? Set.of()
                    : new LinkedHashSet<>(context.selectedDocumentIds());
            if (documentIds.isEmpty() && context.projectId() != null) {
                documentIds = citationEnabledDocumentIds(context.projectId());
            }
        } else {
            documentIds = context.selectedDocumentIds() != null
                    ? new LinkedHashSet<>(context.selectedDocumentIds())
                    : Set.of();
        }
        return documentIds;
    }

    private Set<UUID> citationEnabledDocumentIds(UUID projectId) {
        return new LinkedHashSet<>(documentRepository.findAllByProjectIdAndStatus(projectId, DocumentStatus.READY, org.springframework.data.domain.Pageable.unpaged())
                .getContent()
                .stream()
                .filter(doc -> doc.getCurrentVersion() != null)
                .map(com.researchassistant.document.entity.Document::getId)
                .toList());
    }

    private GeneratedDraftResponse persistGeneratedSection(UUID sectionId, GroundedAnswerResponse answer, User user) {
        return persistGeneratedSection(sectionId, answer, user, false);
    }

    private GeneratedDraftResponse persistGeneratedSection(UUID sectionId, GroundedAnswerResponse answer, User user, boolean preserveReviewedDraft) {
        return transactionTemplate.execute(status -> {
            ResearchReportSection managedSection = sectionRepository.findByIdForUpdate(sectionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Report section not found."));
            String normalizedMarkdown = markdownRenderer.normalizeSectionMarkdown(managedSection.getHeading(), boundReportText(answer));
            SectionGenerationHierarchy.validateBody(managedSection, hierarchyFor(managedSection), normalizedMarkdown);
            Map<UUID, ReportRichTextService.FigureRenderData> figureRenderData = figureRenderDataForSection(managedSection);
            boolean figureOpportunityDetected = containsStructuredFigureRequest(normalizedMarkdown);
            int generatedFigureCount = 0;
            if (generatedFigureService != null && !preserveReviewedDraft) {
                AcademicGeneratedFigureService.FigureProcessingResult processed =
                        generatedFigureService.process(managedSection, normalizedMarkdown, user);
                normalizedMarkdown = processed.markdown();
                figureRenderData = new java.util.LinkedHashMap<>(figureRenderData);
                figureRenderData.putAll(processed.figures());
                generatedFigureCount = processed.figures().size();
            }
            checkRedundancy(managedSection, normalizedMarkdown);
            managedSection.setContent(normalizedMarkdown);
            managedSection.setContentJson(richTextService.markdownToDocumentJson(normalizedMarkdown, figureRenderData));
            managedSection.setPlainText(richTextService.plainTextFromDocumentJson(managedSection.getContentJson()));
            managedSection.setStatus(managedSection.getPlainText() == null || managedSection.getPlainText().isBlank() ? ReportSectionStatus.NOT_STARTED : ReportSectionStatus.DRAFT);
            managedSection.setOrigin(ContentOrigin.AI_GENERATED);
            managedSection.setUpdatedBy(user);
            managedSection.setSourceOutOfDate(false);
            managedSection.setRevisionNumber(managedSection.getRevisionNumber() + 1);
            sectionRepository.save(managedSection);
            persistSectionCitations(managedSection, answer, user);
            String headingLower = managedSection.getHeading() != null ? managedSection.getHeading().toLowerCase(Locale.ROOT) : "";
            boolean isLiteratureReview = managedSection.getType() == ReportSectionType.LITERATURE_REVIEW
                    || headingLower.contains("literature review")
                    || headingLower.contains("related systems")
                    || headingLower.contains("previous studies")
                    || headingLower.contains("conceptual review");
            if (isLiteratureReview && !preserveReviewedDraft) {
                cleanLiteratureReviewAndExtractMatrix(managedSection.getChapter().getReport(), user);
                managedSection = sectionRepository.findByIdForUpdate(sectionId)
                        .orElseThrow(() -> new ResourceNotFoundException("Report section not found."));
            }
            log.info("Section generation figure diagnostics: sectionType={} figurePolicy={} figureOpportunityDetected={} generatedFigureCount={} persistedFigureCount={} renderedFigureCount={}",
                    managedSection.getType(), managedSection.resolveGenerationPolicy(), figureOpportunityDetected,
                    generatedFigureCount, generatedFigureCount, figureRenderData.size());
            auditService.record(user.getId(), SecurityAuditEventType.REPORT_SECTION_UPDATED);
            return new GeneratedDraftResponse(
                    managedSection.getContent(),
                    answer.citations().stream().map(CitationResponse::documentId).distinct().toList(),
                    "SOURCE_GROUNDED_RAG",
                    answer.citations(),
                    answer.retrievalSummary(),
                    managedSection.getUpdatedAt()
            );
        });
    }

    private GeneratedDraftResponse persistGeneratedSectionAppend(UUID sectionId, GroundedAnswerResponse answer, User user) {
        return transactionTemplate.execute(status -> {
            ResearchReportSection managedSection = sectionRepository.findByIdForUpdate(sectionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Report section not found."));
            String existing = managedSection.getContent() != null ? managedSection.getContent() : "";
            String normalizedNew = markdownRenderer.normalizeSectionMarkdown(managedSection.getHeading(), boundReportText(answer));
            SectionGenerationHierarchy.validateBody(managedSection, hierarchyFor(managedSection), normalizedNew);
            Map<UUID, ReportRichTextService.FigureRenderData> figureRenderData = figureRenderDataForSection(managedSection);
            boolean figureOpportunityDetected = containsStructuredFigureRequest(normalizedNew);
            int generatedFigureCount = 0;
            if (generatedFigureService != null) {
                AcademicGeneratedFigureService.FigureProcessingResult processed =
                        generatedFigureService.process(managedSection, normalizedNew, user);
                normalizedNew = processed.markdown();
                figureRenderData = new java.util.LinkedHashMap<>(figureRenderData);
                figureRenderData.putAll(processed.figures());
                generatedFigureCount = processed.figures().size();
            }
            checkRedundancy(managedSection, normalizedNew);
            String appended = existing.isBlank() ? normalizedNew : existing + "\n\n" + normalizedNew;
            SectionGenerationHierarchy.validateBody(managedSection, hierarchyFor(managedSection), appended);
            managedSection.setContent(appended);
            managedSection.setContentJson(richTextService.markdownToDocumentJson(appended, figureRenderData));
            managedSection.setPlainText(richTextService.plainTextFromDocumentJson(managedSection.getContentJson()));
            managedSection.setStatus(ReportSectionStatus.DRAFT);
            managedSection.setOrigin(ContentOrigin.AI_GENERATED);
            managedSection.setUpdatedBy(user);
            managedSection.setRevisionNumber(managedSection.getRevisionNumber() + 1);
            sectionRepository.save(managedSection);
            if (!answer.citations().isEmpty()) {
                persistSectionCitations(managedSection, answer, user, true);
            }
            log.info("Section generation figure diagnostics: sectionType={} figurePolicy={} figureOpportunityDetected={} generatedFigureCount={} persistedFigureCount={} renderedFigureCount={}",
                    managedSection.getType(), managedSection.resolveGenerationPolicy(), figureOpportunityDetected,
                    generatedFigureCount, generatedFigureCount, figureRenderData.size());
            auditService.record(user.getId(), SecurityAuditEventType.REPORT_SECTION_UPDATED);
            return new GeneratedDraftResponse(
                    managedSection.getContent(),
                    answer.citations().stream().map(CitationResponse::documentId).distinct().toList(),
                    "SOURCE_GROUNDED_RAG_APPEND",
                    answer.citations(),
                    answer.retrievalSummary(),
                    managedSection.getUpdatedAt()
            );
        });
    }

    private void checkRedundancy(ResearchReportSection target, String proposed) {
        for (var other : sectionRepository.findAllByChapterReportId(target.getChapter().getReport().getId())) {
            if (!other.getId().equals(target.getId()) && other.getStatus() == ReportSectionStatus.ACCEPTED
                    && SectionRedundancy.substantialOverlap(proposed, other.getPlainText() != null ? other.getPlainText() : other.getContent())) {
                throw new IllegalStateException("Draft substantially duplicates accepted section '" + other.getHeading() + "'. Revise or regenerate with a narrower focus.");
            }
        }
    }

    private Map<UUID, ReportRichTextService.FigureRenderData> figureRenderDataForSection(ResearchReportSection section) {
        if (evidenceRepository == null || numberingService == null || section == null || section.getId() == null) {
            return Map.of();
        }
        Map<UUID, String> labels = section.getChapter() != null && section.getChapter().getReport() != null
                ? numberingService.computeDynamicLabelsForReport(section.getChapter().getReport().getId())
                : Map.of();
        Map<UUID, ReportRichTextService.FigureRenderData> data = new java.util.LinkedHashMap<>();
        for (com.researchassistant.evidence.entity.ProjectEvidence e : evidenceRepository.findAllBySectionIdOrderByDisplayOrderAscCreatedAtAsc(section.getId())) {
            String label = labels.getOrDefault(e.getId(), e.getFigureLabel() != null ? e.getFigureLabel() : "Figure");
            String src = e.getStorageObject() != null ? "/api/v1/storage-objects/" + e.getStorageObject().getId() + "/download" : "";
            data.put(e.getId(), new ReportRichTextService.FigureRenderData(
                    e.getId(), label, e.getCaption(), src, e.getAltText(), e.getStructuredDefinition(), "MERMAID"
            ));
        }
        return data;
    }

    private boolean containsStructuredFigureRequest(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains("```academic_figure")
                || (lower.contains("\"blocks\"") && lower.contains("\"type\"") && lower.contains("\"figure\""));
    }

    private void persistSectionCitations(ResearchReportSection section, GroundedAnswerResponse answer, User user) {
        persistSectionCitations(section, answer, user, false);
    }

    private void persistSectionCitations(ResearchReportSection section, GroundedAnswerResponse answer, User user, boolean append) {
        int firstOrdinal = append ? citationRepository.findAllBySectionIdOrderByCitationOrdinalAsc(section.getId()).stream()
                .mapToInt(ResearchReportCitation::getCitationOrdinal).max().orElse(0) + 1 : 1;
        if (!append) {
            citationRepository.deleteAllBySectionId(section.getId());
            citationRepository.flush();
        }
        if (answer.citations().isEmpty()) return;
        List<RagQueryEvidence> evidence = ragEvidenceRepository.findWithTraceByQueryIdOrderByEvidenceOrdinalAsc(answer.queryId());
        List<ResearchReportCitation> citations = new ArrayList<>();
        int ordinal = firstOrdinal;
        for (CitationResponse renderedCitation : answer.citations()) {
            RagQueryEvidence matched = evidence.stream()
                    .filter(item -> item.getDocumentId().equals(renderedCitation.documentId()))
                    .filter(item -> item.getDocumentVersionId().equals(renderedCitation.documentVersionId()))
                    .filter(item -> item.getPageNumber() == renderedCitation.pageNumber())
                    .filter(item -> item.getChunkNumber() == renderedCitation.chunkNumber())
                    .findFirst()
                    .orElse(null);
            if (matched == null) {
                continue;
            }
            var chunk = matched.getChunk();
            var version = chunk.getDocumentVersion();
            var document = version.getDocument();
            ProjectReference projectReference = referenceRegistryService.ensureForDocument(document, version, user);
            ResearchReportCitation citation = new ResearchReportCitation();
            citation.setSection(section);
            citation.setDocument(document);
            citation.setDocumentVersion(version);
            citation.setPage(chunk.getPage());
            citation.setChunk(chunk);
            citation.setDocumentCode(matched.getDocumentCode());
            citation.setCitationOrdinal(ordinal++);
            citation.setSupportingTextSnapshot(matched.getTextSnapshot());
            citation.setReference(projectReference.getReference());
            citation.setProjectReference(projectReference);
            citations.add(citation);
        }
        citationRepository.saveAll(citations);
    }

    private void cleanLiteratureReviewAndExtractMatrix(ResearchReport report, User user) {
        List<ResearchReportSection> sections = sectionRepository.findAllByChapterReportId(report.getId());
        for (ResearchReportSection section : sections) {
            if (section.getType() == ReportSectionType.LITERATURE_REVIEW && section.getContent() != null) {
                String content = section.getContent();
                if (content.contains("Source-level evidence assessment") || (content.contains("| Source") && content.contains("| Relevance"))) {
                    int tableStart = content.indexOf("### Source-level evidence assessment");
                    if (tableStart == -1) {
                        tableStart = content.indexOf("| Source");
                    }
                    if (tableStart == -1) {
                        continue;
                    }

                    int proseStart = -1;
                    int nextHeading = content.indexOf("\n### ", tableStart + 35);
                    if (nextHeading != -1) {
                        proseStart = nextHeading + 1;
                    } else {
                        nextHeading = content.indexOf("\n## ", tableStart + 35);
                        if (nextHeading != -1) {
                            proseStart = nextHeading + 1;
                        }
                    }

                    String tablePart = proseStart != -1 ? content.substring(tableStart, proseStart).trim() : content.substring(tableStart).trim();
                    String prosePart = proseStart != -1 ? (content.substring(0, tableStart) + "\n\n" + content.substring(proseStart)).trim() : "";

                    ResearchProject project = report.getProject();
                    Optional<LiteratureMatrix> existingOpt = literatureMatrixRepository.findFirstByProjectIdOrderByCreatedAtDesc(project.getId());
                    if (existingOpt.isEmpty() || existingOpt.get().getMarkdownTable() == null || existingOpt.get().getMarkdownTable().isBlank()) {
                        LiteratureMatrix matrix = existingOpt.orElseGet(LiteratureMatrix::new);
                        matrix.setProject(project);
                        matrix.setTitle("Source-Level Evidence Matrix");
                        matrix.setOrigin(ContentOrigin.USER);
                        matrix.setCreatedBy(user != null ? user : report.getCreatedBy());
                        matrix.setMarkdownTable(tablePart);
                        literatureMatrixRepository.save(matrix);
                    }

                    section.setContent(prosePart.isBlank() ? null : prosePart);
                    section.setContentJson(richTextService.markdownToDocumentJson(prosePart));
                    section.setPlainText(richTextService.plainTextFromDocumentJson(section.getContentJson()));
                    section.setStatus(section.getPlainText() == null || section.getPlainText().isBlank()
                            ? ReportSectionStatus.NOT_STARTED
                            : section.getStatus() == ReportSectionStatus.NOT_STARTED ? ReportSectionStatus.DRAFT : section.getStatus());
                    sectionRepository.save(section);
                }
            }
        }
    }
}
