package com.researchassistant.reference.metadata;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.reference.entity.ProjectReference;
import com.researchassistant.document.repository.DocumentRepository;
import com.researchassistant.document.metadata.BibliographicMetadataExtractionService;
import com.researchassistant.academic.context.AcademicContextService;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.*;
/** Immutable project-local identity anchor; bibliographic repair cannot silently replace the cited work. */
@Service
public class ReferenceIdentityService {
 private final JdbcTemplate jdbc;private final ReferenceMetadataAssessmentService metadata;private final DocumentRepository documents;
 @org.springframework.beans.factory.annotation.Autowired @org.springframework.context.annotation.Lazy private BibliographicMetadataExtractionService extraction;
 private final ObjectMapper json=new ObjectMapper();
 @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.document.repository.DocumentVersionRepository versions;
 public ReferenceIdentityService(JdbcTemplate jdbc,ReferenceMetadataAssessmentService metadata,DocumentRepository documents){this.jdbc=jdbc;this.metadata=metadata;this.documents=documents;}
 @Transactional public BibliographicIdentity.Match protect(ProjectReference link,CitationMetadata proposed){var current=anchor(link);var match=current==null?BibliographicIdentity.Match.UNCERTAIN:BibliographicIdentity.compare(current,proposed);if(match==BibliographicIdentity.Match.MISMATCH)throw new com.researchassistant.common.error.CodedApiException(HttpStatus.UNPROCESSABLE_ENTITY,"REFERENCE_IDENTITY_MISMATCH","REFERENCE_IDENTITY_MISMATCH: Metadata belongs to a different work. Current identity: "+shortTitle(current.title())+". Proposed identity: "+shortTitle(proposed.title())+". Existing citations and source identity were preserved.");return match;}
 @Transactional public CitationMetadata anchor(ProjectReference link){var saved=jdbc.queryForList("select identity_json from project_reference_identities where project_reference_id=? and project_id=?",String.class,link.getId(),link.getProject().getId());if(!saved.isEmpty())try{return json.readValue(saved.getFirst(),CitationMetadata.class);}catch(Exception e){throw new IllegalStateException("Stored reference identity is invalid",e);}
  CitationMetadata identity=null;var ids=jdbc.queryForList("select distinct d.id from reference_source_links l join documents d on d.id=l.document_id where l.reference_id=? and d.project_id=? order by d.id",UUID.class,link.getReference().getId(),link.getProject().getId());
  for(UUID version:jdbc.queryForList("select distinct l.document_version_id from reference_source_links l join documents d on d.id=l.document_id where l.reference_id=? and d.project_id=? and l.document_version_id is not null order by l.document_version_id",UUID.class,link.getReference().getId(),link.getProject().getId())){var original=versions.findById(version).orElseThrow();var local=CitationMetadata.from(extraction.extractLocalOnly(original));if(strong(local)){identity=local;break;}}
  if(identity==null&&metadata.assess(link.getReference()).citationReady())identity=metadata.values(link.getReference());
  if(identity!=null&&strong(identity))try{String raw=json.writeValueAsString(identity),sources=json.writeValueAsString(ids);jdbc.update("insert into project_reference_identities(project_reference_id,project_id,identity_json,source_document_ids,fingerprint) values(?,?,?,?,?) on conflict do nothing",link.getId(),link.getProject().getId(),raw,sources,AcademicContextService.hash(raw+sources));}catch(Exception e){throw new IllegalStateException("Could not preserve reference identity",e);}
  return identity;
 }
 public BibliographicIdentity.Match matchVersion(ProjectReference link,com.researchassistant.document.entity.DocumentVersion version){var original=anchor(link);return original==null?BibliographicIdentity.Match.UNCERTAIN:BibliographicIdentity.compare(original,CitationMetadata.from(extraction.extractLocalOnly(version)));}
 private boolean strong(CitationMetadata v){return BibliographicIdentity.tokens(v.title()).size()>=3&&!v.authors().isEmpty()&&ReferenceMetadataQuality.assess(v,"USER_CONFIRMED",1,Map.of()).citationReady();}
 private String shortTitle(String value){String s=Objects.toString(value,"Unknown").replaceAll("[\\r\\n]+"," ");return s.substring(0,Math.min(s.length(),180));}
}
