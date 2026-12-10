package com.researchassistant.analysis.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.rag.citation.ClaimEvidenceTrace;
import com.researchassistant.rag.generation.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.time.OffsetDateTime;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class AcademicDocumentPolicyTests {
    @Test void confirmedTypeWinsOverApprovedTemplateSuggestion() {
        var report=new ResearchReport();report.setType(ResearchReportType.FINAL_PROJECT_REPORT);report.setDocumentTypeConfirmed(true);
        var guide=new AcademicDocumentGuideline();guide.setDocumentType("Project Proposal");guide.setApprovedAt(OffsetDateTime.now());
        report.setActiveTemplateSource(TemplateSource.UPLOADED_INSTITUTION);report.setActiveGuideline(guide);
        assertThat(AcademicDocumentPolicy.resolve(report)).isEqualTo(ResearchReportType.FINAL_PROJECT_REPORT);
        report.setDocumentTypeConfirmed(false);
        assertThat(AcademicDocumentPolicy.resolve(report)).isEqualTo(ResearchReportType.PROJECT_PROPOSAL);
        guide.setApprovedAt(null);
        assertThat(AcademicDocumentPolicy.resolve(report)).isEqualTo(ResearchReportType.FINAL_PROJECT_REPORT);
    }
    @ParameterizedTest @EnumSource(ResearchReportType.class) void everyDocumentTypeRoundTrips(ResearchReportType type) throws Exception {
        var json=new ObjectMapper();assertThat(json.readValue(json.writeValueAsString(type),ResearchReportType.class)).isEqualTo(type);
    }
    @Test void proposalRejectsCompletedProjectOutcomesButAllowsFutureAndCitedPriorWork() {
        for(String body:List.of("The system was successfully implemented.","The application reduced delays.","Testing demonstrated improved accuracy.","The results showed a 30% improvement.", "The platform has been developed.", "The application was tested.", "Tests confirmed accuracy."))
            assertThatThrownBy(()->AcademicDocumentPolicy.validate("PROJECT_PROPOSAL",body)).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThatCode(()->AcademicDocumentPolicy.validate("PROJECT_PROPOSAL","The proposed system will support ordering. Prior studies reported market-access barriers [E1]. Testing will be conducted.")).doesNotThrowAnyException();
        assertThatCode(()->AcademicDocumentPolicy.validate("FINAL_PROJECT_REPORT","The system was implemented using the supplied implementation records.")).doesNotThrowAnyException();
    }
    @Test void proposalPlansDoNotRequireInventedTestResultsOrCompletedConclusions() throws Exception {
        var json=new ObjectMapper();var prompts=new AcademicSectionPromptService();
        for(String purpose:List.of("IMPLEMENTATION","TESTING","CONCLUSIONS","METHODOLOGY")) {
            var context=json.readValue("{\"workspaceType\":\"ACADEMIC_PROJECT\",\"projectType\":\"SOFTWARE_SYSTEM_DEVELOPMENT\",\"documentType\":\"PROJECT_PROPOSAL\",\"semanticPurpose\":\""+purpose+"\"}",AcademicSectionPromptService.SectionGenerationContext.class);
            assertThat(prompts.build(context)).contains("PROPOSAL","future/proposed","PLANNED");
        }
    }
    @Test void semanticEvidenceDoesNotForceObjectiveCitationsAndDoesGroundNamedSystems() {
        var prompts=new AcademicSectionPromptService();
        assertThat(prompts.requiresSourceRetrieval(SectionSemanticPurpose.OBJECTIVES,SectionGenerationPolicy.PROJECT_DERIVED_AI)).isFalse();
        assertThat(prompts.requiresSourceRetrieval(SectionSemanticPurpose.RESEARCH_QUESTIONS,SectionGenerationPolicy.PROJECT_DERIVED_AI)).isFalse();
        assertThat(prompts.requiresSourceRetrieval(SectionSemanticPurpose.RELATED_SYSTEMS,SectionGenerationPolicy.PROJECT_DERIVED_AI)).isTrue();
        assertThat(prompts.requiresSourceRetrieval(SectionSemanticPurpose.LITERATURE_REVIEW,SectionGenerationPolicy.SOURCE_GROUNDED_AI)).isTrue();
    }
    @Test void provisionalGapIsEvidenceBoundedAndConfidenceRemainsConservative() {
        assertThatCode(()->ProjectGapService.validateBoundedGap("Within the reviewed literature, limited coverage of workflow integration was identified [E1].")).doesNotThrowAnyException();
        assertThatThrownBy(()->ProjectGapService.validateBoundedGap("No existing system supports these workflows.")).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThatThrownBy(()->ProjectGapService.validateBoundedGap("There is no research on these workflows.")).isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThat(ProjectGapService.confidenceReason(2)).contains("Limited source coverage", "comparable studies");
        assertThat(ProjectGapService.confidenceReason(7)).contains("not a systematic search");
    }
    @Test void actualClaimSnapshotsStayBoundToTheirEvidence() {
        String body="Local market coordination was examined [E1].\n\nA distinct study evaluated inventory visibility [E2].";
        var draft=new GeneratedAnswerDraft(body,List.of(new GeneratedCitation(1,"invented claim")),"test","test",0,0,0L,"stop");
        assertThat(ClaimEvidenceTrace.claims(draft,1)).contains("Local market coordination").doesNotContain("inventory visibility","invented claim","Evidence reference");
        assertThat(ClaimEvidenceTrace.claims(draft,2)).contains("inventory visibility").doesNotContain("Local market coordination");
    }
}
