package com.researchassistant.template.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.repository.AcademicDocumentGuidelineRepository;
import com.researchassistant.analysis.repository.RecoveredReportSectionRepository;
import com.researchassistant.analysis.repository.ResearchReportChapterRepository;
import com.researchassistant.analysis.repository.ResearchReportCitationRepository;
import com.researchassistant.analysis.repository.ResearchReportRepository;
import com.researchassistant.analysis.repository.ResearchReportSectionRepository;
import com.researchassistant.analysis.repository.ResearchReportTemplateRepository;
import com.researchassistant.analysis.repository.TemplateApplicationRecordRepository;
import com.researchassistant.cache.CacheInvalidationService;
import com.researchassistant.common.enums.ContentOrigin;
import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.common.storage.ObjectStorageService;
import com.researchassistant.common.storage.StorageObjectCategory;
import com.researchassistant.common.storage.StorageObjectEntity;
import com.researchassistant.common.storage.StorageObjectMetadataService;
import com.researchassistant.common.storage.StoredObject;
import com.researchassistant.document.dto.DocumentResponse;
import com.researchassistant.document.entity.AcademicFileRole;
import com.researchassistant.document.entity.Document;
import com.researchassistant.document.repository.DocumentRepository;
import com.researchassistant.document.service.DocumentService;
import com.researchassistant.evidence.entity.ProjectEvidence;
import com.researchassistant.evidence.repository.ProjectEvidenceRepository;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.entity.AcademicWorkspaceType;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.project.repository.ResearchProjectRepository;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.template.dto.AcademicTemplateDtos.*;
import com.researchassistant.template.exception.TemplateUploadException;
import com.researchassistant.workspace.entity.Workspace;
import com.researchassistant.workspace.repository.WorkspaceRepository;
import com.researchassistant.workspace.service.WorkspaceAuthorizationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.researchassistant.template.dto.AcademicTemplateDtos.NOT_SPECIFIED;

@Service
public class AcademicTemplateService {

    private static final Logger log = LoggerFactory.getLogger(AcademicTemplateService.class);

    private static final Pattern CHAPTER_TITLE_PATTERN = Pattern.compile(
            "(?i)^\\s*chapter\\s+(\\d+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|[ivxlcdm]+)(?:(?:\\s*[:\\-.\\u2013\\u2014]\\s*|\\s+)(.+))?$"
    );
    private static final Pattern LEADING_SECTION_NUMBER_PATTERN = Pattern.compile(
            "^\\s*(?:(?:chapter|section|appendix)\\s+)?(?:\\d+(?:\\.\\d+)*|[ivxlcdm]+|[a-z])(?:[.)\\-:\\u2013\\u2014]+|\\s+)\\s*",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern TRAILING_DOT_LEADER_PAGE_PATTERN = Pattern.compile(
            "\\s*(?:[.\\u2026]\\s*){2,}\\d+\\s*$"
    );

    private final AcademicDocumentGuidelineRepository guidelineRepository;
    private final AcademicTemplateExtractionService extractionService;
    private final DocumentService documentService;
    private final DocumentRepository documentRepository;
    private final WorkspaceRepository workspaceRepository;
    private final ResearchProjectRepository projectRepository;
    private final ResearchReportRepository reportRepository;
    private final ResearchReportChapterRepository chapterRepository;
    private final ResearchReportSectionRepository sectionRepository;
    private final ResearchReportTemplateRepository templateRepository;
    private final WorkspaceAuthorizationService workspaceAuthorizationService;
    private final ProjectAuthorizationService projectAuthorizationService;
    private final StorageObjectMetadataService storageObjectMetadataService;
    private final ObjectStorageService objectStorageService;
    private final ObjectMapper objectMapper;
    private final RecoveredReportSectionRepository recoveredReportSectionRepository;
    private final TemplateApplicationRecordRepository templateApplicationRecordRepository;
    private final CacheInvalidationService cacheInvalidationService;
    private final ResearchReportCitationRepository citationRepository;
    private final ProjectEvidenceRepository evidenceRepository;

    @Autowired
    public AcademicTemplateService(
            AcademicDocumentGuidelineRepository guidelineRepository,
            AcademicTemplateExtractionService extractionService,
            DocumentService documentService,
            DocumentRepository documentRepository,
            WorkspaceRepository workspaceRepository,
            ResearchProjectRepository projectRepository,
            ResearchReportRepository reportRepository,
            ResearchReportChapterRepository chapterRepository,
            ResearchReportSectionRepository sectionRepository,
            ResearchReportTemplateRepository templateRepository,
            WorkspaceAuthorizationService workspaceAuthorizationService,
            ProjectAuthorizationService projectAuthorizationService,
            StorageObjectMetadataService storageObjectMetadataService,
            ObjectStorageService objectStorageService,
            ObjectMapper objectMapper,
            RecoveredReportSectionRepository recoveredReportSectionRepository,
            TemplateApplicationRecordRepository templateApplicationRecordRepository,
            CacheInvalidationService cacheInvalidationService,
            ResearchReportCitationRepository citationRepository,
            ProjectEvidenceRepository evidenceRepository
    ) {
        this.guidelineRepository = guidelineRepository;
        this.extractionService = extractionService;
        this.documentService = documentService;
        this.documentRepository = documentRepository;
        this.workspaceRepository = workspaceRepository;
        this.projectRepository = projectRepository;
        this.reportRepository = reportRepository;
        this.chapterRepository = chapterRepository;
        this.sectionRepository = sectionRepository;
        this.templateRepository = templateRepository;
        this.workspaceAuthorizationService = workspaceAuthorizationService;
        this.projectAuthorizationService = projectAuthorizationService;
        this.storageObjectMetadataService = storageObjectMetadataService;
        this.objectStorageService = objectStorageService;
        this.objectMapper = objectMapper;
        this.recoveredReportSectionRepository = recoveredReportSectionRepository;
        this.templateApplicationRecordRepository = templateApplicationRecordRepository;
        this.cacheInvalidationService = cacheInvalidationService;
        this.citationRepository = citationRepository;
        this.evidenceRepository = evidenceRepository;
    }

    public AcademicTemplateService(
            AcademicDocumentGuidelineRepository guidelineRepository,
            AcademicTemplateExtractionService extractionService,
            DocumentService documentService,
            DocumentRepository documentRepository,
            WorkspaceRepository workspaceRepository,
            ResearchProjectRepository projectRepository,
            ResearchReportRepository reportRepository,
            ResearchReportChapterRepository chapterRepository,
            ResearchReportSectionRepository sectionRepository,
            ResearchReportTemplateRepository templateRepository,
            WorkspaceAuthorizationService workspaceAuthorizationService,
            ProjectAuthorizationService projectAuthorizationService,
            StorageObjectMetadataService storageObjectMetadataService,
            ObjectStorageService objectStorageService,
            ObjectMapper objectMapper
    ) {
        this(guidelineRepository, extractionService, documentService, documentRepository, workspaceRepository,
                projectRepository, reportRepository, chapterRepository, sectionRepository, templateRepository,
                workspaceAuthorizationService, projectAuthorizationService, storageObjectMetadataService,
                objectStorageService, objectMapper, null, null, null, null, null);
    }

    public AcademicTemplateService(
            AcademicDocumentGuidelineRepository guidelineRepository,
            AcademicTemplateExtractionService extractionService,
            DocumentService documentService,
            DocumentRepository documentRepository,
            WorkspaceRepository workspaceRepository,
            ResearchProjectRepository projectRepository,
            ResearchReportRepository reportRepository,
            ResearchReportChapterRepository chapterRepository,
            ResearchReportSectionRepository sectionRepository,
            ResearchReportTemplateRepository templateRepository,
            ObjectMapper objectMapper
    ) {
        this(guidelineRepository, extractionService, documentService, documentRepository, workspaceRepository,
                projectRepository, reportRepository, chapterRepository, sectionRepository, templateRepository,
                null, null, null, null, objectMapper, null, null, null, null, null);
    }

    /**
     * Uploads guideline document with TEMPLATE_GUIDELINE role and extracts structure.
     */
    @Transactional
    public AcademicDocumentGuidelineResponse uploadAndAnalyzeGuideline(
            UUID workspaceId,
            UUID projectId,
            MultipartFile file,
            User user
    ) {
        validateTemplateFile(file);
        Workspace workspace = workspaceAuthorizationService.requireActiveMembership(workspaceId, user).getWorkspace();

        ResearchProject project = null;
        if (projectId != null) {
            project = projectAuthorizationService.requireProjectEditor(projectId, user).project();
            if (!project.getWorkspace().getId().equals(workspaceId)) {
                throw new TemplateUploadException("TEMPLATE_ACCESS_DENIED", "Template upload workspace does not match the target project.");
            }
        }

        UUID guidelineId = UUID.randomUUID();
        byte[] bytes = readBytes(file);
        String originalName = safeFilename(file.getOriginalFilename() != null ? file.getOriginalFilename() : "guideline");
        String mimeType = normalizeTemplateMime(file.getContentType(), originalName);
        String storageKey = "workspaces/%s/template-guidelines/%s/%s".formatted(workspaceId, guidelineId, UUID.randomUUID() + extension(originalName));
        StorageObjectEntity storageObject = storeStagedTemplate(user, workspaceId, projectId, storageKey, originalName, mimeType, bytes);

        // 1. Upload document with TEMPLATE_GUIDELINE role if projectId is present
        Document doc = null;
        if (project != null) {
            DocumentResponse docResponse = documentService.uploadDocument(
                    projectId, user, file, file.getOriginalFilename(), AcademicFileRole.TEMPLATE_GUIDELINE
            );
            doc = documentRepository.findById(docResponse.id()).orElse(null);
        }

        // 2. Extract structure
        ExtractedAcademicTemplate extracted;
        String status = "EXTRACTED";
        try (InputStream is = new java.io.ByteArrayInputStream(bytes)) {
            extracted = extractionService.extractFromStream(is, file.getOriginalFilename(), file.getContentType());
        } catch (Exception e) {
            log.warn("Template guideline uploaded but analysis failed for {}: {}", file.getOriginalFilename(), e.getMessage(), e);
            extracted = extractionService.extractFromText("", file.getOriginalFilename());
            status = "TEMPLATE_PROCESSING_FAILED";
        }

        // 3. Determine version
        int nextVersion = 1;
        if (project != null) {
            nextVersion = guidelineRepository.findTopByProjectIdOrderByVersionDesc(projectId)
                    .map(g -> g.getVersion() + 1)
                    .orElse(1);
        }

        AcademicDocumentGuideline guideline = new AcademicDocumentGuideline();
        guideline.setId(guidelineId);
        guideline.setWorkspace(workspace);
        guideline.setProject(project);
        guideline.setDocument(doc);
        guideline.setStorageObject(storageObject);
        guideline.setOriginalFileName(originalName);
        guideline.setSource("UPLOADED");
        guideline.setVersion(nextVersion);
        guideline.setStatus(status);
        guideline.setInstitution(extracted.institution());
        guideline.setDepartment(extracted.department());
        guideline.setProgramme(extracted.programme());
        guideline.setDocumentType(extracted.documentType());
        guideline.setCitationStyle(extracted.citationStyle());
        guideline.setRawExtractionJson(toJson(extracted));
        guideline.setApprovedStructureJson(toJson(extracted));
        guideline.setFormattingRulesJson(toJson(extracted.formattingRules()));
        guideline.setUncertainItemsJson(toJson(extracted.uncertainItems()));
        guideline.setUploadedAt(OffsetDateTime.now());

        AcademicDocumentGuideline saved = guidelineRepository.save(guideline);
        return mapToResponse(saved, extracted);
    }

    /**
     * Retrieves guideline by ID.
     */
    @Transactional(readOnly = true)
    public AcademicDocumentGuidelineResponse getGuideline(UUID guidelineId) {
        AcademicDocumentGuideline guideline = guidelineRepository.findById(guidelineId)
                .orElseThrow(() -> new ResourceNotFoundException("Academic guideline not found."));
        ExtractedAcademicTemplate template = fromJson(
                guideline.getApprovedStructureJson() != null ? guideline.getApprovedStructureJson() : guideline.getRawExtractionJson()
        );
        return mapToResponse(guideline, template);
    }

    @Transactional(readOnly = true)
    public AcademicDocumentGuidelineResponse getGuideline(UUID guidelineId, User user) {
        AcademicDocumentGuideline guideline = guidelineRepository.findById(guidelineId)
                .orElseThrow(() -> new ResourceNotFoundException("Academic guideline not found."));
        if (workspaceAuthorizationService != null) {
            workspaceAuthorizationService.requireActiveMembership(guideline.getWorkspace().getId(), user);
        }
        ExtractedAcademicTemplate template = fromJson(
                guideline.getApprovedStructureJson() != null ? guideline.getApprovedStructureJson() : guideline.getRawExtractionJson()
        );
        return mapToResponse(guideline, template);
    }

    /**
     * User review &amp; edit of the extracted template before approval. Pure data persistence: no AI extraction
     * is invoked, so manual edits cost no AI credits. Formatting rules are validated and their provenance
     * (EXTRACTED / USER_OVERRIDE / NOT_SPECIFIED) is recorded; reviewed values are what Approve &amp; Apply uses.
     */
    @Transactional
    public AcademicDocumentGuidelineResponse updateGuideline(
            UUID guidelineId,
            UpdateAcademicGuidelineRequest request,
            User user
    ) {
        AcademicDocumentGuideline guideline = guidelineRepository.findById(guidelineId)
                .orElseThrow(() -> new ResourceNotFoundException("Academic guideline not found."));
        if (workspaceAuthorizationService != null) {
            workspaceAuthorizationService.requireActiveMembership(guideline.getWorkspace().getId(), user);
        }

        ExtractedAcademicTemplate updatedStructure = request.templateStructure();
        if (updatedStructure != null) {
            ExtractedAcademicTemplate raw = fromJson(guideline.getRawExtractionJson());
            com.researchassistant.template.formatting.TemplateFormattingValidator.Reviewed reviewed =
                    com.researchassistant.template.formatting.TemplateFormattingValidator.reviewRules(
                            updatedStructure.formattingRules(), raw.formattingRules());
            if (!reviewed.valid()) {
                throw new com.researchassistant.template.exception.TemplateFormattingValidationException(reviewed.errors());
            }
            updatedStructure = new ExtractedAcademicTemplate(
                    updatedStructure.institution(), updatedStructure.department(), updatedStructure.programme(),
                    updatedStructure.documentType(), updatedStructure.citationStyle(),
                    updatedStructure.frontMatter(), updatedStructure.chapters(), updatedStructure.appendices(),
                    reviewed.rules(), updatedStructure.uncertainItems());

            guideline.setInstitution(updatedStructure.institution());
            guideline.setDepartment(updatedStructure.department());
            guideline.setProgramme(updatedStructure.programme());
            guideline.setDocumentType(updatedStructure.documentType());
            guideline.setCitationStyle(updatedStructure.citationStyle());
            guideline.setApprovedStructureJson(toJson(updatedStructure));
            guideline.setFormattingRulesJson(toJson(updatedStructure.formattingRules()));
            guideline.setUncertainItemsJson(toJson(updatedStructure.uncertainItems()));
        }

        if (request.institution() != null) guideline.setInstitution(request.institution());
        if (request.department() != null) guideline.setDepartment(request.department());
        if (request.programme() != null) guideline.setProgramme(request.programme());
        if (request.documentType() != null) guideline.setDocumentType(request.documentType());
        if (request.citationStyle() != null) guideline.setCitationStyle(request.citationStyle());

        if (request.projectMetadata() != null) {
            applyReviewedProjectMetadata(guideline, request.projectMetadata(), user);
        }

        guideline.setStatus("EDITED");
        AcademicDocumentGuideline saved = guidelineRepository.save(guideline);
        return mapToResponse(saved, updatedStructure != null ? updatedStructure : fromJson(saved.getApprovedStructureJson()));
    }

    /**
     * Persists the reviewer's PROJECT metadata on the project record. Template-detected metadata never reaches
     * this method; only values the user kept, typed, or explicitly chose ("Use Template Value") do. When the
     * project does not exist yet (Create Workspace flow) the values are carried by project creation instead.
     */
    private void applyReviewedProjectMetadata(AcademicDocumentGuideline guideline, ProjectMetadataDto meta, User user) {
        ResearchProject project = guideline.getProject();
        if (project == null) {
            return;
        }
        if (projectAuthorizationService != null) {
            projectAuthorizationService.requireProjectEditor(project.getId(), user);
        }
        if (meta.institution() != null) project.setInstitution(normalizeProjectMetadata("Institution", meta.institution(), 255));
        if (meta.department() != null) project.setDepartment(normalizeProjectMetadata("Department", meta.department(), 255));
        if (meta.programme() != null) project.setProgramme(normalizeProjectMetadata("Programme", meta.programme(), 255));
        if (meta.academicYear() != null) project.setAcademicYear(normalizeProjectMetadata("Academic year", meta.academicYear(), 40));
        if (meta.supervisor() != null) project.setSupervisor(normalizeProjectMetadata("Supervisor", meta.supervisor(), 255));
        projectRepository.save(project);
        if (cacheInvalidationService != null && project.getId() != null) {
            cacheInvalidationService.evictProjectMetadata(project.getId());
        }
    }

    private String normalizeProjectMetadata(String label, String value, int maxLength) {
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new TemplateUploadException("TEMPLATE_METADATA_INVALID",
                    label + " cannot exceed " + maxLength + " characters.");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }
    /**
     * Approves guideline and atomically replaces the active project report structure.
     */
    @Transactional
    public AcademicDocumentGuidelineResponse approveAndApplyGuideline(
            UUID guidelineId,
            UUID targetProjectId,
            ApproveGuidelineRequest request,
            User user
    ) {
        AcademicDocumentGuideline guideline = guidelineRepository.findById(guidelineId)
                .orElseThrow(() -> new ResourceNotFoundException("Academic guideline not found."));
        if (workspaceAuthorizationService != null) {
            workspaceAuthorizationService.requireActiveMembership(guideline.getWorkspace().getId(), user);
        }

        UUID projectId = targetProjectId != null
                ? targetProjectId
                : (request.targetProjectId() != null
                        ? request.targetProjectId()
                        : (guideline.getProject() != null ? guideline.getProject().getId() : null));
        if (projectId == null) {
            throw new TemplateUploadException("TEMPLATE_UPLOAD_EXPIRED", "Target project ID is required to apply template guideline.");
        }

        ResearchProject project = projectAuthorizationService != null
                ? projectAuthorizationService.requireProjectEditor(projectId, user).project()
                : projectRepository.findById(projectId)
                        .orElseThrow(() -> new ResourceNotFoundException("Project not found."));
        if (project.getWorkspace() != null && guideline.getWorkspace() != null
                && !project.getWorkspace().getId().equals(guideline.getWorkspace().getId())) {
            throw new TemplateUploadException("TEMPLATE_ACCESS_DENIED", "Template guideline does not belong to the target workspace.");
        }

        ExtractedAcademicTemplate template = fromJson(
                guideline.getApprovedStructureJson() != null ? guideline.getApprovedStructureJson() : guideline.getRawExtractionJson()
        );
        // Re-derive the structure from the stored source file when the reviewer made no edits, so guidelines
        // extracted by an older (buggy) extractor are never applied with their stale/misplaced hierarchy.
        template = refreshUneditedExtraction(guideline, template);

        guideline.setStatus("APPROVED");
        guideline.setApprovedAt(OffsetDateTime.now());
        guideline.setApprovedByUser(user);
        guideline.setProject(project);
        if (guideline.getStorageObject() != null) {
            guideline.getStorageObject().setProjectId(project.getId());
        }
        AcademicDocumentGuideline saved = guidelineRepository.save(guideline);

        if (request.applyToProject()) {
            applyTemplateToProjectReport(project, saved, template, request.preserveExistingContent(), user);
        }

        return mapToResponse(saved, template);
    }

    /**
     * If the approved structure is byte-for-byte the raw extraction (no reviewer edits), re-run the current
     * extractor against the stored source document. Edited templates are never overwritten.
     */
    private ExtractedAcademicTemplate refreshUneditedExtraction(AcademicDocumentGuideline guideline, ExtractedAcademicTemplate current) {
        // A reviewed (saved) guideline is authoritative: never let a later extraction pass overwrite user choices.
        if ("EDITED".equals(guideline.getStatus())) {
            return current;
        }
        if (objectStorageService == null || guideline.getStorageObject() == null
                || guideline.getRawExtractionJson() == null || guideline.getRawExtractionJson().isBlank()) {
            return current;
        }
        try {
            ExtractedAcademicTemplate raw = fromJson(guideline.getRawExtractionJson());
            if (!raw.equals(current)) {
                return current;
            }
            StorageObjectEntity stored = guideline.getStorageObject();
            byte[] bytes;
            try (com.researchassistant.common.storage.StorageObject opened = objectStorageService.open(stored.getStorageKey())) {
                bytes = opened.contentStream().readAllBytes();
            }
            ExtractedAcademicTemplate fresh = extractionService.extractFromStream(
                    new java.io.ByteArrayInputStream(bytes), guideline.getOriginalFileName(), stored.getMediaType());
            if (fresh.chapters().isEmpty() || fresh.equals(raw)) {
                return current;
            }
            guideline.setRawExtractionJson(toJson(fresh));
            guideline.setApprovedStructureJson(toJson(fresh));
            guideline.setFormattingRulesJson(toJson(fresh.formattingRules()));
            guideline.setUncertainItemsJson(toJson(fresh.uncertainItems()));
            log.info("Re-extracted unedited template guideline {} with current extractor (chapters {} -> {})",
                    guideline.getId(), raw.chapters().size(), fresh.chapters().size());
            return fresh;
        } catch (Exception ex) {
            log.warn("Could not refresh unedited template extraction for guideline {}: {}", guideline.getId(), ex.getMessage());
            return current;
        }
    }

    /**
     * Backward-compatible entry point for applying an approved template structure to a project report.
     */
    @Transactional
    public void applyTemplateToProjectReport(
            ResearchProject project,
            ExtractedAcademicTemplate template,
            boolean preserveExistingContent,
            User user
    ) {
        applyTemplateToProjectReport(project, project.getActiveGuideline(), template, preserveExistingContent, user);
    }

    /**
     * Atomically replaces the active template-generated structure of the project report with the
     * approved uploaded template revision, preserving user-created custom nodes, deterministically
     * migrating matching written content, and archiving unmapped written content into
     * {@code recovered_report_sections}.
     */
    @Transactional
    public void applyTemplateToProjectReport(
            ResearchProject project,
            AcademicDocumentGuideline guideline,
            ExtractedAcademicTemplate template,
            boolean preserveExistingContent,
            User user
    ) {
        // 1. Load & lock existing report (or create a clean report with NO Skilite default template)
        Optional<ResearchReport> existingReportOpt = reportRepository.findByProjectId(project.getId())
                .or(() -> reportRepository.findFirstByProjectIdOrderByUpdatedAtDesc(project.getId()));
        ResearchReport report;
        if (existingReportOpt.isPresent()) {
            ResearchReport found = existingReportOpt.get();
            report = found.getId() != null
                    ? reportRepository.findByIdForUpdate(found.getId()).orElse(found)
                    : found;
        } else {
            ResearchReport newReport = new ResearchReport();
            newReport.setProject(project);
            newReport.setTemplate(null);
            newReport.setActiveTemplateSource(TemplateSource.UPLOADED_INSTITUTION);
            newReport.setActiveGuideline(guideline);
            newReport.setActiveTemplateVersion(guideline != null ? Math.max(1, guideline.getVersion()) : 1);
            newReport.setTitle(project.getTitle() + " - Report");
            newReport.setType(defaultReportType(project));
            newReport.setStatus(ResearchReportStatus.DRAFT);
            newReport.setCitationStyle(project.getCitationStyle() != null ? project.getCitationStyle() : CitationStyle.APA_7);
            newReport.setCreatedBy(user);
            report = reportRepository.save(newReport);
        }

        // Capture previous template authority metadata for audit & recovery provenance
        TemplateSource previousSource = report.getActiveTemplateSource() != null
                ? report.getActiveTemplateSource()
                : (project.getActiveTemplateSource() != null ? project.getActiveTemplateSource() : TemplateSource.SKILITE_DEFAULT);
        UUID previousTemplateId = report.getTemplate() != null
                ? report.getTemplate().getId()
                : (project.getReportTemplate() != null ? project.getReportTemplate().getId() : null);
        UUID previousGuidelineId = report.getActiveGuideline() != null
                ? report.getActiveGuideline().getId()
                : (project.getActiveGuideline() != null ? project.getActiveGuideline().getId() : null);
        String previousTemplateName = resolvePreviousTemplateName(project, report);

        // 2. Snapshot current active hierarchy BEFORE removing old template-generated nodes
        List<ResearchReportChapter> existingChapters = report.getId() != null
                ? new ArrayList<>(chapterRepository.findAllByReportIdOrderByDisplayOrderAsc(report.getId()))
                : new ArrayList<>();
        List<ResearchReportSection> existingSections = report.getId() != null
                ? new ArrayList<>(sectionRepository.findAllByReportIdOrderByChapterDisplayOrderAscDisplayOrderAsc(report.getId()))
                : new ArrayList<>();

        Map<UUID, List<ResearchReportSection>> sectionsByChapterId = new LinkedHashMap<>();
        Map<UUID, List<ResearchReportSection>> childrenByParentId = new LinkedHashMap<>();
        for (ResearchReportSection sec : existingSections) {
            if (sec.getChapter() != null && sec.getChapter().getId() != null) {
                sectionsByChapterId.computeIfAbsent(sec.getChapter().getId(), k -> new ArrayList<>()).add(sec);
            }
            if (sec.getParentSection() != null && sec.getParentSection().getId() != null) {
                childrenByParentId.computeIfAbsent(sec.getParentSection().getId(), k -> new ArrayList<>()).add(sec);
            }
        }

        List<ResearchReportChapter> preservedCustomChapters = new ArrayList<>();
        List<ResearchReportChapter> chaptersToReplace = new ArrayList<>();
        Set<UUID> preservedChapterIds = new HashSet<>();

        for (ResearchReportChapter ch : existingChapters) {
            if (isUserCreatedCustomChapter(ch)) {
                preservedCustomChapters.add(ch);
                if (ch.getId() != null) {
                    preservedChapterIds.add(ch.getId());
                }
            } else {
                chaptersToReplace.add(ch);
            }
        }

        List<SectionContentSnapshot> contentSnapshots = new ArrayList<>();
        List<CustomSectionTreeSnapshot> customSectionsToRelocate = new ArrayList<>();
        Set<UUID> customSubtreeIds = new HashSet<>();

        // Identify legitimate user-created custom sections inside old system-defined chapters
        for (ResearchReportSection sec : existingSections) {
            UUID chId = sec.getChapter() != null ? sec.getChapter().getId() : null;
            if (chId != null && preservedChapterIds.contains(chId)) {
                continue; // stays untouched inside its preserved custom chapter
            }
            if (isUserCreatedCustomSection(sec)
                    && (sec.getParentSection() == null || !isUserCreatedCustomSection(sec.getParentSection()))) {
                CustomSectionTreeSnapshot tree = snapshotCustomSectionTree(sec, childrenByParentId);
                customSectionsToRelocate.add(tree);
                collectCustomTreeIds(tree, customSubtreeIds);
            }
        }

        // Snapshot meaningful written content from system-defined sections being replaced
        if (preserveExistingContent) {
            for (ResearchReportSection sec : existingSections) {
                UUID chId = sec.getChapter() != null ? sec.getChapter().getId() : null;
                if (chId != null && preservedChapterIds.contains(chId)) {
                    continue;
                }
                if (sec.getId() != null && customSubtreeIds.contains(sec.getId())) {
                    continue;
                }
                if (hasMeaningfulContent(sec)) {
                    contentSnapshots.add(buildContentSnapshot(sec));
                }
            }
        }

        // 3. Remove ONLY old template-generated active chapters/sections (bottom-up for FK safety)
        for (ResearchReportChapter ch : chaptersToReplace) {
            if (ch.getId() != null) {
                List<ResearchReportSection> chSections = sectionsByChapterId.getOrDefault(ch.getId(), List.of());
                deleteSectionsBottomUp(chSections, childrenByParentId);
                sectionRepository.deleteAllByChapterId(ch.getId());
            }
        }
        if (!chaptersToReplace.isEmpty()) {
            sectionRepository.flush();
            chapterRepository.deleteAll(chaptersToReplace);
            chapterRepository.flush();
        }

        // Precompute semantic purpose counts for safe 1-to-1 fallback matching
        Map<SectionSemanticPurpose, Integer> oldPurposeCounts = new EnumMap<>(SectionSemanticPurpose.class);
        for (SectionContentSnapshot snap : contentSnapshots) {
            if (snap.semanticPurpose != null && snap.semanticPurpose != SectionSemanticPurpose.CUSTOM
                    && snap.semanticPurpose != SectionSemanticPurpose.REFERENCES) {
                oldPurposeCounts.merge(snap.semanticPurpose, 1, Integer::sum);
            }
        }
        Map<SectionSemanticPurpose, Integer> newPurposeCounts = countTemplateSemanticPurposes(template);

        ApplyCounters counters = new ApplyCounters();
        int chapterOrder = 1;
        int nextBodyChapterNumber = 1;
        boolean hasReferencesChapter = false;
        List<ResearchReportChapter> newTemplateChapters = new ArrayList<>();

        // 4. Rebuild active tree EXCLUSIVELY from the approved uploaded template
        // 4a. Front Matter Chapter (PRELIMINARY)
        if (!template.frontMatter().isEmpty()) {
            ResearchReportChapter prelimChapter = new ResearchReportChapter();
            prelimChapter.setReport(report);
            prelimChapter.setType(ReportChapterType.PRELIMINARY);
            prelimChapter.setTitle("PRELIMINARY PAGES");
            prelimChapter.setChapterNumber(null);
            prelimChapter.setDisplayOrder(chapterOrder++);
            prelimChapter.setRequired(true);
            prelimChapter.setSystemDefined(true);
            ResearchReportChapter savedPrelim = chapterRepository.save(prelimChapter);
            newTemplateChapters.add(savedPrelim);
            counters.chaptersCreated++;

            int secOrder = 1;
            for (TemplateSectionDefinitionDto fm : template.frontMatter()) {
                persistSectionHierarchy(
                        savedPrelim, null, null, fm, secOrder++,
                        contentSnapshots, oldPurposeCounts, newPurposeCounts, counters, user
                );
            }
        }

        // 4b. Main Chapters & Sections (strictly preserving uploaded template hierarchy & order)
        for (TemplateChapterDefinitionDto chDto : template.chapters()) {
            boolean isRefChapter = chDto.type() == ReportChapterType.REFERENCES || isReferencesTitle(chDto.title());
            if (isRefChapter) {
                if (hasReferencesChapter) {
                    continue; // Prevent duplicate References chapters
                }
                hasReferencesChapter = true;
                ResearchReportChapter refChapter = createCanonicalReferencesChapter(
                        report,
                        cleanReferencesTitle(chDto.title()),
                        chapterOrder++,
                        user,
                        counters
                );
                newTemplateChapters.add(refChapter);
                continue;
            }

            ReportChapterType chapterType = chDto.type() != null ? chDto.type() : ReportChapterType.CUSTOM;
            ChapterTitleParts titleParts = parseChapterTitle(chDto.title());
            String chapterTitle = titleParts.title().isBlank() ? "Untitled Chapter" : titleParts.title();
            Integer chapterNumber = isNumberedChapterType(chapterType) ? nextBodyChapterNumber++ : null;

            ResearchReportChapter chapter = new ResearchReportChapter();
            chapter.setReport(report);
            chapter.setType(chapterType);
            chapter.setTitle(chapterTitle);
            chapter.setChapterNumber(chapterNumber);
            chapter.setDisplayOrder(chapterOrder++);
            chapter.setRequired(chDto.required());
            chapter.setSystemDefined(true);
            ResearchReportChapter savedChapter = chapterRepository.save(chapter);
            newTemplateChapters.add(savedChapter);
            counters.chaptersCreated++;

            int secOrder = 1;
            List<TemplateSectionDefinitionDto> chapterSections = chDto.sections();
            if (chapterSections.isEmpty()) {
                // A template chapter that lists no sub-headings still needs one writable body section.
                chapterSections = List.of(new TemplateSectionDefinitionDto(
                        null, chapterTitle, SectionRequirementLevel.REQUIRED,
                        chapterType == ReportChapterType.CONCLUSION_RECOMMENDATIONS
                                ? SectionSemanticPurpose.CONCLUSIONS : SectionSemanticPurpose.CUSTOM,
                        SectionGenerationPolicy.PROJECT_DERIVED_AI,
                        "Chapter body as defined by the institution template", List.of()));
            }
            for (TemplateSectionDefinitionDto secDto : chapterSections) {
                String computedSecNum = chapterNumber != null ? chapterNumber + "." + secOrder : null;
                persistSectionHierarchy(
                        savedChapter, null, computedSecNum, secDto, secOrder++,
                        contentSnapshots, oldPurposeCounts, newPurposeCounts, counters, user
                );
            }
        }

        // 4c. Re-attach legitimate user-created custom sections from old chapters to matching new chapters
        for (CustomSectionTreeSnapshot customTree : customSectionsToRelocate) {
            Optional<ResearchReportChapter> targetChapter = findMatchingChapterForCustomSection(customTree, newTemplateChapters);
            if (targetChapter.isPresent()) {
                ResearchReportChapter target = targetChapter.get();
                List<ResearchReportSection> existingInTarget = target.getId() != null
                        ? sectionRepository.findAllByChapterIdAndParentSectionIsNullOrderByDisplayOrderAsc(target.getId())
                        : List.of();
                int nextOrder = existingInTarget.size() + 1;
                String computedNum = target.getChapterNumber() != null ? target.getChapterNumber() + "." + nextOrder : null;
                persistCustomSectionTree(target, null, computedNum, customTree, nextOrder, counters, user);
            } else if (preserveExistingContent) {
                collectCustomTreeMeaningfulSnapshots(customTree, contentSnapshots);
            }
        }

        // 4d. Keep legitimate user-created custom chapters intact (re-ordered after template body chapters)
        for (ResearchReportChapter customChapter : preservedCustomChapters) {
            customChapter.setDisplayOrder(chapterOrder++);
            if (isNumberedChapterType(customChapter.getType())) {
                customChapter.setChapterNumber(nextBodyChapterNumber++);
            } else {
                customChapter.setChapterNumber(null);
            }
            ResearchReportChapter savedCustom = chapterRepository.save(customChapter);
            recalculateCustomChapterNumbers(savedCustom);
        }

        // 4e. Ensure exactly ONE canonical References chapter exists (before Appendices)
        if (!hasReferencesChapter) {
            createCanonicalReferencesChapter(report, "References", chapterOrder++, user, counters);
            hasReferencesChapter = true;
        }

        // 4f. Appendices Chapter
        if (!template.appendices().isEmpty()) {
            ResearchReportChapter appChapter = new ResearchReportChapter();
            appChapter.setReport(report);
            appChapter.setType(ReportChapterType.APPENDICES);
            appChapter.setTitle("APPENDICES");
            appChapter.setChapterNumber(null);
            appChapter.setDisplayOrder(chapterOrder++);
            appChapter.setRequired(false);
            appChapter.setSystemDefined(true);
            ResearchReportChapter savedApp = chapterRepository.save(appChapter);
            counters.chaptersCreated++;

            int secOrder = 1;
            for (TemplateSectionDefinitionDto appSec : template.appendices()) {
                persistSectionHierarchy(
                        savedApp, null, null, appSec, secOrder++,
                        contentSnapshots, oldPurposeCounts, newPurposeCounts, counters, user
                );
            }
        }

        // 5. Preserve any remaining unmapped meaningful content into recovered_report_sections
        if (preserveExistingContent && recoveredReportSectionRepository != null && report.getId() != null) {
            List<RecoveredReportSection> existingRecovered = recoveredReportSectionRepository
                    .findAllByReportIdAndStatusOrderByCreatedAtDesc(report.getId(), "RECOVERED");
            for (SectionContentSnapshot snap : contentSnapshots) {
                if (snap.consumed) {
                    continue;
                }
                if (isAlreadyRecovered(existingRecovered, snap)) {
                    continue;
                }
                RecoveredReportSection recovered = new RecoveredReportSection();
                recovered.setProject(project);
                recovered.setReport(report);
                recovered.setSourceTemplateName(previousTemplateName);
                recovered.setAppliedGuidelineId(guideline != null ? guideline.getId() : null);
                recovered.setOriginalChapterTitle(snap.originalChapterTitle);
                recovered.setOriginalSectionNumber(snap.originalSectionNumber);
                recovered.setOriginalHeading(snap.originalHeading != null ? snap.originalHeading : "Untitled Section");
                recovered.setSemanticPurpose(snap.semanticPurpose);
                recovered.setContent(snap.content);
                recovered.setContentJson(snap.contentJson);
                recovered.setPlainText(snap.plainText);
                recovered.setStatus("RECOVERED");
                recovered.setCreatedBy(user);
                RecoveredReportSection savedRec = recoveredReportSectionRepository.save(recovered);
                existingRecovered.add(savedRec);
                counters.recoveredSections++;
            }
        }

        // 6. Establish single template authority on BOTH project and report (clear default template!)
        int templateVersion = guideline != null ? Math.max(1, guideline.getVersion()) : 1;
        project.setActiveTemplateSource(TemplateSource.UPLOADED_INSTITUTION);
        project.setActiveGuideline(guideline);
        project.setActiveTemplateVersion(templateVersion);
        project.setReportTemplate(null);

        report.setActiveTemplateSource(TemplateSource.UPLOADED_INSTITUTION);
        report.setActiveGuideline(guideline);
        report.setActiveTemplateVersion(templateVersion);
        report.setTemplate(null);

        // Update citation style and institution metadata if detected
        if (template.citationStyle() != null && !template.citationStyle().equals(NOT_SPECIFIED)) {
            try {
                CitationStyle style = CitationStyle.valueOf(template.citationStyle().trim().toUpperCase(Locale.ROOT));
                project.setCitationStyle(style);
                report.setCitationStyle(style);
            } catch (Exception ignored) {
                // Keep existing citation style if guideline uses an unsupported label
            }
        }
        // Template-detected institution/department are only suggestions: they are NEVER copied onto the report
        // title-page fields. The title page is driven by PROJECT metadata (see TitlePageRenderer).
        report.setRevisionNumber(report.getRevisionNumber() + 1);
        projectRepository.save(project);
        reportRepository.save(report);

        // 7. Write audit record for atomic template application
        if (templateApplicationRecordRepository != null) {
            TemplateApplicationRecord record = new TemplateApplicationRecord();
            record.setProject(project);
            record.setReport(report);
            record.setPreviousTemplateSource(previousSource);
            record.setPreviousTemplateId(previousTemplateId);
            record.setPreviousGuidelineId(previousGuidelineId);
            record.setNewTemplateSource(TemplateSource.UPLOADED_INSTITUTION);
            record.setNewTemplateId(null);
            record.setNewGuidelineId(guideline != null ? guideline.getId() : null);
            record.setNewTemplateName(guideline != null ? guideline.getOriginalFileName() : "Uploaded Institution Template");
            record.setNewTemplateVersion(templateVersion);
            record.setMappedSectionsCount(counters.mappedSections);
            record.setRecoveredSectionsCount(counters.recoveredSections);
            record.setChaptersCreatedCount(counters.chaptersCreated);
            record.setSectionsCreatedCount(counters.sectionsCreated);
            record.setAppliedBy(user);
            templateApplicationRecordRepository.save(record);
        }

        // 8. Invalidate project metadata caches
        if (cacheInvalidationService != null && project.getId() != null) {
            cacheInvalidationService.evictProjectMetadata(project.getId());
        }

        log.info(
                "Replaced report structure with approved uploaded template: projectId={} reportId={} guidelineId={} chaptersCreated={} sectionsCreated={} mappedSections={} recoveredSections={}",
                project.getId(), report.getId(), guideline != null ? guideline.getId() : null,
                counters.chaptersCreated, counters.sectionsCreated, counters.mappedSections, counters.recoveredSections
        );
    }

    private ResearchReportChapter createCanonicalReferencesChapter(
            ResearchReport report,
            String title,
            int displayOrder,
            User user,
            ApplyCounters counters
    ) {
        ResearchReportChapter refChapter = new ResearchReportChapter();
        refChapter.setReport(report);
        refChapter.setType(ReportChapterType.REFERENCES);
        refChapter.setTitle(title == null || title.isBlank() ? "References" : title);
        refChapter.setChapterNumber(null);
        refChapter.setDisplayOrder(displayOrder);
        refChapter.setRequired(true);
        refChapter.setSystemDefined(true);
        ResearchReportChapter savedChapter = chapterRepository.save(refChapter);
        counters.chaptersCreated++;

        ResearchReportSection refSection = new ResearchReportSection();
        refSection.setChapter(savedChapter);
        refSection.setSectionNumber(null);
        refSection.setHeading(savedChapter.getTitle());
        refSection.setType(ReportSectionType.REFERENCES);
        refSection.setSemanticPurpose(SectionSemanticPurpose.REFERENCES);
        refSection.setGenerationPolicy(SectionGenerationPolicy.DETERMINISTIC);
        refSection.setRequirementLevel(SectionRequirementLevel.REQUIRED);
        refSection.setDisplayOrder(1);
        refSection.setRequired(true);
        refSection.setSystemDefined(true);
        refSection.setAiEnabled(false);
        refSection.setOrigin(ContentOrigin.USER);
        refSection.setCreatedBy(user);
        refSection.setUpdatedBy(user);
        sectionRepository.save(refSection);
        counters.sectionsCreated++;
        return savedChapter;
    }

    private void persistSectionHierarchy(
            ResearchReportChapter chapter,
            ResearchReportSection parent,
            String computedSectionNumber,
            TemplateSectionDefinitionDto secDto,
            int displayOrder,
            List<SectionContentSnapshot> contentSnapshots,
            Map<SectionSemanticPurpose, Integer> oldPurposeCounts,
            Map<SectionSemanticPurpose, Integer> newPurposeCounts,
            ApplyCounters counters,
            User user
    ) {
        ResearchReportSection sec = new ResearchReportSection();
        sec.setChapter(chapter);
        sec.setParentSection(parent);
        sec.setSectionNumber(computedSectionNumber);
        sec.setHeading(TemplateHeadingNormalizer.cleanHeading(secDto.heading()));
        sec.setType(resolveReportSectionType(secDto.semanticPurpose(), secDto.heading()));
        sec.setSemanticPurpose(secDto.semanticPurpose());
        sec.setGenerationPolicy(secDto.generationPolicy());
        sec.setRequirementLevel(secDto.requirementLevel());
        sec.setTemplateGuidance(secDto.description());
        sec.setDisplayOrder(displayOrder);
        sec.setRequired(secDto.requirementLevel() == SectionRequirementLevel.REQUIRED);
        sec.setSystemDefined(true);
        sec.setAiEnabled(secDto.generationPolicy() != SectionGenerationPolicy.DETERMINISTIC);
        sec.setCreatedBy(user);
        sec.setUpdatedBy(user);

        SectionContentSnapshot matched = matchContentSnapshot(
                chapter.getTitle(), secDto.heading(), secDto.semanticPurpose(),
                contentSnapshots, oldPurposeCounts, newPurposeCounts
        );
        if (matched != null) {
            matched.consumed = true;
            sec.setContent(matched.content);
            sec.setContentJson(matched.contentJson);
            sec.setPlainText(matched.plainText);
            sec.setStatus(matched.status != null && matched.status != ReportSectionStatus.NOT_STARTED
                    ? matched.status : ReportSectionStatus.DRAFT);
            sec.setOrigin(matched.origin != null ? matched.origin : ContentOrigin.USER);
            sec.setManuallyEdited(matched.manuallyEdited);
            counters.mappedSections++;
        }

        ResearchReportSection savedSec = sectionRepository.save(sec);
        counters.sectionsCreated++;

        if (matched != null) {
            restoreCitationsAndEvidence(matched, savedSec);
        }

        int subOrder = 1;
        for (TemplateSectionDefinitionDto subDto : secDto.subsections()) {
            String subNumber = computedSectionNumber != null ? computedSectionNumber + "." + subOrder : null;
            persistSectionHierarchy(
                    chapter, savedSec, subNumber, subDto, subOrder++,
                    contentSnapshots, oldPurposeCounts, newPurposeCounts, counters, user
            );
        }
    }

    private SectionContentSnapshot matchContentSnapshot(
            String newChapterTitle,
            String newHeading,
            SectionSemanticPurpose newPurpose,
            List<SectionContentSnapshot> snapshots,
            Map<SectionSemanticPurpose, Integer> oldPurposeCounts,
            Map<SectionSemanticPurpose, Integer> newPurposeCounts
    ) {
        if (snapshots.isEmpty()) {
            return null;
        }
        if (newPurpose == SectionSemanticPurpose.REFERENCES) {
            return null;
        }
        String normNewHeading = normalizeHeadingForMatch(newHeading);
        String normNewChapter = normalizeHeadingForMatch(newChapterTitle);

        // Priority 1: Exact normalized heading + matching normalized chapter context
        if (!normNewHeading.isBlank()) {
            for (SectionContentSnapshot snap : snapshots) {
                if (!snap.consumed && normNewHeading.equals(snap.normalizedHeading)
                        && !normNewChapter.isBlank() && normNewChapter.equals(snap.normalizedChapterTitle)) {
                    return snap;
                }
            }
            // Priority 2: Exact normalized heading anywhere in the report
            for (SectionContentSnapshot snap : snapshots) {
                if (!snap.consumed && normNewHeading.equals(snap.normalizedHeading)) {
                    return snap;
                }
            }
        }

        // Priority 3: Deterministic 1-to-1 non-CUSTOM semantic purpose match (never match CUSTOM or ambiguous duplicates)
        if (newPurpose != null
                && newPurpose != SectionSemanticPurpose.CUSTOM
                && newPurpose != SectionSemanticPurpose.REFERENCES
                && oldPurposeCounts.getOrDefault(newPurpose, 0) == 1
                && newPurposeCounts.getOrDefault(newPurpose, 0) == 1) {
            for (SectionContentSnapshot snap : snapshots) {
                if (!snap.consumed && snap.semanticPurpose == newPurpose) {
                    return snap;
                }
            }
        }

        return null;
    }

    private void restoreCitationsAndEvidence(SectionContentSnapshot matched, ResearchReportSection newSection) {
        if (citationRepository != null && !matched.citations.isEmpty() && newSection.getId() != null) {
            for (CitationSnapshot cs : matched.citations) {
                ResearchReportCitation citation = new ResearchReportCitation();
                citation.setSection(newSection);
                citation.setDocument(cs.document);
                citation.setDocumentVersion(cs.documentVersion);
                citation.setPage(cs.page);
                citation.setChunk(cs.chunk);
                citation.setDocumentCode(cs.documentCode);
                citation.setCitationOrdinal(cs.citationOrdinal);
                citation.setSupportingTextSnapshot(cs.supportingTextSnapshot);
                citation.setReference(cs.reference);
                citation.setProjectReference(cs.projectReference);
                citationRepository.save(citation);
            }
        }
        if (evidenceRepository != null && !matched.evidenceIds.isEmpty() && newSection.getId() != null) {
            for (UUID evidenceId : matched.evidenceIds) {
                evidenceRepository.findById(evidenceId).ifPresent(ev -> {
                    ev.setSection(newSection);
                    evidenceRepository.save(ev);
                });
            }
        }
    }

    private void deleteSectionsBottomUp(
            List<ResearchReportSection> chapterSections,
            Map<UUID, List<ResearchReportSection>> childrenByParentId
    ) {
        if (chapterSections.isEmpty()) {
            return;
        }
        Set<UUID> visited = new HashSet<>();
        List<ResearchReportSection> postOrder = new ArrayList<>();
        for (ResearchReportSection sec : chapterSections) {
            collectPostOrder(sec, childrenByParentId, visited, postOrder);
        }
        for (ResearchReportSection sec : postOrder) {
            sectionRepository.delete(sec);
        }
    }

    private void collectPostOrder(
            ResearchReportSection sec,
            Map<UUID, List<ResearchReportSection>> childrenByParentId,
            Set<UUID> visited,
            List<ResearchReportSection> postOrder
    ) {
        if (sec == null) return;
        UUID id = sec.getId();
        if (id != null && !visited.add(id)) return;
        if (id != null) {
            for (ResearchReportSection child : childrenByParentId.getOrDefault(id, List.of())) {
                collectPostOrder(child, childrenByParentId, visited, postOrder);
            }
        }
        postOrder.add(sec);
    }

    private CustomSectionTreeSnapshot snapshotCustomSectionTree(
            ResearchReportSection sec,
            Map<UUID, List<ResearchReportSection>> childrenByParentId
    ) {
        List<CustomSectionTreeSnapshot> children = new ArrayList<>();
        if (sec.getId() != null) {
            List<ResearchReportSection> rawChildren = new ArrayList<>(childrenByParentId.getOrDefault(sec.getId(), List.of()));
            rawChildren.sort(Comparator.comparingInt(ResearchReportSection::getDisplayOrder));
            for (ResearchReportSection child : rawChildren) {
                children.add(snapshotCustomSectionTree(child, childrenByParentId));
            }
        }
        return new CustomSectionTreeSnapshot(
                sec.getId(),
                sec.getChapter() != null ? sec.getChapter().getType() : null,
                sec.getChapter() != null ? sec.getChapter().getTitle() : null,
                sec.getSectionNumber(),
                sec.getHeading(),
                sec.getType(),
                sec.resolveSemanticPurpose(),
                sec.resolveGenerationPolicy(),
                sec.getRequirementLevel(),
                sec.getTemplateGuidance(),
                sec.getContent(),
                sec.getContentJson(),
                sec.getPlainText(),
                sec.getStatus(),
                sec.getOrigin(),
                sec.isManuallyEdited(),
                sec.isAiEnabled(),
                snapshotCitations(sec),
                snapshotEvidenceIds(sec),
                children
        );
    }

    private void collectCustomTreeIds(CustomSectionTreeSnapshot tree, Set<UUID> ids) {
        if (tree.originalId != null) {
            ids.add(tree.originalId);
        }
        for (CustomSectionTreeSnapshot child : tree.children) {
            collectCustomTreeIds(child, ids);
        }
    }

    private Optional<ResearchReportChapter> findMatchingChapterForCustomSection(
            CustomSectionTreeSnapshot customTree,
            List<ResearchReportChapter> newChapters
    ) {
        String normTitle = normalizeHeadingForMatch(customTree.originalChapterTitle);
        if (!normTitle.isBlank()) {
            for (ResearchReportChapter ch : newChapters) {
                if (normTitle.equals(normalizeHeadingForMatch(ch.getTitle()))) {
                    return Optional.of(ch);
                }
            }
        }
        if (customTree.originalChapterType != null && customTree.originalChapterType != ReportChapterType.CUSTOM) {
            for (ResearchReportChapter ch : newChapters) {
                if (ch.getType() == customTree.originalChapterType) {
                    return Optional.of(ch);
                }
            }
        }
        return Optional.empty();
    }

    private void persistCustomSectionTree(
            ResearchReportChapter targetChapter,
            ResearchReportSection parent,
            String computedNumber,
            CustomSectionTreeSnapshot tree,
            int displayOrder,
            ApplyCounters counters,
            User user
    ) {
        ResearchReportSection sec = new ResearchReportSection();
        sec.setChapter(targetChapter);
        sec.setParentSection(parent);
        sec.setSectionNumber(computedNumber);
        sec.setHeading(tree.heading);
        sec.setType(tree.type != null ? tree.type : ReportSectionType.CUSTOM);
        sec.setSemanticPurpose(tree.semanticPurpose);
        sec.setGenerationPolicy(tree.generationPolicy);
        sec.setRequirementLevel(tree.requirementLevel != null ? tree.requirementLevel : SectionRequirementLevel.OPTIONAL);
        sec.setTemplateGuidance(tree.templateGuidance);
        sec.setContent(tree.content);
        sec.setContentJson(tree.contentJson);
        sec.setPlainText(tree.plainText);
        sec.setStatus(tree.status != null ? tree.status : ReportSectionStatus.NOT_STARTED);
        sec.setOrigin(tree.origin != null ? tree.origin : ContentOrigin.USER);
        sec.setManuallyEdited(tree.manuallyEdited);
        sec.setDisplayOrder(displayOrder);
        sec.setRequired(false);
        sec.setSystemDefined(false);
        sec.setAiEnabled(tree.aiEnabled);
        sec.setCreatedBy(user);
        sec.setUpdatedBy(user);
        ResearchReportSection saved = sectionRepository.save(sec);
        counters.sectionsCreated++;

        if (!tree.citations.isEmpty() || !tree.evidenceIds.isEmpty()) {
            SectionContentSnapshot tmp = new SectionContentSnapshot(
                    tree.originalChapterTitle, normalizeHeadingForMatch(tree.originalChapterTitle),
                    tree.originalSectionNumber, tree.heading, normalizeHeadingForMatch(tree.heading),
                    tree.semanticPurpose, tree.content, tree.contentJson, tree.plainText,
                    tree.status, tree.origin, tree.manuallyEdited, tree.citations, tree.evidenceIds
            );
            restoreCitationsAndEvidence(tmp, saved);
        }

        int childOrder = 1;
        for (CustomSectionTreeSnapshot child : tree.children) {
            String childNum = computedNumber != null ? computedNumber + "." + childOrder : null;
            persistCustomSectionTree(targetChapter, saved, childNum, child, childOrder++, counters, user);
        }
    }

    private void collectCustomTreeMeaningfulSnapshots(
            CustomSectionTreeSnapshot tree,
            List<SectionContentSnapshot> snapshots
    ) {
        String text = tree.plainText != null && !tree.plainText.isBlank() ? tree.plainText : (tree.content != null ? tree.content : "");
        if (!text.isBlank() && !isPlaceholderContent(text)) {
            snapshots.add(new SectionContentSnapshot(
                    tree.originalChapterTitle,
                    normalizeHeadingForMatch(tree.originalChapterTitle),
                    tree.originalSectionNumber,
                    tree.heading,
                    normalizeHeadingForMatch(tree.heading),
                    tree.semanticPurpose,
                    tree.content,
                    tree.contentJson,
                    tree.plainText,
                    tree.status,
                    tree.origin,
                    tree.manuallyEdited,
                    tree.citations,
                    tree.evidenceIds
            ));
        }
        for (CustomSectionTreeSnapshot child : tree.children) {
            collectCustomTreeMeaningfulSnapshots(child, snapshots);
        }
    }

    private void recalculateCustomChapterNumbers(ResearchReportChapter chapter) {
        if (chapter.getId() == null) return;
        List<ResearchReportSection> roots = sectionRepository.findAllByChapterIdAndParentSectionIsNullOrderByDisplayOrderAsc(chapter.getId());
        Integer chNum = chapter.getChapterNumber();
        for (int i = 0; i < roots.size(); i++) {
            String rootNum = chNum != null ? chNum + "." + (i + 1) : null;
            assignCustomSectionNumber(roots.get(i), rootNum);
        }
    }

    private void assignCustomSectionNumber(ResearchReportSection section, String number) {
        if (!Objects.equals(section.getSectionNumber(), number)) {
            section.setSectionNumber(number);
            sectionRepository.save(section);
        }
        if (section.getId() == null) return;
        List<ResearchReportSection> children = sectionRepository.findAllByParentSectionIdOrderByDisplayOrderAsc(section.getId());
        for (int i = 0; i < children.size(); i++) {
            assignCustomSectionNumber(children.get(i), number == null ? null : number + "." + (i + 1));
        }
    }

    private SectionContentSnapshot buildContentSnapshot(ResearchReportSection sec) {
        String chTitle = sec.getChapter() != null ? sec.getChapter().getTitle() : null;
        return new SectionContentSnapshot(
                chTitle,
                normalizeHeadingForMatch(chTitle),
                sec.getSectionNumber(),
                sec.getHeading(),
                normalizeHeadingForMatch(sec.getHeading()),
                sec.resolveSemanticPurpose(),
                sec.getContent(),
                sec.getContentJson(),
                sec.getPlainText(),
                sec.getStatus(),
                sec.getOrigin(),
                sec.isManuallyEdited(),
                snapshotCitations(sec),
                snapshotEvidenceIds(sec)
        );
    }

    private List<CitationSnapshot> snapshotCitations(ResearchReportSection sec) {
        if (citationRepository == null || sec.getId() == null) {
            return List.of();
        }
        List<ResearchReportCitation> citations = citationRepository.findAllBySectionIdOrderByCitationOrdinalAsc(sec.getId());
        if (citations == null || citations.isEmpty()) {
            return List.of();
        }
        List<CitationSnapshot> out = new ArrayList<>(citations.size());
        for (ResearchReportCitation c : citations) {
            out.add(new CitationSnapshot(
                    c.getDocument(), c.getDocumentVersion(), c.getPage(), c.getChunk(),
                    c.getDocumentCode(), c.getCitationOrdinal(), c.getSupportingTextSnapshot(),
                    c.getReference(), c.getProjectReference()
            ));
        }
        return out;
    }

    private List<UUID> snapshotEvidenceIds(ResearchReportSection sec) {
        if (evidenceRepository == null || sec.getId() == null) {
            return List.of();
        }
        List<ProjectEvidence> items = evidenceRepository.findAllBySectionIdOrderByDisplayOrderAscCreatedAtAsc(sec.getId());
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        return items.stream().map(ProjectEvidence::getId).filter(Objects::nonNull).toList();
    }

    private boolean hasMeaningfulContent(ResearchReportSection section) {
        if (section == null) return false;
        if (section.getType() == ReportSectionType.REFERENCES
                || section.resolveSemanticPurpose() == SectionSemanticPurpose.REFERENCES) {
            return false;
        }
        SectionSemanticPurpose purpose = section.resolveSemanticPurpose();
        if ((purpose == SectionSemanticPurpose.TITLE_PAGE
                || purpose == SectionSemanticPurpose.TABLE_OF_CONTENTS
                || purpose == SectionSemanticPurpose.LIST_OF_FIGURES
                || purpose == SectionSemanticPurpose.LIST_OF_TABLES)
                && !section.isManuallyEdited()) {
            return false;
        }
        String text = section.getPlainText() != null && !section.getPlainText().isBlank()
                ? section.getPlainText()
                : (section.getContent() != null ? section.getContent() : "");
        return !text.isBlank() && !isPlaceholderContent(text);
    }

    private boolean isPlaceholderContent(String text) {
        String norm = text.trim().toLowerCase(Locale.ROOT);
        if (norm.isEmpty()) return true;
        return norm.startsWith("*draft content pending")
                || norm.startsWith("draft content pending for")
                || norm.startsWith("*no cited references have been added")
                || norm.equals("pending...");
    }

    private boolean isAlreadyRecovered(List<RecoveredReportSection> existing, SectionContentSnapshot snap) {
        String snapHeading = normalizeHeadingForMatch(snap.originalHeading);
        String snapText = (snap.plainText != null && !snap.plainText.isBlank() ? snap.plainText : (snap.content != null ? snap.content : "")).trim();
        for (RecoveredReportSection rec : existing) {
            String recHeading = normalizeHeadingForMatch(rec.getOriginalHeading());
            String recText = (rec.getPlainText() != null && !rec.getPlainText().isBlank() ? rec.getPlainText() : (rec.getContent() != null ? rec.getContent() : "")).trim();
            if (snapHeading.equals(recHeading) && snapText.equals(recText)) {
                return true;
            }
        }
        return false;
    }

    private Map<SectionSemanticPurpose, Integer> countTemplateSemanticPurposes(ExtractedAcademicTemplate template) {
        Map<SectionSemanticPurpose, Integer> counts = new EnumMap<>(SectionSemanticPurpose.class);
        countPurposesRecursive(template.frontMatter(), counts);
        for (TemplateChapterDefinitionDto ch : template.chapters()) {
            countPurposesRecursive(ch.sections(), counts);
        }
        countPurposesRecursive(template.appendices(), counts);
        return counts;
    }

    private void countPurposesRecursive(List<TemplateSectionDefinitionDto> sections, Map<SectionSemanticPurpose, Integer> counts) {
        if (sections == null) return;
        for (TemplateSectionDefinitionDto sec : sections) {
            if (sec.semanticPurpose() != null && sec.semanticPurpose() != SectionSemanticPurpose.CUSTOM
                    && sec.semanticPurpose() != SectionSemanticPurpose.REFERENCES) {
                counts.merge(sec.semanticPurpose(), 1, Integer::sum);
            }
            countPurposesRecursive(sec.subsections(), counts);
        }
    }

    static String normalizeHeadingForMatch(String raw) {
        if (raw == null) return "";
        String cleaned = TRAILING_DOT_LEADER_PAGE_PATTERN.matcher(raw.trim()).replaceAll("");
        cleaned = LEADING_SECTION_NUMBER_PATTERN.matcher(cleaned).replaceAll("");
        cleaned = cleaned.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ")
                .trim();
        return cleaned;
    }

    private boolean isUserCreatedCustomChapter(ResearchReportChapter chapter) {
        if (chapter == null || chapter.isSystemDefined()) {
            return false;
        }
        ReportChapterType type = chapter.getType();
        if (type == ReportChapterType.REFERENCES || isReferencesTitle(chapter.getTitle())) {
            return false;
        }
        return type == null || type == ReportChapterType.CUSTOM;
    }

    private boolean isUserCreatedCustomSection(ResearchReportSection section) {
        if (section == null || section.isSystemDefined() || section.getChapter() == null) {
            return false;
        }
        ReportSectionType type = section.getType();
        SectionSemanticPurpose purpose = section.getSemanticPurpose();
        boolean customType = type == null || type == ReportSectionType.CUSTOM;
        boolean customPurpose = purpose == null || purpose == SectionSemanticPurpose.CUSTOM;
        return customType && customPurpose;
    }

    private boolean isReferencesTitle(String title) {
        String norm = normalizeHeadingForMatch(title);
        return norm.equals("references") || norm.equals("bibliography")
                || norm.equals("reference list") || norm.equals("works cited");
    }

    private String cleanReferencesTitle(String title) {
        String cleaned = parseChapterTitle(title).title();
        return cleaned.isBlank() ? "References" : cleaned;
    }

    private boolean isNumberedChapterType(ReportChapterType type) {
        return type != null
                && type != ReportChapterType.PRELIMINARY
                && type != ReportChapterType.REFERENCES
                && type != ReportChapterType.APPENDICES;
    }

    private ReportSectionType resolveReportSectionType(SectionSemanticPurpose purpose, String heading) {
        if (purpose != null) {
            return switch (purpose) {
                case TITLE_PAGE -> ReportSectionType.TITLE_PAGE;
                case TABLE_OF_CONTENTS -> ReportSectionType.TABLE_OF_CONTENTS;
                case LIST_OF_FIGURES -> ReportSectionType.LIST_OF_FIGURES;
                case LIST_OF_TABLES -> ReportSectionType.LIST_OF_TABLES;
                case DECLARATION -> ReportSectionType.DECLARATION;
                case CERTIFICATION -> ReportSectionType.CERTIFICATION;
                case DEDICATION -> ReportSectionType.DEDICATION;
                case ACKNOWLEDGEMENTS -> ReportSectionType.ACKNOWLEDGEMENTS;
                case ABSTRACT -> ReportSectionType.ABSTRACT;
                case BACKGROUND -> ReportSectionType.BACKGROUND;
                case PROBLEM_STATEMENT -> ReportSectionType.PROBLEM_STATEMENT;
                case OBJECTIVES -> ReportSectionType.OBJECTIVES;
                case RESEARCH_QUESTIONS -> ReportSectionType.RESEARCH_QUESTIONS;
                case HYPOTHESES -> ReportSectionType.HYPOTHESES;
                case SIGNIFICANCE -> ReportSectionType.SIGNIFICANCE;
                case SCOPE -> ReportSectionType.SCOPE;
                case LITERATURE_REVIEW -> ReportSectionType.LITERATURE_REVIEW;
                case RESEARCH_GAP -> ReportSectionType.RESEARCH_GAP;
                case CONCEPTUAL_FRAMEWORK -> ReportSectionType.CONCEPTUAL_FRAMEWORK;
                case THEORETICAL_FRAMEWORK -> ReportSectionType.THEORETICAL_REVIEW;
                case RELATED_SYSTEMS -> ReportSectionType.RELATED_SYSTEMS;
                case METHODOLOGY -> ReportSectionType.METHODOLOGY;
                case SYSTEM_REQUIREMENTS -> ReportSectionType.SYSTEM_REQUIREMENTS;
                case SYSTEM_DESIGN -> ReportSectionType.SYSTEM_DESIGN;
                case IMPLEMENTATION -> ReportSectionType.IMPLEMENTATION;
                case TESTING -> ReportSectionType.TESTING;
                case FINDINGS -> ReportSectionType.FINDINGS;
                case DISCUSSION -> ReportSectionType.DISCUSSION;
                case CONCLUSIONS -> ReportSectionType.CONCLUSIONS;
                case RECOMMENDATIONS -> ReportSectionType.RECOMMENDATIONS;
                case REFERENCES -> ReportSectionType.REFERENCES;
                case APPENDIX -> ReportSectionType.APPENDIX;
                default -> ReportSectionType.CUSTOM;
            };
        }
        return isReferencesTitle(heading) ? ReportSectionType.REFERENCES : ReportSectionType.CUSTOM;
    }

    private ResearchReportType defaultReportType(ResearchProject project) {
        AcademicWorkspaceType wsType = project.getWorkspaceType() == null
                ? AcademicWorkspaceType.ACADEMIC_RESEARCH
                : project.getWorkspaceType();
        return switch (wsType) {
            case ACADEMIC_RESEARCH -> ResearchReportType.RESEARCH_REPORT;
            case ACADEMIC_PROJECT -> ResearchReportType.ACADEMIC_PROJECT_REPORT;
            case COURSEWORK -> ResearchReportType.COURSEWORK;
        };
    }

    private String resolvePreviousTemplateName(ResearchProject project, ResearchReport report) {
        if (report.getActiveGuideline() != null && report.getActiveGuideline().getOriginalFileName() != null) {
            return report.getActiveGuideline().getOriginalFileName();
        }
        if (project.getActiveGuideline() != null && project.getActiveGuideline().getOriginalFileName() != null) {
            return project.getActiveGuideline().getOriginalFileName();
        }
        if (report.getTemplate() != null && report.getTemplate().getName() != null) {
            return report.getTemplate().getName();
        }
        if (project.getReportTemplate() != null && project.getReportTemplate().getName() != null) {
            return project.getReportTemplate().getName();
        }
        return "Previous Template";
    }

    private ChapterTitleParts parseChapterTitle(String rawTitle) {
        String title = rawTitle == null ? "" : rawTitle.trim();
        Matcher matcher = CHAPTER_TITLE_PATTERN.matcher(title);
        if (!matcher.matches()) {
            return new ChapterTitleParts(title, null);
        }
        String cleanedTitle = (matcher.group(2) == null || matcher.group(2).isBlank()) ? title : matcher.group(2).trim();
        return new ChapterTitleParts(cleanedTitle, null);
    }

    private record ChapterTitleParts(String title, Integer chapterNumber) {}

    private static final class ApplyCounters {
        int chaptersCreated;
        int sectionsCreated;
        int mappedSections;
        int recoveredSections;
    }

    private static final class SectionContentSnapshot {
        final String originalChapterTitle;
        final String normalizedChapterTitle;
        final String originalSectionNumber;
        final String originalHeading;
        final String normalizedHeading;
        final SectionSemanticPurpose semanticPurpose;
        final String content;
        final String contentJson;
        final String plainText;
        final ReportSectionStatus status;
        final ContentOrigin origin;
        final boolean manuallyEdited;
        final List<CitationSnapshot> citations;
        final List<UUID> evidenceIds;
        boolean consumed = false;

        SectionContentSnapshot(
                String originalChapterTitle,
                String normalizedChapterTitle,
                String originalSectionNumber,
                String originalHeading,
                String normalizedHeading,
                SectionSemanticPurpose semanticPurpose,
                String content,
                String contentJson,
                String plainText,
                ReportSectionStatus status,
                ContentOrigin origin,
                boolean manuallyEdited,
                List<CitationSnapshot> citations,
                List<UUID> evidenceIds
        ) {
            this.originalChapterTitle = originalChapterTitle;
            this.normalizedChapterTitle = normalizedChapterTitle;
            this.originalSectionNumber = originalSectionNumber;
            this.originalHeading = originalHeading;
            this.normalizedHeading = normalizedHeading;
            this.semanticPurpose = semanticPurpose;
            this.content = content;
            this.contentJson = contentJson;
            this.plainText = plainText;
            this.status = status;
            this.origin = origin;
            this.manuallyEdited = manuallyEdited;
            this.citations = citations;
            this.evidenceIds = evidenceIds;
        }
    }

    private record CitationSnapshot(
            Document document,
            com.researchassistant.document.entity.DocumentVersion documentVersion,
            com.researchassistant.document.entity.DocumentPage page,
            com.researchassistant.document.entity.DocumentChunk chunk,
            String documentCode,
            int citationOrdinal,
            String supportingTextSnapshot,
            com.researchassistant.reference.entity.ReferenceEntry reference,
            com.researchassistant.reference.entity.ProjectReference projectReference
    ) {}

    private record CustomSectionTreeSnapshot(
            UUID originalId,
            ReportChapterType originalChapterType,
            String originalChapterTitle,
            String originalSectionNumber,
            String heading,
            ReportSectionType type,
            SectionSemanticPurpose semanticPurpose,
            SectionGenerationPolicy generationPolicy,
            SectionRequirementLevel requirementLevel,
            String templateGuidance,
            String content,
            String contentJson,
            String plainText,
            ReportSectionStatus status,
            ContentOrigin origin,
            boolean manuallyEdited,
            boolean aiEnabled,
            List<CitationSnapshot> citations,
            List<UUID> evidenceIds,
            List<CustomSectionTreeSnapshot> children
    ) {}

    @Transactional(readOnly = true)
    public List<AcademicDocumentGuidelineResponse> listGuidelines(UUID workspaceId, UUID projectId) {
        List<AcademicDocumentGuideline> list = projectId != null
                ? guidelineRepository.findAllByProjectIdOrderByUploadedAtDesc(projectId)
                : guidelineRepository.findAllByWorkspaceIdOrderByUploadedAtDesc(workspaceId);

        return list.stream()
                .map(g -> mapToResponse(g, fromJson(g.getApprovedStructureJson() != null ? g.getApprovedStructureJson() : g.getRawExtractionJson())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AcademicDocumentGuidelineResponse> listGuidelines(UUID workspaceId, UUID projectId, User user) {
        if (workspaceId == null && projectId == null) {
            return List.of();
        }
        if (projectId != null) {
            ResearchProject project = projectAuthorizationService.requireProjectViewer(projectId, user).project();
            workspaceId = project.getWorkspace().getId();
        }
        workspaceAuthorizationService.requireActiveMembership(workspaceId, user);
        List<AcademicDocumentGuideline> list = projectId != null
                ? guidelineRepository.findAllByProjectIdOrderByUploadedAtDesc(projectId)
                : guidelineRepository.findAllByWorkspaceIdOrderByUploadedAtDesc(workspaceId);

        return list.stream()
                .map(g -> mapToResponse(g, fromJson(g.getApprovedStructureJson() != null ? g.getApprovedStructureJson() : g.getRawExtractionJson())))
                .toList();
    }

    private AcademicDocumentGuidelineResponse mapToResponse(AcademicDocumentGuideline g, ExtractedAcademicTemplate tpl) {
        return new AcademicDocumentGuidelineResponse(
                g.getId(),
                g.getWorkspace().getId(),
                g.getProject() != null ? g.getProject().getId() : null,
                g.getDocument() != null ? g.getDocument().getId() : null,
                g.getOriginalFileName(),
                g.getSource(),
                g.getVersion(),
                g.getStatus(),
                g.getInstitution(),
                g.getDepartment(),
                g.getProgramme(),
                g.getDocumentType(),
                g.getCitationStyle(),
                tpl,
                g.getUploadedAt().toString(),
                g.getApprovedAt() != null ? g.getApprovedAt().toString() : null,
                g.getApprovedByUser() != null ? g.getApprovedByUser().getFullName() : null,
                projectMetadataOf(g)
        );
    }

    private ProjectMetadataDto projectMetadataOf(AcademicDocumentGuideline g) {
        ResearchProject p = g.getProject();
        if (p == null) {
            return null;
        }
        return new ProjectMetadataDto(p.getInstitution(), p.getDepartment(), p.getProgramme(), p.getAcademicYear(), p.getSupervisor());
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    private void validateTemplateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new TemplateUploadException("TEMPLATE_FILE_REQUIRED", "Template guideline file is required.");
        }
        if (file.getSize() > 50L * 1024L * 1024L) {
            throw new TemplateUploadException("TEMPLATE_FILE_TOO_LARGE", "Template guideline file must be 50 MB or smaller.");
        }
        normalizeTemplateMime(file.getContentType(), file.getOriginalFilename());
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (Exception e) {
            throw new TemplateUploadException("TEMPLATE_UPLOAD_FAILED", "Template guideline could not be read.", e);
        }
    }

    private StorageObjectEntity storeStagedTemplate(User user, UUID workspaceId, UUID projectId, String storageKey,
            String originalFilename, String mimeType, byte[] bytes) {
        StorageObjectEntity pending = storageObjectMetadataService.createPending(
                user.getId(), workspaceId, projectId, StorageObjectCategory.TEMPLATE_GUIDELINE,
                storageKey, originalFilename, originalFilename, mimeType, bytes.length, null);
        try {
            StoredObject stored = objectStorageService.store(storageKey, new java.io.ByteArrayInputStream(bytes), mimeType);
            return storageObjectMetadataService.markAvailable(pending.getId(), stored);
        } catch (RuntimeException e) {
            storageObjectMetadataService.markFailed(pending.getId(), "TEMPLATE_STORAGE_FAILED", e.getMessage());
            throw new TemplateUploadException("TEMPLATE_STORAGE_FAILED", "Template guideline could not be stored.", e);
        }
    }

    private String normalizeTemplateMime(String mimeType, String filename) {
        String normalized = mimeType == null ? "" : mimeType.trim().toLowerCase(Locale.ROOT);
        String lowerName = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        if ("application/pdf".equals(normalized) || lowerName.endsWith(".pdf")) {
            return "application/pdf";
        }
        if ("application/vnd.openxmlformats-officedocument.wordprocessingml.document".equals(normalized) || lowerName.endsWith(".docx")) {
            return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        }
        throw new TemplateUploadException("TEMPLATE_FILE_TYPE_UNSUPPORTED", "Template guideline must be a PDF or DOCX file.");
    }

    private String extension(String filename) {
        String name = filename == null ? "" : filename;
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1) {
            String ext = name.substring(dot).toLowerCase(Locale.ROOT);
            if (ext.matches("\\.[a-z0-9]{1,10}")) {
                return ext;
            }
        }
        return "";
    }

    private String safeFilename(String filename) {
        String name = filename == null ? "guideline" : filename.trim();
        name = name.replaceAll("[\\\\/:*?\"<>|\\r\\n]+", "_");
        return name.isBlank() ? "guideline" : name;
    }

    private ExtractedAcademicTemplate fromJson(String json) {
        if (json == null || json.isBlank()) {
            return extractionService.extractFromText("", "guideline");
        }
        try {
            return objectMapper.readValue(json, ExtractedAcademicTemplate.class);
        } catch (Exception e) {
            return extractionService.extractFromText("", "guideline");
        }
    }
}
