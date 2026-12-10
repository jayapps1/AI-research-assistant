package com.researchassistant.reference.metadata;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.reference.entity.ProjectReference;
import com.researchassistant.document.entity.DocumentVersion;
import com.researchassistant.document.metadata.DoiCandidate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

/** Evidence and user decisions are project-local, including when a shared canonical record is copied. */
@Service
public class ReferenceMetadataHistory {
    private final JdbcTemplate jdbc;
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.reference.repository.ReferenceAuthorRepository authors;
    private final ObjectMapper json=new ObjectMapper();
    public ReferenceMetadataHistory(JdbcTemplate jdbc){this.jdbc=jdbc;}
    public boolean rejected(ProjectReference link,String doi){
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from reference_doi_candidates where project_reference_id=? and doi=? and status in ('USER_REMOVED','REJECTED_CANDIDATE','DOI_IDENTITY_MISMATCH'))",Boolean.class,link.getId(),ReferenceMetadataQuality.normalizeDoi(doi)));
    }
    public void candidate(ProjectReference link,DocumentVersion version,DoiCandidate c,String status,String provider,String reason){
        if(!ReferenceMetadataQuality.normalizeDoi(c.doi()).matches("10\\.\\d{4,9}/\\S+"))status="DOI_INVALID";
        jdbc.update("insert into reference_doi_candidates(id,project_id,project_reference_id,document_version_id,doi,location,page_number,line_number,confidence,status,provider,reason) values (?,?,?,?,?,?,?,?,?,?,?,?)",UUID.randomUUID(),link!=null?link.getProject().getId():version.getDocument().getProject().getId(),link==null?null:link.getId(),version==null?null:version.getId(),c.doi(),c.location().name(),c.page(),c.line(),c.confidence(),status,providerName(provider),reason);
    }
    public boolean userRejected(DocumentVersion version,String doi){
        return doi!=null&&Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from reference_doi_candidates c join reference_source_links l on l.reference_id=(select p.reference_id from project_references p where p.id=c.project_reference_id) where l.document_id=? and c.project_id=? and c.doi=? and c.status='USER_REMOVED')",Boolean.class,version.getDocument().getId(),version.getDocument().getProject().getId(),ReferenceMetadataQuality.normalizeDoi(doi)));
    }
    public void reject(ProjectReference link,String doi,UUID actor,String reason){
        if(doi==null||doi.isBlank()){
            for(String pending:jdbc.queryForList("select distinct doi from reference_doi_candidates where project_reference_id=? and status in ('DOI_PENDING','DOI_IDENTITY_MISMATCH')",String.class,link.getId()))reject(link,pending,actor,reason);
            return;
        }
        candidate(link,null,new DoiCandidate(ReferenceMetadataQuality.normalizeDoi(doi),DoiCandidate.Location.UNKNOWN,0,0,0,false),"USER_REMOVED",null,reason);
    }
    public CitationMetadata values(ProjectReference link){return CitationMetadata.from(link.getReference(),authors.findAllByReferenceIdOrderByDisplayOrderAsc(link.getReference().getId()));}
    public void observation(ProjectReference link,String field,Object value,String source,double confidence){
        var existing=jdbc.queryForList("select source from reference_metadata_fields where reference_id=? and field_name=?",String.class,link.getReference().getId(),field);
        if(existing.stream().anyMatch(v->ReferenceMetadataQuality.rank(v)>=80))return;
        String state=source.startsWith("DOI:")||source.startsWith("VERIFIED:")?"VERIFIED":"UNVERIFIED";
        jdbc.update("insert into reference_metadata_fields(reference_id,field_name,source,value_json,confidence,verification_state) values (?,?,?,?,?,?) on conflict(reference_id,field_name) do update set source=excluded.source,value_json=excluded.value_json,confidence=excluded.confidence,verification_state=excluded.verification_state,updated_at=now() where reference_metadata_fields.confirmed_by is null and reference_metadata_fields.verification_state<>'VERIFIED'",link.getReference().getId(),field,source,write(value),confidence,state);
    }
    public void correction(ProjectReference link,UUID actor,String field,Object before,Object after,String source,String reason,CitationMetadata identity){
        String state=source.startsWith("DOI:")||source.startsWith("VERIFIED:")?"VERIFIED":source.startsWith("USER_CONFIRMED")?"USER_CONFIRMED":"UNVERIFIED";
        jdbc.update("insert into reference_metadata_corrections(id,project_id,project_reference_id,actor_id,field_name,old_value,new_value,source,reason,candidate_identity,user_confirmed,provider) values (?,?,?,?,?,?,?,?,?,?,true,?)",UUID.randomUUID(),link.getProject().getId(),link.getId(),actor,field,write(before),write(after),source,reason,write(identity),providerName(source));
        jdbc.update("update reference_metadata_fields set value_json=?,confidence=?,verification_state=? where reference_id=? and field_name=?",write(after),state.equals("VERIFIED")?1d:.9,state,link.getReference().getId(),field);
    }
    public String doiStatus(ProjectReference link){
        var doi=link.getReference().getDoi();
        if(doi!=null&&!doi.isBlank()){
            if(!ReferenceMetadataQuality.normalizeDoi(doi).matches("10\\.\\d{4,9}/\\S+"))return "DOI_INVALID";
            var rows=jdbc.queryForList("select verification_state from reference_metadata_fields where reference_id=? and field_name='doi'",String.class,link.getReference().getId());
            return rows.contains("VERIFIED")?"DOI_VERIFIED":"DOI_PENDING";
        }
        var states=jdbc.queryForList("select status from (select distinct on (doi) status,created_at from reference_doi_candidates where project_reference_id=? order by doi,created_at desc) latest order by created_at desc",String.class,link.getId());
        var fieldSources=jdbc.queryForList("select source from reference_metadata_fields where reference_id=? and field_name='doi'",String.class,link.getReference().getId());
        if(fieldSources.stream().anyMatch(v->v.contains("USER_REMOVED")))return "NO_DOI";
        if(states.isEmpty())return "DOI_UNKNOWN";
        if(states.contains("DOI_PENDING"))return "DOI_PENDING";
        if(states.contains("DOI_IDENTITY_MISMATCH"))return "DOI_IDENTITY_MISMATCH";
        if(states.contains("DOI_INVALID"))return "DOI_INVALID";
        return states.contains("USER_REMOVED")?"NO_DOI":"DOI_UNKNOWN";
    }
    public Map<String,Object> review(ProjectReference link){
        var current=json.valueToTree(CitationMetadata.from(link.getReference(),authors.findAllByReferenceIdOrderByDisplayOrderAsc(link.getReference().getId())));
        var fields=jdbc.queryForList("select field_name,source,value_json,confidence,verification_state,confirmed_by,updated_at from reference_metadata_fields where reference_id=? order by field_name",link.getReference().getId());
        for(var field:fields){field.put("current_value",json.convertValue(current.get((String)field.get("field_name")),Object.class));field.put("user_confirmed",field.get("confirmed_by")!=null);}
        return Map.of("doiStatus",doiStatus(link),"fields",fields,
            "candidates",jdbc.queryForList("select doi,location,page_number,line_number,confidence,status,provider,reason,created_at from reference_doi_candidates where project_id=? and (project_reference_id=? or document_version_id in (select l.document_version_id from reference_source_links l where l.reference_id=?)) order by created_at desc limit 100",link.getProject().getId(),link.getId(),link.getReference().getId()),
            "corrections",jdbc.queryForList("select field_name,old_value,new_value,source,reason,user_confirmed,provider,actor_id,created_at from reference_metadata_corrections where project_reference_id=? order by created_at desc limit 100",link.getId()));
    }
    private String providerName(String source){
        if(source==null)return null;
        String name=source.replaceFirst("^(?:DOI|VERIFIED|RESOLVED):","");
        return Set.of("CROSSREF","DATACITE","OPENALEX","PUBLISHER").contains(name.toUpperCase(Locale.ROOT))?name:null;
    }
    private String write(Object v){try{return json.writeValueAsString(v);}catch(Exception e){throw new IllegalStateException(e);}}
}
