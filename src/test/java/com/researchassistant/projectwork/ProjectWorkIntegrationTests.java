package com.researchassistant.projectwork;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.project.dto.CreateResearchProjectRequest;
import com.researchassistant.project.service.ResearchProjectService;
import com.researchassistant.identity.dto.CreateUserRequest;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.identity.service.UserService;
import com.researchassistant.workspace.service.PersonalWorkspaceService;
import com.researchassistant.analysis.repository.*;
import com.researchassistant.analysis.service.AnalysisWorkflowService;
import com.researchassistant.template.service.TemplateIntelligenceService;
import com.researchassistant.academic.context.ProjectDecisionService;
import com.researchassistant.common.error.CodedApiException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.*;
import java.util.*;
import static com.researchassistant.projectwork.ProjectWorkDtos.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
class ProjectWorkIntegrationTests {
    @Autowired ProjectWorkService work;@Autowired ProjectIntelligenceService intelligence;
    @Autowired ResearchProjectService projects;@Autowired UserService users;@Autowired UserRepository userRepository;
    @Autowired PersonalWorkspaceService workspaces;@Autowired ResearchReportTemplateRepository templates;
    @Autowired TemplateIntelligenceService templateIntelligence;@Autowired AnalysisWorkflowService reports;
    @Autowired ResearchReportSectionRepository sections;@Autowired JdbcTemplate jdbc;@Autowired ProjectDecisionService decisions;
    final ObjectMapper json=new ObjectMapper();User user;UUID workspace,project;List<UUID> created=new ArrayList<>();
    @BeforeEach void setup() throws Exception {
        var dto=users.createUser(new CreateUserRequest("work-"+UUID.randomUUID()+"@example.test","Password@123","Project","Work","en"));
        user=userRepository.findById(dto.id()).orElseThrow();workspace=workspaces.ensurePersonalWorkspace(user).getId();
        com.researchassistant.subscription.SubscriptionTestAccess.grantResearcher(jdbc, workspace);
        project=create("ACADEMIC_PROJECT","SOFTWARE_SYSTEM_DEVELOPMENT");
        var template=templates.findAll().stream().filter(t->t.getIntelligenceProfile()!=null&&t.getIntelligenceProfile().supportedProjectTypes().contains(com.researchassistant.project.entity.AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT)).findFirst().orElseThrow();
        templateIntelligence.apply(project,template.getId(),user);
    }
    UUID create(String workspaceType,String projectType) throws Exception {
        var request=json.readValue("{\"title\":\"Project work acceptance\",\"workspaceType\":\""+workspaceType+"\""+(projectType==null?"":",\"projectType\":\""+projectType+"\"")+"}",CreateResearchProjectRequest.class);
        UUID id=projects.createProject(workspace,user,request).id();created.add(id);return id;
    }
    @AfterEach void cleanup() {for(UUID id:created){projects.trashProject(id,user);projects.permanentlyDeleteProject(id,user,"DELETE");}}
    RequirementInput requirement(String title,boolean required,RequirementStatus status,List<UUID> objectives) {return new RequirementInput(RequirementType.FUNCTIONAL,title,"A user recorded requirement",Priority.HIGH,status,"USER",required,objectives,null);}
    WorkInput record(WorkStatus status,UUID requirement,UUID objective,UUID section,List<UUID> evidence) {return new WorkInput(RecordKind.TEST_CASE,"Recorded system test","A test case",status,true,"","",TestType.SYSTEM,"Expected result",status==WorkStatus.PASSED?"Observed success":"",requirement,objective,section,evidence,null);}
    @Test void persistenceNumberingOptionalRequirementsAndProgressUseActualState() {
        assertThat(intelligence.summary(project,user).overallCompletion()).isZero();
        var first=work.createRequirement(project,user,requirement("First requirement",true,RequirementStatus.CONFIRMED,List.of()));
        var second=work.createRequirement(project,user,requirement("Second requirement",true,RequirementStatus.PROPOSED,List.of()));
        work.createRequirement(project,user,requirement("Optional",false,RequirementStatus.PROPOSED,List.of()));
        assertThat(first.requirementCode()).isEqualTo("FR-001");assertThat(second.requirementCode()).isEqualTo("FR-002");
        assertThat(work.requirements(project,user)).hasSize(3);
        var module=intelligence.summary(project,user).modules().stream().filter(m->m.key().equals("REQUIREMENTS")).findFirst().orElseThrow();
        assertThat(module.completionPercent()).isEqualTo(50);assertThat(module.checks().getFirst().total()).isEqualTo(2);
        var wrongVersion=new RequirementInput(first.type(),first.title(),first.description(),first.priority(),first.status(),first.source(),first.required(),first.linkedObjectiveIds(),999L);
        assertThatThrownBy(()->work.updateRequirement(project,first.id(),user,wrongVersion)).isInstanceOf(CodedApiException.class).hasMessageContaining("changed");
        var test=work.createRecord(project,user,record(WorkStatus.NOT_EXECUTED,first.id(),null,null,List.of()));
        assertThat(work.records(project,user).getFirst().status()).isEqualTo(WorkStatus.NOT_EXECUTED);
        assertThat(test.actualResult()).isEmpty();assertThat(test.recordCode()).isEqualTo("TEST-001");
        assertThatThrownBy(()->work.createRecord(project,user,new WorkInput(RecordKind.TEST_CASE,"No actual","",WorkStatus.PASSED,true,"","",TestType.SYSTEM,"Expected","",null,null,null,List.of(),null))).isInstanceOf(CodedApiException.class);
    }
    @Test void legacyFactsAndApprovedDecisionsAreReusedWithoutCopyingOrClaimingImplementation() {
        decisions.create(project,user,new ProjectDecisionService.Request("System Architecture","Layered components and integration boundaries",ProjectDecisionService.Origin.USER_APPROVED));
        var summary=intelligence.summary(project,user);
        assertThat(summary.legacyFacts()).anyMatch(f->f.label().equals("System Architecture")&&f.value().contains("Layered"));
        assertThat(summary.workRecords()).isEmpty();assertThat(summary.modules().stream().filter(m->m.key().equals("IMPLEMENTATION")).findFirst().orElseThrow().completionPercent()).isZero();
        var design=summary.modules().stream().filter(m->m.key().equals("SYSTEM_DESIGN")).findFirst().orElseThrow();
        assertThat(design.checks()).anyMatch(c->c.key().equals("FACT_System Architecture")&&c.completed()==1);
        assertThat(design.checks()).anyMatch(c->c.key().equals("FACT_System Components")&&c.completed()==0);
        assertThat(design.completionPercent()).isLessThan(100);
        assertThat(summary.modules().stream().filter(m->m.key().equals("DATABASE")).findFirst().orElseThrow().checks())
            .filteredOn(c->c.key().startsWith("FACT_")).allMatch(c->c.completed()==0);
    }
    @Test void softwareDesignAndDatabaseRequireEachDeclaredFactIndependently() {
        var architecture=List.of("System Architecture","System Components","Component Responsibilities","Communication / Integration","Security Boundaries","Technology / Tools");
        var database=List.of("Database Technology","Database Entities","Database Relationships","Schema Notes","Data Dictionary","Normalization Decisions");
        for(var label:architecture)decisions.create(project,user,new ProjectDecisionService.Request(label,"Reviewed detail for "+label,ProjectDecisionService.Origin.USER_APPROVED));
        var summary=intelligence.summary(project,user);
        var design=summary.modules().stream().filter(m->m.key().equals("SYSTEM_DESIGN")).findFirst().orElseThrow();
        assertThat(design.checks()).filteredOn(c->c.key().startsWith("FACT_"))
            .hasSize(architecture.size()).allMatch(c->c.completed()==1);
        assertThat(design.checks()).anyMatch(c->c.key().equals("EVIDENCE_ARCHITECTURE_DIAGRAM")&&c.completed()==0);
        var db=summary.modules().stream().filter(m->m.key().equals("DATABASE")).findFirst().orElseThrow();
        assertThat(db.checks()).filteredOn(c->c.key().startsWith("FACT_"))
            .hasSize(database.size()).allMatch(c->c.completed()==0);
        for(var label:database)decisions.create(project,user,new ProjectDecisionService.Request(label,"Reviewed detail for "+label,ProjectDecisionService.Origin.USER_APPROVED));
        db=intelligence.summary(project,user).modules().stream().filter(m->m.key().equals("DATABASE")).findFirst().orElseThrow();
        assertThat(db.checks()).filteredOn(c->c.key().startsWith("FACT_"))
            .hasSize(database.size()).allMatch(c->c.completed()==1);
        assertThat(db.completionPercent()).isLessThan(100); // Facts do not replace required diagram evidence.
        assertThat(intelligence.summary(project,user).workRecords()).isEmpty();
    }
    @Test void evidenceAndSavedReportCoverageAreCountedWithoutPreviewContent() {
        UUID reportId=reports.ensureReportInitialized(project,user).id();
        var section=sections.findAllByChapterReportId(reportId).stream().filter(s->s.isRequired()&&s.getHeading().equals("Testing")).findFirst().orElseThrow();
        assertThat(intelligence.summary(project,user).reportSections().stream().filter(s->s.sectionId().equals(section.getId())).findFirst().orElseThrow().savedContent()).isFalse();
        jdbc.update("update research_report_sections set plain_text=?,content=? where id=?","Observed and documented results remain user-authored saved content.","Observed and documented results remain user-authored saved content.",section.getId());
        UUID evidence=UUID.randomUUID();jdbc.update("insert into project_evidence(id,project_id,workspace_id,original_filename,mime_type,file_size_bytes,evidence_type,storage_key,created_by_user_id,created_at,updated_at) values(?,?,?,'fixture.txt','text/plain',1,'TEST_RESULT','test-fixture',?,now(),now())",evidence,project,workspace,user.getId());
        work.createRecord(project,user,record(WorkStatus.PASSED,null,null,section.getId(),List.of(evidence)));
        var summary=intelligence.summary(project,user);
        assertThat(summary.evidence()).hasSize(1);assertThat(summary.reportSections().stream().filter(s->s.sectionId().equals(section.getId())).findFirst().orElseThrow().savedContent()).isTrue();
        assertThat(summary.reportCoverage().stream().filter(c->c.chapterId().equals(section.getChapter().getId())).findFirst().orElseThrow().sectionsWithContent()).isPositive();
        assertThat(summary.modules().stream().filter(m->m.key().equals("TESTING")).findFirst().orElseThrow().linkedEvidenceCount()).isEqualTo(1);
        assertThat(summary.modules().stream().filter(m->m.key().equals("TESTING")).findFirst().orElseThrow().linkedReportSections()).anyMatch(s->s.targetRoute().contains(project.toString())&&s.targetRoute().contains(section.getId().toString()));
    }
    @Test void foreignRequirementsObjectivesEvidenceAndReportSectionsAreRejected() throws Exception {
        UUID foreign=create("ACADEMIC_PROJECT","SOFTWARE_SYSTEM_DEVELOPMENT");
        var foreignRequirement=work.createRequirement(foreign,user,requirement("Foreign",true,RequirementStatus.PROPOSED,List.of()));
        assertThatThrownBy(()->work.createRecord(project,user,record(WorkStatus.NOT_EXECUTED,foreignRequirement.id(),null,null,List.of()))).isInstanceOf(CodedApiException.class).hasMessageContaining("selected project");
        UUID objective=UUID.randomUUID();jdbc.update("insert into research_objectives(id,project_id,type,text,display_order,origin,created_by) values(?,?,'SPECIFIC','Fixture objective',1,'USER',?)",objective,foreign,user.getId());
        assertThatThrownBy(()->work.createRequirement(project,user,requirement("Invalid link",true,RequirementStatus.PROPOSED,List.of(objective)))).isInstanceOf(CodedApiException.class);
        UUID evidence=UUID.randomUUID();jdbc.update("insert into project_evidence(id,project_id,workspace_id,original_filename,mime_type,file_size_bytes,evidence_type,created_by_user_id,created_at,updated_at) values(?,?,?,'fixture.png','image/png',1,'SCREENSHOT',?,now(),now())",evidence,foreign,workspace,user.getId());
        assertThatThrownBy(()->work.createRecord(project,user,record(WorkStatus.NOT_EXECUTED,null,null,null,List.of(evidence)))).isInstanceOf(CodedApiException.class);
        UUID foreignReport=reports.ensureReportInitialized(foreign,user).id();UUID section=sections.findAllByChapterReportId(foreignReport).getFirst().getId();
        assertThatThrownBy(()->work.createRecord(project,user,record(WorkStatus.NOT_EXECUTED,null,null,section,List.of()))).isInstanceOf(CodedApiException.class);
        var outsiderDto=users.createUser(new CreateUserRequest("outsider-"+UUID.randomUUID()+"@example.test","Password@123","Other","User","en"));
        var outsider=userRepository.findById(outsiderDto.id()).orElseThrow();workspaces.ensurePersonalWorkspace(outsider);
        jdbc.update("insert into workspace_memberships(id,workspace_id,user_id,role,status) values(?,?,?,'MEMBER','ACTIVE')",UUID.randomUUID(),workspace,outsider.getId());
        assertThatThrownBy(()->intelligence.summary(project,outsider)).isInstanceOf(com.researchassistant.project.exception.ResearchProjectNotFoundException.class);
        jdbc.update("insert into project_memberships(id,project_id,user_id,role,status,added_by) values(?,?,?,'VIEWER','ACTIVE',?)",UUID.randomUUID(),project,outsider.getId(),user.getId());
        assertThat(intelligence.summary(project,outsider).editable()).isFalse();
        assertThatThrownBy(()->work.createRequirement(project,outsider,requirement("Denied edit",true,RequirementStatus.PROPOSED,List.of()))).isInstanceOf(com.researchassistant.project.exception.ProjectAccessDeniedException.class);
        assertThatThrownBy(()->work.updateRequirement(project,foreignRequirement.id(),user,requirement("Foreign",true,RequirementStatus.PROPOSED,List.of()))).isInstanceOf(CodedApiException.class);
    }
    @Test void templateChangeUpdatesWorkflowAndPreservesOperationalRecordsAndReportContent() {
        work.createRequirement(project,user,requirement("Retained",true,RequirementStatus.CONFIRMED,List.of()));
        UUID report=reports.ensureReportInitialized(project,user).id();var section=sections.findAllByChapterReportId(report).getFirst();
        jdbc.update("update research_report_sections set content=? where id=?","Accepted report content must remain untouched",section.getId());
        var coursework=templates.findAll().stream().filter(t->t.getIntelligenceProfile()!=null&&t.getIntelligenceProfile().documentType()==com.researchassistant.analysis.entity.ResearchReportType.COURSEWORK).findFirst().orElseThrow();
        templateIntelligence.apply(project,coursework.getId(),user);
        var summary=intelligence.summary(project,user);
        assertThat(summary.modules()).extracting(ModuleState::key).contains("BRIEF").doesNotContain("TESTING");
        assertThat(summary.requirements()).hasSize(1);assertThat(jdbc.queryForObject("select content from research_report_sections where id=?",String.class,section.getId())).isEqualTo("Accepted report content must remain untouched");
    }
}
