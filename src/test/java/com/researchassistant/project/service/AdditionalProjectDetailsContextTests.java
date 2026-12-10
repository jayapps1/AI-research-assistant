package com.researchassistant.project.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.project.dto.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class AdditionalProjectDetailsContextTests {
    final ObjectMapper json=new ObjectMapper();
    @Test void aRecognizedRenamedTitleTakesPriorityOverHiddenLegacyCategory() throws Exception {
        var brief=json.readValue("""
                {"customDetails":[{"label":"Study Area","value":"Komenda","category":"TECHNOLOGY"},
                  {"label":"Programming Language","value":"Java","category":"METHOD"}]}
                """,ProjectBriefDto.class);
        assertThat(ProjectBriefContext.summary(brief,"BACKGROUND")).contains("Komenda").doesNotContain("Java");
        assertThat(brief.customDetails().getFirst().category()).isEqualTo("TECHNOLOGY");
    }
    @Test void plainSoftwareDetailsAreSelectedByMeaningWithoutUserCategories() throws Exception {
        var brief=json.readValue("""
                {"customDetails":[{"label":"Programming Language","value":"Java"},
                  {"label":"Frontend","value":"React"},{"label":"Backend Framework","value":"Spring Boot"},
                  {"label":"Database","value":"PostgreSQL"},{"label":"Undecided Tool","value":""}]}
                """,ProjectBriefDto.class);
        for(String purpose:new String[]{"SYSTEM_DESIGN","IMPLEMENTATION","METHODOLOGY","SYSTEM_REQUIREMENTS"})
            assertThat(ProjectBriefContext.summary(brief,purpose)).contains("Java","React","Spring Boot","PostgreSQL").doesNotContain("Undecided Tool");
        for(String purpose:new String[]{"BACKGROUND","PROBLEM_STATEMENT","LITERATURE_REVIEW"})
            assertThat(ProjectBriefContext.summary(brief,purpose)).doesNotContain("Java","React","Spring Boot","PostgreSQL");
        assertThat(brief.getContextSummary()).contains("Programming Language","Java","Database","PostgreSQL");
    }
    @Test void researchDecisionsReachMethodologyButNotBackgroundAndNeverAddSoftwareAssumptions() throws Exception {
        var brief=json.readValue("""
                {"customDetails":[{"label":"Study Population","value":"Smallholder Farmers"},
                 {"label":"Sampling Technique","value":"Stratified Random Sampling"},
                 {"label":"Data Collection Instrument","value":"Questionnaire"},
                 {"label":"Study Area","value":"Komenda"}]}
                """,ProjectBriefDto.class);
        assertThat(ProjectBriefContext.summary(brief,"METHODOLOGY")).contains("Smallholder Farmers","Stratified Random Sampling","Questionnaire","Komenda").doesNotContain("PostgreSQL","Java","Spring Boot");
        assertThat(ProjectBriefContext.summary(brief,"BACKGROUND")).contains("Komenda").doesNotContain("Stratified Random Sampling","Questionnaire");
    }
    @Test void unknownTitlesRemainUsableAndAbsentValuesAreNeverInvented() throws Exception {
        var brief=json.readValue("{\"customDetails\":[{\"label\":\"Fire Appliance Type\",\"value\":\"Water Tender\"}]}",ProjectBriefDto.class);
        assertThat(ProjectBriefContext.summary(brief,"SYSTEM_DESIGN")).contains("Fire Appliance Type","Water Tender");
        assertThat(ProjectBriefContext.summary(brief,"METHODOLOGY")).contains("Water Tender");
        assertThat(ProjectBriefContext.summary(brief,"PROBLEM_STATEMENT")).doesNotContain("Water Tender");
        assertThat(ProjectBriefContext.summary(json.readValue("{}",ProjectBriefDto.class),"SYSTEM_DESIGN")).isEmpty();
    }
}
