package com.researchassistant.document.metadata;
import com.researchassistant.document.service.DocumentAuthorizationService;
import com.researchassistant.identity.entity.User;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.service.*;
import com.researchassistant.security.audit.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

/** Imports one source's structured metadata without creating a second reference or charging AI credits. */
@Service
public class SourceCitationMetadataService {
    private final DocumentAuthorizationService authorization;
    private final ReferenceInteroperabilityService parser;
    private final ProjectReferenceRegistryService registry;
    private final List<BibliographicMetadataProvider> providers;
    private final SecurityAuditService audit;
    private final com.researchassistant.cache.CacheInvalidationService cache;
    public SourceCitationMetadataService(DocumentAuthorizationService authorization, ReferenceInteroperabilityService parser,
            ProjectReferenceRegistryService registry, List<BibliographicMetadataProvider> providers, SecurityAuditService audit, com.researchassistant.cache.CacheInvalidationService cache) {
        this.authorization=authorization; this.parser=parser; this.registry=registry; this.providers=providers; this.audit=audit; this.cache=cache;
    }
    public record ImportMetadataRequest(ReferenceImportFormat format, String content, String doi) {}
    @Transactional
    @org.springframework.cache.annotation.CacheEvict(cacheNames = com.researchassistant.cache.AppCacheNames.FORMATTED_CITATIONS, allEntries = true)
    public void apply(UUID documentId, User user, ImportMetadataRequest request) {
        var document = authorization.requireDocumentEditor(documentId, user).document();
        var pr = registry.ensureForDocument(document, document.getCurrentVersion(), user);
        var ref = pr.getReference();
        if (ref.getMetadataStatus() == ReferenceMetadataStatus.VERIFIED || "USER_CONFIRMED".equals(ref.getMetadataSource()) || "USER_CONFIRMED".equals(document.getBibliographicMetadataSource()))
            throw new IllegalArgumentException("User-confirmed metadata is protected. Use Edit Source Metadata to change it.");
        BibliographicMetadata metadata = null;
        String source = null;
        if (request.content() != null && !request.content().isBlank()) {
            if (request.format() != ReferenceImportFormat.RIS && request.format() != ReferenceImportFormat.BIBTEX)
                throw new IllegalArgumentException("Use RIS or BibTeX source metadata.");
            if (request.content().length() > 1000000) throw new IllegalArgumentException("Citation metadata file is too large.");
            var entries = parser.parse(request.format(), request.content());
            if (entries.size() != 1) throw new IllegalArgumentException("Select metadata containing exactly one reference for this source.");
            var item = entries.getFirst();
            String authors = item.authors() == null ? null : item.authors().stream().map(a ->
                    a.literalName() != null ? a.literalName() : String.join(" ", a.givenName() == null ? "" : a.givenName(), a.familyName() == null ? "" : a.familyName()).trim()).collect(java.util.stream.Collectors.joining("; "));
            source = request.format().name();
            metadata = new BibliographicMetadata(item.title(), authors, item.publicationYear(), item.containerTitle(), null,
                    item.publisher(), item.volume(), item.issue(), item.pages(), item.doi(), item.isbn(), item.issn(), item.url(), item.type().name(), null, source, 0.95);
        }
        if (request.doi() != null && !request.doi().isBlank()) {
            String doi = new ReferenceNormalizationService().normalizeDoi(request.doi());
            if (doi == null || !doi.matches("10\\.\\d{4,9}/\\S+")) throw new IllegalArgumentException("Provide a valid DOI.");
            var seed = new BibliographicMetadata(null,null,null,null,null,null,null,null,null,doi,null,null,null,null,null,"DOI",0);
            BibliographicMetadata resolved = null;
            for (var provider : providers) {
                if (provider.available()) { var result = provider.resolve(seed); if (result.isPresent()) { resolved=result.get(); break; } }
            }
            if (resolved == null) throw new IllegalArgumentException("DOI metadata could not be verified. Enter metadata manually or import RIS/BibTeX.");
            metadata = metadata == null ? resolved : metadata.merge(resolved);
            source = "DOI";
        }
        if (metadata == null) throw new IllegalArgumentException("Provide citation metadata or a DOI.");
        if ("DOI".equals(ref.getMetadataSource()) && !"DOI".equals(source))
            throw new IllegalArgumentException("Verified DOI metadata takes priority over imported metadata. Edit metadata manually to override.");
        if (metadata.title()!=null) document.setBibliographicTitle(metadata.title());
        if (metadata.authors()!=null) document.setAuthors(metadata.authors());
        if (metadata.publicationYear()!=null) document.setPublicationYear(metadata.publicationYear());
        if (metadata.journal()!=null) document.setJournal(metadata.journal());
        if (metadata.publisher()!=null) document.setPublisher(metadata.publisher());
        if (metadata.volume()!=null) document.setVolume(metadata.volume());
        if (metadata.issue()!=null) document.setIssue(metadata.issue());
        if (metadata.pages()!=null) document.setPages(metadata.pages());
        if (metadata.doi()!=null) document.setDoi(metadata.doi());
        if (metadata.url()!=null) document.setUrl(metadata.url());
        if (metadata.sourceType()!=null) document.setSourceType(metadata.sourceType());
        document.setBibliographicMetadataSource(source);
        document.setBibliographicMetadataStatus(metadata.status());
        document.setBibliographicMetadataConfidence(metadata.confidence());
        // Allow this explicit higher-precedence import to update the same canonical entry.
        ref.setMetadataSource(null); ref.setMetadataStatus(ReferenceMetadataStatus.PARTIAL);
        registry.ensureForDocument(document, document.getCurrentVersion(), user);
        cache.evictDocumentMetadata(documentId, document.getProject().getId());
        audit.record(user.getId(), SecurityAuditEventType.DOCUMENT_RENAMED);
    }
}
