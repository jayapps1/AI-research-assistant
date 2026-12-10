package com.researchassistant.analysis.service;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.service.AcademicSectionPromptService.SectionGenerationContext;
import com.researchassistant.project.dto.ProjectBriefDto;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class AcademicProjectPolicyTests {
    private final ObjectMapper json = new ObjectMapper();
    private final AcademicSectionPromptService service = new AcademicSectionPromptService();
    private SectionGenerationContext context(String type, String purpose) throws Exception {
        return json.readValue("{\"workspaceType\":\"ACADEMIC_PROJECT\",\"projectType\":\""+type+"\",\"semanticPurpose\":\""+purpose+"\",\"projectTitle\":\"Farmer-to-Buyer Agricultural Marketplace\",\"projectDescription\":\"A web marketplace connecting farmers to buyers in Ghana\"}", SectionGenerationContext.class);
    }
    @Test void everyProjectTypeHasAppropriatePolicy() throws Exception {
        String[] types = {"SOFTWARE_SYSTEM_DEVELOPMENT", "ENGINEERING_PROJECT", "BUSINESS_PROJECT", "RESEARCH_BASED_PROJECT", "GENERAL_ACADEMIC_PROJECT", "OTHER"};
        String[] policies = {"SOFTWARE POLICY", "ENGINEERING POLICY", "BUSINESS POLICY", "RESEARCH POLICY", "GENERAL POLICY", "GENERAL POLICY"};
        for(int i=0;i<types.length;i++) {
            String prompt = service.build(context(types[i], "METHODOLOGY"));
            assertThat(prompt).contains(policies[i]);
            if(i>0) assertThat(prompt).doesNotContain("SOFTWARE DEVELOPMENT POLICY", "actual software/project methodology");
        }
    }
    @Test void marketplaceContractsAndImplementationSafety() throws Exception {
        assertThat(service.build(context("SOFTWARE_SYSTEM_DEVELOPMENT", "BACKGROUND"))).contains("research sources HIGH but selective", "Avoid detailed solution design");
        assertThat(service.build(context("SOFTWARE_SYSTEM_DEVELOPMENT", "PROBLEM_STATEMENT"))).contains("papers MEDIUM/supporting", "repeating Background statistics");
        assertThat(service.build(context("SOFTWARE_SYSTEM_DEVELOPMENT", "LITERATURE_REVIEW"))).contains("papers VERY HIGH", "Do not summarize sources one-by-one");
        assertThat(service.build(context("SOFTWARE_SYSTEM_DEVELOPMENT", "SYSTEM_REQUIREMENTS"))).contains("actors", "functional", "Do not invent a technology stack or empirical study design");
        assertThat(service.build(context("SOFTWARE_SYSTEM_DEVELOPMENT", "IMPLEMENTATION"))).contains("Never infer completion from planned scope", "UNKNOWN");
    }
    @Test void researchAndCourseworkKeepTheirOwnPolicy() throws Exception {
        for(String workspace : new String[]{"ACADEMIC_RESEARCH", "COURSEWORK"}) {
            var c = json.readValue("{\"workspaceType\":\""+workspace+"\",\"semanticPurpose\":\"METHODOLOGY\"}", SectionGenerationContext.class);
            assertThat(service.build(c)).contains(workspace.equals("COURSEWORK")?"COURSEWORK POLICY":"RESEARCH POLICY").doesNotContain("SOFTWARE DEVELOPMENT POLICY");
        }
    }
    @Test void structuredBriefRoundTripsWithoutTemporaryInstructions() throws Exception {
        var brief=json.readValue("{\"developmentType\":\"WEB_APPLICATION\",\"targetUsers\":\"Farmers; Buyers; Administrators\",\"coreFeatures\":\"Product listing; Mobile Money (planned)\",\"projectContext\":\"Ghana\",\"expectedOutput\":\"Functioning web application and report\"}", ProjectBriefDto.class);
        assertThat(ProjectBriefDto.from(brief.toValue())).isEqualTo(brief);
        assertThat(json.writeValueAsString(brief)).doesNotContain("customInstructions");
    }
    @Test void citationBindingsBecomeEditorNodesAndRoundTrip() {
        String id=java.util.UUID.randomUUID().toString();
        String label=java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("(Ridolfi et al., 2018)".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var rich=new ReportRichTextService();
        String doc=rich.markdownToDocumentJson("Supported claim [[citation:"+id+":"+label+"]].");
        assertThat(doc).contains("\"type\":\"citation\"", "Ridolfi et al., 2018").doesNotContain("[[citation:");
        assertThat(rich.documentJsonToMarkdown(doc)).contains("[[citation:"+id+"]]");
        assertThat(rich.plainTextFromDocumentJson(doc)).contains("(Ridolfi et al., 2018)");
    }

    @Test void conservativeRedundancyCheckAllowsContinuityButRejectsCopiedParagraphs() {
        String a="Farmers encounter recurring challenges coordinating produce availability with buyers across dispersed local markets. Buyers need clear information about location quantity price and availability before arranging their orders. The proposed marketplace connects these actors through product listings and a planned ordering workflow.";
        assertThat(SectionRedundancy.substantialOverlap(a,a)).isTrue();
        assertThat(SectionRedundancy.substantialOverlap("This section builds on the agricultural market access context established earlier.",a)).isFalse();
    }
    @Test void nearIdenticalClaimsAreRejectedButNewNumbersAndSourceReuseAreAllowed() {
        String original="Farmers encounter recurring challenges coordinating produce availability with buyers across dispersed local markets. Buyers need clear information about location quantity price and availability before arranging their orders. The proposed marketplace connects these actors through product listings and a planned ordering workflow.";
        String reordered="Across dispersed local markets farmers encounter recurring challenges coordinating produce availability with buyers. Before arranging their orders buyers need clear information about availability price quantity and location. Through product listings and a planned ordering workflow the proposed marketplace connects these actors.";
        assertThat(SectionRedundancy.substantialOverlap(reordered,original)).isTrue();
        assertThat(SectionRedundancy.substantialOverlap(original.replace("planned", "implemented"),original)).isFalse();
        String numbers="Farmers reported 25 orders following the evaluation of the ordering workflow in this district. Buyers reported 31 deliveries following the evaluation of the delivery workflow in this district. Administrators reported 42 listings following the evaluation of the listing workflow in this district.";
        assertThat(SectionRedundancy.substantialOverlap(numbers.replace("25","26").replace("31","32").replace("42","43"),numbers)).isFalse();
        assertThat(SectionRedundancy.substantialOverlap("Different evidence from the same source explains buyer requirements and why delivery information matters [E1].",original+" [E1]")).isFalse();
    }
}
