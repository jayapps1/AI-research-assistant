package com.researchassistant.project.service;

import com.researchassistant.project.dto.ProjectBriefDto;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ProjectBriefSerializationTests {
    @Test void legacyAndArrayPayloadsBehaveIdenticallyInInternalAndHttpMappers() throws Exception {
        var internal=new com.fasterxml.jackson.databind.ObjectMapper();
        var http=tools.jackson.databind.json.JsonMapper.builder().build();
        String legacy="{\"targetUsers\":\" Farmer;Buyer;Farmer; \"}";
        String array="{\"targetUsers\":[\" Farmer \",\"Buyer\",\"Farmer\",\"\"]}";
        var brief=internal.readValue(legacy,ProjectBriefDto.class);
        assertThat(brief.targetUsers()).containsExactly("Farmer","Buyer");
        assertThat(http.readValue(legacy,ProjectBriefDto.class)).isEqualTo(brief);
        assertThat(internal.readValue(array,ProjectBriefDto.class)).isEqualTo(brief);
        assertThat(http.readValue(array,ProjectBriefDto.class)).isEqualTo(brief);
        assertThat(http.readTree(http.writeValueAsString(brief)).get("targetUsers").isArray()).isTrue();
    }
}
