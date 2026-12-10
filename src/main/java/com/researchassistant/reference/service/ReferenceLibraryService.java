package com.researchassistant.reference.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.entity.CitationStyle;
import com.researchassistant.common.enums.ContentOrigin;
import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.reference.dto.ReferenceDtos.*;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.repository.*;
import com.researchassistant.security.audit.SecurityAuditEventType;
import com.researchassistant.security.audit.SecurityAuditService;
import com.researchassistant.cache.AppCacheNames;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.*;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.HexFormat;

@Service
public class ReferenceLibraryService {
    public record ExportedReferences(String filename, String contentType, String content) {}
    private final ReferenceEntryRepository entryRepository;
    private final com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService metadata;
    private final ProjectReferenceLifecycleService lifecycle;
    private final ReferenceAuthorRepository authorRepository;
    private final ProjectReferenceRepository projectReferenceRepository;
    private final ReferenceImportJobRepository importJobRepository;
    private final ReferenceImportItemRepository importItemRepository;
    private final ProjectAuthorizationService authorizationService;
    private final ReferenceNormalizationService normalizationService;
    private final ReferenceDuplicateDetectionService duplicateDetectionService;
    private final CitationFormattingService citationFormattingService;
    private final ReferenceInteroperabilityService interoperabilityService;
    private final SecurityAuditService auditService;
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.reference.metadata.ReferenceMetadataHistory metadataHistory;
    private final ObjectMapper objectMapper = new ObjectMapper();
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.reference.metadata.ReferenceIdentityService identities;
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.reference.metadata.BibliographicMetadataResolver resolver;
    @org.springframework.beans.factory.annotation.Autowired private ReferenceSourceLinkRepository sourceLinkRepository;

    public ReferenceLibraryService(ReferenceEntryRepository entryRepository, ReferenceAuthorRepository authorRepository,
            ProjectReferenceRepository projectReferenceRepository, ReferenceImportJobRepository importJobRepository,
            ReferenceImportItemRepository importItemRepository, ProjectAuthorizationService authorizationService,
            ReferenceNormalizationService normalizationService, ReferenceDuplicateDetectionService duplicateDetectionService,
            CitationFormattingService citationFormattingService, ReferenceInteroperabilityService interoperabilityService,
            SecurityAuditService auditService, ProjectReferenceLifecycleService lifecycle, com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService metadata) {
        this.metadata=metadata;
        this.lifecycle=lifecycle;
        this.entryRepository = entryRepository;
        this.authorRepository = authorRepository;
        this.projectReferenceRepository = projectReferenceRepository;
        this.importJobRepository = importJobRepository;
        this.importItemRepository = importItemRepository;
        this.authorizationService = authorizationService;
        this.normalizationService = normalizationService;
        this.duplicateDetectionService = duplicateDetectionService;
        this.citationFormattingService = citationFormattingService;
        this.interoperabilityService = interoperabilityService;
        this.auditService = auditService;
    }

    @Transactional
    @CacheEvict(cacheNames = AppCacheNames.FORMATTED_CITATIONS, allEntries = true)
    public ReferenceResponse create(UUID projectId, User user, CreateReferenceRequest request) {
        lifecycle.requireAvailable(projectId,user,true);
        var lookup=resolver==null?null:resolver.resolve(com.researchassistant.reference.metadata.CitationMetadata.from(request));
        var resolvedFields=new ArrayList<String>();
        if(lookup!=null&&Set.of("VERIFIED","RESOLVED").contains(lookup.status())) {
            var tree=objectMapper.valueToTree(request);var candidate=objectMapper.valueToTree(lookup.metadata());
            for(String field:List.of("title","authors","containerTitle","publisher","volume","issue","pages","doi","url")){var old=tree.get(field);if(old==null||old.isNull()||old.isTextual()&&old.asText().isBlank()||old.isArray()&&old.isEmpty()){var value=candidate.get(field);if(value!=null&&!value.isNull()){((com.fasterxml.jackson.databind.node.ObjectNode)tree).set(field,value);resolvedFields.add(field);}}}
            if(request.publicationYear()==null&&lookup.metadata().year()!=null){((com.fasterxml.jackson.databind.node.ObjectNode)tree).put("publicationYear",lookup.metadata().year());resolvedFields.add("year");}
            try{request=objectMapper.treeToValue(tree,CreateReferenceRequest.class);}catch(Exception e){throw new IllegalArgumentException("Resolved metadata could not be validated",e);}
        }
        ResearchProject project = authorizationService.requireProjectEditor(projectId, user).project();
        ReferenceEntry entry = buildEntry(request, user);
        String requestedDoi=entry.getDoi();
        if(requestedDoi!=null&&(lookup==null||!lookup.status().equals("VERIFIED"))){entry.setDoi(null);entry.setNormalizedDoi(null);}
        ReferenceEntry saved = entryRepository.save(entry);
        saveAuthors(saved, request.authors());
        authorRepository.flush();
        if(saved.getOrigin()==ContentOrigin.USER) {
            saved.setMetadataSource("USER_CONFIRMED");
            metadata.record(saved.getId(),List.of("type","title","authors","year","containerTitle","publisher","volume","issue","pages","doi","url"),"USER_CONFIRMED",user.getId());
        }
        saved.setMetadataStatus(metadata.assess(saved).status());
        if(lookup!=null&&!resolvedFields.isEmpty())metadata.record(saved.getId(),resolvedFields,lookup.source(),user.getId());
        if(lookup!=null&&lookup.status().equals("NEEDS_REVIEW")){saved.setMetadataReviewStatus("IDENTITY_REVIEW_REQUIRED");saved.setMetadataStatus(ReferenceMetadataStatus.NEEDS_REVIEW);}
        ProjectReference pr = new ProjectReference();
        pr.setProject(project);
        pr.setReference(saved);
        pr.setCitationKey(uniqueCitationKey(projectId, saved, request.authors()));
        pr.setAddedBy(user);
        projectReferenceRepository.save(pr);
        projectReferenceRepository.flush();
        if(metadataHistory!=null&&requestedDoi!=null){
            if(saved.getDoi()==null)metadataHistory.candidate(pr,null,new com.researchassistant.document.metadata.DoiCandidate(normalizationService.normalizeDoi(requestedDoi),com.researchassistant.document.metadata.DoiCandidate.Location.UNKNOWN,0,0,.5,true),lookup!=null&&lookup.message().contains("conflicts")?"DOI_IDENTITY_MISMATCH":"DOI_PENDING",lookup==null?null:lookup.source(),"Created reference DOI remains a candidate until independently verified.");
            else {metadata.record(saved.getId(),List.of("doi"),lookup.source(),user.getId());metadataHistory.correction(pr,user.getId(),"doi",null,saved.getDoi(),lookup.source(),"Authoritative identity verification during reference creation",metadata.values(saved));}
        }
        if(identities!=null)identities.anchor(pr);
        auditService.record(user.getId(), SecurityAuditEventType.REFERENCE_CREATED);
        return response(pr);
    }

    @Transactional(readOnly = true)
    public Page<ReferenceResponse> list(UUID projectId, User user, String author, Integer year, ReferenceType type,
            String title, String citationKey, ReferenceMetadataStatus metadataStatus, Pageable pageable) {
        lifecycle.requireAvailable(projectId,user,false);
        String q = title == null || title.isBlank() ? null : title.trim().toLowerCase(Locale.ROOT);
        List<ReferenceResponse> filtered = projectReferenceRepository.findAllByProjectIdAndStatusOrderByCitationKeyAsc(projectId, ProjectReferenceStatus.ACTIVE).stream()
                .map(this::response)
                .filter(res -> citationKey == null || res.citationKey().equalsIgnoreCase(citationKey))
                .filter(res -> q == null
                        || res.title().toLowerCase(Locale.ROOT).contains(q)
                        || (res.originalFilename() != null && res.originalFilename().toLowerCase(Locale.ROOT).contains(q))
                        || (res.uploadSequenceNumber() != null && res.uploadSequenceNumber().toLowerCase(Locale.ROOT).contains(q)))
                .filter(res -> year == null || year.equals(res.year()))
                .filter(res -> type == null || type == res.type())
                .filter(res -> metadataStatus == null || metadataStatus == res.metadataStatus() || metadataStatus == res.citationStatus())
                .filter(res -> author == null || authorRepository.findAllByReferenceIdOrderByDisplayOrderAsc(res.id()).stream().anyMatch(a -> displayAuthor(a).toLowerCase(Locale.ROOT).contains(author.toLowerCase(Locale.ROOT))))
                .toList();
        int start = (int) Math.min(pageable.getOffset(), filtered.size());
        int end = Math.min(start + pageable.getPageSize(), filtered.size());
        return new PageImpl<>(filtered.subList(start, end), pageable, filtered.size());
    }

    @Transactional(readOnly = true)
    public ReferenceResponse get(UUID referenceId, User user) {
        ProjectReference pr = lifecycle.resolve(referenceId,user,false);
        return response(pr);
    }

    @Transactional
    @CacheEvict(cacheNames = AppCacheNames.FORMATTED_CITATIONS, allEntries = true)
    public ReferenceResponse update(UUID referenceId, User user, UpdateReferenceRequest request) {
        ProjectReference pr = lifecycle.resolve(referenceId,user,true);
        var previousValues=metadata.values(pr.getReference());
        boolean retainedVerifiedDoi=metadataHistory!=null&&metadataHistory.doiStatus(pr).equals("DOI_VERIFIED")&&request.doi()!=null&&Objects.equals(normalizationService.normalizeDoi(request.doi()),normalizationService.normalizeDoi(previousValues.doi()));
        if(touchesBibliographicMetadata(request)&&identities!=null)identities.anchor(pr);
        if(touchesBibliographicMetadata(request))metadata.seed(pr.getReference());
        ReferenceEntry entry = touchesBibliographicMetadata(request) ? lifecycle.isolateForEdit(pr) : pr.getReference();
        if (request.type() != null) entry.setType(request.type());
        if (request.title() != null) {
            String cleanTitle = blankToNull(request.title());
            entry.setTitle(cleanTitle == null ? "REFERENCE_METADATA_INCOMPLETE" : cleanTitle);
        }
        if (request.containerTitle() != null) entry.setContainerTitle(blankToNull(request.containerTitle()));
        if (request.publicationYear() != null) entry.setPublicationYear(request.publicationYear());
        if (request.volume() != null) entry.setVolume(blankToNull(request.volume()));
        if (request.issue() != null) entry.setIssue(blankToNull(request.issue()));
        if (request.pages() != null) entry.setPages(blankToNull(request.pages()));
        if (request.publisher() != null) entry.setPublisher(blankToNull(request.publisher()));
        if (request.publisherPlace() != null) entry.setPublisherPlace(blankToNull(request.publisherPlace()));
        if (request.doi() != null) { entry.setDoi(blankToNull(request.doi())); entry.setNormalizedDoi(normalizationService.normalizeDoi(request.doi())); }
        if (request.url() != null) entry.setUrl(blankToNull(request.url()));
        if (request.authors() != null) {
            authorRepository.deleteAll(authorRepository.findAllByReferenceIdOrderByDisplayOrderAsc(entry.getId()));
            authorRepository.flush();
            saveAuthors(entry, request.authors());
        }
        if (request.availableForCitation() != null) {
            pr.setAvailableForCitation(request.availableForCitation());
        }
        if (request.availableForResearchAi() != null) {
            pr.setAvailableForResearchAi(request.availableForResearchAi());
        }
        if (request.citationKey() != null && !request.citationKey().isBlank()) {
            String cleanKey = request.citationKey().trim().replaceAll("[^A-Za-z0-9_-]", "");
            if (!cleanKey.isEmpty()) {
                pr.setCitationKey(cleanKey);
            }
        }
        if(touchesBibliographicMetadata(request)) {
            authorRepository.flush();
            if(identities!=null)identities.protect(pr,metadata.values(entry));
            var fields=new ArrayList<String>();
            if(request.type()!=null)fields.add("type");if(request.title()!=null)fields.add("title");if(request.authors()!=null)fields.add("authors");
            if(request.publicationYear()!=null)fields.add("year");if(request.containerTitle()!=null)fields.add("containerTitle");
            if(request.publisher()!=null)fields.add("publisher");if(request.volume()!=null)fields.add("volume");if(request.issue()!=null)fields.add("issue");
            if(request.pages()!=null)fields.add("pages");if(request.doi()!=null)fields.add("doi");if(request.url()!=null)fields.add("url");
            if(retainedVerifiedDoi)fields.remove("doi");
            metadata.record(entry.getId(),fields,"USER_CONFIRMED",user.getId());
            entry.setMetadataSource("USER_CONFIRMED");entry.setMetadataConfidence(1d);entry.setVerifiedAt(OffsetDateTime.now());
            var lookup=resolver==null?null:resolver.resolve(metadata.values(entry));
            if(request.doi()!=null&&!request.doi().isBlank()&&!retainedVerifiedDoi) {
                if(lookup!=null&&lookup.status().equals("VERIFIED"))metadata.record(entry.getId(),List.of("doi"),lookup.source(),user.getId());
                else {
                    if(metadataHistory!=null)metadataHistory.candidate(pr,null,new com.researchassistant.document.metadata.DoiCandidate(normalizationService.normalizeDoi(request.doi()),com.researchassistant.document.metadata.DoiCandidate.Location.UNKNOWN,0,0,.5,true),lookup!=null&&lookup.message().contains("conflicts")?"DOI_IDENTITY_MISMATCH":"DOI_PENDING",lookup==null?null:lookup.source(),"Manual DOI awaits independent bibliographic identity verification.");
                    entry.setDoi(null);entry.setNormalizedDoi(null);
                }
            }
            if(request.doi()!=null&&!Objects.equals(previousValues.doi(),entry.getDoi())&&com.researchassistant.reference.metadata.ReferenceMetadataQuality.doiUrl(previousValues.url(),previousValues.doi())&&Objects.equals(entry.getUrl(),previousValues.url())){entry.setUrl(null);if(!fields.contains("url"))fields.add("url");metadata.record(entry.getId(),List.of("url"),"USER_CONFIRMED",user.getId());}
            if(request.doi()!=null&&metadataHistory!=null&&!Objects.equals(previousValues.doi(),entry.getDoi()))metadataHistory.reject(pr,previousValues.doi(),user.getId(),"User removed or replaced DOI");
            if(metadataHistory!=null) {
                var oldTree=objectMapper.valueToTree(previousValues);var newTree=objectMapper.valueToTree(metadata.values(entry));
                for(String field:fields)metadataHistory.correction(pr,user.getId(),field,oldTree.get(field),newTree.get(field),request.doi()!=null&&!request.doi().isBlank()&&lookup!=null&&lookup.status().equals("VERIFIED")&&field.equals("doi")?lookup.source():"USER_CONFIRMED","Manual metadata correction",metadata.values(entry));
            }
            entry.setMetadataReviewStatus(null);
            var assessment=metadata.assess(entry);entry.setMetadataStatus(assessment.status());if(!"IDENTITY_REVIEW_REQUIRED".equals(entry.getMetadataReviewStatus()))entry.setMetadataReviewStatus(assessment.status().name());
            metadata.synchronizeDocuments(pr);
        }
        projectReferenceRepository.save(pr);
        auditService.record(user.getId(), SecurityAuditEventType.REFERENCE_UPDATED);
        return response(pr);
    }

    @Transactional
    public ReferenceResponse setAvailableForCitation(UUID referenceId, User user, boolean available) {
        ProjectReference pr = lifecycle.resolve(referenceId,user,true);
        pr.setAvailableForCitation(available);
        auditService.record(user.getId(), SecurityAuditEventType.REFERENCE_UPDATED);
        return response(pr);
    }

    @Transactional
    public ReferenceResponse setAvailableForResearchAi(UUID referenceId, User user, boolean available) {
        ProjectReference pr = lifecycle.resolve(referenceId,user,true);
        pr.setAvailableForResearchAi(available);
        auditService.record(user.getId(), SecurityAuditEventType.REFERENCE_UPDATED);
        return response(pr);
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.cache.CacheInvalidationService relevanceCaches;
    @Transactional
    public ReferenceResponse setRelevance(UUID referenceId,User user,String relevance) {
        if(!java.util.Set.of("RELEVANT","UNCERTAIN","EXCLUDED").contains(relevance))throw new IllegalArgumentException("Choose RELEVANT, UNCERTAIN or EXCLUDED.");
        var link=lifecycle.resolve(referenceId,user,true);link.setRelevanceStatus(relevance);
        if(relevance.equals("EXCLUDED"))link.setAvailableForResearchAi(false);
        if(relevanceCaches!=null){relevanceCaches.evictLiteratureSummary(link.getProject().getId());relevanceCaches.evictProjectMetadata(link.getProject().getId());}
        return response(link);
    }

    @Transactional
    public ReferenceResponse setUsageScope(UUID referenceId, User user, Boolean availableForResearchAi, Boolean availableForCitation) {
        ProjectReference pr = lifecycle.resolve(referenceId,user,true);
        if (availableForResearchAi != null) {
            pr.setAvailableForResearchAi(availableForResearchAi);
        }
        if (availableForCitation != null) {
            pr.setAvailableForCitation(availableForCitation);
        }
        auditService.record(user.getId(), SecurityAuditEventType.REFERENCE_UPDATED);
        return response(pr);
    }

    @Transactional
    public ReferenceResponse archive(UUID referenceId, User user) {
        ProjectReference pr = lifecycle.resolve(referenceId,user,true);
        long uses=lifecycle.usageCount(pr);
        if(uses>0)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                "Reference has "+uses+" citation/evidence bindings. Remove those bindings before archiving this reference.");
        pr.setStatus(ProjectReferenceStatus.ARCHIVED);
        pr.setAvailableForResearchAi(false); pr.setAvailableForCitation(false);
        auditService.record(user.getId(), SecurityAuditEventType.REFERENCE_UPDATED);
        return response(pr);
    }

    @Transactional(readOnly=true)
    public Map<String,Long> usage(UUID referenceId,User user) {
        return Map.of("bindingCount",lifecycle.usageCount(lifecycle.resolve(referenceId,user,false)));
    }

    @Transactional(readOnly=true)
    public DuplicateCheckResponse checkDuplicates(UUID projectId, User user, DuplicateCheckRequest request) {
        lifecycle.requireAvailable(projectId,user,false);
        return duplicateDetectionService.check(projectReferences(projectId), request);
    }

    @Transactional(readOnly=true)
    public FormattedCitation format(User user, FormatCitationRequest request) {
        ProjectReference link=lifecycle.resolve(request.referenceId(),user,false);
        return citationFormattingService.format(link, request.style(), request.context(), request.citationNumber());
    }

    @Transactional(readOnly=true)
    public ReferenceCounts counts(UUID projectId,User user) {
        lifecycle.requireAvailable(projectId,user,false);
        var refs=projectReferenceRepository.findAllByProjectIdAndStatusOrderByCitationKeyAsc(projectId,ProjectReferenceStatus.ACTIVE);
        return new ReferenceCounts(refs.size(),refs.stream().filter(ProjectReference::isAvailableForResearchAi).count(),
            refs.stream().filter(ProjectReference::isAvailableForCitation).count(),refs.stream().filter(p->!metadata.assess(p).citationReady()).count());
    }

    @Transactional(readOnly=true)
    public ProjectDuplicateResponse duplicateGroups(UUID projectId,User user) {
        lifecycle.requireAvailable(projectId,user,false);
        var refs=projectReferenceRepository.findAllByProjectIdAndStatusOrderByCitationKeyAsc(projectId,ProjectReferenceStatus.ACTIVE);
        var groups=new ArrayList<DuplicateGroup>();var used=new HashSet<UUID>();
        for(var first:refs) {
            if(used.contains(first.getId()))continue;
            var matches=new ArrayList<ProjectReference>();matches.add(first);
            DuplicateConfidence confidence=DuplicateConfidence.EXACT;
            for(var other:refs) {
                if(other.getId().equals(first.getId())||used.contains(other.getId()))continue;
                var match=duplicateDetectionService.match(first.getReference(),other.getReference());
                if(match!=null){matches.add(other);if(match.ordinal()>confidence.ordinal())confidence=match;}
            }
            if(matches.size()>1) {
                matches.forEach(p->used.add(p.getId()));
                groups.add(new DuplicateGroup(confidence,confidence==DuplicateConfidence.EXACT?"EXACT DOI":
                    confidence==DuplicateConfidence.HIGH_CONFIDENCE?"TITLE, YEAR AND AUTHORS":"SIMILAR METADATA ? REVIEW REQUIRED",matches.stream().map(this::response).toList()));
            }
        }
        return new ProjectDuplicateResponse(groups);
    }

    @Transactional
    public ImportJobResponse importPreview(UUID projectId, User user, ImportRequest request) {
        lifecycle.requireAvailable(projectId,user,true);
        ResearchProject project = authorizationService.requireProjectEditor(projectId, user).project();
        List<CreateReferenceRequest> parsed = interoperabilityService.parse(request.format(), request.content());
        ReferenceImportJob job = new ReferenceImportJob();
        job.setProject(project);
        job.setFormat(request.format());
        job.setStatus(ReferenceImportStatus.PREVIEW_READY);
        job.setOriginalFilename(safeName(request.originalFilename()));
        job.setFileSizeBytes(request.content().getBytes(StandardCharsets.UTF_8).length);
        job.setChecksumSha256(sha256(request.content().getBytes(StandardCharsets.UTF_8)));
        job.setUploadedBy(user);
        job.setDetectedEntries(parsed.size());
        job.setImportedEntries(0);
        job.setDuplicateEntries(0);
        job.setSkippedEntries(0);
        job.setFailedEntries(0);
        ReferenceImportJob saved = importJobRepository.save(job);
        int ordinal = 1;
        int duplicates = 0;
        for (CreateReferenceRequest item : parsed) {
            DuplicateCheckResponse dup = duplicateDetectionService.check(projectReferences(projectId), new DuplicateCheckRequest(item.doi(), item.title(), item.publicationYear(), firstAuthor(item)));
            ReferenceImportItem preview = new ReferenceImportItem();
            preview.setImportJob(saved);
            preview.setItemOrdinal(ordinal++);
            preview.setParsedJson(writeJson(item));
            preview.setClassification(!dup.exactDuplicates().isEmpty() ? ReferenceImportClassification.EXACT_DUPLICATE : !dup.possibleDuplicates().isEmpty() ? ReferenceImportClassification.POSSIBLE_DUPLICATE : ReferenceImportClassification.NEW);
            if (preview.getClassification() != ReferenceImportClassification.NEW) duplicates++;
            preview.setMetadataWarnings(metadataWarnings(item));
            importItemRepository.save(preview);
        }
        saved.setDuplicateEntries(duplicates);
        return new ImportJobResponse(saved.getId(), saved.getFormat(), saved.getStatus(), parsed.size(), 0, duplicates);
    }

    @Transactional(readOnly = true)
    public List<ImportPreviewItem> preview(UUID importJobId, User user) {
        ReferenceImportJob job = loadJob(importJobId, user, false);
        return importItemRepository.findAllByImportJobIdOrderByItemOrdinalAsc(job.getId()).stream().map(i -> {
            CreateReferenceRequest parsed = readJson(i.getParsedJson());
            return new ImportPreviewItem(i.getId(), i.getItemOrdinal(), parsed.title(), parsed.publicationYear(), parsed.doi(), i.getClassification(), i.getMetadataWarnings());
        }).toList();
    }

    @Transactional
    public ImportJobResponse confirm(UUID importJobId, User user, ConfirmImportRequest request) {
        ReferenceImportJob job = loadJob(importJobId, user, true);
        int imported = 0, skipped = 0, duplicates = 0;
        for (ReferenceImportItem item : importItemRepository.findAllByImportJobIdOrderByItemOrdinalAsc(job.getId())) {
            if (item.getClassification() == ReferenceImportClassification.EXACT_DUPLICATE && request.skipExactDuplicates()) { skipped++; duplicates++; continue; }
            if (item.getClassification() == ReferenceImportClassification.POSSIBLE_DUPLICATE && !request.importAsNew()) { skipped++; duplicates++; continue; }
            var added=create(job.getProject().getId(), user, readJson(item.getParsedJson()));
            var link=projectReferenceRepository.findById(added.projectReferenceId()).orElseThrow();
            metadata.record(link.getReference().getId(),List.of("title","authors","year","containerTitle","publisher","volume","issue","pages","doi","url"),job.getFormat().name(),user.getId());
            link.getReference().setMetadataSource(job.getFormat().name());
            link.getReference().setMetadataStatus(metadata.assess(link.getReference()).status());
            imported++;
        }
        job.setStatus(duplicates > 0 ? ReferenceImportStatus.COMPLETED_WITH_WARNINGS : ReferenceImportStatus.COMPLETED);
        job.setImportedEntries(imported);
        job.setSkippedEntries(skipped);
        job.setDuplicateEntries(duplicates);
        job.setCompletedAt(OffsetDateTime.now());
        auditService.record(user.getId(), SecurityAuditEventType.REFERENCE_IMPORTED);
        return new ImportJobResponse(job.getId(), job.getFormat(), job.getStatus(), job.getDetectedEntries() == null ? 0 : job.getDetectedEntries(), imported, duplicates);
    }

    @Transactional(readOnly = true)
    public ExportedReferences export(UUID projectId, User user, ReferenceImportFormat format, List<UUID> selectedIds) {
        lifecycle.requireAvailable(projectId,user,false);
        List<ProjectReference> refs = projectReferenceRepository.findAllByProjectIdAndStatusOrderByCitationKeyAsc(projectId, ProjectReferenceStatus.ACTIVE).stream()
                .filter(pr -> selectedIds == null || selectedIds.isEmpty() || selectedIds.contains(pr.getReference().getId()) || selectedIds.contains(pr.getId()))
                .toList();
        List<ReferenceInteroperabilityService.ReferenceExportView> views = refs.stream().map(pr -> new ReferenceInteroperabilityService.ReferenceExportView(
                pr.getReference().getType(), pr.getReference().getTitle(), pr.getReference().getContainerTitle(), pr.getReference().getPublicationYear(),
                pr.getReference().getVolume(), pr.getReference().getIssue(), pr.getReference().getPages(), pr.getReference().getPublisher(),
                pr.getReference().getDoi(), pr.getReference().getUrl(), pr.getReference().getIsbn(), pr.getReference().getIssn(),
                authorRepository.findAllByReferenceIdOrderByDisplayOrderAsc(pr.getReference().getId()).stream().map(this::displayAuthor).toList())).toList();
        String content = interoperabilityService.export(format, views);
        auditService.record(user.getId(), SecurityAuditEventType.REFERENCE_EXPORT_CREATED);
        String extension = format == ReferenceImportFormat.RIS ? "ris" : format == ReferenceImportFormat.BIBTEX ? "bib" : "xml";
        return new ExportedReferences("research-project-references-" + java.time.LocalDate.now() + "." + extension, MediaType.TEXT_PLAIN_VALUE, content);
    }

    private ReferenceEntry buildEntry(CreateReferenceRequest r, User user) {
        ReferenceEntry entry = new ReferenceEntry();
        entry.setType(r.type() == null ? ReferenceType.OTHER : r.type());
        entry.setTitle(required(r.title()));
        entry.setContainerTitle(blankToNull(r.containerTitle()));
        entry.setPublicationYear(r.publicationYear());
        entry.setVolume(blankToNull(r.volume()));
        entry.setIssue(blankToNull(r.issue()));
        entry.setPages(blankToNull(r.pages()));
        entry.setPublisher(blankToNull(r.publisher()));
        entry.setPublisherPlace(blankToNull(r.publisherPlace()));
        entry.setEdition(blankToNull(r.edition()));
        entry.setInstitution(blankToNull(r.institution()));
        entry.setConferenceName(blankToNull(r.conferenceName()));
        entry.setAbstractText(blankToNull(r.abstractText()));
        entry.setLanguageCode(blankToNull(r.languageCode()));
        entry.setDoi(blankToNull(r.doi()));
        entry.setNormalizedDoi(normalizationService.normalizeDoi(r.doi()));
        entry.setUrl(blankToNull(r.url()));
        entry.setIsbn(blankToNull(r.isbn()));
        entry.setIssn(blankToNull(r.issn()));
        entry.setPmid(blankToNull(r.pmid()));
        entry.setArxivId(blankToNull(r.arxivId()));
        entry.setMetadataStatus(r.metadataStatus() == null ? ReferenceMetadataStatus.PARTIAL : r.metadataStatus());
        entry.setOrigin(r.origin() == null ? ContentOrigin.USER : r.origin());
        entry.setCreatedBy(user);
        return entry;
    }

    private void saveAuthors(ReferenceEntry entry, List<AuthorRequest> authors) {
        int order = 1;
        for (AuthorRequest request : authors == null ? List.<AuthorRequest>of() : authors) {
            ReferenceAuthor author = new ReferenceAuthor();
            author.setReference(entry);
            author.setFamilyName(blankToNull(request.familyName()));
            author.setGivenName(blankToNull(request.givenName()));
            author.setMiddleName(blankToNull(request.middleName()));
            author.setSuffix(blankToNull(request.suffix()));
            author.setLiteralName(blankToNull(request.literalName()));
            author.setCorporateAuthor(Boolean.TRUE.equals(request.corporateAuthor()));
            author.setOrcid(blankToNull(request.orcid()));
            author.setRole(request.role() == null ? AuthorRole.AUTHOR : request.role());
            author.setDisplayOrder(order++);
            author.setSequence(author.getDisplayOrder());
            authorRepository.save(author);
        }
    }

    private ReferenceResponse response(ProjectReference pr) {
        List<AuthorResponse> authors = authorRepository.findAllByReferenceIdOrderByDisplayOrderAsc(pr.getReference().getId()).stream()
                .map(a -> new AuthorResponse(a.getFamilyName(), a.getGivenName(), a.getMiddleName(), a.getSuffix(),
                        a.getLiteralName(), a.isCorporateAuthor(), a.getRole(), a.getDisplayOrder())).toList();
        ReferenceEntry e = pr.getReference();
        var assessment=metadata.assess(pr);
        String originalFilename = null;
        String uploadSequenceNumber = null;
        if (sourceLinkRepository != null) {
            var links = sourceLinkRepository.findAllByReferenceId(e.getId());
            if (!links.isEmpty() && links.getFirst().getDocument() != null) {
                var doc = links.getFirst().getDocument();
                originalFilename = doc.getTitle();
                uploadSequenceNumber = "Uploaded file #" + doc.getDocumentNumber() + " (" + doc.getDocumentCode() + ")";
            }
        }
        return new ReferenceResponse(e.getId(), pr.getId(), pr.getCitationKey(), e.getType(), e.getTitle(),
                e.getContainerTitle(), e.getPublicationYear(), e.getVolume(), e.getIssue(), e.getPages(),
                e.getPublisher(), e.getDoi(), e.getUrl(), assessment.status(), e.getMetadataSource(),
                e.getMetadataConfidence(), pr.isAvailableForCitation(), pr.isAvailableForResearchAi(), authors, e.getUpdatedAt(),
                metadata.researchStatus(pr),assessment.status(),assessment.citationReady(),assessment.issues(),
                metadata.provenance(e.getId()),pr.getRelevanceStatus(), originalFilename, uploadSequenceNumber);
    }

    private List<ReferenceEntry> projectReferences(UUID projectId) {
        return projectReferenceRepository.findAllByProjectIdAndStatusOrderByCitationKeyAsc(projectId, ProjectReferenceStatus.ACTIVE).stream()
                .map(ProjectReference::getReference)
                .toList();
    }

    private String firstAuthor(CreateReferenceRequest item) {
        if (item.authors() == null || item.authors().isEmpty()) return null;
        AuthorRequest first = item.authors().getFirst();
        if (first.literalName() != null && !first.literalName().isBlank()) return first.literalName();
        return ((first.givenName() == null ? "" : first.givenName() + " ") + (first.familyName() == null ? "" : first.familyName())).trim();
    }

    private ReferenceImportJob loadJob(UUID id, User user, boolean edit) {
        ReferenceImportJob job = importJobRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Reference import not found."));
        lifecycle.requireAvailable(job.getProject().getId(),user,edit);
        return job;
    }

    private String uniqueCitationKey(UUID projectId, ReferenceEntry entry, List<AuthorRequest> authors) {
        String stem = "ref";
        if (authors != null && !authors.isEmpty()) {
            AuthorRequest first = authors.getFirst();
            stem = first.familyName() != null ? first.familyName() : first.literalName() != null ? first.literalName() : "ref";
        }
        stem = stem.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
        String base = stem + (entry.getPublicationYear() == null ? "nd" : entry.getPublicationYear());
        String key = base;
        int suffix = 2;
        while (projectReferenceRepository.existsByProjectIdAndCitationKey(projectId, key)) key = base + suffix++;
        return key;
    }

    private String displayAuthor(ReferenceAuthor author) {
        if (author.isCorporateAuthor() && author.getLiteralName() != null) return author.getLiteralName();
        if (author.getLiteralName() != null && (author.getFamilyName() == null || author.getFamilyName().isBlank())) return author.getLiteralName();
        return (author.getGivenName() == null ? "" : author.getGivenName() + " ")
                + (author.getMiddleName() == null ? "" : author.getMiddleName() + " ")
                + (author.getFamilyName() == null ? "" : author.getFamilyName());
    }

    private String metadataWarnings(CreateReferenceRequest item) {
        List<String> warnings = new ArrayList<>();
        if (item.title() == null || item.title().isBlank()) warnings.add("Missing title");
        if (item.publicationYear() == null) warnings.add("Missing publication year");
        if (item.authors() == null || item.authors().isEmpty()) warnings.add("Missing author");
        return String.join("; ", warnings);
    }

    private boolean touchesBibliographicMetadata(UpdateReferenceRequest r) {
        return r.type() != null || r.title() != null || r.containerTitle() != null || r.publicationYear() != null
                || r.volume() != null || r.issue() != null || r.pages() != null || r.publisher() != null
                || r.publisherPlace() != null || r.doi() != null || r.url() != null || r.authors() != null;
    }

    private String writeJson(CreateReferenceRequest request) { try { return objectMapper.writeValueAsString(request); } catch (Exception e) { throw new IllegalArgumentException("Unable to serialize import preview."); } }
    private CreateReferenceRequest readJson(String json) { try { return objectMapper.readValue(json, CreateReferenceRequest.class); } catch (Exception e) { throw new IllegalArgumentException("Unable to read import preview."); } }
    private String sha256(byte[] bytes) { try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); } catch (Exception e) { throw new IllegalStateException("SHA-256 unavailable."); } }
    private String blankToNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    private String required(String value) { String v = blankToNull(value); if (v == null) throw new IllegalArgumentException("Reference title is required."); return v; }
    private String safeName(String value) { return blankToNull(value) == null ? "references.txt" : value.replaceAll("[^A-Za-z0-9._-]", "_"); }
}
