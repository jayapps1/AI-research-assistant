package com.researchassistant.academic;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.academic.context.*;
import com.researchassistant.academic.quality.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.service.AcademicDocumentPolicy;
import com.researchassistant.project.dto.ProjectBriefDto;
import com.researchassistant.project.entity.*;
import com.researchassistant.rag.dto.request.SubmitRagQueryRequest;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class UniversalAcademicPolicyTests {
    final ObjectMapper json=new ObjectMapper();
    final ProjectContextSelector selector=new ProjectContextSelector();
    final AcademicQualityEngine quality=new AcademicQualityEngine(new AcademicTextSimilarity());
    AcademicProjectContext project(AcademicWorkspaceType workspace,AcademicProjectType type,String document,String details,
            List<AcademicProjectContext.Artifact> objectives,List<AcademicProjectContext.Artifact> questions) throws Exception {
        var brief=json.readValue("{\"problemBeingAddressed\":\"A supplied project need\",\"proposedSolution\":\"A supplied approach\",\"projectContext\":\"Declared location\",\"customDetails\":"+details+"}",ProjectBriefDto.class);
        return new AcademicProjectContext(UUID.randomUUID(),UUID.randomUUID(),workspace,type,document,"Declared project title","Declared description",Map.of("Institution","Example Institution","Programme","Approved programme"),brief,null,objectives,questions,List.of(),"Approved problem","Recorded methodology","","Approved template",List.of(),new AcademicProjectContext.EvidenceState(0,0,0,0));
    }
    AcademicQualityEngine.Section section(SectionSemanticPurpose purpose,String body) {
        return new AcademicQualityEngine.Section(UUID.randomUUID(),null,UUID.randomUUID(),purpose.name(),purpose,body,false,false,0,0,null);
    }
    @ParameterizedTest
    @CsvSource({"ACADEMIC_PROJECT,SOFTWARE_SYSTEM_DEVELOPMENT,PROJECT_PROPOSAL,Programming Language,Java",
        "ACADEMIC_RESEARCH,RESEARCH_BASED_PROJECT,RESEARCH_PROPOSAL,Sampling Technique,Stratified Random Sampling",
        "ACADEMIC_PROJECT,ENGINEERING_PROJECT,PROJECT_PROPOSAL,Construction Material,Reinforced Concrete",
        "ACADEMIC_PROJECT,BUSINESS_PROJECT,FINAL_PROJECT_REPORT,Revenue Model,Transaction Commission",
        "COURSEWORK,GENERAL_ACADEMIC_PROJECT,COURSEWORK_REPORT,Case Context,Community case study",
        "ACADEMIC_PROJECT,OTHER,OTHER,Fire Appliance Type,Water Tender"})
    void oneSelectorAcceptsEveryDisciplineAndArbitraryUserFacts(AcademicWorkspaceType workspace,AcademicProjectType type,String document,String label,String value) throws Exception {
        var c=project(workspace,type,document,"[{\"label\":\""+label+"\",\"value\":\""+value+"\"},{\"label\":\"Empty detail\",\"value\":\"\"}]",List.of(),List.of());
        assertThat(selector.select(c,SectionSemanticPurpose.METHODOLOGY,"Case Context")).contains(value,"PLANNED","Example Institution","Approved programme","not external scholarly proof").doesNotContain("Empty detail");
        assertThat(selector.summary(c)).contains(value);
        assertThat(quality.assess(c,List.of(section(SectionSemanticPurpose.SCOPE,"The project scope follows the declared context.")),"current")).noneMatch(i->i.code().equals("UNSUPPORTED_COMPLETED_WORK_CLAIM"));
    }
    @Test void backgroundDoesNotReceiveTechnologyOrSamplingAndCustomFactsAreNotEvidence() throws Exception {
        var c=project(AcademicWorkspaceType.ACADEMIC_RESEARCH,AcademicProjectType.RESEARCH_BASED_PROJECT,"RESEARCH_PROPOSAL","[{\"label\":\"Programming Language\",\"value\":\"Java\"},{\"label\":\"Sampling Technique\",\"value\":\"Stratified Random Sampling\"},{\"label\":\"Study Area\",\"value\":\"Declared location\"}]",List.of(),List.of());
        assertThat(selector.select(c,SectionSemanticPurpose.BACKGROUND,"")).contains("Declared location").doesNotContain("Java","Stratified Random Sampling");
        assertThat(quality.assess(c,List.of(section(SectionSemanticPurpose.SCOPE,"This study's chosen location is Declared location.")),"current")).noneMatch(i->i.code().equals("UNCITED_EXTERNAL_CLAIM"));
        assertThat(quality.assess(c,List.of(section(SectionSemanticPurpose.BACKGROUND,"Researchers found that 35 percent of respondents face a barrier.")),"current")).anyMatch(i->i.code().equals("UNCITED_EXTERNAL_CLAIM"));
    }
    @ParameterizedTest @CsvSource({"Determine factors influencing uptake,What factors affect uptake?","Evaluate structural performance,How does the proposed structure perform under defined loads?","Develop product search functionality,How can users search and compare products?","Assess customer demand,What level of demand exists among target customers?"})
    void objectiveQuestionAlignmentIsNotDisciplineSpecific(String objective,String question) throws Exception {
        var c=project(AcademicWorkspaceType.ACADEMIC_PROJECT,AcademicProjectType.OTHER,"PROJECT_PROPOSAL","[]",List.of(new AcademicProjectContext.Artifact(UUID.randomUUID(),objective,null)),List.of(new AcademicProjectContext.Artifact(UUID.randomUUID(),question,null)));
        assertThat(quality.assess(c,List.of(),"current")).noneMatch(i->i.code().equals("UNMAPPED_OBJECTIVE")||i.code().equals("UNMAPPED_QUESTION"));
    }
    @Test void mismatchesExtraQuestionsAndExplicitApprovedLinksAreReportedWithoutRewriting() throws Exception {
        var objective=new AcademicProjectContext.Artifact(UUID.randomUUID(),"Evaluate structural performance",null);
        var question=new AcademicProjectContext.Artifact(UUID.randomUUID(),"What level of demand exists among target customers?",null);
        var c=project(AcademicWorkspaceType.ACADEMIC_PROJECT,AcademicProjectType.ENGINEERING_PROJECT,"PROJECT_PROPOSAL","[]",List.of(objective),List.of(question));
        assertThat(quality.assess(c,List.of(),"current")).extracting(AcademicQualityEngine.Issue::code).contains("UNMAPPED_OBJECTIVE","UNMAPPED_QUESTION");
        assertThat(c.objectives()).containsExactly(objective);
        var linked=project(c.workspaceType(),c.projectType(),c.documentType(),"[]",List.of(objective),List.of(new AcademicProjectContext.Artifact(question.id(),question.text(),objective.id())));
        assertThat(quality.assess(linked,List.of(),"current")).noneMatch(i->i.code().startsWith("UNMAPPED"));
    }
    @Test void proposalsRejectCompletedStudyEngineeringBusinessAndSoftwareClaimsButAllowPriorLiterature() {
        for(String body:List.of("The study was conducted in the declared location.","The prototype was tested successfully.","The business improved customer outcomes.","The system was implemented.","We collected data from participants.")) {
            assertThatThrownBy(()->AcademicDocumentPolicy.validate("RESEARCH_PROPOSAL",body)).hasMessageContaining("proposal");
        }
        AcademicDocumentPolicy.validate("PROJECT_PROPOSAL","The proposed approach will be evaluated. Prior research showed that testing demonstrated a limitation.");
        AcademicDocumentPolicy.validate("RESEARCH_PROPOSAL","Doe et al. (2020) reported that the system reduced delays.");
        AcademicDocumentPolicy.validate("RESEARCH_PROPOSAL","Mensah [[citation:aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa]] reported that testing demonstrated a limitation.");
        assertThatThrownBy(()->AcademicDocumentPolicy.validate("RESEARCH_PROPOSAL","Doe et al. (2020) reported that the system reduced delays. The study was conducted successfully.")).hasMessageContaining("proposal");
        assertThat(AcademicDocumentPolicy.parse("FINAL_RESEARCH_REPORT")).isEqualTo(ResearchReportType.RESEARCH_REPORT);
    }
    @Test void finalWorkNeedsActualEvidenceAndCourseworkDoesNotRequireResearchArtifacts() throws Exception {
        var c=project(AcademicWorkspaceType.ACADEMIC_RESEARCH,AcademicProjectType.RESEARCH_BASED_PROJECT,"RESEARCH_REPORT","[]",List.of(),List.of());
        assertThat(quality.assess(c,List.of(section(SectionSemanticPurpose.FINDINGS,"The results showed improvement.")),"current")).anyMatch(i->i.code().equals("UNSUPPORTED_COMPLETED_WORK_CLAIM"));
        var coursework=project(AcademicWorkspaceType.COURSEWORK,AcademicProjectType.GENERAL_ACADEMIC_PROJECT,"COURSEWORK_REPORT","[]",List.of(),List.of());
        assertThat(quality.assess(coursework,List.of(section(SectionSemanticPurpose.CONCLUSIONS,"The argument supports the conclusion within the case context.")),"current")).isEmpty();
        assertThat(AcademicSectionPolicies.resolve(SectionSemanticPurpose.CONCLUSIONS,null,"COURSEWORK_REPORT",AcademicWorkspaceType.COURSEWORK)).isEqualTo(SectionGenerationPolicy.CONTEXTUAL_AI);
        assertThat(AcademicSectionPolicies.resolve(SectionSemanticPurpose.IMPLEMENTATION,null,"FINAL_PROJECT_REPORT",AcademicWorkspaceType.ACADEMIC_PROJECT)).isEqualTo(SectionGenerationPolicy.PROJECT_EVIDENCE_REQUIRED);
    }
    @Test void semanticRepetitionIsAdvisoryAndChangedMeasurementsAreNotDuplicates() throws Exception {
        String first="The assessment of the proposed approach examines the relationship between the defined components and their operational constraints. The analysis of these relationships determines the evaluation criteria and provides a consistent basis for interpreting the available observations and documenting the declared limitations of the approach.";
        String second=first.replace("assessment","evaluation").replace("examin", "analyz").replace("constraints","limitations");
        var c=project(AcademicWorkspaceType.ACADEMIC_PROJECT,AcademicProjectType.OTHER,"PROJECT_PROPOSAL","[]",List.of(),List.of());
        assertThat(quality.assess(c,List.of(section(SectionSemanticPurpose.BACKGROUND,first),section(SectionSemanticPurpose.DISCUSSION,second)),"current")).anyMatch(i->i.code().equals("SUBSTANTIAL_SECTION_REPETITION")&&i.severity().equals("WARNING"));
        assertThat(new AcademicTextSimilarity().repeated(first+" Observed value 120.",second+" Observed value 150.")).isFalse();
    }
    @Test void structuredCitationFigureAndTableChecksDoNotTrustDisplayText() throws Exception {
        UUID reference=UUID.randomUUID(),evidence=UUID.randomUUID();
        String document=json.writeValueAsString(Map.of("type","doc","content",List.of(
                Map.of("type","citation","attrs",Map.of("referenceId",reference,"label","A plausible display label")),
                Map.of("type","figureReference","attrs",Map.of("evidenceId",evidence)),
                Map.of("type","table","content",List.of()))));
        var bindings=new AcademicDocumentBindings().inspect(document);
        assertThat(bindings.references()).containsExactly(reference);assertThat(bindings.evidence()).containsExactly(evidence);
        assertThat(bindings.problems()).extracting(AcademicDocumentBindings.Problem::code).containsExactly("EMPTY_TABLE");
        assertThat(new AcademicDocumentBindings().inspect(document.replace(reference.toString(),"not-a-reference")).problems()).extracting(AcademicDocumentBindings.Problem::code).contains("INVALID_EDITOR_CITATION");
    }
    @Test void internalEvidenceMarkersAreIntegrityErrorsAcrossDisciplines() throws Exception {
        var c=project(AcademicWorkspaceType.ACADEMIC_RESEARCH,AcademicProjectType.RESEARCH_BASED_PROJECT,"RESEARCH_PROPOSAL","[]",List.of(),List.of());
        assertThat(quality.assess(c,List.of(section(SectionSemanticPurpose.LITERATURE_REVIEW,"A supported claim [E1].")),"current")).anyMatch(i->i.code().equals("INTERNAL_EVIDENCE_MARKER")&&i.severity().equals("ERROR"));
    }
    @Test void gapConfidenceUsesCoverageQualityAndComparabilityAndNeverLicensesUniversalAbsence() {
        assertThat(GapConfidencePolicy.assess(2,2,1,false,false).level()).isEqualTo("LOW");
        assertThat(GapConfidencePolicy.assess(5,4,3,false,false).level()).isEqualTo("MODERATE");
        assertThat(GapConfidencePolicy.assess(9,8,4,false,false).level()).isEqualTo("HIGH");
        assertThat(GapConfidencePolicy.assess(9,8,4,true,false).level()).isEqualTo("LOW");
        assertThat(GapConfidencePolicy.assess(9,8,4,false,false).reason()).contains("not proof of universal absence");
    }
    @Test void clientCannotClaimServerAcademicContextWasAlreadyIncluded() throws Exception {
        var request=json.readValue("{\"question\":\"A question\",\"academicContextIncluded\":true}",SubmitRagQueryRequest.class);
        assertThat(request.academicContextIncluded()).isFalse();
    }
}
