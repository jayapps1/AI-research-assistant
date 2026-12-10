package com.researchassistant.academic;

import com.researchassistant.academic.artifact.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class AcademicDiagramRoutingTests {
    @Test void hierarchyCentersParentAboveItsChildren() throws Exception {
        var definition=AcademicDiagramDefinition.mermaid("Root[Research platform] --> Intake[Intake]; Root --> Review[Review]; Root --> Approval[Approval]");
        var renderer=new AcademicDiagramRenderer();
        var layout=renderer.layout(definition);
        var root=layout.boxes().get("Root");
        var left=layout.boxes().get("Intake");
        var right=layout.boxes().get("Approval");
        assertThat(root.x()+root.width()/2).isEqualTo((left.x()+right.x()+right.width())/2);
        assertThat(left.y()).isGreaterThan(root.y()+root.height());
        var directory=java.nio.file.Path.of("target/multimodal-acceptance");
        java.nio.file.Files.createDirectories(directory);
        java.nio.file.Files.write(directory.resolve("hierarchy-renderer.png"),renderer.render(definition));
    }
    @Test void branchingFlowchartPreservesLabelsAndFeedback() throws Exception {
        var definition=AcademicDiagramDefinition.mermaid("Start([Start]) --> Check{Valid?}; Check -->|Yes| End([End]); Check -->|No| Start");
        definition.requireFlowchartSemantics();
        assertThat(definition.edges()).extracting(AcademicDiagramDefinition.Edge::label).contains("Yes","No");
        var renderer=new AcademicDiagramRenderer();
        var layout=renderer.layout(definition);
        assertThat(layout.feedback()).hasSize(1);
        assertThat(layout.width()-layout.boxes().values().stream().mapToInt(b->b.x()+b.width()).max().orElseThrow()).isGreaterThan(260);
        var png=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(renderer.render(definition)));
        assertThat(png.getWidth()).isEqualTo(layout.width());
    }

    @Test void wideArchitectureReservesLanesForSpilledRanks() {
        var nodes=new ArrayList<AcademicDiagramDefinition.Node>();
        nodes.add(new AcademicDiagramDefinition.Node("root","Application",AcademicDiagramDefinition.Shape.PROCESS,""));
        var edges=new ArrayList<AcademicDiagramDefinition.Edge>();
        for(int i=0;i<8;i++) {
            nodes.add(new AcademicDiagramDefinition.Node("n"+i,"Component "+i,AcademicDiagramDefinition.Shape.PROCESS,""));
            edges.add(new AcademicDiagramDefinition.Edge("root","n"+i,"Uses"));
        }
        edges.add(new AcademicDiagramDefinition.Edge("n0","root","Returns"));
        var definition=new AcademicDiagramDefinition("Architecture",nodes,edges);
        var layout=new AcademicDiagramRenderer().layout(definition);
        assertThat(layout.boxes()).hasSize(9);
        var boxes=new ArrayList<>(layout.boxes().values());
        for(int i=0;i<boxes.size();i++)for(int j=i+1;j<boxes.size();j++) {
            var a=boxes.get(i);var b=boxes.get(j);
            assertThat(new java.awt.Rectangle(a.x(),a.y(),a.width(),a.height()).intersects(new java.awt.Rectangle(b.x(),b.y(),b.width(),b.height()))).isFalse();
        }
    }

    @Test void feedbackBranchLeavesDecisionThroughADistinctSidePort() throws Exception {
        var definition=AcademicDiagramDefinition.mermaid("Start([Start]) --> Check{Valid?}; Check -->|Yes| End([End]); Check -->|No| Start");
        var renderer=new AcademicDiagramRenderer();var layout=renderer.layout(definition);
        var decision=layout.boxes().get("Check");
        var png=javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(renderer.render(definition)));
        assertThat(png.getRGB(decision.x()+decision.width()+10,decision.y()+decision.height()/2)&0xFFFFFF).isNotEqualTo(0xFFFFFF);
    }

    @Test void decisionWithUnlabelledBranchesIsRejected() {
        var definition=AcademicDiagramDefinition.mermaid("A{Valid?} --> B[Accept]; A --> C[Reject]");
        assertThatThrownBy(definition::requireFlowchartSemantics).hasMessageContaining("distinctly labelled");
    }
}
