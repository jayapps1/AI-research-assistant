package com.researchassistant.analysis;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.service.*;
import com.researchassistant.analysis.entity.AnalysisRun.AnalysisType;
import com.researchassistant.analysis.dto.AnalysisDtos.*;
import com.researchassistant.dataset.service.DatasetService;
import com.researchassistant.dataset.dto.DatasetDtos.*;
import com.researchassistant.dataset.model.DatasetVariable.*;
import com.researchassistant.identity.dto.CreateUserRequest;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.identity.service.UserService;
import com.researchassistant.project.dto.CreateResearchProjectRequest;
import com.researchassistant.project.service.ResearchProjectService;
import com.researchassistant.workspace.service.PersonalWorkspaceService;
import com.researchassistant.common.enums.ContentOrigin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest
@Transactional
class StatisticalRevisionIntegrationTests {
 @Autowired StatisticalExecutionService execution;@Autowired DatasetRevisionService revisions;@Autowired AnalysisWorkflowService workflow;
 @Autowired jakarta.persistence.EntityManager entities;@Autowired DatasetService datasets;@Autowired JdbcTemplate jdbc;@Autowired UserService users;@Autowired UserRepository userRepository;@Autowired PersonalWorkspaceService workspaces;@Autowired ResearchProjectService projects;
 final ObjectMapper json=new ObjectMapper();User user;UUID project,dataset,a,b;
 @BeforeEach void setup() throws Exception {
  var u=users.createUser(new CreateUserRequest("stats-"+UUID.randomUUID()+"@example.test","Password@123","Stats","Fixture","en"));user=userRepository.findById(u.id()).orElseThrow();var ws=workspaces.ensurePersonalWorkspace(user);
        com.researchassistant.subscription.SubscriptionTestAccess.grantResearcher(jdbc, ws.getId());
  project=projects.createProject(ws.getId(),user,json.readValue("{\"title\":\"Statistics fixture\",\"workspaceType\":\"ACADEMIC_PROJECT\",\"projectType\":\"RESEARCH_BASED_PROJECT\"}",CreateResearchProjectRequest.class)).id();
  dataset=datasets.create(project,user,new CreateDatasetRequest("Known fixture",null,null)).id();
  a=datasets.addVariable(dataset,user,new CreateVariableRequest("score","Score",VariableType.DECIMAL,MeasurementLevel.RATIO,false,null,null,1)).id();
  b=datasets.addVariable(dataset,user,new CreateVariableRequest("group","Group",VariableType.STRING,MeasurementLevel.NOMINAL,false,null,null,2)).id();
  entities.flush();
  for(int i=1;i<=6;i++){UUID record=UUID.randomUUID();jdbc.update("INSERT INTO dataset_records(id,dataset_id,row_number,created_at) VALUES(?,?,?,now())",record,dataset,i);jdbc.update("INSERT INTO dataset_values(id,record_id,variable_id,decimal_value,missing) VALUES(?,?,?,?,false)",UUID.randomUUID(),record,a,i);jdbc.update("INSERT INTO dataset_values(id,record_id,variable_id,string_value,missing) VALUES(?,?,?,?,false)",UUID.randomUUID(),record,b,i<=3?"A":"B");}
  datasets.validate(dataset,user);
 }
 UUID plan(UUID projectId,UUID datasetId) throws Exception{return workflow.createRun(projectId,user,new CreateAnalysisRunRequest(null,null,null,datasetId,null,null,"Welch fixture",AnalysisType.T_TEST,null,json.writeValueAsString(new StatisticalAnalysisService.Parameters(List.of(a,b),"EXCLUDE_ANALYSIS_BY_ANALYSIS",.05,false)))).id();}
 @Test void exactWelchSnapshotDedupAndMutationIsolation() throws Exception {
  UUID run=plan(project,dataset);var r=execution.execute(run,user);var payload=json.readTree(r.resultPayloadJson());assertThat(payload.path("statistic").asDouble()).isCloseTo(-3.674234614,within(1e-8));assertThat(payload.path("df").asDouble()).isEqualTo(4);assertThat(payload.path("pValue").asDouble()).isCloseTo(.0213116411,within(1e-8));assertThat(r.datasetRevisionId()).isNotNull();
  var original=revisions.load(r.datasetRevisionId(),dataset,project);var duplicate=execution.execute(plan(project,dataset),user);assertThat(duplicate.datasetRevisionId()).isEqualTo(r.datasetRevisionId());
  jdbc.update("UPDATE dataset_values SET decimal_value=decimal_value+10 WHERE variable_id=?",a);
  var newer=execution.execute(plan(project,dataset),user);assertThat(newer.datasetRevisionId()).isNotEqualTo(r.datasetRevisionId());assertThat(revisions.load(r.datasetRevisionId(),dataset,project)).isEqualTo(original);assertThat(workflow.results(run,user).getFirst().resultPayloadJson()).isEqualTo(r.resultPayloadJson());assertThat(execution.provenance(run,user).get("stale")).isEqualTo(true);
  var finding=workflow.createFinding(project,user,new CreateFindingRequest(null,null,null,List.of(r.id()),com.researchassistant.analysis.entity.ResearchFindingType.OTHER,"Measured finding","Measured Welch result",null,null,1,ContentOrigin.USER));assertThat(finding.resultValueSnapshot()).isEqualTo(r.resultPayloadJson());
 }
 @Test void crossProjectDatasetRevisionAndResultAreRejected() throws Exception {
  UUID other=projects.createProject(workspaces.ensurePersonalWorkspace(user).getId(),user,json.readValue("{\"title\":\"Other project\",\"workspaceType\":\"ACADEMIC_PROJECT\",\"projectType\":\"RESEARCH_BASED_PROJECT\"}",CreateResearchProjectRequest.class)).id();
  assertThatThrownBy(()->plan(other,dataset)).isInstanceOf(RuntimeException.class);
  var r=execution.execute(plan(project,dataset),user);assertThatThrownBy(()->revisions.load(r.datasetRevisionId(),dataset,other)).isInstanceOf(IllegalArgumentException.class);
  assertThatThrownBy(()->workflow.createFinding(other,user,new CreateFindingRequest(null,null,null,List.of(r.id()),com.researchassistant.analysis.entity.ResearchFindingType.OTHER,"Invalid link","No cross-project result",null,null,1,ContentOrigin.USER))).isInstanceOf(RuntimeException.class);
  var outsiderDto=users.createUser(new CreateUserRequest("outsider-"+UUID.randomUUID()+"@example.test","Password@123","Other","User","en"));var outsider=userRepository.findById(outsiderDto.id()).orElseThrow();assertThatThrownBy(()->execution.execute(plan(project,dataset),outsider)).isInstanceOf(RuntimeException.class);
 }
 @Test void aiOriginRejected() throws Exception {var run=plan(project,dataset);assertThatThrownBy(()->workflow.completeRun(run,user,new CompleteAnalysisRunRequest("Fake AI result","{}",null,ContentOrigin.AI_GENERATED))).isInstanceOf(RuntimeException.class);}
 @Test void databaseRejectsSnapshotUpdate() throws Exception {var revision=revisions.capture(dataset,project);assertThatThrownBy(()->jdbc.update("UPDATE dataset_revisions SET snapshot_json='{}' WHERE id=?",revision.id())).hasMessageContaining("immutable");}
 @Test void databaseRejectsCalculatedResultMutation() throws Exception {
  var result=execution.execute(plan(project,dataset),user);
  assertThatThrownBy(()->jdbc.update("UPDATE analysis_results SET result_payload_json='{}' WHERE id=?",result.id())).hasMessageContaining("immutable");
 }
 @Test void databaseRejectsExecutedRunRevisionChange() throws Exception {
  UUID run=plan(project,dataset);execution.execute(run,user);
  assertThatThrownBy(()->jdbc.update("UPDATE analysis_runs SET dataset_revision_id=NULL WHERE id=?",run)).hasMessageContaining("immutable");
 }
 @Test void snapshotDoesNotBlockUnrelatedDatasetWriters() throws Exception {
  try(var writer=jdbc.getDataSource().getConnection()) {
   writer.setAutoCommit(false);
   try {
    writer.createStatement().execute("LOCK TABLE dataset_values IN ROW EXCLUSIVE MODE");
    jdbc.execute("SET LOCAL lock_timeout='2s'");
    var snapshot=revisions.capture(dataset,project);
    assertThat(snapshot.snapshot().path("records").size()).isEqualTo(6);
   } finally {writer.rollback();}
  }
 }
}
