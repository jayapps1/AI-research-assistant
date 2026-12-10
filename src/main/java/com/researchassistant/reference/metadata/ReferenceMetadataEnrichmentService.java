package com.researchassistant.reference.metadata;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.researchassistant.document.entity.Document;
import com.researchassistant.document.metadata.*;
import com.researchassistant.document.repository.DocumentRepository;
import com.researchassistant.identity.entity.User;
import com.researchassistant.reference.dto.ReferenceDtos.*;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.service.*;
import com.researchassistant.reference.repository.ReferenceAuthorRepository;
import com.researchassistant.cache.*;
import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.*;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Reviewable, optimistic-concurrency-protected enrichment of an existing project association. */
@Service
public class ReferenceMetadataEnrichmentService {
    public record PreviewRequest(@NotNull String source,@Size(max=500) String doi,@Size(max=1000000) String content,@Size(max=4000) String url) {}
    public record ApplyRequest(@NotNull UUID proposalId,@NotEmpty @Size(max=11) List<String> fields,boolean replaceStrongerMetadata,boolean confirmIdentifierChange) {}
    public record Change(String field,Object current,Object proposed,String currentSource,String proposedSource,boolean protectedValue,boolean changed) {}
    public record Preview(UUID proposalId,CitationMetadata current,CitationMetadata proposed,String source,List<Change> changes,
            ReferenceMetadataQuality.Assessment assessment,boolean identifierConflict,List<UUID> duplicateProjectReferenceIds,String identityRelationship,String doiStatus) {}
    public record Applied(UUID projectReferenceId,List<String> appliedFields,ReferenceMetadataQuality.Assessment assessment,String researchStatus) {}
    @org.springframework.beans.factory.annotation.Autowired private ReferenceMetadataHistory history;
    private static final List<String> FIELDS=List.of("type","title","authors","year","containerTitle","publisher","volume","issue","pages","doi","url");
    private final ProjectReferenceLifecycleService lifecycle;
    private final ReferenceMetadataAssessmentService metadata;
    private final ReferenceAuthorRepository authors;
    private final ReferenceInteroperabilityService parser;
    private final List<BibliographicMetadataProvider> providers;
    private final BibliographicMetadataExtractionService extraction;
    private final DocumentRepository documents;
    private final JdbcTemplate jdbc;
    private final EntityManager entities;
    private final CacheInvalidationService caches;
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.security.audit.SecurityAuditService audit;
    private final ObjectMapper json=new ObjectMapper();
    @org.springframework.beans.factory.annotation.Autowired private ReferenceIdentityService identities;
    @org.springframework.beans.factory.annotation.Autowired private BibliographicMetadataResolver resolver;
    public ReferenceMetadataEnrichmentService(ProjectReferenceLifecycleService lifecycle,ReferenceMetadataAssessmentService metadata,
            ReferenceAuthorRepository authors,ReferenceInteroperabilityService parser,List<BibliographicMetadataProvider> providers,
            BibliographicMetadataExtractionService extraction,DocumentRepository documents,JdbcTemplate jdbc,EntityManager entities,CacheInvalidationService caches) {
        this.lifecycle=lifecycle;this.metadata=metadata;this.authors=authors;this.parser=parser;this.providers=providers;
        this.extraction=extraction;this.documents=documents;this.jdbc=jdbc;this.entities=entities;this.caches=caches;
    }
    @Transactional
    public Preview preview(UUID id,User user,PreviewRequest request) {
        var link=lifecycle.resolve(id,user,true);var entry=link.getReference();
        CitationMetadata proposed;String source=request.source().toUpperCase(Locale.ROOT);
        Map<String,String> fieldSources=new LinkedHashMap<>();
        if(source.equals("REMOVE_DOI")) {
            proposed=metadata.values(entry).withDoi(null);
            if(ReferenceMetadataQuality.doiUrl(proposed.url(),entry.getDoi()))proposed=proposed.withUrl(null);
            source="USER_REMOVED";
        } else if(source.equals("LOOKUP")) {var result=resolver.resolve(metadata.values(entry));if(!Set.of("VERIFIED","RESOLVED").contains(result.status()))throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,result.message());proposed=result.metadata();source=result.source();
        } else if(source.equals("DOI")) {
            String doi=ReferenceMetadataQuality.normalizeDoi(request.doi());
            if(!doi.matches("10\\.\\d{4,9}/\\S+"))throw bad("Provide a valid DOI.");
            var seed=new BibliographicMetadata(null,null,null,null,null,null,null,null,null,doi,null,null,null,null,null,"DOI",0);
            BibliographicMetadata resolved=null;
            for(var provider:providers)if(provider.available())try {
                var result=provider.resolve(seed);
                if(result.isPresent()&&doi.equals(ReferenceMetadataQuality.normalizeDoi(result.get().doi()))) {resolved=result.get();source="DOI:"+provider.name();break;}
            }catch(RuntimeException ignored){ }
            if(resolved==null)throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"DOI metadata could not be verified. Check the identifier/provider configuration, or import RIS, BibTeX or EndNote instead.");
            proposed=CitationMetadata.from(resolved);
            var identity=identities==null?null:identities.anchor(link);
            var sourceDocuments=linkedDocuments(link);
            if(identity==null&&!"USER_CONFIRMED".equals(metadata.provenance(entry.getId()).get("title"))&&!sourceDocuments.isEmpty()&&sourceDocuments.getFirst().getCurrentVersion()!=null)
                identity=CitationMetadata.from(extraction.extractLocalOnly(sourceDocuments.getFirst().getCurrentVersion()));
            if(identity==null)identity=metadata.values(entry);
            var identityMatch=BibliographicIdentity.compare(identity,proposed);
            if(identityMatch==BibliographicIdentity.Match.MISMATCH)throw new com.researchassistant.common.error.CodedApiException(HttpStatus.UNPROCESSABLE_ENTITY,"DOI_IDENTITY_MISMATCH","DOI_IDENTITY_MISMATCH: Resolved DOI metadata describes a different work. The source and its current metadata have been preserved.");
            if(identityMatch!=BibliographicIdentity.Match.MATCH||!ReferenceMetadataQuality.identityReady(identity)||!ReferenceMetadataQuality.identityReady(proposed))source="DOI_IDENTITY_UNCONFIRMED";
        } else if(source.equals("PDF_RESCAN")) {
            var linked=linkedDocuments(link);
            if(linked.isEmpty()||linked.getFirst().getCurrentVersion()==null)throw bad("This reference has no PDF/content to re-scan.");
            var version=linked.getFirst().getCurrentVersion();
            var extracted=extraction.extractLocalOnly(version);
            if(history!=null)for(var candidate:extraction.doiCandidates(version))history.candidate(link,version,candidate,
                    history.rejected(link,candidate.doi())||!candidate.primaryEligible()?"REJECTED_CANDIDATE":"DOI_PENDING",null,"Local PDF re-scan; online lookup is a separate operation.");
            proposed=CitationMetadata.from(extracted);
            source="PDF_RESCAN";
        } else if(source.equals("SOURCE_URL")) {
            var seed=metadata.values(entry);
            var result=resolver.resolve(new CitationMetadata(seed.type(),seed.title(),seed.authors(),seed.year(),seed.containerTitle(),seed.publisher(),seed.volume(),seed.issue(),seed.pages(),null,request.url()));
            if(result.status().equals("VERIFIED")){proposed=result.metadata();source=result.source();}
            else {proposed=new CitationMetadata(null,null,List.of(),null,null,null,null,null,null,null,request.url());source="USER_CONFIRMED";}
        } else {
            ReferenceImportFormat format;
            try {format=ReferenceImportFormat.valueOf(source);}catch(IllegalArgumentException invalid){throw bad("Choose DOI, RIS, BibTeX, EndNote, Source URL or PDF re-scan.");}
            if(request.content()==null||request.content().isBlank())throw bad("Upload or paste a citation metadata record.");
            var parsed=parser.parse(format,request.content());
            if(parsed.size()!=1)throw bad("Choose exactly one metadata record for this paper. Use project import for a batch.");
            proposed=CitationMetadata.from(parsed.getFirst());
        }
        if(resolver!=null&&!Set.of("REMOVE_DOI","SOURCE_URL","PDF_RESCAN","LOOKUP","DOI").contains(request.source().toUpperCase(Locale.ROOT))){
            for(String field:FIELDS)fieldSources.put(field,source);
            var result=resolver.resolve(proposed);
            if(Set.of("VERIFIED","RESOLVED").contains(result.status())){
                var combined=(ObjectNode)json.valueToTree(proposed);var resolved=json.valueToTree(result.metadata());
                for(String field:FIELDS)if(provided(resolved.get(field))&&!(field.equals("type")&&result.metadata().type()==ReferenceType.OTHER&&proposed.type()!=ReferenceType.OTHER)){
                    combined.set(field,resolved.get(field));fieldSources.put(field,result.source());
                }
                proposed=convert(combined);source=result.source();
            }else if(result.status().equals("NEEDS_REVIEW")){
                if(result.message().contains("conflicts"))throw new com.researchassistant.common.error.CodedApiException(HttpStatus.UNPROCESSABLE_ENTITY,"DOI_IDENTITY_MISMATCH","DOI_IDENTITY_MISMATCH: "+result.message());
                source="RESOLVED:"+request.source().toUpperCase(Locale.ROOT);
                fieldSources.replaceAll((field,origin)->"RESOLVED:"+origin);
            }
        }
        if(history!=null&&proposed.doi()!=null&&history.rejected(link,proposed.doi())&&source.equals("PDF_RESCAN"))proposed=proposed.withDoi(null);
        if(identities!=null&&!source.equals("USER_REMOVED")&&identities.protect(link,proposed)==BibliographicIdentity.Match.UNCERTAIN&&ReferenceMetadataQuality.rank(source)>=80&&!source.equals("USER_CONFIRMED")&&!source.startsWith("RESOLVED:")){
            source="RESOLVED:"+source;
            fieldSources.replaceAll((field,origin)->"RESOLVED:"+origin);
        }
        var current=metadata.values(entry);var origins=metadata.provenance(entry.getId());
        var currentTree=json.valueToTree(current);var candidate=json.valueToTree(proposed);var changes=new ArrayList<Change>();
        var merged=currentTree.deepCopy();Map<String,String> simulated=new LinkedHashMap<>(origins);
        String fallback=entry.getMetadataSource()==null?(entry.getOrigin()==com.researchassistant.common.enums.ContentOrigin.USER?"USER_CONFIRMED":"PDF_EXTRACTION"):entry.getMetadataSource();
        for(String field:FIELDS)if((source.equals("USER_REMOVED")?(field.equals("doi")||field.equals("url")&&proposed.url()==null&&ReferenceMetadataQuality.doiUrl(current.url(),current.doi())):provided(candidate.get(field))) && !(field.equals("type") && proposed.type()==ReferenceType.OTHER && current.type()!=ReferenceType.OTHER)) {
            String oldSource=origins.getOrDefault(field,fallback), proposedSource=fieldSources.getOrDefault(field,source);
            boolean changed=!candidate.get(field).equals(currentTree.get(field));
            boolean protect=!source.equals("USER_REMOVED")&&ReferenceMetadataQuality.rank(oldSource)>ReferenceMetadataQuality.rank(proposedSource)&&provided(currentTree.get(field));
            changes.add(new Change(field,json.convertValue(currentTree.get(field),Object.class),json.convertValue(candidate.get(field),Object.class),oldSource,proposedSource,protect,changed));
            if(!protect){((ObjectNode)merged).set(field,candidate.get(field));simulated.put(field,proposedSource);}
        }
        if(changes.isEmpty())throw bad("No usable bibliographic fields were found. The research source has been preserved.");
        var assessment=ReferenceMetadataQuality.assess(convert(merged),fallback,0,simulated);
        entities.flush(); // JPA-created associations must exist before the JDBC proposal FK is inserted.
        UUID proposal=UUID.randomUUID();
        jdbc.update("insert into reference_metadata_proposals(id,project_id,project_reference_id,created_by,expected_fingerprint,proposed_json,source) values(?,?,?,?,?,?,?)",
                proposal,link.getProject().getId(),link.getId(),user.getId(),fingerprint(entry),write(Map.of("values",proposed,"fieldSources",fieldSources)),source);
        var duplicateIds=jdbc.queryForList("""
                select p.id from project_references p join reference_entries e on e.id=p.reference_id
                where p.project_id=? and p.id<>? and p.status='ACTIVE' and e.normalized_doi=?
                """,UUID.class,link.getProject().getId(),link.getId(),ReferenceMetadataQuality.normalizeDoi(proposed.doi()));
        var anchor=identities==null?null:identities.anchor(link);
        String relation=relationship(link,proposed);
        return new Preview(proposal,current,proposed,source,List.copyOf(changes),assessment,identifierConflict(current,proposed)||!source.equals("USER_REMOVED")&&relation.equals("PROBABLE_MATCH"),duplicateIds,relation,history==null?"DOI_UNKNOWN":history.doiStatus(link));
    }
    @Transactional
    @CacheEvict(cacheNames=AppCacheNames.FORMATTED_CITATIONS,allEntries=true)
    public Applied apply(UUID id,User user,ApplyRequest request) {
        var link=lifecycle.resolve(id,user,true);
        jdbc.queryForObject("select id from research_projects where id=? for update",UUID.class,link.getProject().getId());
        var rows=jdbc.queryForList("select * from reference_metadata_proposals where id=? and project_id=? and project_reference_id=? and created_by=? and expires_at>now() and applied_at is null for update",
                request.proposalId(),link.getProject().getId(),link.getId(),user.getId());
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.CONFLICT,"This metadata preview expired or was already applied. Preview again.");
        var row=rows.getFirst();entities.refresh(link.getReference(),jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if(!fingerprint(link.getReference()).equals(row.get("expected_fingerprint")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Reference metadata changed since this preview. Preview again to preserve those changes.");
        CitationMetadata proposed;Map<String,String> fieldSources=new LinkedHashMap<>();
        try{
            var stored=json.readTree((String)row.get("proposed_json"));
            if(stored.has("values")){
                proposed=json.treeToValue(stored.get("values"),CitationMetadata.class);
                if(stored.has("fieldSources"))stored.get("fieldSources").properties().forEach(field->fieldSources.put(field.getKey(),field.getValue().asText()));
            }else proposed=json.treeToValue(stored,CitationMetadata.class); // previews created before this deployment
        }catch(Exception e){throw new IllegalStateException(e);}
        var current=metadata.values(link.getReference());
        var anchor=identities==null?null:identities.anchor(link);
        String relation=relationship(link,proposed);
        boolean identityFields=request.fields().stream().anyMatch(f->Set.of("type","title","authors","year","doi").contains(f));
        if(!row.get("source").equals("USER_REMOVED")&&identityFields){
            if(Set.of("DIFFERENT_PUBLICATION","AMBIGUOUS").contains(relation))throw new com.researchassistant.common.error.CodedApiException(HttpStatus.UNPROCESSABLE_ENTITY,"METADATA_RECONCILIATION_CONFLICT","Metadata identity is "+relation+". Establish this source's identity before applying imported fields.");
            if(relation.equals("PROBABLE_MATCH")&&!request.confirmIdentifierChange())throw new ResponseStatusException(HttpStatus.CONFLICT,"Confirm the probable publication match before applying this correction.");
        }
        if(identifierConflict(current,proposed)&&request.fields().contains("doi")&&!request.confirmIdentifierChange())throw new ResponseStatusException(HttpStatus.CONFLICT,"The DOI differs. Confirm that this metadata belongs to the same paper before changing its identifier.");
        String source=(String)row.get("source");var origins=metadata.provenance(link.getReference().getId());
        String fallback=Objects.toString(link.getReference().getMetadataSource(),link.getReference().getOrigin()==com.researchassistant.common.enums.ContentOrigin.USER?"USER_CONFIRMED":"PDF_EXTRACTION");
        var tree=(ObjectNode)json.valueToTree(current);var incoming=json.valueToTree(proposed);
        var applied=new ArrayList<String>();
        for(String field:new LinkedHashSet<>(request.fields())) {
            if(!FIELDS.contains(field)||(!provided(incoming.get(field))&&!(source.equals("USER_REMOVED")&&Set.of("doi","url").contains(field))))throw bad("Select only fields supplied by this metadata preview.");
            String proposedSource=fieldSources.getOrDefault(field,source);
            if(field.equals("doi")&&!source.equals("USER_REMOVED")&&current.doi()!=null&&ReferenceMetadataQuality.normalizeDoi(current.doi()).equals(ReferenceMetadataQuality.normalizeDoi(proposed.doi()))&&history!=null&&history.doiStatus(link).equals("DOI_VERIFIED")&&!proposedSource.startsWith("DOI:")&&!proposedSource.startsWith("VERIFIED:"))continue;
            boolean stronger=!source.equals("USER_REMOVED")&&ReferenceMetadataQuality.rank(origins.getOrDefault(field,fallback))>ReferenceMetadataQuality.rank(proposedSource)&&provided(tree.get(field));
            if(stronger&&!request.replaceStrongerMetadata()) {
                if(Objects.equals(tree.get(field),incoming.get(field)))continue;
                throw new ResponseStatusException(HttpStatus.CONFLICT,"A selected field has stronger/user-confirmed metadata. Keep it, or explicitly confirm replacement.");
            }
            tree.set(field,incoming.get(field));applied.add(field);
        }
        String doiSource=fieldSources.getOrDefault("doi",source);
        // Unresolved identifiers remain candidates even after the user selects imported fields.
        if(applied.contains("doi")&&proposed.doi()!=null&&!doiSource.startsWith("DOI:")&&!doiSource.startsWith("VERIFIED:")) {
            if(history!=null)history.candidate(link,null,new DoiCandidate(ReferenceMetadataQuality.normalizeDoi(proposed.doi()),DoiCandidate.Location.UNKNOWN,0,0,.5,true),"DOI_PENDING",doiSource,"Imported DOI awaits authoritative identity verification.");
            tree.putNull("doi");
        }
        if(applied.contains("doi")&&history!=null&&(source.equals("USER_REMOVED")||current.doi()!=null&&!Objects.equals(current.doi(),convert(tree).doi())))
            history.reject(link,current.doi(),user.getId(),source.equals("USER_REMOVED")?"Explicit DOI removal":"Confirmed correction replaced a lower-confidence identifier");
        if(applied.contains("doi")&&!Objects.equals(current.doi(),convert(tree).doi())&&ReferenceMetadataQuality.doiUrl(current.url(),current.doi())&&!applied.contains("url")){
            tree.putNull("url");applied.add("url");fieldSources.put("url","USER_CONFIRMED:DOI_URL_REMOVED");
        }
        metadata.seed(link.getReference());var entry=lifecycle.isolateForEdit(link);
        var values=convert(tree);
        if(identities!=null&&!source.equals("USER_REMOVED"))identities.protect(link,values);
        entry.setType(values.type()==null?entry.getType():values.type());entry.setTitle(values.title());entry.setPublicationYear(values.year());
        entry.setContainerTitle(values.containerTitle());entry.setPublisher(values.publisher());entry.setVolume(values.volume());entry.setIssue(values.issue());
        entry.setPages(values.pages());entry.setDoi(values.doi());entry.setNormalizedDoi(new ReferenceNormalizationService().normalizeDoi(values.doi()));entry.setUrl(values.url());
        if(applied.contains("authors")) {
            authors.deleteAll(authors.findAllByReferenceIdOrderByDisplayOrderAsc(entry.getId()));authors.flush();
            int order=1;for(var name:values.authors()) {
                var a=new ReferenceAuthor();a.setReference(entry);a.setFamilyName(name.familyName());a.setGivenName(name.givenName());a.setMiddleName(name.middleName());
                a.setSuffix(name.suffix());a.setLiteralName(name.literalName());a.setCorporateAuthor(Boolean.TRUE.equals(name.corporateAuthor()));a.setRole(name.role()==null?AuthorRole.AUTHOR:name.role());a.setDisplayOrder(order++);a.setSequence(a.getDisplayOrder());authors.save(a);
            }authors.flush();
        }
        for(String field:applied){
            String origin=fieldSources.getOrDefault(field,source);
            metadata.record(entry.getId(),List.of(field),origin.equals("USER_REMOVED")?"USER_CONFIRMED:USER_REMOVED":origin,user.getId());
            if(history!=null)history.correction(link,user.getId(),field,json.valueToTree(current).get(field),tree.get(field),origin,"User applied selected metadata proposal "+request.proposalId(),proposed);
        }
        entry.setMetadataReviewStatus(null);var assessment=metadata.assess(entry);entry.setMetadataStatus(assessment.status());entry.setMetadataReviewStatus(assessment.status().name());
        entry.setMetadataSource(source);entry.setMetadataConfidence(assessment.citationReady()?0.98:0.5);
        metadata.synchronizeDocuments(link);
        jdbc.update("update reference_metadata_proposals set applied_at=now() where id=?",request.proposalId());
        entities.flush();caches.evictPurgedProject(link.getProject().getId());
        if(audit!=null)audit.record(user.getId(),com.researchassistant.security.audit.SecurityAuditEventType.REFERENCE_UPDATED);
        return new Applied(link.getId(),List.copyOf(applied),assessment,metadata.researchStatus(link));
    }
    @Transactional(readOnly=true)
    public Map<String,Object> review(UUID id,User user){return history.review(lifecycle.resolve(id,user,false));}

    private String relationship(ProjectReference link,CitationMetadata proposed){
        var anchor=identities==null?null:identities.anchor(link);
        if(anchor!=null)return BibliographicIdentity.relationship(anchor,proposed);
        var current=metadata.values(link.getReference());
        // Bad extracted authors/year must not be promoted into immutable identity facts.
        if(metadata.assess(link.getReference())==null||!metadata.assess(link.getReference()).citationReady())current=new CitationMetadata(current.type(),current.title(),List.of(),null,null,null,null,null,null,null,null);
        return BibliographicIdentity.relationship(current,proposed);
    }
    private List<Document> linkedDocuments(ProjectReference link) {
        return jdbc.queryForList("select distinct d.id from reference_source_links l join documents d on d.id=l.document_id where l.reference_id=? and d.project_id=? order by d.id",UUID.class,link.getReference().getId(),link.getProject().getId()).stream()
                .map(id->documents.findById(id).orElseThrow()).toList();
    }
    private boolean identifierConflict(CitationMetadata a,CitationMetadata b){return a.doi()!=null&&b.doi()!=null&&!ReferenceMetadataQuality.normalizeDoi(a.doi()).equals(ReferenceMetadataQuality.normalizeDoi(b.doi()));}
    private boolean provided(JsonNode n){return n!=null&&!n.isNull()&&!(n.isTextual()&&(n.asText().isBlank()||n.asText().equals("Untitled reference")))&&!(n.isArray()&&n.isEmpty());}
    private CitationMetadata convert(JsonNode n){try{return json.treeToValue(n,CitationMetadata.class);}catch(Exception e){throw bad("Metadata could not be read.");}}
    private String write(Object n){try{return json.writeValueAsString(n);}catch(Exception e){throw new IllegalStateException(e);}}
    private String fingerprint(ReferenceEntry entry) {try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(write(List.of(metadata.values(entry),metadata.provenance(entry.getId()))).getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
    private ResponseStatusException bad(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
}
