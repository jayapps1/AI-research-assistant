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
  assertThatThrownBy(()->trace.delete(foreign,link.id(),user)).isInstanceOf(com.researchassistant.common.exception.ResourceNotFoundException.class);
  assertThat(jdbc.queryForObject("select count(*) from project_traceability_links where id=?",Integer.class,link.id())).isEqualTo(1);
  trace.delete(project,link.id(),user);
  assertThat(jdbc.queryForObject("select count(*) from project_traceability_links where id=?",Integer.class,link.id())).isZero();
  assertThatThrownBy(()->trace.delete(project,link.id(),user)).isInstanceOf(com.researchassistant.common.exception.ResourceNotFoundException.class);
  assertThatThrownBy(()->trace.create(project,user,new LinkInput(EntityType.OBJECTIVE,objective,EntityType.REQUIREMENT,other.id(),Relation.ADDRESSED_BY))).isInstanceOf(com.researchassistant.common.error.CodedApiException.class).hasMessageContaining("Both endpoints");
  assertThatThrownBy(()->jdbc.update("insert into project_traceability_links(id,project_id,source_type,source_id,target_type,target_id,relationship_type,created_by) values(?,?,'OBJECTIVE',?,'REQUIREMENT',?,'ADDRESSED_BY',?)",UUID.randomUUID(),project,objective,other.id(),user.getId())).isInstanceOf(org.springframework.dao.DataAccessException.class);
 }
 @Test void oldProjectGetsUnknownAnalysisWithoutInventedResults() {var a=readiness.analysis(project,user);assertThat(a.objectives()).isEmpty();assertThat(a.datasets()).isEmpty();assertThat(readiness.readiness(project,user).readyForFinalization()).isFalse();}
 @Test void optionalOnlyTemplateRequiresSavedContentWithoutAnImpossibleMandatorySectionGate() throws Exception {
  UUID research=create("ACADEMIC_PROJECT","RESEARCH_BASED_PROJECT");
  UUID report=reports.ensureReportInitialized(research,user).id();
  assertThat(sections.findAllByChapterReportId(report)).noneMatch(s->s.isRequired());
  assertThat(readiness.readiness(research,user).reportReadiness()).isZero();
  var section=sections.findAllByChapterReportId(report).stream().filter(s->s.resolveSemanticPurpose().name().equals("BACKGROUND")).findFirst().orElseThrow();
  jdbc.update("update research_report_sections set content=?,plain_text=? where id=?","A bounded numerical study records its exact source and calculation in this saved report.","A bounded numerical study records its exact source and calculation in this saved report.",section.getId());
  assertThat(readiness.readiness(research,user).reportReadiness()).isEqualTo(100);
  assertThat(readiness.readiness(research,user).readyForFinalization()).isFalse(); // Study setup is still incomplete.
 }
 @Test void readingLegacyStructureDoesNotRecreateMissingTemplateSections() throws Exception {
  UUID legacy=create("ACADEMIC_PROJECT","RESEARCH_BASED_PROJECT");
  UUID report=reports.ensureReportInitialized(legacy,user).id();
  var old=sections.findAllByChapterReportId(report).stream().filter(s->s.getHeading().equals("Acknowledgements")).findFirst().orElseThrow();
  jdbc.update("delete from research_report_sections where id=?",old.getId());
  var before=jdbc.queryForList("select id,heading,content,plain_text,updated_at from research_report_sections where chapter_id in(select id from research_report_chapters where report_id=?) order by id",report);
  reports.getReportStructure(report,user);
  assertThat(jdbc.queryForList("select id,heading,content,plain_text,updated_at from research_report_sections where chapter_id in(select id from research_report_chapters where report_id=?) order by id",report)).isEqualTo(before);
 }
}
