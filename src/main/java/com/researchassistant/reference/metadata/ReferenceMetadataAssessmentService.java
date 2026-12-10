package com.researchassistant.reference.metadata;

import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.repository.ReferenceAuthorRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class ReferenceMetadataAssessmentService {
    private final JdbcTemplate jdbc;
    private final com.researchassistant.reference.repository.ReferenceEntryRepository entries;
    private final ReferenceAuthorRepository authors;
    private final com.researchassistant.document.repository.DocumentRepository documents;
    public ReferenceMetadataAssessmentService(JdbcTemplate jdbc,ReferenceAuthorRepository authors,com.researchassistant.document.repository.DocumentRepository documents,com.researchassistant.reference.repository.ReferenceEntryRepository entries){this.jdbc=jdbc;this.authors=authors;this.documents=documents;this.entries=entries;}
    @org.springframework.beans.factory.annotation.Autowired @org.springframework.context.annotation.Lazy
    private com.researchassistant.document.metadata.BibliographicMetadataExtractionService extraction;
    private final Map<UUID,CitationMetadata> localIdentities=new java.util.concurrent.ConcurrentHashMap<>();
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.document.repository.DocumentVersionRepository versions;
    @org.springframework.transaction.annotation.Transactional(readOnly=true)
    public ReferenceMetadataQuality.Assessment assess(ProjectReference link) {
        var base=assess(link.getReference());var origins=provenance(link.getReference().getId());
        boolean doiIdentity=java.util.stream.Stream.of(origins.get("title"),origins.get("authors"),origins.get("year"),link.getReference().getMetadataSource()).filter(Objects::nonNull).anyMatch(v->v.startsWith("DOI")||v.contains("CROSSREF")||v.contains("DATACITE"));
        if(!doiIdentity||extraction==null)return base;
        for(UUID id:jdbc.queryForList("select distinct coalesce(l.document_version_id,d.current_version_id) from reference_source_links l join documents d on d.id=l.document_id where l.reference_id=? and d.project_id=? and coalesce(l.document_version_id,d.current_version_id) is not null",UUID.class,link.getReference().getId(),link.getProject().getId())) {
            var version=versions.findById(id).orElseThrow();
            if(localIdentities.size()>200)localIdentities.clear();
            var identity=localIdentities.computeIfAbsent(version.getId(),v->CitationMetadata.from(extraction.extractLocalOnly(version)));
            var match=BibliographicIdentity.compare(identity,values(link.getReference()));
            if(match!=BibliographicIdentity.Match.MATCH) {
                var issues=new ArrayList<>(base.issues());issues.add(new ReferenceMetadataQuality.Issue("doi",match==BibliographicIdentity.Match.MISMATCH?"DOI_IDENTITY_MISMATCH":"DOI_IDENTITY_REVIEW",match==BibliographicIdentity.Match.MISMATCH?"DOI metadata describes a different work from the linked source. Review the source identity.":"The linked source identity could not be confirmed against DOI metadata.",match==BibliographicIdentity.Match.MISMATCH?"INVALID":"REVIEW"));
                return new ReferenceMetadataQuality.Assessment(match==BibliographicIdentity.Match.MISMATCH?ReferenceMetadataStatus.INVALID:ReferenceMetadataStatus.NEEDS_REVIEW,false,List.copyOf(issues));
            }
        }
        return base;
    }
    public CitationMetadata values(ReferenceEntry entry){return CitationMetadata.from(entry,authors.findAllByReferenceIdOrderByDisplayOrderAsc(entry.getId()));}
    public Map<String,String> provenance(UUID referenceId) {
        var values=new LinkedHashMap<String,String>();
        jdbc.query("select field_name,source from reference_metadata_fields where reference_id=? order by field_name",rs->{values.put(rs.getString(1),rs.getString(2));},referenceId);
        return values;
    }
    public void seed(ReferenceEntry entry) {seed(entry,false);}
    public void seedExtracted(ReferenceEntry entry) {seed(entry,true);}
    private void seed(ReferenceEntry entry,boolean extracted) {
        String source=entry.getMetadataSource();
        if(source==null)source=entry.getOrigin()==com.researchassistant.common.enums.ContentOrigin.USER?"USER_CONFIRMED":"PDF_EXTRACTION";
        // An aggregate provider label cannot establish which fields that provider supplied.
        if(extracted&&ReferenceMetadataQuality.rank(source)>=80&&!source.startsWith("USER_CONFIRMED"))source="UNVERIFIED:"+source;
        var mapper=new com.fasterxml.jackson.databind.ObjectMapper();var current=mapper.valueToTree(values(entry));
        for(String field:List.of("type","title","authors","year","containerTitle","publisher","volume","issue","pages","doi","url"))
            jdbc.update("insert into reference_metadata_fields(reference_id,field_name,source,value_json) values(?,?,?,?) on conflict(reference_id,field_name) do update set value_json=coalesce(reference_metadata_fields.value_json,excluded.value_json)",entry.getId(),field,source,current.get(field).toString());
    }
    public ReferenceMetadataQuality.Assessment assess(ReferenceEntry entry) {
        if("IDENTITY_REVIEW_REQUIRED".equals(entry.getMetadataReviewStatus()))return new ReferenceMetadataQuality.Assessment(ReferenceMetadataStatus.NEEDS_REVIEW,false,List.of(new ReferenceMetadataQuality.Issue("identity","IDENTITY_REVIEW_REQUIRED","Automatic lookup could not establish an unambiguous bibliographic identity. Review the candidate before final citation.","REVIEW")));
        String source=entry.getMetadataSource();
        if(source==null&&entry.getOrigin()==com.researchassistant.common.enums.ContentOrigin.USER)source="USER_CONFIRMED";
        return ReferenceMetadataQuality.assess(values(entry),source,entry.getMetadataConfidence()==null?0:entry.getMetadataConfidence(),provenance(entry.getId()));
    }
    public ReferenceMetadataStatus documentCitationStatus(com.researchassistant.document.entity.Document document) {
        var references=jdbc.queryForList("select distinct p.reference_id from project_references p join reference_source_links l on l.reference_id=p.reference_id where l.document_id=? and p.project_id=? and p.status='ACTIVE'",UUID.class,document.getId(),document.getProject().getId());
        if(!references.isEmpty())return entries.findById(references.getFirst()).map(this::assess).map(ReferenceMetadataQuality.Assessment::status).orElse(ReferenceMetadataStatus.INCOMPLETE);
        return ReferenceMetadataQuality.assess(new CitationMetadata(null,document.getBibliographicTitle(),CitationMetadata.parseAuthors(document.getAuthors()),document.getPublicationYear(),document.getJournal(),document.getPublisher(),document.getVolume(),document.getIssue(),document.getPages(),document.getDoi(),document.getUrl()),document.getBibliographicMetadataSource(),0,Map.of()).status();
    }
    public void record(UUID referenceId,Collection<String> fields,String source,UUID userId) {
        String verification=source.startsWith("DOI:")||source.startsWith("VERIFIED:")?"VERIFIED":source.contains("USER_CONFIRMED")?"USER_CONFIRMED":"UNVERIFIED";
        for(String field:fields)jdbc.update("""
                insert into reference_metadata_fields(reference_id,field_name,source,confirmed_by,verification_state,confidence) values(?,?,?,?,?,?)
                on conflict(reference_id,field_name) do update set source=excluded.source,confirmed_by=excluded.confirmed_by,verification_state=excluded.verification_state,confidence=excluded.confidence,updated_at=now()
                """,referenceId,field,source,userId,verification,verification.equals("VERIFIED")?1d:verification.equals("USER_CONFIRMED")?.95:.7);
    }
    public void synchronizeDocuments(ProjectReference link) {
        var value=values(link.getReference());var assessment=assess(link.getReference());
        for(UUID id:jdbc.queryForList("select distinct d.id from reference_source_links l join documents d on d.id=l.document_id where l.reference_id=? and d.project_id=?",UUID.class,link.getReference().getId(),link.getProject().getId())) {
            var d=documents.findById(id).orElseThrow();
            if(!currentVersionBound(d))continue;
            d.setBibliographicTitle(value.title());d.setAuthors(value.authors().stream().map(a->a.literalName()!=null?a.literalName():Objects.toString(a.familyName(),"")+", "+Objects.toString(a.givenName(),"")).collect(java.util.stream.Collectors.joining("; ")));
            d.setPublicationYear(value.year());d.setJournal(value.type()==ReferenceType.CONFERENCE_PAPER?null:value.containerTitle());d.setConference(value.type()==ReferenceType.CONFERENCE_PAPER?value.containerTitle():null);d.setPublisher(value.publisher());d.setVolume(value.volume());d.setIssue(value.issue());
            d.setPages(value.pages());d.setDoi(value.doi());d.setUrl(value.url());d.setSourceType(value.type()==null?null:value.type().name());
            d.setBibliographicMetadataStatus(assessment.status());d.setBibliographicMetadataSource(link.getReference().getMetadataSource());d.setBibliographicMetadataConfidence(link.getReference().getMetadataConfidence());
        }
    }
    public String researchStatus(ProjectReference pr) {
        var rows=jdbc.queryForList("""
                select d.status,exists(select 1 from document_chunks c where c.document_version_id=d.current_version_id and length(trim(c.text_content))>0) as readable,
                  (not exists(select 1 from reference_source_links v where v.document_id=d.id and v.document_version_id is not null)
                   or exists(select 1 from reference_source_links v where v.document_id=d.id and v.document_version_id=d.current_version_id)) as identity_bound
                from reference_source_links l join documents d on d.id=l.document_id where l.reference_id=? and d.project_id=?
                """,pr.getReference().getId(),pr.getProject().getId());
        if(rows.isEmpty())return "METADATA_ONLY";
        if(rows.stream().anyMatch(r->"READY".equals(r.get("status"))&&Boolean.TRUE.equals(r.get("readable"))&&Boolean.TRUE.equals(r.get("identity_bound"))))return "READY_FOR_RESEARCH";
        if(rows.stream().anyMatch(r->Boolean.FALSE.equals(r.get("identity_bound"))))return "IDENTITY_REVIEW_REQUIRED";
        if(rows.stream().anyMatch(r->Set.of("UPLOADING","PROCESSING").contains(r.get("status"))))return "PROCESSING";
        if(rows.stream().allMatch(r->"ARCHIVED".equals(r.get("status"))))return "REJECTED";
        return "UNREADABLE";
    }
    private boolean currentVersionBound(com.researchassistant.document.entity.Document d){return Boolean.TRUE.equals(jdbc.queryForObject("select not exists(select 1 from reference_source_links l where l.document_id=? and l.document_version_id is not null) or exists(select 1 from reference_source_links l where l.document_id=? and l.document_version_id=?)",Boolean.class,d.getId(),d.getId(),d.getCurrentVersion()==null?null:d.getCurrentVersion().getId()));}
}
