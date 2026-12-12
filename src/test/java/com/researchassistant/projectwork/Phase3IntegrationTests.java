package com.researchassistant.projectwork;
import com.researchassistant.intelligence.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static com.researchassistant.intelligence.IntelligenceDtos.*;
class Phase3IntegrationTests extends ProjectWorkIntegrationTests {
 @Autowired ProjectReadinessService readiness;
 @Autowired ProjectTraceabilityService trace;
 @Test void objectiveRequirementTestEvidenceAndReadinessAreProjectOwned() throws Exception {
  UUID objective=UUID.randomUUID();jdbc.update("insert into research_objectives(id,project_id,type,text,display_order,origin,created_by) values(?,?,'SPECIFIC','Verify Phase 3 traceability',1,'USER',?)",objective,project,user.getId());
  var req=work.createRequirement(project,user,requirement("Trace requirement",true,ProjectWorkDtos.RequirementStatus.CONFIRMED,List.of(objective)));
  var test=work.createRecord(project,user,record(ProjectWorkDtos.WorkStatus.NOT_EXECUTED,req.id(),objective,null,List.of()));
  var view=trace.view(project,user);assertThat(view.rows()).hasSize(1);assertThat(view.rows().getFirst().entities()).extracting(Node::id).contains(req.id(),test.id());
  assertThat(readiness.readiness(project,user).issues()).extracting(Issue::code).contains("TEST_RESULT_MISSING","TEST_EVIDENCE_MISSING");
  var link=trace.create(project,user,new LinkInput(EntityType.REQUIREMENT,req.id(),EntityType.TEST_CASE,test.id(),Relation.VERIFIED_BY));assertThat(link.id()).isNotNull();
  UUID foreign=create("ACADEMIC_PROJECT","SOFTWARE_SYSTEM_DEVELOPMENT");var other=work.createRequirement(foreign,user,requirement("Foreign",true,ProjectWorkDtos.RequirementStatus.CONFIRMED,List.of()));
  assertThatThrownBy(()->trace.create(project,user,new LinkInput(EntityType.OBJECTIVE,objective,EntityType.REQUIREMENT,other.id(),Relation.ADDRESSED_BY))).isInstanceOf(com.researchassistant.common.error.CodedApiException.class).hasMessageContaining("Both endpoints");
  assertThatThrownBy(()->jdbc.update("insert into project_traceability_links(id,project_id,source_type,source_id,target_type,target_id,relationship_type,created_by) values(?,?,'OBJECTIVE',?,'REQUIREMENT',?,'ADDRESSED_BY',?)",UUID.randomUUID(),project,objective,other.id(),user.getId())).isInstanceOf(org.springframework.dao.DataAccessException.class);
 }
 @Test void oldProjectGetsUnknownAnalysisWithoutInventedResults() {var a=readiness.analysis(project,user);assertThat(a.objectives()).isEmpty();assertThat(a.datasets()).isEmpty();assertThat(readiness.readiness(project,user).readyForFinalization()).isFalse();}
}
