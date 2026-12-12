package com.researchassistant.copilot;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class CopilotWireContractTests {
    @Test void omittedOptionalSourceFlagDefaultsToProjectOnlyWithProductionJackson() {
        var json=tools.jackson.databind.json.JsonMapper.builder().build();
        var selection=json.readValue("{\"area\":\"REPORT\",\"moduleKey\":null}",CopilotDtos.Selection.class);
        assertThat(selection.includeSources()).isFalse();
        assertThat(json.writeValueAsString(selection)).contains("\"includeSources\":false");
    }
}
