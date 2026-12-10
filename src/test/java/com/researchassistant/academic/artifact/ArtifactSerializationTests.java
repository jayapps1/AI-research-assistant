package com.researchassistant.academic.artifact;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ArtifactSerializationTests {
    @Test void httpAndPreviewCachePreserveFigureJson() throws Exception {
        var internal=new ObjectMapper();
        var node=internal.readTree("{\"type\":\"figure\",\"attrs\":{\"src\":\"data:image/png;base64,AQID\"}}");
        var outcome=new SectionArtifactService.Outcome(UUID.randomUUID(),"IMAGE","Illustration","READY",null,null,node,node);
        var http=new tools.jackson.databind.json.JsonMapper();
        var response=http.readTree(http.writeValueAsString(outcome));
        assertThat(response.path("node").path("attrs").path("src").asText()).isEqualTo("data:image/png;base64,AQID");
        var cached=internal.readValue(internal.writeValueAsString(outcome),SectionArtifactService.Outcome.class);
        assertThat(cached.node()).isEqualTo(node);
    }
}
