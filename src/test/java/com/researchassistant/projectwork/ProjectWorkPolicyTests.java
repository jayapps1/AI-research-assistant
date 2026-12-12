package com.researchassistant.projectwork;
import org.junit.jupiter.api.Test;
import java.util.*;
import com.researchassistant.project.entity.*;
import com.researchassistant.template.dto.TemplateIntelligence;
import com.researchassistant.common.error.CodedApiException;
import static com.researchassistant.projectwork.ProjectWorkDtos.*;
import static org.assertj.core.api.Assertions.*;

class ProjectWorkPolicyTests {
    @Test void softwareAndLegacySoftwareUseOperationalModules() {
        var p=new ResearchProject();p.setWorkspaceType(AcademicWorkspaceType.ACADEMIC_PROJECT);p.setAcademicProjectType(AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT);
        assertThat(ProjectWorkflowDefinitions.resolve(p,null,null)).extracting(TemplateIntelligence.Module::key)
            .containsExactly("OVERVIEW","REQUIREMENTS","SYSTEM_DESIGN","DATABASE","IMPLEMENTATION","TESTING","EVIDENCE");
    }
    @Test void quantitativeQualitativeAndCourseworkAreDistinctAndDoNotInventCodingCapabilities() {
        var p=new ResearchProject();p.setWorkspaceType(AcademicWorkspaceType.ACADEMIC_RESEARCH);p.setResearchType("QUANTITATIVE_SURVEY");
        assertThat(ProjectWorkflowDefinitions.resolve(p,null,null)).extracting(TemplateIntelligence.Module::key).contains("POPULATION_SAMPLING","INSTRUMENT","DATASET").doesNotContain("DATABASE","IMPLEMENTATION");
        p.setResearchType("QUALITATIVE_RESEARCH");
        var modules=ProjectWorkflowDefinitions.resolve(p,null,null);
        assertThat(modules).extracting(TemplateIntelligence.Module::key).contains("PARTICIPANTS","CODING_PREPARATION").doesNotContain("POPULATION_SAMPLING");
        assertThat(modules.stream().filter(m->m.key().equals("CODING_PREPARATION")).map(ProjectWorkflowDefinitions::definition).findFirst().orElseThrow().editor()).isEqualTo("NOTES");
        p.setWorkspaceType(AcademicWorkspaceType.COURSEWORK);
        assertThat(ProjectWorkflowDefinitions.resolve(p,null,null)).extracting(TemplateIntelligence.Module::key).containsExactly("BRIEF","OUTLINE","RESEARCH_NOTES","DRAFT_WORK","EVIDENCE");
    }
    @Test void declaredTemplateControlsWorkflowAndRetainsOptionalFlags() {
        var p=new ResearchProject();p.setWorkspaceType(AcademicWorkspaceType.ACADEMIC_PROJECT);
        var profile=new TemplateIntelligence.Profile(1,List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),null,List.of(),
            List.of(new TemplateIntelligence.Module("EVIDENCE","Evidence",false,List.of(),List.of(),List.of())),List.of(),List.of(),List.of());
        var modules=ProjectWorkflowDefinitions.resolve(p,profile,null);
        assertThat(modules).hasSize(1);assertThat(modules.getFirst().required()).isFalse();
    }
    @Test void unspecifiedAndLiteratureResearchDoNotRequireEmpiricalSamplingOrDatasets() {
        var p=new ResearchProject();p.setWorkspaceType(AcademicWorkspaceType.ACADEMIC_RESEARCH);
        assertThat(ProjectWorkflowDefinitions.resolve(p,null,null).stream().filter(m->Set.of("POPULATION_SAMPLING","DATASET").contains(m.key()))).allMatch(m->!m.required());
        p.setResearchType("LITERATURE_BASED_RESEARCH");
        assertThat(ProjectWorkflowDefinitions.resolve(p,null,null)).extracting(TemplateIntelligence.Module::key).contains("LITERATURE_NOTES","EVIDENCE").doesNotContain("POPULATION_SAMPLING","DATASET","IMPLEMENTATION");
    }
    @Test void researchBasedProjectsUseResearchEvenWithAnUnrestrictedGenericProjectProfile() {
        var p=new ResearchProject();p.setWorkspaceType(AcademicWorkspaceType.ACADEMIC_PROJECT);p.setAcademicProjectType(AcademicProjectType.RESEARCH_BASED_PROJECT);
        var profile=new TemplateIntelligence.Profile(1,List.of(AcademicWorkspaceType.ACADEMIC_PROJECT),List.of(),List.of(),List.of(),List.of(),List.of(),List.of(),null,List.of(),
            List.of(new TemplateIntelligence.Module("IMPLEMENTATION","Implementation",true,List.of(),List.of(),List.of())),List.of(),List.of(),List.of());
        assertThat(ProjectWorkflowDefinitions.resolve(p,profile,null)).extracting(TemplateIntelligence.Module::key).contains("STUDY_SETUP","RESEARCH_DESIGN","EVIDENCE").doesNotContain("IMPLEMENTATION");
    }
    ModuleState module(String key,boolean required,int completed,int total) {
        return new ModuleState(key,key,"","",1,required,ModuleStatus.IN_PROGRESS,ProjectIntelligenceService.percent(completed,total),0,List.of(),List.of(),List.of(),List.of(),List.of(),List.of(new Check(key,key,completed,total)));
    }
    @Test void onlyRealRequiredMilestonesDetermineOverallCompletion() {
        assertThat(ProjectIntelligenceService.overall(List.of(module("required",true,1,2),module("optional",false,0,100)))).isEqualTo(50);
        assertThat(ProjectIntelligenceService.overall(List.of(module("required",true,0,2)))).isZero();
        assertThat(ProjectIntelligenceService.overall(List.of(module("optional",false,0,100)))).isNull();
        assertThat(ProjectIntelligenceService.percent(0,0)).isNull();
    }
    @Test void evidenceStatusAndBlockedStatusExplainMissingRequirements() {
        assertThat(ProjectIntelligenceService.status(List.of(new Check("DESIGN","Design documented",1,1),new Check("EVIDENCE_DIAGRAM","Diagram",0,1)),false)).isEqualTo(ModuleStatus.MISSING_EVIDENCE);
        assertThat(ProjectIntelligenceService.status(List.of(new Check("TESTING","Testing",0,1)),true)).isEqualTo(ModuleStatus.BLOCKED);
    }
    @Test void headingsEmptyMarkupAndUnacceptedPreviewsDoNotCountAsMeaningfulContent() {
        assertThat(ProjectIntelligenceService.meaningful(null)).isFalse();assertThat(ProjectIntelligenceService.meaningful("<p>&nbsp;</p>")).isFalse();
        assertThat(ProjectIntelligenceService.meaningful("Enter your detailed methodology here")).isFalse();
        assertThat(ProjectIntelligenceService.meaningful("A saved architecture description documents the selected components.")).isTrue();
    }
    @Test void testsRequireActualResultsAndCannotUseImplementationStatuses() {
        var bad=new WorkInput(RecordKind.TEST_CASE,"Test","",WorkStatus.PASSED,true,"","",TestType.SYSTEM,"Expected success","",null,null,null,List.of(),null);
        assertThatThrownBy(()->ProjectWorkService.validate(bad)).isInstanceOf(CodedApiException.class).hasMessageContaining("actual result");
        var unresolved=new WorkInput(RecordKind.TEST_CASE,"Test","",WorkStatus.NOT_EXECUTED,true,"","",TestType.SYSTEM,"Expected success","",null,null,null,List.of(),null);
        assertThatCode(()->ProjectWorkService.validate(unresolved)).doesNotThrowAnyException();
        var wrong=new WorkInput(RecordKind.TEST_CASE,"Test","",WorkStatus.IMPLEMENTED,true,"","",TestType.SYSTEM,"Expected success","",null,null,null,List.of(),null);
        assertThatThrownBy(()->ProjectWorkService.validate(wrong)).isInstanceOf(CodedApiException.class);
    }
}
