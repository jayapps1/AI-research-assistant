package com.researchassistant.projectwork;
import com.researchassistant.copilot.*;
import com.researchassistant.copilot.CopilotDtos.*;
import com.researchassistant.common.error.CodedApiException;
import com.researchassistant.analysis.dto.AnalysisDtos.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
class CopilotPhase4IntegrationTests extends ProjectWorkIntegrationTests {
    @Autowired CopilotContextService copilot;
    @Autowired com.researchassistant.rag.service.RagConversationService conversations;
    @Autowired com.researchassistant.rag.service.RagQueryService rag;
    Selection selection(Map<String,Object> fields) {var values=new HashMap<String,Object>();values.put("area","PROJECT_WORK");values.putAll(fields);return json.convertValue(values,Selection.class);}
    @Test void softwareProjectWorkContextUsesRealWorkflowTemplateAndTestingState() {
        var req=work.createRequirement(project,user,requirement("Stored requirement",true,ProjectWorkDtos.RequirementStatus.CONFIRMED,List.of()));
        work.createRecord(project,user,record(ProjectWorkDtos.WorkStatus.NOT_EXECUTED,req.id(),null,null,List.of()));
        var view=copilot.context(project,user,selection(Map.of("moduleKey","TESTING")));
        assertThat(view.project().projectId()).isEqualTo(project);assertThat(view.project().templateName()).isNotBlank();
        assertThat(view.testing().defined()).isEqualTo(1);assertThat(view.testing().executed()).isZero();assertThat(view.testing().notExecuted()).isEqualTo(1);
        assertThat(view.warnings()).anyMatch(w->w.contains("not have an executed actual result"));
        assertThat(view.actions()).anyMatch(a->a.type()==ActionType.OPEN_STUDIO&&a.targetRoute().contains(project.toString()));
    }
    @Test void reportSectionContextHasDeepLinksCapabilitiesAndDeterministicStaleness() {
        UUID report=reports.ensureReportInitialized(project,user).id();var section=sections.findAllByChapterReportId(report).stream().filter(s->s.resolveSemanticPurpose()==com.researchassistant.analysis.entity.SectionSemanticPurpose.TESTING).findFirst().orElseThrow();
        reports.updateSection(section.getId(),user,json.convertValue(Map.of("content","Saved testing discussion for real project work and evidence.","plainText","Saved testing discussion for real project work and evidence."),UpdateSectionRequest.class));
        work.createRecord(project,user,record(ProjectWorkDtos.WorkStatus.NOT_EXECUTED,null,null,section.getId(),List.of()));
        var view=copilot.context(project,user,selection(Map.of("area","REPORT","sectionId",section.getId(),"reportId",report)));
        assertThat(view.reportDestinations()).hasSize(1);assertThat(view.reportDestinations().getFirst().targetRoute()).contains("sectionId="+section.getId());
        assertThat(view.generationCapabilities()).isNotNull();assertThat(view.sectionReadiness()).isNotNull();assertThat(view.sourcesChangedSinceSectionSave()).isTrue();
        assertThat(sections.findById(section.getId()).orElseThrow().getContent()).contains("Saved testing discussion");
    }
    @Test void rejectsSameUserForeignProjectResourcesAndContextCombinations() throws Exception {
        UUID foreign=create("ACADEMIC_PROJECT","SOFTWARE_SYSTEM_DEVELOPMENT");var req=work.createRequirement(foreign,user,requirement("Foreign",true,ProjectWorkDtos.RequirementStatus.CONFIRMED,List.of()));
        UUID report=reports.ensureReportInitialized(foreign,user).id();UUID section=sections.findAllByChapterReportId(report).getFirst().getId();
        for(var fields:List.of(Map.<String,Object>of("requirementId",req.id()),Map.<String,Object>of("sectionId",section),Map.<String,Object>of("reportId",report),Map.<String,Object>of("datasetId",UUID.randomUUID()),Map.<String,Object>of("evidenceIds",List.of(UUID.randomUUID())),Map.<String,Object>of("documentIds",List.of(UUID.randomUUID()))))
            assertThatThrownBy(()->copilot.context(project,user,selection(fields))).isInstanceOf(CodedApiException.class);
    }
    @Test void analysisContextDoesNotFabricateResultsAndKeepsUnsupportedActionsDisabled() {
        var view=copilot.context(project,user,selection(Map.of("area","ANALYSIS")));
        assertThat(view.empiricalResults()).isEmpty();assertThat(view.actions()).anyMatch(a->a.type()==ActionType.EXPLAIN_RESULTS&&!a.available());
        assertThat(view.datasets()).isEmpty();
    }
    @Test void existingConversationCannotBeReboundToAnotherProject() throws Exception {
        UUID foreign=create("ACADEMIC_PROJECT","SOFTWARE_SYSTEM_DEVELOPMENT");
        var conversation=conversations.create(foreign,user,new com.researchassistant.rag.dto.request.CreateRagConversationRequest("Foreign conversation"));
        var request=new com.researchassistant.rag.dto.request.SubmitRagQueryRequest("Explain context",com.researchassistant.rag.scope.RetrievalScopeType.PROJECT_ALL_DOCUMENTS,Set.of(),8,null);
        assertThatThrownBy(()->rag.submitCopilot(project,conversation.id(),user,request,false)).isInstanceOf(CodedApiException.class).hasMessageContaining("Conversation belongs to another project");
        assertThat(conversations.list(project,user)).isEmpty();
    }

}
