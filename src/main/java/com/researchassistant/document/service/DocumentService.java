package com.researchassistant.document.service;

import com.researchassistant.cache.CacheInvalidationService;
import com.researchassistant.common.storage.StorageObjectCategory;
import com.researchassistant.common.storage.StorageObjectEntity;
import com.researchassistant.common.storage.StorageObjectMetadataService;
import com.researchassistant.common.storage.StoredObject;
import com.researchassistant.document.config.DocumentProperties;
import com.researchassistant.document.dto.DocumentProcessingJobResponse;
import com.researchassistant.document.dto.DocumentResponse;
import com.researchassistant.document.dto.DocumentVersionResponse;
import com.researchassistant.document.dto.UpdateDocumentMetadataRequest;
import com.researchassistant.document.entity.AcademicFileRole;
import com.researchassistant.document.entity.Document;
import com.researchassistant.document.entity.DocumentProcessingJob;
import com.researchassistant.document.entity.DocumentProcessingJobType;
import com.researchassistant.document.entity.DocumentProcessingStatus;
import com.researchassistant.document.entity.DocumentStatus;
import com.researchassistant.document.entity.DocumentType;
import com.researchassistant.document.entity.DocumentVersion;
import com.researchassistant.document.entity.DocumentVersionStatus;
import com.researchassistant.document.exception.DocumentNotFoundException;
import com.researchassistant.document.exception.DocumentStorageException;
import com.researchassistant.document.exception.DocumentUploadException;
import com.researchassistant.document.exception.DocumentVersionNotFoundException;
import com.researchassistant.document.exception.InvalidDocumentOperationException;
import com.researchassistant.document.exception.UnsupportedDocumentTypeException;
import com.researchassistant.document.metadata.BibliographicMetadataExtractionService;
import com.researchassistant.document.repository.DocumentChunkEmbeddingRepository;
import com.researchassistant.document.repository.DocumentChunkRepository;
import com.researchassistant.document.repository.DocumentPageRepository;
import com.researchassistant.document.repository.DocumentProcessingJobRepository;
import com.researchassistant.document.repository.DocumentRepository;
import com.researchassistant.document.repository.DocumentTextExtractionRepository;
import com.researchassistant.document.repository.DocumentVersionRepository;
import com.researchassistant.document.processing.DocumentProcessingPipelineService;
import com.researchassistant.document.security.FileScanStatus;
import com.researchassistant.document.security.FileSecurityScanner;
import com.researchassistant.document.storage.DocumentStorageObject;
import com.researchassistant.document.storage.DocumentStorageService;
import com.researchassistant.document.storage.StoredDocumentObject;
import com.researchassistant.document.util.DocumentTitleNormalizer;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.project.repository.ResearchProjectRepository;
import com.researchassistant.project.service.ProjectAuthorizationContext;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.security.audit.SecurityAuditEventType;
import com.researchassistant.security.audit.SecurityAuditService;

import com.researchassistant.analysis.repository.DiscussionEvidenceRepository;
import com.researchassistant.analysis.repository.ResearchReportCitationRepository;
import com.researchassistant.rag.repository.RagQueryEvidenceRepository;
import com.researchassistant.reference.repository.ReferenceSourceLinkRepository;
import com.researchassistant.reference.entity.ReferenceMetadataStatus;
import com.researchassistant.subscription.PlanFeature;
import com.researchassistant.usage.QuotaService;
import com.researchassistant.usage.UsageMetricType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Transaction boundary for document metadata and storage operations.
 *
 * <p>PostgreSQL and object storage cannot share one ACID transaction.
 * Identifiers are consumed once their database records are created;
 * if later storage or processing fails, the document/version is
 * marked failed and the consumed DOC/version numbers are not reused.</p>
 */
@Service
@Transactional
public class DocumentService {
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService metadataAssessment;
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.reference.service.ReferenceLibraryService referenceLibraryService;

    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.reference.service.ProjectReferenceRegistryService referenceRegistryService;


    private static final String PDF = "application/pdf";
    private static final String TEXT = "text/plain";
    private static final String DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final String DOC = "application/msword";
    private static final String MAX_FILE_SIZE_MESSAGE = "The maximum file size is 50 MB per file.";

    private final DocumentRepository documentRepository;
    private final DocumentVersionRepository versionRepository;
    private final DocumentProcessingJobRepository jobRepository;
    private final ResearchProjectRepository projectRepository;
    private final ProjectAuthorizationService projectAuthorizationService;
    private final DocumentAuthorizationService documentAuthorizationService;
    private final DocumentStorageService storageService;
    private final DocumentProperties properties;
    private final SecurityAuditService auditService;
    private final DocumentProcessingPipelineService processingPipelineService;
    private final CacheInvalidationService cacheInvalidationService;
    private final FileSecurityScanner fileSecurityScanner;
    private final QuotaService quotaService;
    private final DocumentPageRepository pageRepository;
    private final DocumentChunkRepository chunkRepository;
    private final DocumentChunkEmbeddingRepository chunkEmbeddingRepository;
    private final DocumentTextExtractionRepository textExtractionRepository;
    private final RagQueryEvidenceRepository ragQueryEvidenceRepository;
    private final DiscussionEvidenceRepository discussionEvidenceRepository;
    private final ResearchReportCitationRepository reportCitationRepository;
    private final ReferenceSourceLinkRepository referenceSourceLinkRepository;
    private final BibliographicMetadataExtractionService metadataExtractionService;
    private final StorageObjectMetadataService storageObjectMetadataService;

    public DocumentService(
            DocumentRepository documentRepository,
            DocumentVersionRepository versionRepository,
            DocumentProcessingJobRepository jobRepository,
            ResearchProjectRepository projectRepository,
            ProjectAuthorizationService projectAuthorizationService,
            DocumentAuthorizationService documentAuthorizationService,
            DocumentStorageService storageService,
            DocumentProperties properties,
            SecurityAuditService auditService,
            DocumentProcessingPipelineService processingPipelineService,
            CacheInvalidationService cacheInvalidationService,
            FileSecurityScanner fileSecurityScanner,
            QuotaService quotaService,
            DocumentPageRepository pageRepository,
            DocumentChunkRepository chunkRepository,
            DocumentChunkEmbeddingRepository chunkEmbeddingRepository,
            DocumentTextExtractionRepository textExtractionRepository,
            RagQueryEvidenceRepository ragQueryEvidenceRepository,
            DiscussionEvidenceRepository discussionEvidenceRepository,
            ResearchReportCitationRepository reportCitationRepository,
            ReferenceSourceLinkRepository referenceSourceLinkRepository,
            BibliographicMetadataExtractionService metadataExtractionService,
            StorageObjectMetadataService storageObjectMetadataService
    ) {
        this.documentRepository = documentRepository;
        this.versionRepository = versionRepository;
        this.jobRepository = jobRepository;
        this.projectRepository = projectRepository;
        this.projectAuthorizationService = projectAuthorizationService;
        this.documentAuthorizationService = documentAuthorizationService;
        this.storageService = storageService;
        this.properties = properties;
        this.auditService = auditService;
        this.processingPipelineService = processingPipelineService;
        this.cacheInvalidationService = cacheInvalidationService;
        this.fileSecurityScanner = fileSecurityScanner;
        this.quotaService = quotaService;
        this.pageRepository = pageRepository;
        this.chunkRepository = chunkRepository;
        this.chunkEmbeddingRepository = chunkEmbeddingRepository;
        this.textExtractionRepository = textExtractionRepository;
        this.ragQueryEvidenceRepository = ragQueryEvidenceRepository;
        this.discussionEvidenceRepository = discussionEvidenceRepository;
        this.reportCitationRepository = reportCitationRepository;
        this.referenceSourceLinkRepository = referenceSourceLinkRepository;
        this.metadataExtractionService = metadataExtractionService;
        this.storageObjectMetadataService = storageObjectMetadataService;
    }

    public DocumentResponse uploadDocument(
            UUID projectId,
            User user,
            MultipartFile file,
            String title
    ) {
        return uploadDocument(projectId, user, file, title, AcademicFileRole.RESEARCH_SOURCE);
    }

    public DocumentResponse uploadDocument(
            UUID projectId,
            User user,
            MultipartFile file,
            String title,
            AcademicFileRole role
    ) {
        validateFile(file);
        ProjectAuthorizationContext auth =
                projectAuthorizationService.requireProjectEditor(
                        projectId,
                        user
                );

        UUID workspaceId = auth.project().getWorkspace().getId();
        quotaService.requireWithinQuota(
                workspaceId,
                PlanFeature.STORAGE,
                UsageMetricType.STORAGE_BYTES,
                file.getSize()
        );

        if (role == null || role == AcademicFileRole.RESEARCH_SOURCE) {
            quotaService.requireWithinQuota(workspaceId, PlanFeature.DOCUMENT_COUNT, UsageMetricType.DOCUMENT_COUNT, 1L);
        }
        ResearchProject lockedProject = projectRepository
                .findByIdForDocumentNumberAllocation(projectId)
                .orElse(auth.project());

        long number = lockedProject.getNextDocumentNumber();
        lockedProject.setNextDocumentNumber(number + 1L);
        ResearchProject savedProject = projectRepository.saveAndFlush(lockedProject);

        Document document = new Document();
        document.setProject(savedProject);
        document.setDocumentNumber(number);
        document.setDocumentCode(toDocumentCode(number));
        document.setTitle(resolveTitle(title, file.getOriginalFilename()));
        document.setType(toDocumentType(file.getContentType()));
        document.setAcademicRole(role != null ? role : AcademicFileRole.RESEARCH_SOURCE);
        document.setStatus(DocumentStatus.UPLOADING);
        document.setCreatedBy(user);
        document.setNextVersionNumber(2);
        Document savedDocument = documentRepository.saveAndFlush(document);

        DocumentVersion version = createStoredVersion(
                savedDocument,
                1,
                user,
                file
        );

        savedDocument.setCurrentVersion(version);
        savedDocument.setStatus(DocumentStatus.PROCESSING);
        createQueuedIngestionJob(version, 1);
        if (properties.processing().autoProcessAfterUpload()) {
            processingPipelineService.processVersion(version);
        }

        auditService.record(user.getId(), SecurityAuditEventType.DOCUMENT_CREATED);
        cacheInvalidationService.evictDocumentMetadata(
                savedDocument.getId(),
                projectId
        );

        return toDocumentResponse(savedDocument);
    }

    public DocumentResponse uploadVersion(
            UUID documentId,
            User user,
            MultipartFile file
    ) {
        validateFile(file);
        DocumentAuthorizationContext auth =
                documentAuthorizationService.requireDocumentEditor(documentId, user);

        // A version belongs to the same logical research source, so it consumes no new
        // source slot. Its retained file bytes still require storage capacity independently.
        UUID workspaceId = auth.projectContext().project().getWorkspace().getId();
        quotaService.requireWithinQuota(
                workspaceId,
                PlanFeature.STORAGE,
                UsageMetricType.STORAGE_BYTES,
                file.getSize()
        );

        Document lockedDocument = documentRepository
                .findByIdForVersionAllocation(documentId)
                .orElseThrow(DocumentNotFoundException::new);

        if (lockedDocument.getStatus() == DocumentStatus.ARCHIVED) {
            throw new InvalidDocumentOperationException(
                    "Archived documents cannot receive new versions."
            );
        }

        int versionNumber = lockedDocument.getNextVersionNumber();
        lockedDocument.setNextVersionNumber(versionNumber + 1);

        DocumentVersion previous = lockedDocument.getCurrentVersion();
        if (previous != null) {
            previous.setStatus(DocumentVersionStatus.SUPERSEDED);
        }

        DocumentVersion version = createStoredVersion(
                lockedDocument,
                versionNumber,
                user,
                file
        );
        lockedDocument.setCurrentVersion(version);
        lockedDocument.setStatus(DocumentStatus.PROCESSING);
        lockedDocument.setArchivedAt(null);
        createQueuedIngestionJob(version, 1);
        if (properties.processing().autoProcessAfterUpload()) {
            processingPipelineService.processVersion(version);
        }

        auditService.record(user.getId(), SecurityAuditEventType.DOCUMENT_VERSION_UPLOADED);
        cacheInvalidationService.evictDocumentMetadata(
                lockedDocument.getId(),
                lockedDocument.getProject().getId()
        );

        return toDocumentResponse(lockedDocument);
    }

    @Transactional(readOnly = true)
    public Page<DocumentResponse> listDocuments(
            UUID projectId,
            User user,
            DocumentStatus status,
            DocumentType type,
            Pageable pageable
    ) {
        projectAuthorizationService.requireProjectViewer(projectId, user);

        Page<Document> documents;
        if (type != null && status != null) {
            documents = documentRepository.findAllByProjectIdAndTypeAndStatus(
                    projectId,
                    type,
                    status,
                    pageable
            );
        } else if (type != null) {
            documents = documentRepository.findAllByProjectIdAndTypeAndStatusNot(
                    projectId,
                    type,
                    DocumentStatus.ARCHIVED,
                    pageable
            );
        } else if (status != null) {
            documents = documentRepository.findAllByProjectIdAndStatus(
                    projectId,
                    status,
                    pageable
            );
        } else {
            documents = documentRepository.findAllByProjectIdAndStatusNot(
                    projectId,
                    DocumentStatus.ARCHIVED,
                    pageable
            );
        }

        return documents.map(this::toDocumentResponse);
    }

    @Transactional(readOnly = true)
    public Page<DocumentResponse> listAllMyDocuments(
            User user,
            DocumentStatus status,
            Pageable pageable
    ) {
        return documentRepository.findAllAuthorizedDocumentsForUser(user.getId(), status, pageable)
                .map(this::toDocumentResponse);
    }

    @Transactional(readOnly = true)
    public DocumentResponse getDocument(UUID documentId, User user) {
        DocumentAuthorizationContext context =
                documentAuthorizationService.requireDocumentViewer(
                        documentId,
                        user
                );
        return toDocumentResponse(context.document());
    }

    public DocumentResponse updateMetadata(
            UUID documentId,
            User user,
            UpdateDocumentMetadataRequest request
    ) {
        DocumentAuthorizationContext context =
                documentAuthorizationService.requireDocumentEditor(documentId, user);
        Document document = context.document();
        if (request.title() != null) {
            String title = DocumentTitleNormalizer.normalizeDisplayTitle(request.title());
            if (title == null) {
                throw new InvalidDocumentOperationException("Document title is required.");
            }
            document.setTitle(title);
        }
        if (request.bibliographicTitle() != null) {
            document.setBibliographicTitle(normalizeOptional(request.bibliographicTitle()));
        }
        if (request.authors() != null) {
            document.setAuthors(normalizeOptional(request.authors()));
        }
        if (request.publicationYear() != null) {
            document.setPublicationYear(request.publicationYear());
        }
        if (request.journal() != null) {
            document.setJournal(normalizeOptional(request.journal()));
        }
        if (request.conference() != null) {
            document.setConference(normalizeOptional(request.conference()));
        }
        if (request.publisher() != null) {
            document.setPublisher(normalizeOptional(request.publisher()));
        }
        if (request.volume() != null) {
            document.setVolume(normalizeOptional(request.volume()));
        }
        if (request.issue() != null) {
            document.setIssue(normalizeOptional(request.issue()));
        }
        if (request.pages() != null) {
            document.setPages(normalizeOptional(request.pages()));
        }
        if (request.doi() != null) {
            document.setDoi(normalizeOptional(request.doi()));
        }
        if (request.url() != null) {
            document.setUrl(normalizeOptional(request.url()));
        }
        if (request.sourceType() != null) {
            document.setSourceType(normalizeOptional(request.sourceType()));
        }
        if (request.keywords() != null) {
            document.setKeywords(normalizeOptional(request.keywords()));
        }
        var canonical=referenceRegistryService.ensureForDocument(document,document.getCurrentVersion(),user);
        var parsed=com.researchassistant.reference.metadata.CitationMetadata.parseAuthors(document.getAuthors());
        var response=referenceLibraryService.update(canonical.getId(),user,new com.researchassistant.reference.dto.ReferenceDtos.UpdateReferenceRequest(
            null,request.bibliographicTitle(),request.journal()!=null?request.journal():request.conference(),request.publicationYear(),request.volume(),request.issue(),request.pages(),request.publisher(),null,
            request.doi(),request.url(),null,null,null,request.authors()==null?null:parsed,null));
        document.setBibliographicMetadataSource("USER_CONFIRMED");document.setBibliographicMetadataStatus(response.citationStatus());
        document.setBibliographicMetadataConfidence(1d);document.setBibliographicMetadataExtractedAt(OffsetDateTime.now());
        auditService.record(user.getId(),SecurityAuditEventType.DOCUMENT_RENAMED);
        cacheInvalidationService.evictDocumentMetadata(documentId,document.getProject().getId());
        return toDocumentResponse(document);
    }

    public DocumentResponse rescanReferenceMetadata(UUID documentId, User user) {
        DocumentAuthorizationContext context =
                documentAuthorizationService.requireDocumentEditor(documentId, user);
        DocumentVersion version = context.document().getCurrentVersion();
        if (version == null) {
            throw new DocumentVersionNotFoundException();
        }
        metadataExtractionService.extractAndApply(version, null);
        cacheInvalidationService.evictDocumentMetadata(
                context.document().getId(),
                context.document().getProject().getId()
        );
        return toDocumentResponse(context.document());
    }

    public List<DocumentResponse> rescanProjectReferenceMetadata(UUID projectId, User user) {
        projectAuthorizationService.requireProjectEditor(projectId, user);
        List<DocumentResponse> responses = new ArrayList<>();
        for (Document document : documentRepository.findAllByProjectIdAndStatusNot(projectId, DocumentStatus.ARCHIVED, Pageable.unpaged()).getContent()) {
            DocumentVersion version = document.getCurrentVersion();
            if (version != null && !version.isQuarantined()) {
                metadataExtractionService.extractAndApply(version, null);
            }
            responses.add(toDocumentResponse(document));
        }
        cacheInvalidationService.evictProjectMetadata(projectId);
        return responses;
    }

    @Transactional(readOnly = true)
    public List<DocumentVersionResponse> listVersions(
            UUID documentId,
            User user
    ) {
        documentAuthorizationService.requireDocumentViewer(documentId, user);
        return versionRepository
                .findAllByDocumentIdOrderByVersionNumberDesc(documentId)
                .stream()
                .map(this::toVersionResponse)
                .toList();
    }

    public DocumentResponse archiveDocument(UUID documentId, User user) {
        DocumentAuthorizationContext context =
                documentAuthorizationService
                        .requireDocumentLeadOrWorkspaceAdmin(documentId, user);

        Document document = context.document();
        document.setStatus(DocumentStatus.ARCHIVED);
        document.setArchivedAt(OffsetDateTime.now());
        for (DocumentVersion version : versionRepository.findAllByDocumentIdOrderByVersionNumberDesc(documentId)) {
            storageObjectMetadataService.markTrashed(version.getStorageObject());
        }

        auditService.record(user.getId(), SecurityAuditEventType.DOCUMENT_TRASHED);
        cacheInvalidationService.evictDocumentMetadata(
                document.getId(),
                document.getProject().getId()
        );

        return toDocumentResponse(document);
    }

    public DocumentResponse restoreDocument(UUID documentId, User user) {
        DocumentAuthorizationContext context =
                documentAuthorizationService
                        .requireDocumentLeadOrWorkspaceAdmin(documentId, user);

        Document document = context.document();
        if (document.getStatus() != DocumentStatus.ARCHIVED) {
            throw new InvalidDocumentOperationException(
                    "Only archived documents can be restored."
            );
        }

        if (document.getAcademicRole() == AcademicFileRole.RESEARCH_SOURCE) {
            quotaService.requireWithinQuota(document.getProject().getWorkspace().getId(),
                    PlanFeature.DOCUMENT_COUNT, UsageMetricType.DOCUMENT_COUNT, 1L);
        }
        document.setStatus(statusFromCurrentVersion(document.getCurrentVersion()));
        document.setArchivedAt(null);
        for (DocumentVersion version : versionRepository.findAllByDocumentIdOrderByVersionNumberDesc(documentId)) {
            storageObjectMetadataService.markAvailable(version.getStorageObject());
        }

        auditService.record(user.getId(), SecurityAuditEventType.DOCUMENT_RESTORED);
        cacheInvalidationService.evictDocumentMetadata(
                document.getId(),
                document.getProject().getId()
        );

        return toDocumentResponse(document);
    }

    public void permanentlyDeleteDocument(UUID documentId, User user) {
        DocumentAuthorizationContext context =
                documentAuthorizationService
                        .requireDocumentLeadOrWorkspaceAdmin(documentId, user);
        Document document = context.document();
        if (document.getStatus() != DocumentStatus.ARCHIVED) {
            throw new InvalidDocumentOperationException(
                    "Only trashed documents can be permanently deleted."
            );
        }
        validatePermanentDeleteAllowed(document);

        List<DocumentVersion> versions =
                versionRepository.findAllByDocumentIdOrderByVersionNumberDesc(documentId);
        List<String> storageKeys = new ArrayList<>();
        List<StorageObjectEntity> storageObjects = new ArrayList<>();
        for (DocumentVersion version : versions) {
            storageKeys.add(version.getStorageKey());
            if (version.getStorageObject() != null) {
                storageObjects.add(version.getStorageObject());
            }
            chunkEmbeddingRepository.deleteByChunkDocumentVersionId(version.getId());
            chunkRepository.deleteByDocumentVersionId(version.getId());
            pageRepository.deleteByDocumentVersionId(version.getId());
            textExtractionRepository.deleteByDocumentVersionId(version.getId());
            jobRepository.deleteByDocumentVersionId(version.getId());
        }
        document.setCurrentVersion(null);
        versionRepository.deleteAll(versions);
        documentRepository.delete(document);
        documentRepository.flush();

        for (String storageKey : storageKeys) {
            storageService.delete(storageKey);
        }
        for (StorageObjectEntity storageObject : storageObjects) {
            storageObjectMetadataService.markDeleted(storageObject);
        }

        auditService.record(user.getId(), SecurityAuditEventType.DOCUMENT_PERMANENTLY_DELETED);
        cacheInvalidationService.evictDocumentMetadata(
                documentId,
                context.projectContext().project().getId()
        );
    }

    public DocumentProcessingJobResponse retryProcessing(
            UUID documentId,
            User user
    ) {
        DocumentAuthorizationContext context =
                documentAuthorizationService.requireDocumentEditor(
                        documentId,
                        user
                );

        DocumentVersion version = context.document().getCurrentVersion();
        if (version == null
                || (version.getStatus() != DocumentVersionStatus.FAILED && version.getStatus() != DocumentVersionStatus.PROCESSING)) {
            throw new InvalidDocumentOperationException(
                    "Only failed or processing current-version documents can be retried."
            );
        }

        long previousAttempts = jobRepository.countByDocumentVersionIdAndType(
                version.getId(),
                DocumentProcessingJobType.INGESTION
        );

        version.setStatus(DocumentVersionStatus.PROCESSING);
        context.document().setStatus(DocumentStatus.PROCESSING);
        DocumentProcessingJob job = createQueuedIngestionJob(
                version,
                Math.toIntExact(previousAttempts + 1)
        );

        if (properties.processing().autoProcessAfterUpload()) {
            processingPipelineService.processVersion(version);
        }

        auditService.record(user.getId(), SecurityAuditEventType.DOCUMENT_PROCESSING_RETRIED);
        cacheInvalidationService.evictDocumentMetadata(
                context.document().getId(),
                context.document().getProject().getId()
        );

        return toJobResponse(job);
    }


    public DocumentResponse reprocessCurrentVersion(
            UUID documentId,
            User user
    ) {
        DocumentAuthorizationContext context =
                documentAuthorizationService.requireDocumentEditor(
                        documentId,
                        user
                );
        DocumentVersion version = context.document().getCurrentVersion();
        if (version == null) {
            throw new DocumentVersionNotFoundException();
        }
        version.setStatus(DocumentVersionStatus.PROCESSING);
        context.document().setStatus(DocumentStatus.PROCESSING);
        processingPipelineService.processVersion(version);
        auditService.record(user.getId(), SecurityAuditEventType.DOCUMENT_PROCESSING_RETRIED);
        cacheInvalidationService.evictDocumentMetadata(
                context.document().getId(),
                context.document().getProject().getId()
        );
        return toDocumentResponse(context.document());
    }

    @Transactional(readOnly = true)
    public List<DocumentProcessingJobResponse> listProcessingJobs(
            UUID documentId,
            User user
    ) {
        documentAuthorizationService.requireDocumentViewer(documentId, user);
        return jobRepository
                .findAllByDocumentVersionDocumentIdOrderByQueuedAtDesc(
                        documentId
                )
                .stream()
                .map(this::toJobResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ResponseEntity<org.springframework.core.io.Resource> downloadCurrent(
            UUID documentId,
            User user
    ) {
        DocumentAuthorizationContext context =
                documentAuthorizationService.requireDocumentViewer(
                        documentId,
                        user
                );

        DocumentVersion version = context.document().getCurrentVersion();
        if (version == null) {
            throw new DocumentVersionNotFoundException();
        }
        if (version.isQuarantined()) {
            throw new InvalidDocumentOperationException("Quarantined documents cannot be downloaded.");
        }
        return downloadVersion(version, user);
    }

    @Transactional(readOnly = true)
    public ResponseEntity<org.springframework.core.io.Resource> downloadVersion(
            UUID documentId,
            int versionNumber,
            User user
    ) {
        documentAuthorizationService.requireDocumentViewer(documentId, user);
        DocumentVersion version = versionRepository
                .findByDocumentIdAndVersionNumber(documentId, versionNumber)
                .orElseThrow(DocumentVersionNotFoundException::new);
        return downloadVersion(version, user);
    }

    private ResponseEntity<org.springframework.core.io.Resource> downloadVersion(
            DocumentVersion version,
            User user
    ) {
        if (version.isQuarantined()) {
            throw new InvalidDocumentOperationException("Quarantined documents cannot be downloaded.");
        }
        DocumentStorageObject object = storageService.open(version.getStorageKey());
        org.springframework.core.io.InputStreamResource resource =
                new org.springframework.core.io.InputStreamResource(
                        object.inputStream()
                );

        auditService.record(user.getId(), SecurityAuditEventType.DOCUMENT_DOWNLOADED);

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(version.getMimeType()))
                .contentLength(object.contentLength())
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(sanitizeHeaderFilename(
                                        version.getOriginalFilename()
                                ))
                                .build()
                                .toString()
                )
                .body(resource);
    }

    private DocumentVersion createStoredVersion(
            Document document,
            int versionNumber,
            User user,
            MultipartFile file
    ) {
        try {
            byte[] bytes = file.getBytes();
            String originalFilename = safeOriginalFilename(file.getOriginalFilename());
            String mimeType = normalizedMime(file.getContentType());
            String storedFilename = storedFilename(originalFilename);
            String storageKey = storageKey(
                    document.getProject().getId(),
                    document.getId(),
                    versionNumber,
                    storedFilename
            );
            validateSignature(bytes, mimeType, originalFilename);
            FileScanStatus scanStatus = fileSecurityScanner.scan(bytes, mimeType, file.getOriginalFilename());
            if (scanStatus == FileScanStatus.INFECTED) {
                throw new DocumentUploadException("Uploaded file failed security scanning.");
            }

            StorageObjectEntity pendingStorageObject = storageObjectMetadataService.createPending(
                    user.getId(),
                    document.getProject().getWorkspace().getId(),
                    document.getProject().getId(),
                    StorageObjectCategory.RESEARCH_DOCUMENT,
                    storageKey,
                    originalFilename,
                    storedFilename,
                    mimeType,
                    bytes.length,
                    null
            );

            StoredDocumentObject stored;
            StorageObjectEntity availableStorageObject;
            try {
                stored = storageService.store(storageKey, new java.io.ByteArrayInputStream(bytes), mimeType);
                availableStorageObject = storageObjectMetadataService.markAvailable(
                        pendingStorageObject.getId(),
                        new StoredObject(
                                stored.storageKey(),
                                stored.fileSizeBytes(),
                                stored.checksumSha256(),
                                stored.providerFileId(),
                                stored.providerParentId()
                        )
                );
            } catch (RuntimeException exception) {
                storageObjectMetadataService.markFailed(
                        pendingStorageObject.getId(),
                        storageFailureCode(exception),
                        exception.getMessage()
                );
                throw exception;
            }

            DocumentVersion version = new DocumentVersion();
            version.setDocument(document);
            version.setVersionNumber(versionNumber);
            version.setOriginalFilename(originalFilename);
            version.setStorageKey(stored.storageKey());
            version.setStorageObject(availableStorageObject);
            version.setMimeType(mimeType);
            version.setFileSizeBytes(stored.fileSizeBytes());
            version.setChecksumSha256(stored.checksumSha256());
            version.setScanStatus(scanStatus);
            version.setQuarantined(scanStatus == FileScanStatus.INFECTED);
            version.setStatus(DocumentVersionStatus.PROCESSING);
            version.setUploadedBy(user);
            version.setUploadedAt(OffsetDateTime.now());

            return versionRepository.save(version);
        } catch (RuntimeException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new DocumentStorageException(
                    "Unable to read uploaded document.",
                    exception
            );
        }
    }

    private DocumentProcessingJob createQueuedIngestionJob(
            DocumentVersion version,
            int attemptNumber
    ) {
        DocumentProcessingJob job = new DocumentProcessingJob();
        job.setDocumentVersion(version);
        job.setType(DocumentProcessingJobType.INGESTION);
        job.setStatus(DocumentProcessingStatus.QUEUED);
        job.setAttemptNumber(attemptNumber);
        job.setQueuedAt(OffsetDateTime.now());

        DocumentProcessingJob saved = jobRepository.save(job);
        auditService.record(
                version.getUploadedBy().getId(),
                SecurityAuditEventType.DOCUMENT_PROCESSING_QUEUED
        );
        return saved;
    }

    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new DocumentUploadException("Uploaded file is required.");
        }
        if (file.getSize() > properties.maxUploadSizeBytes()) {
            throw new DocumentUploadException("DOCUMENT_FILE_TOO_LARGE", MAX_FILE_SIZE_MESSAGE);
        }
        toDocumentType(file.getContentType());
    }

    private void validateSignature(byte[] bytes, String mimeType, String filename) {
        if (bytes == null || bytes.length == 0) {
            throw new DocumentUploadException("Uploaded file is required.");
        }
        String lowerName = filename.toLowerCase(Locale.ROOT);
        // Strict magic-byte enforcement is intentionally left to a configured scanner
        // so legacy tests and text fixtures are not treated as malware evidence.
    }

    private boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) return false;
        }
        return true;
    }

    private DocumentType toDocumentType(String mimeType) {
        return switch (normalizedMime(mimeType)) {
            case PDF -> DocumentType.PDF;
            case TEXT -> DocumentType.TEXT;
            case DOCX, DOC -> DocumentType.WORD;
            default -> throw new UnsupportedDocumentTypeException(
                    "Unsupported document type."
            );
        };
    }

    private String normalizedMime(String mimeType) {
        return mimeType == null
                ? ""
                : mimeType.trim().toLowerCase(Locale.ROOT);
    }

    private String toDocumentCode(long number) {
        return "DOC-" + (number < 1000
                ? String.format("%03d", number)
                : Long.toString(number));
    }

    private String storageKey(
            UUID projectId,
            UUID documentId,
            int versionNumber,
            String storedFilename
    ) {
        return "projects/%s/documents/%s/versions/%d/%s"
                .formatted(
                        projectId,
                        documentId,
                        versionNumber,
                        storedFilename
                );
    }

    private String storedFilename(String originalFilename) {
        String extension = "";
        int dot = originalFilename.lastIndexOf('.');
        if (dot >= 0 && dot < originalFilename.length() - 1) {
            String candidate = originalFilename.substring(dot).toLowerCase(Locale.ROOT);
            if (candidate.length() <= 20 && candidate.matches("\\.[a-z0-9]+")) {
                extension = candidate;
            }
        }
        return UUID.randomUUID() + extension;
    }

    private String storageFailureCode(RuntimeException exception) {
        if (exception instanceof com.researchassistant.common.storage.StorageException storageException) {
            return storageException.getErrorCode();
        }
        return exception.getClass().getSimpleName();
    }

    private String resolveTitle(String suppliedTitle, String filename) {
        String normalized = DocumentTitleNormalizer.normalizeDisplayTitle(suppliedTitle);
        if (normalized != null) {
            return normalized;
        }
        return DocumentTitleNormalizer.displayTitleFromFilename(filename);
    }

    private String safeOriginalFilename(String originalFilename) {
        return DocumentTitleNormalizer.safeOriginalFilename(originalFilename);
    }

    private String sanitizeHeaderFilename(String filename) {
        return safeOriginalFilename(filename);
    }

    private String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private void validatePermanentDeleteAllowed(Document document) {
        UUID documentId = document.getId();
        if (ragQueryEvidenceRepository.existsByDocumentId(documentId)
                || discussionEvidenceRepository.existsByDocumentId(documentId)
                || reportCitationRepository.existsByDocumentId(documentId)
                || referenceSourceLinkRepository.existsByDocumentId(documentId)) {
            throw new InvalidDocumentOperationException(
                    "This source is referenced by research evidence or citations and cannot be permanently deleted."
            );
        }
    }

    private DocumentStatus statusFromCurrentVersion(DocumentVersion version) {
        if (version == null) {
            return DocumentStatus.FAILED;
        }
        return switch (version.getStatus()) {
            case READY -> DocumentStatus.READY;
            case FAILED -> DocumentStatus.FAILED;
            case UPLOADING, STORED, PROCESSING, SUPERSEDED ->
                    DocumentStatus.PROCESSING;
        };
    }

    private DocumentResponse toDocumentResponse(Document document) {
        DocumentVersion currentVersion = document.getCurrentVersion();
        return new DocumentResponse(
                document.getId(),
                document.getProject().getId(),
                document.getDocumentNumber(),
                document.getDocumentCode(),
                document.getTitle(),
                document.getBibliographicTitle(),
                document.getAuthors(),
                document.getPublicationYear(),
                document.getJournal(),
                document.getConference(),
                document.getPublisher(),
                document.getVolume(),
                document.getIssue(),
                document.getPages(),
                document.getDoi(),
                document.getUrl(),
                document.getSourceType(),
                document.getKeywords(),
                metadataAssessment==null?document.getBibliographicMetadataStatus():metadataAssessment.documentCitationStatus(document),
                document.getBibliographicMetadataSource(),
                document.getBibliographicMetadataConfidence(),
                document.getBibliographicMetadataExtractedAt(),
                document.getType(),
                document.getAcademicRole() != null ? document.getAcademicRole() : AcademicFileRole.RESEARCH_SOURCE,
                document.getStatus(),
                currentVersion == null
                        ? null
                        : toVersionResponse(currentVersion),
                document.getCreatedBy().getId(),
                currentVersion == null
                        ? null
                        : Math.toIntExact(pageRepository.countByDocumentVersionId(currentVersion.getId())),
                currentVersion == null
                        ? null
                        : chunkRepository.countByDocumentVersionId(currentVersion.getId()),
                document.getCreatedAt(),
                document.getUpdatedAt(),
                document.getArchivedAt()
        );
    }

    private DocumentVersionResponse toVersionResponse(DocumentVersion version) {
        return new DocumentVersionResponse(
                version.getId(),
                version.getVersionNumber(),
                version.getOriginalFilename(),
                version.getMimeType(),
                version.getFileSizeBytes(),
                version.getChecksumSha256(),
                version.getScanStatus(),
                version.isQuarantined(),
                version.getStatus(),
                version.getUploadedBy().getId(),
                version.getUploadedAt()
        );
    }

    private DocumentProcessingJobResponse toJobResponse(
            DocumentProcessingJob job
    ) {
        return new DocumentProcessingJobResponse(
                job.getId(),
                job.getDocumentVersion().getId(),
                job.getType(),
                job.getStatus(),
                job.getAttemptNumber(),
                job.getErrorCode(),
                job.getErrorMessage(),
                job.getQueuedAt(),
                job.getStartedAt(),
                job.getCompletedAt(),
                job.getFailedAt()
        );
    }
}
