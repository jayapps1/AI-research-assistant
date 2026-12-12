package com.researchassistant.intelligence;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static com.researchassistant.intelligence.IntelligenceDtos.*;
import com.researchassistant.projectwork.ProjectWorkDtos.DatasetSummary;
class ReadinessPolicyTests {
 @Test void plannedRunIsNotCompleted() {assertThat(ProjectReadinessService.status(List.of(run("PLANNED",0,0)),List.of(dataset("READY")))).isEqualTo(PlanStatus.READY_TO_RUN);}
 @Test void datasetValidationGate() {assertThat(ProjectReadinessService.status(List.of(run("PLANNED",0,0)),List.of(dataset("INVALID")))).isEqualTo(PlanStatus.VALIDATION_REQUIRED);}
 @Test void completedFlagWithoutResultCannotCompleteObjective() {assertThat(ProjectReadinessService.status(List.of(run("COMPLETED",0,0)),List.of(dataset("READY")))).isNotEqualTo(PlanStatus.COMPLETE);}
 @Test void resultNeedsApprovedFinding() {assertThat(ProjectReadinessService.status(List.of(run("COMPLETED",1,0)),List.of(dataset("READY")))).isEqualTo(PlanStatus.FINDING_REQUIRED);assertThat(ProjectReadinessService.status(List.of(run("COMPLETED",1,1)),List.of(dataset("READY")))).isEqualTo(PlanStatus.COMPLETE);}
 @Test void optionalChecksDoNotReduceReadiness() {assertThat(ProjectReadinessService.overall(List.of(category(true,2,2),category(false,10,0)))).isEqualTo(100);}
 @Test void noRequirementsIsUnknownRatherThanFabricatedCompletion() {assertThat(ProjectReadinessService.overall(List.of())).isNull();}
 @Test void actualBlockersWinNextActionAndLimitIsFive() {var issues=new ArrayList<Issue>();for(int n=0;n<8;n++)issues.add(issue(Severity.MEDIUM,"draft"+n));issues.add(issue(Severity.BLOCKER,"validation"));issues.add(issue(Severity.HIGH,"test"));var actions=ProjectReadinessService.actions(issues);assertThat(actions).hasSize(5);assertThat(actions.getFirst().priority()).isEqualTo(Severity.BLOCKER);assertThat(actions.get(1).priority()).isEqualTo(Severity.HIGH);}
 @Test void supportedChainsAreControlled() {
  assertThat(ProjectTraceabilityService.supported(EntityType.OBJECTIVE,Relation.ADDRESSED_BY,EntityType.REQUIREMENT)).isTrue();
  assertThat(ProjectTraceabilityService.supported(EntityType.REQUIREMENT,Relation.VERIFIED_BY,EntityType.TEST_CASE)).isTrue();
  assertThat(ProjectTraceabilityService.supported(EntityType.TEST_CASE,Relation.SUPPORTED_BY,EntityType.EVIDENCE)).isTrue();
  assertThat(ProjectTraceabilityService.supported(EntityType.OBJECTIVE,Relation.ANALYZED_BY,EntityType.ANALYSIS_RUN)).isTrue();
  assertThat(ProjectTraceabilityService.supported(EntityType.ANALYSIS_RUN,Relation.SUPPORTS,EntityType.FINDING)).isTrue();
  assertThat(ProjectTraceabilityService.supported(EntityType.FINDING,Relation.SUPPORTS,EntityType.CONCLUSION)).isTrue();
  assertThat(ProjectTraceabilityService.supported(EntityType.CONCLUSION,Relation.SUPPORTS,EntityType.RECOMMENDATION)).isTrue();
  assertThat(ProjectTraceabilityService.supported(EntityType.EVIDENCE,Relation.USED_IN,EntityType.REPORT_SECTION)).isTrue();
  assertThat(ProjectTraceabilityService.supported(EntityType.EVIDENCE,Relation.VERIFIED_BY,EntityType.OBJECTIVE)).isFalse();
 }
 Run run(String status,int results,int findings) {return new Run(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"Test","DESCRIPTIVE_SUMMARY",status,"{\"mean\":2.125}",null,results,findings);}
 DatasetSummary dataset(String status) {return new DatasetSummary(UUID.randomUUID(),"Fixture",status,3,2,"");}
 Category category(boolean required,int total,int done) {return new Category("TEST","Test",null,required,total,done,List.of(),List.of());}
 Issue issue(Severity severity,String code) {return new Issue(code,severity,code,code,null,null,"TEST",code,"/",severity==Severity.BLOCKER);}
}
