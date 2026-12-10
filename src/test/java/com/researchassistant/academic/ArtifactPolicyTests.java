package com.researchassistant.academic;

import com.researchassistant.academic.artifact.*;
import com.researchassistant.academic.quality.*;
import com.researchassistant.reference.metadata.*;
import com.researchassistant.reference.service.CitationClusters;
import com.researchassistant.reference.entity.ReferenceType;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class ArtifactPolicyTests {
    @Test void commandsAreApplicationRequestsAndOrdinaryInstructionsStaySeparate() {
        var input=GenerationInstructions.parse("Keep the discussion concise.\n/table compare reviewed studies\n/image show the proposed process\n/chart Yes=12, No=8");
        assertThat(input.text()).isEqualTo("Keep the discussion concise.");
        assertThat(input.artifacts()).extracting(GenerationInstructions.Request::type).containsExactly("TABLE","IMAGE","CHART");
        assertThatThrownBy(()->GenerationInstructions.parse("/unknown do something")).isInstanceOfSatisfying(com.researchassistant.common.error.CodedApiException.class,e->assertThat(e.getCode()).isEqualTo("UNKNOWN_GENERATION_COMMAND"));
        assertThatThrownBy(()->GenerationInstructions.parse("/chart")).isInstanceOfSatisfying(com.researchassistant.common.error.CodedApiException.class,e->assertThat(e.getCode()).isEqualTo("ARTIFACT_INSTRUCTION_REQUIRED"));
        assertThat(GenerationInstructions.parse(null).artifacts()).isEmpty();
    }
    private CitationMetadata source(String title,String author,int year){return new CitationMetadata(ReferenceType.REPORT,title,CitationMetadata.parseAuthors(author),year,"Example publication",null,null,null,null,null,null);}
    @Test void identifierResolutionDoesNotEstablishSourceIdentity() {
        var paper=source("Evaluation of community transport access","Mensah, Ama",2024);
        assertThat(BibliographicIdentity.compare(paper,source("Evaluation of Community Transport Access","Mensah, Ama",2024))).isEqualTo(BibliographicIdentity.Match.MATCH);
        assertThat(BibliographicIdentity.compare(paper,source("Experimental measurement of marine biodiversity","Jones, Anna",2011))).isEqualTo(BibliographicIdentity.Match.MISMATCH);
        assertThat(BibliographicIdentity.compare(source("Unknown","Unknown",2024),paper)).isEqualTo(BibliographicIdentity.Match.UNCERTAIN);
        var conflictingContainer=new CitationMetadata(ReferenceType.REPORT,paper.title(),paper.authors(),paper.year(),"Marine biology research",null,null,null,null,null,null);
        assertThat(BibliographicIdentity.compare(paper,conflictingContainer)).isEqualTo(BibliographicIdentity.Match.UNCERTAIN);
    }
    @Test void malformedHeaderAuthorsAreNeverVerifiedRegardlessOfIdentifierProvenance() {
        for(String author:List.of("Received, Accepted","Published, Journal","Contents Lists Available","Journal Homepage"))assertThat(ReferenceMetadataQuality.assess(source("A valid study title",author,2024),"DOI",1,Map.of()).citationReady()).isFalse();
    }
    @Test void citationsAreClusteredAndDeduplicatedByTheApplication() {
        assertThat(CitationClusters.text("A claim (Choruma et al., 2024) (Addison et al., 2024)." )).isEqualTo("A claim (Addison et al., 2024; Choruma et al., 2024).");
        assertThat(CitationClusters.text("A claim (Mensah, 2024) (Mensah, 2024)." )).isEqualTo("A claim (Mensah, 2024).");
        assertThat(CitationClusters.text("A claim [2][1][2].")).isEqualTo("A claim [1], [2].");
    }
    @Test void phantomArtifactsAndStaleEvidenceStatementsAreReviewFindings() {
        assertThat(AcademicArtifactChecks.missing("The relationships are represented in the figure below. Table 2.1 shows the comparison. The chart illustrates responses.","{\"type\":\"doc\",\"content\":[]}")).containsExactly("MISSING_REFERENCED_FIGURE","MISSING_REFERENCED_TABLE","MISSING_REFERENCED_CHART");
        assertThat(AcademicArtifactChecks.missing("Figure 9.9 shows the process.","{\"type\":\"doc\",\"content\":[{\"type\":\"figure\"}]}",List.of("Figure 2.1"))).contains("MISSING_REFERENCED_FIGURE");
        assertThat(AcademicArtifactChecks.missing("Figure 2.1 shows the process.","{\"type\":\"doc\",\"content\":[{\"type\":\"figure\"}]}",List.of("Figure 2.1"))).isEmpty();
        assertThat(AcademicArtifactChecks.missing("Figure 2.1 shows the process discussed earlier.","{\"type\":\"doc\",\"content\":[]}",List.of("Figure 2.1"))).isEmpty();
        assertThat(AcademicArtifactChecks.staleEvidenceStatement("No scholarly evidence was supplied.",2)).isTrue();
        assertThat(AcademicArtifactChecks.staleEvidenceStatement("No scholarly evidence was supplied.",0)).isFalse();
    }
    @Test void localProviderProducesRealPngArtifactsFromSuppliedConceptsAndNumbers() throws Exception {
        var renderer=new AcademicArtifactRenderer();
        for(byte[] bytes:List.of(renderer.diagram(List.of("Declared concept A","Declared concept B")),renderer.chart(List.of("Yes","No"),List.of(12d,8d),"BAR"),renderer.chart(List.of("Yes","No"),List.of(12d,8d),"PIE")))assertThat(javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes)).getWidth()).isGreaterThan(100);
    }
}
