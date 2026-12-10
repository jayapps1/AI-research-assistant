package com.researchassistant.academic;
import com.researchassistant.academic.artifact.*;
import com.researchassistant.academic.quality.HumanAcademicWritingPolicy;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
class MultimodalWritingContractTests {
 @Test void writingPolicyRespectsProposalTenseAndVisualAuthority(){assertThat(HumanAcademicWritingPolicy.writingVoiceInstructions()).contains("PROJECT_PROPOSAL","verified evidence","temporary visual references","Never invent a figure number","detector evasion");}
 @Test void canonicalCommandsHaveExecutionAndArgumentPolicies(){for(var c:CommandDefinitionRegistry.ALL_COMMANDS){assertThat(CommandDefinitionRegistry.find(c.command())).contains(c);assertThat(CommandDefinitionRegistry.EXECUTION_TYPES).contains(c.executionType());assertThat(c.argumentPolicy()).isNotBlank();assertThat(c.artifactType()).isNotBlank();}}
 @Test void unavailableIllustrationProviderDoesNotPretendToRender(){var provider=new DisabledAcademicVisualGenerationProvider();assertThat(provider.available()).isFalse();assertThatThrownBy(()->provider.generate(new AcademicVisualGenerationProvider.Request(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"concept",List.of()))).hasMessageContaining("not currently available");}
 @Test void rendererPreservesLongLabelsAndValidNumericContracts()throws Exception {var renderer=new AcademicArtifactRenderer();var png=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(renderer.diagram(List.of("Long supplied component label ".repeat(15),"Another component"))));assertThat(png.getWidth()).isEqualTo(1600);assertThat(png.getHeight()).isGreaterThan(300);assertThatThrownBy(()->renderer.chart(List.of("A"),List.of(Double.NaN),"BAR")).isInstanceOf(IllegalArgumentException.class);}
}
