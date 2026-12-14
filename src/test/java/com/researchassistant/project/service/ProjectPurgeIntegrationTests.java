package com.researchassistant.project.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.dto.AnalysisDtos.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.service.*;
import com.researchassistant.identity.dto.CreateUserRequest;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.identity.service.UserService;
import com.researchassistant.project.dto.*;
import com.researchassistant.project.entity.*;
import com.researchassistant.common.storage.ObjectStorageService;
import com.researchassistant.document.storage.DocumentStorageService;
import com.researchassistant.workspace.service.PersonalWorkspaceService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.io.ByteArrayInputStream;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="})
class ProjectPurgeIntegrationTests {
    @Autowired UserService users;
    @Autowired UserRepository userRepository;
    @Autowired PersonalWorkspaceService workspaces;
    @Autowired ResearchProjectService projects;
    @Autowired ProjectPurgeService purge;
    @Autowired AnalysisWorkflowService reports;
    @Autowired ProjectStorageCleanupService cleanup;
    @Autowired DocumentStorageService documentFiles;
    @Autowired ObjectStorageService objectFiles;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entities;
    @Autowired PlatformTransactionManager transactions;
    @Autowired ProjectGapService gaps;
    private final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    record Fixture(User user,UUID workspace,UUID project,UUID report,UUID section) {}

    Fixture fixture() {
        var created=users.createUser(new CreateUserRequest("purge-"+UUID.randomUUID()+"@example.test","Password@123","Purge","Fixture","en"));
        var user=userRepository.findById(created.id()).orElseThrow();var workspace=workspaces.ensurePersonalWorkspace(user);
        com.researchassistant.subscription.SubscriptionTestAccess.grantResearcher(jdbc, workspace.getId());
        try {
            var request=json.readValue("{\"title\":\"Disposable purge acceptance\",\"workspaceType\":\"ACADEMIC_PROJECT\",\"projectType\":\"SOFTWARE_SYSTEM_DEVELOPMENT\",\"projectBrief\":{\"developmentType\":\"WEB_APPLICATION\",\"projectContext\":\"Ghana\"}}",CreateResearchProjectRequest.class);
            var project=projects.createProject(workspace.getId(),user,request);var report=reports.ensureReportInitialized(project.id(),user);
            entities.flush();
            UUID section=jdbc.queryForObject("select s.id from research_report_sections s join research_report_chapters c on c.id=s.chapter_id where c.report_id=? order by s.display_order limit 1",UUID.class,report.id());
            return new Fixture(user,workspace.getId(),project.id(),report.id(),section);
        }catch(Exception e){throw new IllegalStateException(e);}
    }
    long count(String table,String column,Object value){return jdbc.queryForObject("select count(*) from "+table+" where "+column+"=?",Long.class,value);}

    @Autowired ProjectPurgeGraph graph;

    @Test void everyDirectProjectForeignKeyHasAnAuditedPolicy() {
        var direct=jdbc.queryForList("select child.relname from pg_constraint c join pg_class child on child.oid=c.conrelid where c.contype='f' and c.confrelid='public.research_projects'::regclass",String.class);
        for(String table:direct) assertThat(graph.ownershipOf(table)).as(table).isNotEqualTo(ProjectPurgeGraph.Ownership.EXTERNAL);
        assertThat(graph.ownershipOf("project_brief_development_types")).isEqualTo(ProjectPurgeGraph.Ownership.PROJECT_OWNED);
        assertThat(graph.ownershipOf("workspace_creation_drafts")).isEqualTo(ProjectPurgeGraph.Ownership.EXTERNAL);
        jdbc.query("select child.relname,parent.relname from pg_constraint c join pg_class child on child.oid=c.conrelid join pg_class parent on parent.oid=c.confrelid join pg_namespace n on n.oid=child.relnamespace where c.contype='f' and n.nspname='public'", rs -> {
            if(graph.ownershipOf(rs.getString(2))==ProjectPurgeGraph.Ownership.PROJECT_OWNED)
                assertThat(graph.ownershipOf(rs.getString(1))).as("Incoming policy for %s -> %s",rs.getString(1),rs.getString(2)).isNotEqualTo(ProjectPurgeGraph.Ownership.EXTERNAL);
        });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints={0,1,2})
    void committedPurgeRemovesDevelopmentTypesAndCustomFieldsButPreservesUserDraft(int typeCount) {
        var tx=new TransactionTemplate(transactions);
        Fixture f=tx.execute(status->fixture());
        UUID draft=UUID.randomUUID();
        try {
            tx.executeWithoutResult(status->{
                jdbc.update("delete from project_brief_development_types where project_id=?",f.project());
                for(String type:List.of("WEB_APPLICATION","MOBILE_APPLICATION").subList(0,typeCount))
                    jdbc.update("insert into project_brief_development_types(project_id,development_type) values (?,?)",f.project(),type);
                jdbc.update("insert into project_brief_items(project_id,display_order,category,item_value,detail_label) values (?,0,'CUSTOM','Fixture value','Fixture custom field')",f.project());
                jdbc.update("insert into workspace_creation_drafts(id,user_id,title) values (?,?,'Unsubmitted user draft')",draft,f.user().getId());
                UUID notification=UUID.randomUUID();
                jdbc.update("insert into notifications(id,recipient_id,project_id,type,title,message,priority) values (?,?,?,'PROJECT_UPDATE','Fixture','Fixture','NORMAL')",notification,f.user().getId(),f.project());
                jdbc.update("insert into notification_deliveries(id,notification_id,channel,status) values (?,?,'EMAIL','PENDING')",UUID.randomUUID(),notification);
                projects.trashProject(f.project(),f.user());
            });
            if(typeCount==0) jdbc.update("update research_projects set brief_development_type=null where id=?",f.project());
            assertThat(count("project_brief_development_types","project_id",f.project())).isEqualTo(typeCount);
            var result=purge.purge(f.project(),f.user(),"DELETE");
            assertThat(result.tableCounts().get("project_brief_development_types")).isEqualTo((long)typeCount);
            assertThat(count("project_brief_development_types","project_id",f.project())).isZero();
            assertThat(count("project_brief_items","project_id",f.project())).isZero();
            assertThat(count("research_projects","id",f.project())).isZero();
            assertThat(count("workspace_creation_drafts","id",draft)).isOne();
            assertThat(result.tableCounts().get("notifications")).isEqualTo(1L);
            assertThat(result.tableCounts().get("notification_deliveries")).isEqualTo(1L);
        } finally {
            jdbc.update("delete from workspace_creation_drafts where id=?",draft);
            if(count("research_projects","id",f.project())>0){projects.trashProject(f.project(),f.user());purge.purge(f.project(),f.user(),"DELETE");}
        }
    }

    @Test void storageFailureRemainsDurableAndRetryableWithoutEscapingItsStorageRoot() {
        UUID id=UUID.randomUUID(),deletedProject=UUID.randomUUID();
        try {
            jdbc.update("insert into project_storage_cleanup(id,deleted_project_id,storage_key,storage_backend,provider) values (?,?,?,'DATASET','LOCAL')",id,deletedProject,"../outside-"+id);
            cleanup.process(deletedProject);
            var row=jdbc.queryForMap("select attempts,completed_at,last_error_code,next_attempt_at>now() as deferred from project_storage_cleanup where id=?",id);
            assertThat(row.get("attempts")).isEqualTo(1);
            assertThat(row.get("completed_at")).isNull();
            assertThat(row.get("last_error_code")).isEqualTo("PROJECT_PURGE_STORAGE_FAILURE");
            assertThat(row.get("deferred")).isEqualTo(true);
            cleanup.process(deletedProject);
            assertThat(jdbc.queryForObject("select attempts from project_storage_cleanup where id=?",Integer.class,id)).isEqualTo(1);
        } finally { jdbc.update("delete from project_storage_cleanup where id=?",id); }
    }

    @Test @Transactional void confirmedDocumentTypePersistsIndependentlyOfSoftwareProjectType() {
        var f=fixture();
        reports.updateReportSettings(f.report(),f.user(),new UpdateReportSettingsRequest(null,null,null,ResearchReportType.PROJECT_PROPOSAL));
        entities.flush(); entities.clear();
        assertThat(jdbc.queryForObject("select type from research_reports where id=?",String.class,f.report())).isEqualTo("PROJECT_PROPOSAL");
        assertThat(jdbc.queryForObject("select document_type_confirmed from research_reports where id=?",Boolean.class,f.report())).isTrue();
        reports.updateReportSettings(f.report(),f.user(),new UpdateReportSettingsRequest(null,null,null,ResearchReportType.FINAL_PROJECT_REPORT));
        entities.flush(); entities.clear();
        assertThat(jdbc.queryForObject("select type from research_reports where id=?",String.class,f.report())).isEqualTo("FINAL_PROJECT_REPORT");
        assertThat(count("research_projects","id",f.project())).isOne();
    }

    @Test @Transactional void approvedGapRemainsAuthoritativeAndCannotBeSilentlyRegenerated() {
        var f=fixture();
        jdbc.update("insert into project_gaps(project_id,candidate_text,approved_text,status,confidence,confidence_reason) values (?,'Candidate','Approved bounded user gap','ACCEPTED','LOW','Needs more source coverage')", f.project());
        assertThat(gaps.context(f.project())).contains("APPROVED PROJECT GAP", "Approved bounded user gap");
        assertThatThrownBy(()->gaps.generate(f.project(),f.user(),new ProjectGapService.GenerateGapRequest(f.report(),null,null,null)))
                .hasMessageContaining("accepted gap");
        assertThat(jdbc.queryForObject("select approved_text from project_gaps where project_id=?",String.class,f.project())).isEqualTo("Approved bounded user gap");
    }

    @Test @Transactional void activeAndArchivedProjectsCannotBePurged() {
        var f=fixture();
        assertThatThrownBy(()->purge.purge(f.project(),f.user(),"DELETE")).hasMessageContaining("Only trashed");
        assertThat(count("research_projects","id",f.project())).isOne();
        projects.archiveProject(f.project(),f.user());
        assertThatThrownBy(()->purge.purge(f.project(),f.user(),"DELETE")).hasMessageContaining("Only trashed");
    }
    @Test @Transactional void confirmationAndAdminAuthorizationRemainRequired() {
        var f=fixture();projects.trashProject(f.project(),f.user());entities.flush();
        assertThatThrownBy(()->purge.purge(f.project(),f.user(),"wrong")).hasMessageContaining("confirmation");
        assertThat(count("research_projects","id",f.project())).isOne();
    }

    @Test void committedPurgeDeletesFullGraphAndFilesPreservesSharedReferencesUsersWorkspaceAndAudit() {
        var tx=new TransactionTemplate(transactions);
        Fixture f=tx.execute(status->fixture());
        String checksum="a".repeat(64);List<UUID> chunks=new ArrayList<>();List<String> files=new ArrayList<>();
        UUID sharedReference=UUID.randomUUID(),sharedStorage=UUID.randomUUID();String sharedKey="purge-fixtures/"+UUID.randomUUID()+"/shared.txt";
        UUID[] otherProject={null};UUID[] freshProject={null};List<UUID> exclusiveReferences=new ArrayList<>();UUID[] firstVersion={null};UUID queryId=UUID.randomUUID();
        try {
            tx.executeWithoutResult(status->{
                UUID firstDocument=null;
                for(int i=1;i<=4;i++) {
                    UUID document=UUID.randomUUID();if(firstDocument==null)firstDocument=document;
                    jdbc.update("insert into documents(id,project_id,document_number,document_code,title,type,status,created_by) values (?,?,?,?,'Fixture source','PDF','READY',?)",document,f.project(),i,"DOC-00"+i,f.user().getId());
                    for(int v=1;v<=2;v++) {
                        UUID version=UUID.randomUUID(),storage=UUID.randomUUID();String key="projects/"+f.project()+"/purge-test/"+version+".pdf";
                        if(firstVersion[0]==null)firstVersion[0]=version;
                        documentFiles.store(key,new ByteArrayInputStream("fixture document".getBytes()));files.add(key);
                        jdbc.update("insert into storage_objects(id,owner_user_id,workspace_id,project_id,provider,category,storage_key,stored_filename,status) values (?,?,?,?,'LOCAL','RESEARCH_DOCUMENT',?,'fixture.pdf','AVAILABLE')",storage,f.user().getId(),f.workspace(),f.project(),key);
                        jdbc.update("insert into document_versions(id,document_id,version_number,original_filename,storage_key,mime_type,file_size_bytes,checksum_sha256,status,uploaded_by,uploaded_at,storage_object_id) values (?,?,?,'fixture.pdf',?,'application/pdf',16,?,'READY',?,now(),?)",version,document,v,key,checksum,f.user().getId(),storage);
                        UUID page=UUID.randomUUID();jdbc.update("insert into document_pages(id,document_version_id,page_number,text_content,character_count,content_checksum_sha256) values (?,?,1,'fixture evidence',16,?)",page,version,checksum);
                        for(int c=1;c<=2;c++) {
                            UUID chunk=UUID.randomUUID();chunks.add(chunk);
                            jdbc.update("insert into document_chunks(id,document_version_id,page_id,chunk_number,text_content,character_start,character_end,character_count,content_checksum_sha256,semantic_type) values (?,?,?,?,'fixture evidence',0,16,16,?,'BODY')",chunk,version,page,c,checksum);
                            jdbc.update("insert into document_chunk_embeddings(id,chunk_id,provider,model,dimensions,chunk_checksum_sha256,status,vector_values) values (?,?,'fixture','fixture',3,?,'COMPLETED',ARRAY[0.1,0.2,0.3]::double precision[])",UUID.randomUUID(),chunk,checksum);
                        }
                        jdbc.update("update documents set current_version_id=? where id=?",version,document);
                    }
                }
                UUID conversation=UUID.randomUUID(),answer=UUID.randomUUID(),evidence=UUID.randomUUID();
                jdbc.update("insert into rag_conversations(id,project_id,created_by,status) values (?,?,?,'ACTIVE')",conversation,f.project(),f.user().getId());
                jdbc.update("insert into rag_queries(id,conversation_id,created_by,question,scope_type,status) values (?,?,?,'Fixture question','PROJECT_ALL_DOCUMENTS','COMPLETED')",queryId,conversation,f.user().getId());
                jdbc.update("insert into rag_query_evidence(id,query_id,chunk_id,document_id,document_code,document_title,document_version_id,version_number,page_number,chunk_number,evidence_ordinal,text_snapshot) values (?,?,?,?,'DOC-001','Fixture source',?,1,1,1,1,'fixture evidence')",evidence,queryId,chunks.getFirst(),firstDocument,firstVersion[0]);
                jdbc.update("insert into grounded_answers(id,query_id,answer_text,status) values (?,?,'Fixture claim [E1].','VERIFIED')",answer,queryId);
                jdbc.update("insert into answer_citations(id,answer_id,query_evidence_id,citation_ordinal,claim_text) values (?,?,?,1,'Fixture claim')",UUID.randomUUID(),answer,evidence);
                UUID chat=UUID.randomUUID();jdbc.update("insert into conversations(id,user_id,workspace_id,project_id,type,title,status) values (?,?,?,?,'PROJECT','Fixture chat','ACTIVE')",chat,f.user().getId(),f.workspace(),f.project());
                jdbc.update("insert into conversation_messages(id,conversation_id,role,content,sequence_number) values (?,?,'USER','Fixture message',1)",UUID.randomUUID(),chat);
                jdbc.update("insert into reference_entries(id,type,title,metadata_status,origin,created_by) values (?,'REPORT','Shared canonical reference','INCOMPLETE','USER',?)",sharedReference,f.user().getId());
                for(int i=0;i<8;i++) {
                    UUID exclusive=UUID.randomUUID();exclusiveReferences.add(exclusive);
                    jdbc.update("insert into reference_entries(id,type,title,metadata_status,origin,created_by) values (?,'REPORT','Exclusive reference','PARTIAL','USER',?)",exclusive,f.user().getId());
                    jdbc.update("insert into project_references(id,project_id,reference_id,citation_key,status,added_by) values (?,?,?,?,'ACTIVE',?)",UUID.randomUUID(),f.project(),exclusive,"exclusive"+i,f.user().getId());
                }
                UUID projectReference=UUID.randomUUID();jdbc.update("insert into project_references(id,project_id,reference_id,citation_key,status,added_by) values (?,?,?,'fixture','ACTIVE',?)",projectReference,f.project(),sharedReference,f.user().getId());
                jdbc.update("insert into research_report_citations(id,section_id,document_id,document_version_id,chunk_id,document_code,citation_ordinal,supporting_text_snapshot,reference_id,project_reference_id) values (?,?,?,?,?,'DOC-001',1,'fixture evidence',?,?)",UUID.randomUUID(),f.section(),firstDocument,firstVersion[0],chunks.getFirst(),sharedReference,projectReference);
                jdbc.update("insert into research_objectives(id,project_id,type,text,display_order,origin,created_by) values (?,?,'SPECIFIC','Fixture objective',1,'USER',?)",UUID.randomUUID(),f.project(),f.user().getId());
                jdbc.update("insert into project_tasks(id,project_id,title,status,priority,created_by) values (?,?,'Fixture task','TODO','MEDIUM',?)",UUID.randomUUID(),f.project(),f.user().getId());
                jdbc.update("insert into project_activities(id,project_id,type) values (?,?,'TASK_CREATED')",UUID.randomUUID(),f.project());
                jdbc.update("insert into project_gaps(project_id,candidate_text,status,confidence,confidence_reason,query_id) values (?,'Bounded fixture gap','PROVISIONAL','LOW','Limited fixture evidence',?)",f.project(),queryId);
                try { otherProject[0]=projects.createProject(f.workspace(),f.user(),json.readValue("{\"title\":\"Unrelated fixture project\"}",CreateResearchProjectRequest.class)).id(); }catch(Exception e){throw new IllegalStateException(e);}
                entities.flush(); // JDBC fixtures must see the newly persisted shared-resource owner.
                jdbc.update("insert into project_references(id,project_id,reference_id,citation_key,status,added_by) values (?,?,?,'shared','ACTIVE',?)",UUID.randomUUID(),otherProject[0],sharedReference,f.user().getId());
                objectFiles.store(sharedKey,new ByteArrayInputStream("shared fixture".getBytes()));
                jdbc.update("insert into storage_objects(id,owner_user_id,workspace_id,project_id,provider,category,storage_key,stored_filename,status) values (?,?,?,?,'LOCAL','IMAGE',?,'shared.txt','AVAILABLE')",sharedStorage,f.user().getId(),f.workspace(),f.project(),sharedKey);
                jdbc.update("insert into project_evidence(id,project_id,workspace_id,storage_object_id,storage_key,original_filename,mime_type,evidence_type,created_by_user_id,created_at,updated_at) values (?,?,?,?,?,'shared.txt','text/plain','USER_NOTE',?,now(),now())",UUID.randomUUID(),otherProject[0],f.workspace(),sharedStorage,sharedKey,f.user().getId());
                UUID guideline=UUID.randomUUID(),guidelineStorage=UUID.randomUUID();
                String guidelineKey="projects/"+f.project()+"/guideline.txt";
                objectFiles.store(guidelineKey,new ByteArrayInputStream("fixture guideline".getBytes()));files.add(guidelineKey);
                jdbc.update("insert into storage_objects(id,owner_user_id,workspace_id,project_id,provider,category,storage_key,stored_filename,status) values (?,?,?,?,'LOCAL','RESEARCH_DOCUMENT',?,'guideline.txt','AVAILABLE')",guidelineStorage,f.user().getId(),f.workspace(),f.project(),guidelineKey);
                jdbc.update("insert into academic_document_guidelines(id,workspace_id,project_id,original_file_name,uploaded_at,created_at,updated_at,storage_object_id) values (?,?,?,'guideline.txt',now(),now(),now(),?)",guideline,f.workspace(),f.project(),guidelineStorage);
                jdbc.update("update research_projects set active_guideline_id=? where id=?",guideline,f.project());
                jdbc.update("update research_reports set active_guideline_id=? where id=?",guideline,f.report());
                jdbc.update("insert into artifact_comments(id,project_id,artifact_type,artifact_id,author_id,content,status) values (?,?,'REPORT',?,?,'Fixture comment','OPEN')",UUID.randomUUID(),f.project(),f.report(),f.user().getId());
                jdbc.update("insert into academic_generation_contexts(query_id,project_id,report_id,section_id,fingerprint,selected_context) values (?,?,?,?,'fixture','context')",queryId,f.project(),f.report(),f.section());
                jdbc.update("insert into academic_section_contexts(section_id,project_id,query_id,fingerprint) values (?,?,?,'fixture')",f.section(),f.project(),queryId);
                jdbc.update("insert into academic_quality_reviews(id,project_id,report_id,issue_key,fingerprint,action,reviewed_by) values (?,?,?,'fixture','fixture','IGNORE',?)",UUID.randomUUID(),f.project(),f.report(),f.user().getId());
                jdbc.update("insert into academic_artifact_previews(query_id,project_id,section_id,created_by,temporary_instructions,content_json,artifacts_json) values (?,?,?,?,'','{}','[]')",queryId,f.project(),f.section(),f.user().getId());
                projects.trashProject(f.project(),f.user());entities.flush();
            });
            assertThat(count("documents","project_id",f.project())).isEqualTo(4);
            assertThatThrownBy(()->purge.purge(f.project(),f.user(),"wrong")).hasMessageContaining("confirmation");
            assertThat(count("documents","project_id",f.project())).isEqualTo(4);
            var purgeResult=purge.purge(f.project(),f.user(),"DELETE");
            assertThat(purgeResult.referencesDeleted()).isEqualTo(9);assertThat(purgeResult.citationUsagesDeleted()).isOne();
            assertThat(purgeResult.canonicalReferencesDeleted()).isEqualTo(8);
            for(UUID reference:exclusiveReferences)assertThat(count("reference_entries","id",reference)).isZero();
            for(String table:List.of("research_projects","documents","rag_conversations","conversations","research_reports","project_references","research_objectives","project_tasks","project_activities","project_memberships","project_gaps","academic_generation_contexts","academic_section_contexts","academic_quality_reviews","academic_artifact_previews","academic_document_guidelines","artifact_comments"))
                assertThat(count(table,table.equals("research_projects")?"id":"project_id",f.project())).as(table).isZero();
            assertThat(count("document_versions","id",firstVersion[0])).isZero();assertThat(count("rag_queries","id",queryId)).isZero();
            for(UUID chunk:chunks) {assertThat(count("document_chunks","id",chunk)).isZero();assertThat(count("document_chunk_embeddings","chunk_id",chunk)).isZero();}
            for(String key:files) assertThat(documentFiles.exists(key)).as(key).isFalse();
            assertThat(count("storage_objects","project_id",f.project())).isZero();
            assertThat(count("reference_entries","id",sharedReference)).isOne();assertThat(count("project_references","project_id",otherProject[0])).isOne();
            assertThat(count("storage_objects","id",sharedStorage)).isOne();assertThat(objectFiles.exists(sharedKey)).isTrue();
            assertThat(count("users","id",f.user().getId())).isOne();assertThat(count("workspaces","id",f.workspace())).isOne();
            assertThat(jdbc.queryForObject("select count(*) from audit_events where type='PROJECT_PERMANENTLY_DELETED' and target_id=? and project_id is null and metadata_json like ?",Long.class,f.project(),"%"+f.project()+"%")).isOne();
            tx.executeWithoutResult(status->{try { freshProject[0]=projects.createProject(f.workspace(),f.user(),json.readValue("{\"title\":\"Fresh reference acceptance\"}",CreateResearchProjectRequest.class)).id(); }catch(Exception e){throw new IllegalStateException(e);} });
            assertThat(count("project_references","project_id",freshProject[0])).isZero();
            cleanup.process(f.project()); // retry is harmless after successful cleanup
            assertThatThrownBy(()->purge.purge(f.project(),f.user(),"DELETE")).isInstanceOf(RuntimeException.class);
        } finally {
            // Only our disposable fixture projects are eligible; no user project is touched.
            for(UUID id:Arrays.asList(f.project(),otherProject[0],freshProject[0]))if(id!=null && count("research_projects","id",id)>0) {
                projects.trashProject(id,f.user());purge.purge(id,f.user(),"DELETE");
            }
            // Also clean binaries if fixture setup itself rolled back before metadata committed.
            for(String key:files) if(!cleanup.referencedKey(key)) documentFiles.delete(key);
            if(!cleanup.referencedKey(sharedKey)) objectFiles.delete(sharedKey);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"", " ON DELETE SET NULL", " ON DELETE CASCADE"})
    void unexpectedDependencyRollsBackDocumentPointerAndPreservesTrashedProject(String deleteAction) {
        var tx=new TransactionTemplate(transactions);Fixture f=tx.execute(status->fixture());
        UUID doc=UUID.randomUUID(),version=UUID.randomUUID();
        try {
            jdbc.update("insert into documents(id,project_id,document_number,document_code,title,type,status,created_by) values (?,?,1,'DOC-001','Rollback fixture','PDF','READY',?)",doc,f.project(),f.user().getId());
            jdbc.update("insert into document_versions(id,document_id,version_number,original_filename,storage_key,mime_type,file_size_bytes,checksum_sha256,status,uploaded_by,uploaded_at) values (?,?,1,'fixture.pdf',?,'application/pdf',1,?,'READY',?,now())",version,doc,"purge-rollback/"+version,"a".repeat(64),f.user().getId());
            jdbc.update("update documents set current_version_id=? where id=?",version,doc);
            jdbc.update("insert into project_brief_development_types values (?,'WEB_APPLICATION'),(?,'MOBILE_APPLICATION')",f.project(),f.project());
            projects.trashProject(f.project(),f.user());
            jdbc.execute("create table purge_test_dependency(id uuid primary key,project_id uuid references research_projects(id)"+deleteAction+")");
            jdbc.update("insert into purge_test_dependency values (?,?)",UUID.randomUUID(),f.project());
            assertThatThrownBy(()->purge.purge(f.project(),f.user(),"DELETE")).hasMessageContaining("purge_test_dependency");
            assertThat(count("research_projects","id",f.project())).isOne();assertThat(count("research_reports","project_id",f.project())).isOne();
            assertThat(jdbc.queryForObject("select status from research_projects where id=?",String.class,f.project())).isEqualTo("TRASHED");
            assertThat(count("project_storage_cleanup","deleted_project_id",f.project())).isZero();
            assertThat(count("project_brief_development_types","project_id",f.project())).isEqualTo(2);
            assertThat(jdbc.queryForObject("select current_version_id from documents where id=?",UUID.class,doc)).isEqualTo(version);
        } finally {
            jdbc.execute("drop table if exists purge_test_dependency");
            if(count("research_projects","id",f.project())>0){projects.trashProject(f.project(),f.user());purge.purge(f.project(),f.user(),"DELETE");}
        }
    }
}
