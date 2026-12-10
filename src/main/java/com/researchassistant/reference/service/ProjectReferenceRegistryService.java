package com.researchassistant.reference.service;

import com.researchassistant.common.enums.ContentOrigin;
import com.researchassistant.document.entity.Document;
import com.researchassistant.document.entity.DocumentVersion;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.repository.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ProjectReferenceRegistryService {

    private final ReferenceEntryRepository entryRepository;
    private final com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService metadata;
    private final ReferenceAuthorRepository authorRepository;
    private final ProjectReferenceRepository projectReferenceRepository;
    private final ReferenceSourceLinkRepository sourceLinkRepository;
    private final ReferenceNormalizationService normalizationService;
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.reference.metadata.ReferenceIdentityService identities;

    public ProjectReferenceRegistryService(
            ReferenceEntryRepository entryRepository,
            ReferenceAuthorRepository authorRepository,
            ProjectReferenceRepository projectReferenceRepository,
            ReferenceSourceLinkRepository sourceLinkRepository,
            ReferenceNormalizationService normalizationService, com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService metadata
    ) {
        this.metadata=metadata;
        this.entryRepository = entryRepository;
        this.authorRepository = authorRepository;
        this.projectReferenceRepository = projectReferenceRepository;
        this.sourceLinkRepository = sourceLinkRepository;
        this.normalizationService = normalizationService;
    }

    @Transactional
    public ProjectReference ensureForDocument(Document document, DocumentVersion version, User user) {
        ResearchProject project = document.getProject();
        var sourceBinding=sourceLinkRepository.findFirstByDocumentIdAndDocumentVersionId(document.getId(),version.getId()).or(()->sourceLinkRepository.findFirstByDocumentId(document.getId()));
        ProjectReference existingProjectReference = sourceBinding
                .flatMap(link -> projectReferenceRepository.findByProjectIdAndReferenceId(project.getId(), link.getReference().getId()))
                .orElse(null);
        if (existingProjectReference != null) {
            if(document.getCurrentVersion()!=null&&!document.getCurrentVersion().getId().equals(version.getId()))return existingProjectReference;
            if(sourceLinkRepository.findFirstByDocumentIdAndDocumentVersionId(document.getId(),version.getId()).isEmpty()){
                var previous=sourceBinding.map(ReferenceSourceLink::getDocumentVersion).orElse(null);
                boolean sameBytes=previous!=null&&previous.getChecksumSha256()!=null&&previous.getChecksumSha256().equals(version.getChecksumSha256());
                if(!sameBytes&&(identities==null||identities.matchVersion(existingProjectReference,version)!=com.researchassistant.reference.metadata.BibliographicIdentity.Match.MATCH))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,"SOURCE_VERSION_IDENTITY_REVIEW: This file version has not been verified as the same work. Review it or add it as a separate source.");
                var link=new ReferenceSourceLink();link.setReference(existingProjectReference.getReference());link.setDocument(document);link.setDocumentVersion(version);link.setType(ReferenceSourceLinkType.FULL_TEXT);sourceLinkRepository.saveAndFlush(link);
            }
            if(identities!=null){var anchor=identities.anchor(existingProjectReference);if(anchor!=null&&com.researchassistant.reference.metadata.BibliographicIdentity.compare(anchor,documentMetadata(document))==com.researchassistant.reference.metadata.BibliographicIdentity.Match.MISMATCH){metadata.synchronizeDocuments(existingProjectReference);return existingProjectReference;}}
            ReferenceEntry lockedReference = lockReference(existingProjectReference.getReference());
            syncReferenceFromDocument(lockedReference, document);
            metadata.synchronizeDocuments(existingProjectReference);
            String currentKey = existingProjectReference.getCitationKey();
            if (currentKey == null
                    || currentKey.startsWith("refnd")
                    || currentKey.matches("ref\\d*")
                    || !currentKey.matches("^[a-z]+(19|20)\\d{2}.*")) {
                existingProjectReference.setCitationKey(uniqueCitationKey(project.getId(), lockedReference, document.getAuthors(), existingProjectReference.getId()));
                projectReferenceRepository.save(existingProjectReference);
            }
            return existingProjectReference;
        }

        String normalizedDoi = normalizationService.normalizeDoi(document.getDoi());
        ReferenceEntry reference = normalizedDoi == null
                ? null
                : entryRepository.findAllByNormalizedDoiForUpdate(normalizedDoi, PageRequest.of(0, 1)).stream().findFirst().orElse(null);
        if(reference!=null&&com.researchassistant.reference.metadata.BibliographicIdentity.compare(documentMetadata(document),metadata.values(reference))!=com.researchassistant.reference.metadata.BibliographicIdentity.Match.MATCH){reference=null;normalizedDoi=null;document.setDoi(null);document.setBibliographicMetadataStatus(ReferenceMetadataStatus.NEEDS_REVIEW);}
        if (reference == null) {
            reference = buildReference(document, normalizedDoi, user);
            reference = entryRepository.save(reference);
            saveAuthors(reference, document.getAuthors());
            authorRepository.flush();
            metadata.seedExtracted(reference);
        } else {
            reference = lockReference(reference);
            syncReferenceFromDocument(reference, document);
        }

        ReferenceEntry managedReference = reference;
        ProjectReference projectReference = projectReferenceRepository
                .findByProjectIdAndReferenceId(project.getId(), managedReference.getId())
                .orElseGet(() -> {
                    ProjectReference pr = new ProjectReference();
                    pr.setProject(project);
                    pr.setReference(managedReference);
                    pr.setCitationKey(uniqueCitationKey(project.getId(), managedReference, document.getAuthors(), null));
                    pr.setAddedBy(user);
                    return projectReferenceRepository.save(pr);
                });

        if (!sourceLinkRepository.existsByDocumentId(document.getId())) {
            ReferenceSourceLink link = new ReferenceSourceLink();
            link.setReference(managedReference);
            link.setDocument(document);
            link.setDocumentVersion(version);
            link.setType(ReferenceSourceLinkType.FULL_TEXT);
            sourceLinkRepository.save(link);
        }
        if(identities!=null){projectReferenceRepository.flush();sourceLinkRepository.flush();identities.anchor(projectReference);}
        return projectReference;
    }
    private com.researchassistant.reference.metadata.CitationMetadata documentMetadata(Document d){return new com.researchassistant.reference.metadata.CitationMetadata(resolveType(d.getSourceType()),d.getBibliographicTitle(),com.researchassistant.reference.metadata.CitationMetadata.parseAuthors(d.getAuthors()),d.getPublicationYear(),d.getJournal(),d.getPublisher(),d.getVolume(),d.getIssue(),d.getPages(),d.getDoi(),d.getUrl());}

    private ReferenceEntry buildReference(Document document, String normalizedDoi, User user) {
        ReferenceEntry entry = new ReferenceEntry();
        entry.setType(resolveType(document.getSourceType()));
        entry.setTitle(firstNonBlank(document.getBibliographicTitle(), null, null));
        if (isBlank(entry.getTitle())) {
            entry.setTitle("REFERENCE_METADATA_INCOMPLETE");
        }
        entry.setContainerTitle(firstNonBlank(document.getJournal(), document.getConference(), null));
        entry.setPublicationYear(document.getPublicationYear());
        entry.setVolume(blankToNull(document.getVolume()));
        entry.setIssue(blankToNull(document.getIssue()));
        entry.setPages(blankToNull(document.getPages()));
        entry.setPublisher(blankToNull(document.getPublisher()));
        entry.setDoi(blankToNull(document.getDoi()));
        entry.setNormalizedDoi(normalizedDoi);
        entry.setUrl(blankToNull(document.getUrl()));
        entry.setMetadataStatus(metadataStatus(document));
        entry.setMetadataSource(blankToNull(document.getBibliographicMetadataSource()));
        entry.setMetadataConfidence(document.getBibliographicMetadataConfidence());
        entry.setMetadataReviewStatus(metadataStatus(document).name());
        entry.setOrigin(ContentOrigin.IMPORTED);
        entry.setCreatedBy(user);
        return entry;
    }

    private ReferenceEntry lockReference(ReferenceEntry reference) {
        return entryRepository.findByIdForUpdate(reference.getId()).orElse(reference);
    }

    private void syncReferenceFromDocument(ReferenceEntry reference, Document document) {
        metadata.seedExtracted(reference);
        if(com.researchassistant.reference.metadata.ReferenceMetadataQuality.rank(reference.getMetadataSource())>=80
                ||metadata.provenance(reference.getId()).values().stream().anyMatch(v->com.researchassistant.reference.metadata.ReferenceMetadataQuality.rank(v)>=80)) {
            reference.setMetadataStatus(metadata.assess(reference).status());
            reference.setMetadataReviewStatus(reference.getMetadataStatus().name());
            return;
        }
        if (canReplaceTitle(reference.getTitle(), document.getBibliographicTitle()) || titleContinuation(reference.getTitle(),document.getBibliographicTitle()) || (strongMetadata(document) && !isBlank(document.getBibliographicTitle()))) {
            reference.setTitle(document.getBibliographicTitle().trim());
        }
        if (strongMetadata(document) || isBlank(reference.getContainerTitle()) || "Source details pending".equalsIgnoreCase(reference.getContainerTitle())) {
            reference.setContainerTitle(firstNonBlank(document.getJournal(), document.getConference(), document.getPublisher()));
        }
        if (document.getPublicationYear() != null) {
            reference.setPublicationYear(document.getPublicationYear());
        }
        if ((strongMetadata(document) || isBlank(reference.getVolume()))) reference.setVolume(blankToNull(document.getVolume()));
        if ((strongMetadata(document) || isBlank(reference.getIssue()))) reference.setIssue(blankToNull(document.getIssue()));
        if ((strongMetadata(document) || isBlank(reference.getPages()))) reference.setPages(blankToNull(document.getPages()));
        if ((strongMetadata(document) || isBlank(reference.getPublisher())) && !isBlank(document.getPublisher())) reference.setPublisher(document.getPublisher().trim());
        if(isBlank(document.getDoi())&&document.getBibliographicMetadataSource()!=null
                &&(document.getBibliographicMetadataSource().contains("DOI_PENDING")||document.getBibliographicMetadataSource().contains("MISMATCH")||document.getBibliographicMetadataSource().contains("CANDIDATES_REJECTED"))){
            reference.setDoi(null);reference.setNormalizedDoi(null);
        }
        if ((strongMetadata(document) || isBlank(reference.getDoi())) && !isBlank(document.getDoi())) reference.setDoi(blankToNull(document.getDoi()));
        if ((strongMetadata(document) || isBlank(reference.getNormalizedDoi())) && !isBlank(document.getDoi())) reference.setNormalizedDoi(normalizationService.normalizeDoi(document.getDoi()));
        if ((strongMetadata(document) || isBlank(reference.getUrl()))) reference.setUrl(blankToNull(document.getUrl()));
        reference.setType(resolveType(document.getSourceType()));
        reference.setMetadataStatus(metadataStatus(document));
        reference.setMetadataSource(blankToNull(document.getBibliographicMetadataSource()));
        reference.setMetadataConfidence(document.getBibliographicMetadataConfidence());
        reference.setMetadataReviewStatus(metadataStatus(document).name());
        entryRepository.save(reference);

        if (!isBlank(document.getAuthors())) {
            syncAuthors(reference, splitAuthors(document.getAuthors()));
        }
        authorRepository.flush();
        reference.setMetadataStatus(metadata.assess(reference).status());
        reference.setMetadataReviewStatus(reference.getMetadataStatus().name());
    }

    private boolean titleContinuation(String current,String candidate){
        String old=normalizationService.normalizeTitle(current),next=normalizationService.normalizeTitle(candidate);
        return old!=null&&next!=null&&next.startsWith(old+" ");
    }
    private boolean strongMetadata(Document document) {
        return java.util.Set.of("USER_CONFIRMED", "DOI", "RIS", "BIBTEX", "ENDNOTE_XML", "ENDNOTE_TAGGED").contains(String.valueOf(document.getBibliographicMetadataSource()));
    }

    private void syncAuthors(ReferenceEntry reference, List<String> desiredNames) {
        List<String> normalizedDesired = desiredNames.stream()
                .map(String::trim)
                .filter(name -> !name.isBlank())
                .toList();
        List<ReferenceAuthor> existing = authorRepository.findAllByReferenceIdAndRoleOrderByDisplayOrderAsc(reference.getId(), AuthorRole.AUTHOR);
        if (authorsMatch(existing, normalizedDesired)) {
            return;
        }

        int shared = Math.min(existing.size(), normalizedDesired.size());
        for (int i = 0; i < shared; i++) {
            applyAuthorName(existing.get(i), normalizedDesired.get(i), i + 1);
        }
        for (int i = shared; i < normalizedDesired.size(); i++) {
            ReferenceAuthor author = new ReferenceAuthor();
            author.setReference(reference);
            author.setRole(AuthorRole.AUTHOR);
            applyAuthorName(author, normalizedDesired.get(i), i + 1);
            authorRepository.save(author);
        }
        for (int i = existing.size() - 1; i >= normalizedDesired.size(); i--) {
            authorRepository.delete(existing.get(i));
        }
    }

    private boolean authorsMatch(List<ReferenceAuthor> existing, List<String> desiredNames) {
        if (existing.size() != desiredNames.size()) {
            return false;
        }
        for (int i = 0; i < existing.size(); i++) {
            ReferenceAuthor author = existing.get(i);
            if (author.getDisplayOrder() != i + 1) {
                return false;
            }
            if (!canonicalAuthorName(author).equals(canonicalAuthorName(desiredNames.get(i)))) {
                return false;
            }
        }
        return true;
    }

    private String canonicalAuthorName(ReferenceAuthor author) {
        if (author.isCorporateAuthor() && author.getLiteralName() != null) {
            return canonicalAuthorName(author.getLiteralName());
        }
        String value = ((author.getGivenName() == null ? "" : author.getGivenName() + " ")
                + (author.getMiddleName() == null ? "" : author.getMiddleName() + " ")
                + (author.getFamilyName() == null ? "" : author.getFamilyName())).trim();
        return canonicalAuthorName(value);
    }

    private String canonicalAuthorName(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private void saveAuthors(ReferenceEntry reference, String authors) {
        if (authors == null || authors.isBlank()) {
            return;
        }
        int order = 1;
        for (String name : splitAuthors(authors)) {
            ReferenceAuthor author = new ReferenceAuthor();
            author.setReference(reference);
            author.setRole(AuthorRole.AUTHOR);
            applyAuthorName(author, name, order++);
            authorRepository.save(author);
        }
    }

    private void applyAuthorName(ReferenceAuthor author, String name, int order) {
        author.setDisplayOrder(order);
        author.setSequence(order);

        String familyName = null;
        String givenName = null;
        String cleanName = cleanAuthorToken(name);
        boolean corporate = isCorporateAuthor(cleanName);
        author.setCorporateAuthor(corporate);
        author.setSuffix(null);
        author.setMiddleName(null);
        author.setLiteralName(corporate ? cleanName : null);
        if (corporate) {
            author.setFamilyName(null);
            author.setGivenName(null);
            return;
        }

        if (cleanName.contains(",")) {
            String[] parts = cleanName.split(",", 2);
            familyName = parts[0].trim();
            givenName = parts[1].trim().replaceAll("(?i)^and\\s+", "");
        } else {
            String[] parts = cleanName.trim().split("\\s+");
            if (parts.length > 1) {
                familyName = parts[parts.length - 1];
                givenName = cleanName.substring(0, cleanName.lastIndexOf(familyName)).trim();
            } else if (parts.length == 1) {
                familyName = parts[0];
            }
        }
        author.setFamilyName(familyName);
        author.setGivenName(givenName);
    }

    private java.util.List<String> splitAuthors(String authors) {
        if (authors == null || authors.isBlank()) {
            return List.of();
        }
        String normalized = authors
                .replaceAll("(?i)\\s*&\\s*and\\s*", ";")
                .replaceAll("(?i)\\s+and\\s+", ";")
                .replace("&", ";");
        String[] parts = normalized.contains(";") ? normalized.split(";") : splitCommaSeparatedAuthors(normalized);
        return Arrays.stream(parts)
                .map(this::cleanAuthorToken)
                .filter(part -> !part.isBlank())
                .filter(part -> !part.equalsIgnoreCase("and"))
                .filter(part -> !part.equals("&"))
                .filter(part -> !looksLikeMetadataOrTitle(part))
                .toList();
    }

    private String[] splitCommaSeparatedAuthors(String value) {
        String[] parts = value.split(",");
        if (parts.length > 2 && parts.length % 2 == 0) {
            boolean likelyFamilyGivenPairs = true;
            for (int i = 1; i < parts.length; i += 2) {
                String token = parts[i].trim();
                if (token.length() > 25 || token.split("\\s+").length > 3) {
                    likelyFamilyGivenPairs = false;
                    break;
                }
            }
            if (likelyFamilyGivenPairs) {
                List<String> paired = new java.util.ArrayList<>();
                for (int i = 0; i < parts.length; i += 2) {
                    paired.add(parts[i].trim() + ", " + parts[i + 1].trim());
                }
                return paired.toArray(String[]::new);
            }
        }
        return parts;
    }

    private String cleanAuthorToken(String value) {
        if (value == null) return "";
        return value.replaceAll("[0-9*^†‡]+", "")
                .replaceAll("(?i)^and\\s+", "")
                .replaceAll("(?i)\\s+and$", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private boolean looksLikeMetadataOrTitle(String value) {
        if (value == null || value.isBlank()) return true;
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.contains("doi") || lower.contains("issn") || lower.contains("isbn")) return true;
        if (lower.matches(".*\\b(abstract|keywords|copyright|journal|volume|issue|pages?)\\b.*")) return true;
        String[] words = lower.split("\\s+");
        return words.length > 6 && (lower.contains(" of ") || lower.contains(" in ") || lower.contains(" using ") || lower.contains(" for "));
    }

    private boolean isCorporateAuthor(String value) {
        if (value == null || value.isBlank()) return false;
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains("university")
                || lower.contains("institute")
                || lower.contains("organization")
                || lower.contains("organisation")
                || lower.contains("association")
                || lower.contains("committee")
                || lower.contains("department")
                || lower.contains("ministry")
                || lower.contains("agency")
                || lower.equals("world health organization")
                || lower.equals("ieee")
                || lower.equals("iso");
    }

    private ReferenceType resolveType(String sourceType) {
        if (sourceType == null || sourceType.isBlank()) {
            return ReferenceType.OTHER;
        }
        String value = sourceType.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        if (value.contains("JOURNAL") || value.contains("ARTICLE")) {
            return ReferenceType.JOURNAL_ARTICLE;
        }
        if (value.contains("BOOK")) {
            return ReferenceType.BOOK;
        }
        if (value.contains("CONFERENCE")) {
            return ReferenceType.CONFERENCE_PAPER;
        }
        if (value.contains("THESIS")) {
            return ReferenceType.THESIS;
        }
        if (value.contains("REPORT")) {
            return ReferenceType.REPORT;
        }
        return ReferenceType.OTHER;
    }

    private ReferenceMetadataStatus metadataStatus(Document document) {
        return new com.researchassistant.document.metadata.BibliographicMetadata(document.getBibliographicTitle(),document.getAuthors(),document.getPublicationYear(),
                document.getJournal(),document.getConference(),document.getPublisher(),document.getVolume(),document.getIssue(),document.getPages(),document.getDoi(),null,null,
                document.getUrl(),document.getSourceType(),null,document.getBibliographicMetadataSource(),document.getBibliographicMetadataConfidence()==null?0:document.getBibliographicMetadataConfidence()).status();
    }

    private String uniqueCitationKey(UUID projectId, ReferenceEntry reference, String authors, UUID existingProjectReferenceId) {
        String stem = "ref";
        if (!isBlank(authors)) {
            stem = splitAuthors(authors).stream().findFirst().orElse("ref");
            if (stem.contains(",")) {
                stem = stem.split(",")[0].trim();
            } else {
                String[] parts = stem.trim().split("\\s+");
                if (parts.length > 0) {
                    stem = parts[parts.length - 1]; // last name
                }
            }
        }
        stem = stem.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "");
        if (stem.isBlank()) {
            stem = "ref";
        }
        String yearStr = reference.getPublicationYear() == null ? "nd" : String.valueOf(reference.getPublicationYear());
        String base = stem + yearStr;
        String key = base;
        int suffix = 2;
        while (existingProjectReferenceId == null
                ? projectReferenceRepository.existsByProjectIdAndCitationKey(projectId, key)
                : projectReferenceRepository.existsByProjectIdAndCitationKeyAndIdNot(projectId, key, existingProjectReferenceId)) {
            key = base + suffix++;
        }
        return key;
    }

    private String firstNonBlank(String first, String second, String third) {
        if (!isBlank(first)) return first.trim();
        if (!isBlank(second)) return second.trim();
        if (!isBlank(third)) return third.trim();
        return null;
    }

    private String blankToNull(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private boolean canReplaceTitle(String current, String candidate) {
        if (isBlank(candidate)) return false;
        if (isBlank(current)) return true;
        if ("REFERENCE_METADATA_INCOMPLETE".equalsIgnoreCase(current.trim())) return true;
        if (looksLikeFilename(current)) return true;
        return current.length() < candidate.length() && candidate.length() >= 25;
    }

    private boolean looksLikeFilename(String value) {
        if (isBlank(value)) return false;
        String v = value.trim();
        if (v.matches("(?i).+\\.(pdf|docx?|txt)$")) return true;
        if (v.contains(" ")) return false;
        return v.matches("[A-Za-z0-9._-]{6,}") && (v.contains("-") || v.contains("_") || v.matches(".*\\d{3,}.*"));
    }
}
