package com.researchassistant.academic;
import com.researchassistant.academic.artifact.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.service.AcademicSectionGuidanceRegistry;
import com.researchassistant.common.error.CodedApiException;
import com.researchassistant.project.entity.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class DraftAssistantContractTests {
    @Test void everyAdvertisedCommandParsesToAnImplementedRouterType() {
        for(var command:CommandDefinitionRegistry.ALL_COMMANDS) {
            assertThat(command.executionSupported()).isTrue();
            var parsed=GenerationInstructions.parse(command.command()+" Given=2, Other=3");
            assertThat(parsed.artifacts().getFirst().type()).isEqualTo(command.executionType());
            assertThat(CommandDefinitionRegistry.EXECUTION_TYPES).contains(command.executionType());
            for(String alias:command.aliases())assertThat(GenerationInstructions.parse(alias+" Given=2").artifacts().getFirst().type()).isEqualTo(command.executionType());
        }
    }
    @Test void normalisationPreservesArgumentsAndBareDiagramUsesContext() {
        var parsed=GenerationInstructions.parse("Keep concise.\n  /DIAGRAM  Preserve Case -> API/v1  \n/flowchart Intake -> Review\n/cite");
        assertThat(parsed.text()).isEqualTo("Keep concise.");
        assertThat(parsed.artifacts()).extracting(GenerationInstructions.Request::type).containsExactly("DIAGRAM","FLOWCHART","CITATION");
        assertThat(parsed.artifacts().getFirst().instruction()).isEqualTo("Preserve Case -> API/v1");
        assertThat(GenerationInstructions.parse("/diagram").artifacts().getFirst().instruction()).isNotBlank();
    }
    @Test void unknownCommandHasStructuredDiagnosticsAndChartIsPrevalidated() {
        assertThatThrownBy(()->GenerationInstructions.parse("/unknown a" )).isInstanceOfSatisfying(CodedApiException.class,e->{
            assertThat(e.getCode()).isEqualTo("UNKNOWN_GENERATION_COMMAND");
            assertThat(e.getDetails()).containsEntry("command","/unknown").containsKey("supportedCommands").containsKey("suggestedCommand");
        });
        assertThatThrownBy(()->GenerationInstructions.parse("/chart")).isInstanceOfSatisfying(CodedApiException.class,e->assertThat(e.getCode()).isEqualTo("ARTIFACT_INSTRUCTION_REQUIRED"));
    }
    @Test void explicitTypeThenParentThenHeadingAndUnknownResolveDeterministically() {
        var parent=new ResearchReportSection();parent.setSemanticPurpose(SectionSemanticPurpose.METHODOLOGY);
        var child=new ResearchReportSection();child.setHeading("Details");child.setParentSection(parent);
        assertThat(child.resolveSemanticPurpose()).isEqualTo(SectionSemanticPurpose.METHODOLOGY);
        child.setType(ReportSectionType.BACKGROUND);assertThat(child.resolveSemanticPurpose()).isEqualTo(SectionSemanticPurpose.BACKGROUND);
        child.setSemanticPurpose(SectionSemanticPurpose.LITERATURE_REVIEW);assertThat(child.resolveSemanticPurpose()).isEqualTo(SectionSemanticPurpose.LITERATURE_REVIEW);
        var inferred=new ResearchReportSection();inferred.setHeading("1.2 Problem Statement");assertThat(inferred.resolveSemanticPurpose()).isEqualTo(SectionSemanticPurpose.PROBLEM_STATEMENT);
        inferred.setHeading("Unclassified Notes");assertThat(inferred.resolveSemanticPurpose()).isEqualTo(SectionSemanticPurpose.CUSTOM);
    }
    @Test void guidanceDistinguishesRequirementsAndProposal() {
        var registry=new AcademicSectionGuidanceRegistry();
        var functional=registry.resolve(SectionSemanticPurpose.SYSTEM_REQUIREMENTS,AcademicWorkspaceType.ACADEMIC_PROJECT,null,"PROJECT_PROPOSAL","Functional Requirements");
        var quality=registry.resolve(SectionSemanticPurpose.SYSTEM_REQUIREMENTS,AcademicWorkspaceType.ACADEMIC_PROJECT,null,"PROJECT_PROPOSAL","Non-Functional Requirements");
        assertThat(functional.purpose()).isEqualTo("FUNCTIONAL_REQUIREMENTS");assertThat(functional.helperText()).contains("behaviours");
        assertThat(quality.purpose()).isEqualTo("NON_FUNCTIONAL_REQUIREMENTS");assertThat(quality.helperText()).contains("measurable");
        assertThat(quality.proposalGuidance()).contains("planned");
        assertThat(registry.resolve(SectionSemanticPurpose.OBJECTIVES,AcademicWorkspaceType.ACADEMIC_PROJECT,null,"PROJECT_PROPOSAL","Justification").purpose()).isEqualTo("OBJECTIVES");
    }
}
