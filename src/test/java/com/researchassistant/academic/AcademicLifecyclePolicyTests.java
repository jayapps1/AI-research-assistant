package com.researchassistant.academic;
import com.researchassistant.academic.context.*;
import com.researchassistant.academic.quality.*;
import com.researchassistant.project.entity.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.rag.citation.ClaimSupportValidator;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.*;

class AcademicLifecyclePolicyTests {
 final ProjectContextSelector selector=new ProjectContextSelector();
 AcademicProjectContext project(AcademicWorkspaceType workspace,AcademicProjectType type,String document,String details,List<AcademicProjectContext.Artifact> objectives,List<AcademicProjectContext.Artifact> questions) throws Exception {var brief=new com.fasterxml.jackson.databind.ObjectMapper().readValue("{\"customDetails\":"+details+"}",com.researchassistant.project.dto.ProjectBriefDto.class);return new AcademicProjectContext(UUID.randomUUID(),UUID.randomUUID(),workspace,type,document,"Declared project title","Description",Map.of(),brief,null,objectives,questions,List.of(),"Problem","","","Template",List.of(),new AcademicProjectContext.EvidenceState(0,0,0,0));}
 AcademicQualityEngine.Section section(SectionSemanticPurpose purpose,String body){return new AcademicQualityEngine.Section(UUID.randomUUID(),null,UUID.randomUUID(),purpose.name(),purpose,body,false,false,0,0,null);}
 final AcademicLifecycleChecks checks=new AcademicLifecycleChecks(new AcademicTextSimilarity());
 AcademicProjectContext decisions(AcademicProjectContext c,List<ProjectDecisionService.Decision> values){return new AcademicProjectContext(c.workspaceId(),c.projectId(),c.workspaceType(),c.projectType(),c.documentType(),c.title(),c.description(),c.institution(),c.brief(),c.aim(),c.objectives(),c.questions(),c.hypotheses(),c.problem(),"",c.approvedGap(),c.template(),c.approvedContent(),c.evidence(),values);}
 @Test void proposedDecisionsNeverBecomeFactsAndApprovedAgileIsProjectSpecific() throws Exception {
  var c=project(AcademicWorkspaceType.ACADEMIC_PROJECT,AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT,"PROJECT_PROPOSAL","[]",List.of(),List.of());
  var proposed=new ProjectDecisionService.Decision(UUID.randomUUID(),"Development Methodology","Agile","AI_PROPOSED","PROPOSED",null);
  assertThat(selector.select(decisions(c,List.of(proposed)),SectionSemanticPurpose.METHODOLOGY,"")).doesNotContain("Agile");
  var approved=new ProjectDecisionService.Decision(proposed.id(),proposed.label(),proposed.value(),proposed.origin(),"APPROVED",UUID.randomUUID());
  assertThat(selector.select(decisions(c,List.of(approved)),SectionSemanticPurpose.METHODOLOGY,"")).contains("USER-APPROVED DECISION / Development Methodology: Agile");
  assertThat(selector.select(decisions(c,List.of(approved)),SectionSemanticPurpose.BACKGROUND,"")).doesNotContain("Agile");
  assertThat(selector.select(decisions(c,List.of()),SectionSemanticPurpose.METHODOLOGY,"")).doesNotContain("Agile");
 }
 @ParameterizedTest @CsvSource({"SOFTWARE_SYSTEM_DEVELOPMENT,Requirements gathering approach","ENGINEERING_PROJECT,Materials / components","BUSINESS_PROJECT,Target market / customers","RESEARCH_BASED_PROJECT,Sampling method","OTHER,Project/research method or approach"})
 void completenessAdaptsToTheProjectWithoutChoosingMissingValues(AcademicProjectType kind,String missing) throws Exception {
  var c=decisions(project(AcademicWorkspaceType.ACADEMIC_PROJECT,kind,"PROJECT_PROPOSAL","[]",List.of(),List.of()),List.of());
  var result=checks.completeness(c,List.of(section(SectionSemanticPurpose.METHODOLOGY,"A proposed method will be selected after review."))).getFirst();
  assertThat(result.missingItems()).contains(missing);assertThat(result.status()).isEqualTo("NEEDS_PROJECT_INPUT");
  if(kind!=AcademicProjectType.RESEARCH_BASED_PROJECT)assertThat(result.missingItems()).doesNotContain("Sampling method");
 }
 @Test void courseworkDoesNotInheritResearchMethodologyRequirements() throws Exception {
  var c=decisions(project(AcademicWorkspaceType.COURSEWORK,null,"COURSEWORK_REPORT","[]",List.of(),List.of()),List.of());
  assertThat(checks.completeness(c,List.of(section(SectionSemanticPurpose.METHODOLOGY,"Compare the assigned arguments.")))).isEmpty();
 }
 @Test void activityListIsNotATimelineAndApprovedMethodDoesNotSupplyDates() throws Exception {
  var c=project(AcademicWorkspaceType.ACADEMIC_PROJECT,AcademicProjectType.OTHER,"PROJECT_PROPOSAL","[]",List.of(),List.of());
  var timeline=new AcademicQualityEngine.Section(UUID.randomUUID(),null,UUID.randomUUID(),"Project Timeline",SectionSemanticPurpose.CUSTOM,"Plan; Design; Evaluate",false,false,0,0,null);
  assertThat(checks.assess(c,List.of(timeline))).anyMatch(i->i.code().equals("TIMELINE_SCHEDULE_INCOMPLETE"));
  var dated=new AcademicQualityEngine.Section(timeline.id(),null,timeline.chapterId(),timeline.heading(),timeline.purpose(),"Week 1: Plan. Weeks 2–3: Design. Week 4: Evaluate.",false,false,0,0,null);
  assertThat(checks.completeness(c,List.of(dated)).getFirst().status()).isEqualTo("COMPLETE");
 }
 @Test void finalDiscussionRequiresActualResultsButProposalDoesNotInventThem() throws Exception {
  var c=project(AcademicWorkspaceType.ACADEMIC_RESEARCH,AcademicProjectType.RESEARCH_BASED_PROJECT,"RESEARCH_REPORT","[]",List.of(),List.of());
  assertThat(checks.assess(c,List.of(section(SectionSemanticPurpose.DISCUSSION,"The discussion will compare actual findings and literature.")))).anyMatch(i->i.code().equals("DISCUSSION_CONCLUSION_RESULT_SUPPORT"));
 }
 @Test void wrongSourceAndExcessiveNumericClaimsAreNotSupportedByTopicalSimilarity() {
  assertThat(ClaimSupportValidator.assess("Digital adoption in Ghana shows improved market access.","Digital adoption in India shows improved market access.").status()).isEqualTo(ClaimSupportValidator.Status.UNSUPPORTED);
  assertThat(ClaimSupportValidator.assess("The study included 250 participants.","The study included 80 participants.").status()).isEqualTo(ClaimSupportValidator.Status.UNSUPPORTED);
  assertThat(ClaimSupportValidator.assess("The study included 80 participants.","The study included 80 participants. It examined access barriers.").status()).isEqualTo(ClaimSupportValidator.Status.SUPPORTED);
  assertThat(ClaimSupportValidator.assess(null,"A source passage").status()).isEqualTo(ClaimSupportValidator.Status.UNCERTAIN);
 }
 @Test void inlineFigureReferenceDoesNotProveAFigureWasActuallyInserted() {
  String id=UUID.randomUUID().toString();assertThat(AcademicArtifactChecks.placedEvidence("{\"type\":\"doc\",\"content\":[{\"type\":\"figureReference\",\"attrs\":{\"figureId\":\""+id+"\"}}]}")).isEmpty();
 }
 @Test void generatedSampleSizesAndSchedulesNeedUserInformationRatherThanAssumptions() throws Exception {
  var c=project(AcademicWorkspaceType.ACADEMIC_RESEARCH,AcademicProjectType.RESEARCH_BASED_PROJECT,"RESEARCH_PROPOSAL","[]",List.of(),List.of());
  var generated=new AcademicQualityEngine.Section(UUID.randomUUID(),null,UUID.randomUUID(),"Sampling",SectionSemanticPurpose.POPULATION_SAMPLING,"A sample of 250 participants will be recruited.",false,true,0,0,null);
  assertThat(checks.assess(c,List.of(generated))).anyMatch(i->i.code().equals("UNAPPROVED_SAMPLE_SIZE"));
  var schedule=new AcademicQualityEngine.Section(UUID.randomUUID(),null,generated.chapterId(),"Project Timeline",SectionSemanticPurpose.CUSTOM,"Weeks 1–4: proposed activities.",false,true,0,0,null);
  assertThat(checks.completeness(c,List.of(schedule)).getFirst().status()).isEqualTo("PARTIAL");
 }
 @Test void unrelatedMethodologyAndContradictoryProjectFactsAreReviewableAcrossChapters() throws Exception {
  var objective=new AcademicProjectContext.Artifact(UUID.randomUUID(),"Evaluate bridge load structural performance",null);
  var c=project(AcademicWorkspaceType.ACADEMIC_PROJECT,AcademicProjectType.ENGINEERING_PROJECT,"PROJECT_PROPOSAL","[{\"label\":\"Project Location\",\"value\":\"Declared region\"}]",List.of(objective),List.of());
  var method=section(SectionSemanticPurpose.METHODOLOGY,"Project Location: Another region. The approach will assess customer purchasing intentions and retail customer demand through structured marketing survey questions.");
  assertThat(checks.assess(c,List.of(method))).extracting(AcademicQualityEngine.Issue::code).contains("OBJECTIVE_METHODOLOGY_ALIGNMENT","APPROVED_PROJECT_FACT_CONFLICT");
 }
}
