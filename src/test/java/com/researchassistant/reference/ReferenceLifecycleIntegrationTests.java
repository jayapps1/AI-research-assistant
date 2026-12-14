package com.researchassistant.reference;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.reference.service.*;
import com.researchassistant.reference.dto.ReferenceDtos.*;
import com.researchassistant.reference.repository.*;
import com.researchassistant.project.service.*;
import com.researchassistant.project.dto.*;
import com.researchassistant.identity.dto.CreateUserRequest;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.identity.service.UserService;
import com.researchassistant.workspace.service.PersonalWorkspaceService;
import com.researchassistant.analysis.service.*;
import com.researchassistant.analysis.repository.ResearchReportRepository;
import com.researchassistant.rag.scope.*;
import com.researchassistant.retrieval.repository.DocumentRetrievalRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="})
@Transactional
class ReferenceLifecycleIntegrationTests {
    @Autowired UserService users; @Autowired UserRepository userRepository;
    @Autowired PersonalWorkspaceService workspaces; @Autowired ResearchProjectService projects;
    @Autowired ReferenceLibraryService library; @Autowired ProjectReferenceLifecycleService lifecycle;
    @Autowired ProjectReferenceRepository links; @Autowired ReferenceEntryRepository entries;
    @Autowired AnalysisWorkflowService reports; @Autowired ReportDocumentCompiler compiler;
    @Autowired ResearchReportRepository reportRepository;
    @Autowired RetrievalScopeService scopes; @Autowired DocumentRetrievalRepository retrieval;
    @Autowired ProjectReferenceRegistryService registry;
    @Autowired com.researchassistant.document.repository.DocumentRepository documents;
    @Autowired com.researchassistant.document.repository.DocumentVersionRepository versions;
    @Autowired com.researchassistant.reference.metadata.ReferenceIdentityService identities;
    @Autowired com.researchassistant.academic.quality.AcademicQualityService quality;
    @Autowired JdbcTemplate jdbc; @Autowired EntityManager entities;
    final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    User user; UUID workspace,a,b;
    @BeforeEach void setup() throws Exception {
        var u=users.createUser(new CreateUserRequest("references-"+UUID.randomUUID()+"@example.test","Password@123","References","Fixture","en"));
        user=userRepository.findById(u.id()).orElseThrow();workspace=workspaces.ensurePersonalWorkspace(user).getId();
        com.researchassistant.subscription.SubscriptionTestAccess.grantResearcher(jdbc, workspace);
        a=project("Reference isolation A");b=project("Reference isolation B");
    }
    UUID project(String title) throws Exception { return projects.createProject(workspace,user,json.readValue(json.writeValueAsString(Map.of("title",title)),CreateResearchProjectRequest.class)).id(); }
    ReferenceResponse ref(UUID project,String title,String doi,String author) throws Exception {
        Map<String,Object> payload=new LinkedHashMap<>();payload.put("type","REPORT");payload.put("title",title);payload.put("publicationYear",2024);
        payload.put("metadataStatus","PARTIAL");if(doi!=null)payload.put("doi",doi);
        if(author!=null)payload.put("authors",List.of(Map.of("familyName",author,"givenName","Ama","role","AUTHOR")));
        var created=library.create(project,user,json.readValue(json.writeValueAsString(payload),CreateReferenceRequest.class));
        // Lifecycle fixtures model stored canonical records whose DOI identity was already established.
        // Fresh unresolved DOI assignment is covered by ReferenceMetadataIntegrationTests.
        if(doi!=null){var stored=entries.findById(created.id()).orElseThrow();stored.setDoi(new ReferenceNormalizationService().normalizeDoi(doi));stored.setNormalizedDoi(stored.getDoi());entities.flush();}
        return library.get(created.projectReferenceId(),user);
    }
    @Test void countsListsTrashRestoreAndFreshProjectsStayIsolated() throws Exception {
        for(int i=0;i<9;i++)ref(a,"Distinct paper A "+i,null,"Author"+i);
        for(int i=0;i<3;i++)ref(b,"Distinct paper B "+i,null,"Other"+i);
        assertThat(library.counts(a,user).total()).isEqualTo(9);assertThat(library.counts(b,user).total()).isEqualTo(3);
        assertThat(library.list(b,user,null,null,null,null,null,null,PageRequest.of(0,100)).getContent()).allMatch(r->r.title().startsWith("Distinct paper B"));
        projects.trashProject(a,user);entities.flush();
        assertThat(jdbc.queryForObject("select count(*) from project_references where project_id=?",Long.class,a)).isEqualTo(9);
        assertThatThrownBy(()->library.counts(a,user)).hasMessageContaining("Restore");
        assertThat(library.counts(b,user).total()).isEqualTo(3);
        projects.restoreProject(a,user);entities.flush();assertThat(library.counts(a,user).total()).isEqualTo(9);
        UUID fresh=project("Fresh zero-reference project");assertThat(library.counts(fresh,user).total()).isZero();
    }
    @Test void doiGroupsAndMetadataConfidenceAreProjectScoped() throws Exception {
        ref(a,"Digitalisation in agriculture", "10.1016/J.JAFR.2024.101286","Choruma");
        ref(a,"Digitalisation in agriculture", " https://doi.org/10.1016/j.jafr.2024.101286 ","Choruma");
        ref(b,"Digitalisation in agriculture", "10.1016/j.jafr.2024.101286","Choruma");
        ref(a,"Methods for local system evaluation",null,"Mensah");ref(a,"Methods for local system evaluation",null,"Mensah");
        ref(a,"Workflow coordination research",null,null);ref(a,"Workflow coordination research",null,null);
        assertThat(library.duplicateGroups(a,user).groups()).extracting(DuplicateGroup::confidence)
                .containsExactlyInAnyOrder(DuplicateConfidence.EXACT,DuplicateConfidence.HIGH_CONFIDENCE,DuplicateConfidence.POSSIBLE);
        assertThat(library.duplicateGroups(b,user).groups()).isEmpty();
    }
    @Test void sharedCanonicalIdsCannotAmbiguouslyMutateAnotherProjectAndMetadataEditsAreLocal() throws Exception {
        var original=ref(a,"Shared bibliographic identity","10.1000/shared","Mensah");
        UUID other=UUID.randomUUID();entities.flush();
        jdbc.update("insert into project_references(id,project_id,reference_id,citation_key,status,added_by) values(?,?,?,'shared','ACTIVE',?)",other,b,original.id(),user.getId());entities.clear();
        assertThatThrownBy(()->library.update(original.id(),user,json.readValue("{\"title\":\"Ambiguous\"}",UpdateReferenceRequest.class))).hasMessageContaining("projectReferenceId");
        library.update(original.projectReferenceId(),user,json.readValue("{\"title\":\"Shared bibliographic identity: Corrected edition\"}",UpdateReferenceRequest.class));entities.flush();entities.clear();
        assertThat(library.get(other,user).title()).isEqualTo("Shared bibliographic identity");
        assertThat(library.get(original.projectReferenceId(),user).title()).isEqualTo("Shared bibliographic identity: Corrected edition");
    }
    UUID[] source(UUID project,int number) {
        UUID document=UUID.randomUUID(),version=UUID.randomUUID(),page=UUID.randomUUID(),chunk=UUID.randomUUID();
        jdbc.update("insert into documents(id,project_id,document_number,document_code,title,type,status,created_by) values(?,?,?,?,'Reference source','PDF','READY',?)",document,project,number,"DOC-00"+number,user.getId());
        jdbc.update("insert into document_versions(id,document_id,version_number,original_filename,storage_key,mime_type,file_size_bytes,checksum_sha256,status,uploaded_by,uploaded_at) values(?,?,1,'source.pdf',?,'application/pdf',8,?,'READY',?,now())",version,document,"fixture/"+version,"a".repeat(64),user.getId());
        jdbc.update("insert into document_pages(id,document_version_id,page_number,text_content,character_count,content_checksum_sha256) values(?,?,1,'Reference evidence',18,?)",page,version,"a".repeat(64));
        jdbc.update("insert into document_chunks(id,document_version_id,page_id,chunk_number,text_content,character_start,character_end,character_count,content_checksum_sha256,semantic_type) values(?,?,?,1,'Reference evidence',0,18,18,?,'BODY')",chunk,version,page,"a".repeat(64));
        jdbc.update("update documents set current_version_id=? where id=?",version,document);
        return new UUID[]{document,version,chunk};
    }
    @Test void mergeRepointsCitationsEvidenceAndOldTokensAndCompilesOneBibliographyEntry() throws Exception {
        var keep=ref(a,"Digitalisation in agriculture","10.1000/agriculture","Mensah");
        var redundant=ref(a,"Digitalisation in agriculture","http://dx.doi.org/10.1000/AGRICULTURE","Mensah");
        var report=reports.ensureReportInitialized(a,user);entities.flush();
        UUID section=jdbc.queryForObject("select s.id from research_report_sections s join research_report_chapters ch on ch.id=s.chapter_id where ch.report_id=? and s.type='BACKGROUND' limit 1",UUID.class,report.id());
        var source=source(a,1);
        for(var pair:List.of(keep,redundant)) {
            int ordinal=pair==keep?1:2;
            jdbc.update("insert into research_report_citations(id,section_id,document_id,document_version_id,chunk_id,document_code,citation_ordinal,supporting_text_snapshot,claim_text,reference_id,project_reference_id) values(?,?,?,?,?,'DOC-001',?,'Reference evidence','A traceable claim',?,?)",UUID.randomUUID(),section,source[0],source[1],source[2],ordinal,pair.id(),pair.projectReferenceId());
        }
        jdbc.update("insert into reference_source_links(id,reference_id,document_id,document_version_id,type) values(?,?,?,?,'FULL_TEXT')",UUID.randomUUID(),redundant.id(),source[0],source[1]);
        jdbc.update("update research_report_sections set content=?,plain_text=? where id=?","A supported claim [[citation:"+redundant.id()+"]].","A supported claim [[citation:"+redundant.id()+"]].",section);entities.clear();
        var result=lifecycle.merge(a,user,new MergeReferencesRequest(keep.projectReferenceId(),List.of(redundant.projectReferenceId()),true));
        assertThat(result.referencesMerged()).isOne();assertThat(result.citationUsagesRepointed()).isEqualTo(1);
        assertThat(library.counts(a,user).total()).isOne();
        assertThat(jdbc.queryForList("select project_reference_id from research_report_citations where section_id=?",UUID.class,section)).containsOnly(keep.projectReferenceId());
        assertThat(jdbc.queryForObject("select reference_id from reference_source_links where document_id=?",UUID.class,source[0])).isEqualTo(keep.id());
        assertThat(links.findByProjectIdAndAliasId(a,redundant.id())).isPresent();
        assertThat(links.findByProjectIdAndAliasId(b,redundant.id())).isEmpty();
        var compiled=compiler.compile(reportRepository.findById(report.id()).orElseThrow());
        assertThat(compiled.referenceCount()).isOne();assertThat(compiled.plainText()).doesNotContain("[[citation:").contains("Mensah");
        assertThat(library.get(keep.projectReferenceId(),user).metadataStatus().name()).isEqualTo("RESOLVED");
    }
    @Test void mergeRequiresConfirmationAndSameProjectAndUnusedArchiveCannotBreakBindings() throws Exception {
        var first=ref(a,"A duplicated source identity","10.1000/a","Mensah");var second=ref(a,"A duplicated source identity","10.1000/a","Mensah");
        var other=ref(b,"A duplicated source identity","10.1000/a","Mensah");
        assertThatThrownBy(()->lifecycle.merge(a,user,new MergeReferencesRequest(first.projectReferenceId(),List.of(second.projectReferenceId()),false))).hasMessageContaining("Confirm");
        assertThatThrownBy(()->lifecycle.merge(a,user,new MergeReferencesRequest(first.projectReferenceId(),List.of(other.projectReferenceId()),true))).hasMessageContaining("not in this project");
        var source=source(a,1);entities.flush();
        jdbc.update("insert into reference_source_links(id,reference_id,document_id,type) values(?,?,?,'FULL_TEXT')",UUID.randomUUID(),first.id(),source[0]);
        assertThatThrownBy(()->library.archive(first.projectReferenceId(),user)).hasMessageContaining("bindings");
        library.archive(second.projectReferenceId(),user);assertThat(library.counts(a,user).total()).isOne();
    }
    @Test void ragExcludesOtherProjectsAndTrashAndRetainsSelectedSourceRestrictions() throws Exception {
        entities.flush();var source=source(a,1);var other=source(b,1);
        assertThat(scopes.resolve(user,b,RetrievalScopeType.PROJECT_ALL_DOCUMENTS,Set.of()).authorizedDocumentIds()).containsExactly(other[0]);
        assertThatThrownBy(()->scopes.resolve(user,b,RetrievalScopeType.SELECTED_DOCUMENTS,Set.of(source[0]))).hasMessageContaining("not available");
        assertThat(retrieval.lexical(b,List.of(),"Reference",10)).allMatch(r->r.projectId().equals(b));
        projects.trashProject(a,user);entities.flush();
        assertThat(retrieval.lexical(a,List.of(),"Reference",10)).isEmpty();
        assertThatThrownBy(()->scopes.resolve(user,a,RetrievalScopeType.PROJECT_ALL_DOCUMENTS,Set.of())).hasMessageContaining("Restore");
        projects.restoreProject(a,user);entities.flush();
        assertThat(scopes.resolve(user,a,RetrievalScopeType.PROJECT_ALL_DOCUMENTS,Set.of()).authorizedDocumentIds()).containsExactly(source[0]);
    }
    @Test void mergeOfSharedMetadataPreservesTheOtherProjectAndScopeExclusions() throws Exception {
        var keep=ref(a,"A shared duplicate work","10.1000/shared-merge","Mensah");
        var redundant=ref(a,"A shared duplicate work","doi.org/10.1000/SHARED-MERGE","Mensah");entities.flush();
        UUID other=UUID.randomUUID();
        jdbc.update("insert into project_references(id,project_id,reference_id,citation_key,status,added_by) values(?,?,?,'shared','ACTIVE',?)",other,b,keep.id(),user.getId());entities.clear();
        library.setUsageScope(redundant.projectReferenceId(),user,false,false);entities.flush();
        lifecycle.merge(a,user,new MergeReferencesRequest(keep.projectReferenceId(),List.of(redundant.projectReferenceId()),true));
        var surviving=library.get(keep.projectReferenceId(),user);
        assertThat(surviving.id()).isNotEqualTo(keep.id());
        assertThat(surviving.availableForResearchAi()).isFalse();assertThat(surviving.availableForCitation()).isFalse();
        assertThat(library.get(other,user).id()).isEqualTo(keep.id());assertThat(library.get(other,user).availableForCitation()).isTrue();
        assertThat(library.counts(a,user).total()).isOne();assertThat(library.counts(b,user).total()).isOne();
    }
    @Test void unverifiedReplacementVersionCannotInheritCitationsOrEnterRag() throws Exception {
        var original=ref(a,"A stable bibliographic source identity",null,"Mensah");
        entities.flush();var source=source(a,1);
        jdbc.update("insert into reference_source_links(id,reference_id,document_id,document_version_id,type) values(?,?,?,?,'FULL_TEXT')",UUID.randomUUID(),original.id(),source[0],source[1]);
        identities.anchor(links.findById(original.projectReferenceId()).orElseThrow());
        UUID replacement=UUID.randomUUID(),page=UUID.randomUUID();
        jdbc.update("insert into document_versions(id,document_id,version_number,original_filename,storage_key,mime_type,file_size_bytes,checksum_sha256,status,uploaded_by,uploaded_at) values(?,?,2,'other.pdf',?,'application/pdf',8,?,'READY',?,now())",replacement,source[0],"fixture/"+replacement,"b".repeat(64),user.getId());
        jdbc.update("insert into document_pages(id,document_version_id,page_number,text_content,character_count,content_checksum_sha256) values(?,?,1,'Unrelated replacement evidence',30,?)",page,replacement,"b".repeat(64));
        jdbc.update("insert into document_chunks(id,document_version_id,page_id,chunk_number,text_content,character_start,character_end,character_count,content_checksum_sha256,semantic_type) values(?,?,?,1,'Unrelated replacement evidence',0,30,30,?,'BODY')",UUID.randomUUID(),replacement,page,"b".repeat(64));
        jdbc.update("update documents set current_version_id=? where id=?",replacement,source[0]);entities.clear();
        assertThat(scopes.resolve(user,a,RetrievalScopeType.PROJECT_ALL_DOCUMENTS,Set.of()).authorizedDocumentIds()).isEmpty();
        assertThat(retrieval.lexical(a,List.of(),"replacement",10)).isEmpty();
        assertThat(library.get(original.projectReferenceId(),user).researchStatus()).isEqualTo("IDENTITY_REVIEW_REQUIRED");
        assertThatThrownBy(()->registry.ensureForDocument(documents.findById(source[0]).orElseThrow(),versions.findById(replacement).orElseThrow(),user)).hasMessageContaining("SOURCE_VERSION_IDENTITY_REVIEW");
        assertThat(jdbc.queryForObject("select reference_id from reference_source_links where document_id=?",UUID.class,source[0])).isEqualTo(original.id());
        assertThat(jdbc.queryForObject("select title from reference_entries where id=?",String.class,original.id())).isEqualTo(original.title());
    }
    @Test void claimCannotUseAnotherReferencesSourceEvenInsideTheSameProject() throws Exception {
        var first=ref(a,"A bibliographic study of local access",null,"Mensah");
        var other=ref(a,"Marine biodiversity evaluation methods",null,"Jones");
        var report=reports.ensureReportInitialized(a,user);entities.flush();var source=source(a,1);
        UUID section=jdbc.queryForObject("select s.id from research_report_sections s join research_report_chapters ch on ch.id=s.chapter_id where ch.report_id=? and s.type='BACKGROUND' limit 1",UUID.class,report.id());
        jdbc.update("insert into reference_source_links(id,reference_id,document_id,document_version_id,type) values(?,?,?,?,'FULL_TEXT')",UUID.randomUUID(),first.id(),source[0],source[1]);
        jdbc.update("insert into research_report_citations(id,section_id,document_id,document_version_id,chunk_id,document_code,citation_ordinal,supporting_text_snapshot,claim_text,reference_id,project_reference_id) values(?,?,?,?,?,'DOC-001',1,'Reference evidence','Reference evidence',?,?)",UUID.randomUUID(),section,source[0],source[1],source[2],other.id(),other.projectReferenceId());
        assertThat(quality.validate(report.id(),user).findings()).anyMatch(i->i.code().equals("CITATION_SOURCE_IDENTITY_MISMATCH")&&i.severity().equals("ERROR"));
        assertThat(jdbc.queryForObject("select reference_id from research_report_citations where section_id=?",UUID.class,section)).isEqualTo(other.id());
    }
    @Test void staleWeakDocumentMetadataCannotReplaceTheKnownIdentityOfTheSameFileVersion() throws Exception {
        var original=ref(a,"Evaluation of community transport access",null,"Mensah");entities.flush();var source=source(a,1);
        jdbc.update("insert into reference_source_links(id,reference_id,document_id,document_version_id,type) values(?,?,?,?,'FULL_TEXT')",UUID.randomUUID(),original.id(),source[0],source[1]);
        jdbc.update("update documents set bibliographic_title='Available online 8 July 2024',authors='Mensah, Ama',publication_year=2024,bibliographic_metadata_source='DOCUMENT_TEXT' where id=?",source[0]);entities.clear();
        var document=documents.findById(source[0]).orElseThrow();
        var retained=registry.ensureForDocument(document,versions.findById(source[1]).orElseThrow(),user);
        assertThat(retained.getReference().getTitle()).isEqualTo(original.title());
        assertThat(document.getBibliographicTitle()).isEqualTo(original.title());
        assertThat(retained.getId()).isEqualTo(original.projectReferenceId());
    }
}
