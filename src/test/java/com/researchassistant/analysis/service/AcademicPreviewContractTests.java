package com.researchassistant.analysis.service;

import com.researchassistant.analysis.dto.AnalysisDtos.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.repository.*;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.entity.*;
import com.researchassistant.project.service.*;
import com.researchassistant.rag.service.RagQueryService;
import com.researchassistant.rag.dto.response.GroundedAnswerResponse;
import com.researchassistant.rag.entity.*;
import com.researchassistant.rag.repository.*;
import com.researchassistant.rag.citation.UserFacingCitationRenderer;
import com.researchassistant.security.audit.SecurityAuditService;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.OffsetDateTime;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AcademicPreviewContractTests {
    final ResearchReportSectionRepository sections=mock(ResearchReportSectionRepository.class);
    final ProjectAuthorizationService auth=mock(ProjectAuthorizationService.class);
    final RagQueryService rag=mock(RagQueryService.class);
    final ResearchReportCitationRepository citations=mock(ResearchReportCitationRepository.class);
    final GroundedAnswerRepository raw=mock(GroundedAnswerRepository.class);
    final AcademicSectionGenerationService service=mock(AcademicSectionGenerationService.class,CALLS_REAL_METHODS);
    final ResearchProject project=new ResearchProject(); final ResearchReport report=new ResearchReport();
    final ResearchReportSection section=new ResearchReportSection(); final User user=new User();
    final UUID queryId=UUID.randomUUID(); final String draft="The exact reviewed academic paragraph.";
    GroundedAnswerResponse answer;
    @BeforeEach void setup() {
        project.setId(UUID.randomUUID());project.setWorkspaceType(AcademicWorkspaceType.ACADEMIC_PROJECT);project.setAcademicProjectType(AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT);
        report.setId(UUID.randomUUID());report.setProject(project);
        var chapter=new ResearchReportChapter();chapter.setId(UUID.randomUUID());chapter.setReport(report);chapter.setTitle("Introduction");
        section.setId(UUID.randomUUID());section.setChapter(chapter);section.setType(ReportSectionType.OBJECTIVES);section.setHeading("Main Objectives");section.setSemanticPurpose(SectionSemanticPurpose.OBJECTIVES);section.setGenerationPolicy(SectionGenerationPolicy.PROJECT_DERIVED_AI);section.setContent("ABC");section.setRevisionNumber(5);user.setId(UUID.randomUUID());
        when(sections.findWithChapterReportProjectById(section.getId())).thenReturn(Optional.of(section));when(sections.findByIdForUpdate(section.getId())).thenReturn(Optional.of(section));
        when(auth.requireProjectEditor(project.getId(),user)).thenReturn(new ProjectAuthorizationContext(project,null,Optional.empty()));
        ReflectionTestUtils.setField(service,"transactionTemplate",new TransactionTemplate(mock(PlatformTransactionManager.class)));
        ReflectionTestUtils.setField(service,"authorizationService",auth);ReflectionTestUtils.setField(service,"sectionRepository",sections);
        ReflectionTestUtils.setField(service,"promptService",new AcademicSectionPromptService());ReflectionTestUtils.setField(service,"ragQueryService",rag);
        ReflectionTestUtils.setField(service,"richTextService",new ReportRichTextService());ReflectionTestUtils.setField(service,"markdownRenderer",new ReportMarkdownRenderer());
        ReflectionTestUtils.setField(service,"citationRepository",citations);ReflectionTestUtils.setField(service,"auditService",mock(SecurityAuditService.class));
        answer=new GroundedAnswerResponse(queryId,UUID.randomUUID(),draft,RagQueryStatus.COMPLETED,List.of(),null,OffsetDateTime.now());
        when(rag.submitProjectContext(eq(project.getId()),eq(user),any(),anyString())).thenReturn(answer);
    }
    AcademicSectionGenerationService.AcademicSectionGenerationContext context(String mode) {
        return new AcademicSectionGenerationService.AcademicSectionGenerationContext(null,AcademicWorkspaceType.ACADEMIC_PROJECT,project.getId(),AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT,report.getId(),section.getId(),section.getType(),section.resolveSemanticPurpose(),section.resolveGenerationPolicy(),section.getHeading(),section.getParentSection()==null?null:section.getParentSection().getHeading(),"Introduction","Farmer-to-Buyer Agricultural Marketplace","Web marketplace in Ghana",null,List.of(),List.of(),null,"Ghana",null,null,0,0,"Template objective instructions","NONE",Set.of(),"Temporary focus",4,mode);
    }
    @Test void previewDoesNotWriteOrChangeRevisionAndReturnsTheGeneratedResult() {
        var result=service.generate(context("PREVIEW"),user);
        assertThat(result.draftText()).isEqualTo(draft);assertThat(result.previewQueryId()).isEqualTo(queryId);
        assertThat(section.getContent()).isEqualTo("ABC");assertThat(section.getRevisionNumber()).isEqualTo(5);
        verify(sections,never()).save(any());verifyNoInteractions(citations);
    }
    ResearchReportSection child(String title) {
        var child=new ResearchReportSection();child.setId(UUID.randomUUID());child.setChapter(section.getChapter());child.setParentSection(section);child.setHeading(title);child.setType(ReportSectionType.OBJECTIVES);return child;
    }
    @Test void objectiveContainerRejectsDirectGenerationBeforeAnyAiCall() {
        var general=child("General Objective");var specific=child("Specific Objectives");
        when(sections.findAllByParentSectionIdOrderByDisplayOrderAsc(section.getId())).thenReturn(List.of(general,specific));
        assertThatThrownBy(()->service.generate(context("PREVIEW"),user)).hasMessageContaining("structural container");
        verifyNoInteractions(rag);verify(sections,never()).save(any());
        var capability=service.capabilities(section.getId(),user);
        assertThat(capability.hierarchyRole()).isEqualTo("STRUCTURAL_CONTAINER");assertThat(capability.children()).hasSize(2);
        assertThat(capability.parentIntroductionAllowed()).isFalse();assertThat(capability.requiresSourceRetrieval()).isFalse();
        section.setGenerationPolicy(SectionGenerationPolicy.DETERMINISTIC);
        assertThat(service.capabilities(section.getId(),user).eligibleSubsectionCount()).isZero();
    }
    @Test void childPreviewOnlyContainsTheChildAndRetainsProjectDerivedPolicy() {
        var parent=new ResearchReportSection();parent.setId(UUID.randomUUID());parent.setHeading("Main Objectives");parent.setContent("PARENT UNCHANGED");
        section.setParentSection(parent);section.setHeading("General Objective");
        var preview=service.generate(context("PREVIEW"),user);
        assertThat(preview.draftText()).isEqualTo(draft).doesNotContain("General Objective","Specific Objectives","Main Objectives");
        assertThat(section.getContent()).isEqualTo("ABC");assertThat(parent.getContent()).isEqualTo("PARENT UNCHANGED");
        var request=org.mockito.ArgumentCaptor.forClass(com.researchassistant.rag.dto.request.SubmitRagQueryRequest.class);
        verify(rag).submitProjectContext(eq(project.getId()),eq(user),request.capture(),anyString());
        assertThat(request.getValue().question()).contains("exactly ONE concise overarching","PROJECT_DERIVED_AI","HIERARCHY: LEAF");
    }
    @Test void parentIntroductionUsesBridgeInstructionsInsteadOfTheSubstantiveDesignContract() {
        section.setHeading("System Design");section.setType(ReportSectionType.SYSTEM_DESIGN);section.setSemanticPurpose(SectionSemanticPurpose.SYSTEM_DESIGN);
        var architecture=child("Architecture");var database=child("Database Design");
        when(sections.findAllByParentSectionIdOrderByDisplayOrderAsc(section.getId())).thenReturn(List.of(architecture,database));
        assertThat(service.generate(context("PREVIEW"),user).draftText()).isEqualTo(draft);
        var request=org.mockito.ArgumentCaptor.forClass(com.researchassistant.rag.dto.request.SubmitRagQueryRequest.class);
        verify(rag).submitProjectContext(eq(project.getId()),eq(user),request.capture(),anyString());
        assertThat(request.getValue().question()).contains("PARENT INTRODUCTION ONLY","STRUCTURAL_CONTAINER","Architecture","Database Design").doesNotContain("CRITICAL SECTION PURPOSE - SYSTEM DESIGN");
        verify(sections,never()).save(any());
    }
    @Test void childDirectSaveChangesOnlyThatChild() {
        var parent=new ResearchReportSection();parent.setId(UUID.randomUUID());parent.setHeading("Main Objectives");parent.setContent("PARENT UNCHANGED");
        section.setParentSection(parent);section.setHeading("General Objective");
        service.generate(context("REPLACE"),user);
        assertThat(section.getContent()).isEqualTo(draft);assertThat(section.getRevisionNumber()).isEqualTo(6);
        assertThat(parent.getContent()).isEqualTo("PARENT UNCHANGED");verify(sections,never()).save(parent);
    }
    @Test void duplicateOwnChildHeadingIsRemovedBeforePreviewWithoutTouchingTheParent() {
        section.setHeading("General Objective");
        when(rag.submitProjectContext(eq(project.getId()),eq(user),any(),anyString())).thenReturn(new GroundedAnswerResponse(queryId,UUID.randomUUID(),"### General Objective\n\n"+draft,RagQueryStatus.COMPLETED,List.of(),null,OffsetDateTime.now()));
        assertThat(service.generate(context("PREVIEW"),user).draftText()).isEqualTo(draft);
    }
    @Test void subsectionOrchestrationUsesIndependentTargetsAndPreservesPartialSuccess() {
        var workflow=mock(AnalysisWorkflowService.class,CALLS_REAL_METHODS);var generation=mock(AcademicSectionGenerationService.class);
        ReflectionTestUtils.setField(workflow,"academicSectionGenerationService",generation);ReflectionTestUtils.setField(workflow,"sectionRepository",sections);
        var general=child("General Objective");var specific=child("Specific Objectives");
        when(generation.eligibleSubsections(section.getId(),user)).thenReturn(List.of(
            new SectionGenerationChild(general.getId(),"1.4.1",general.getHeading(),SectionSemanticPurpose.OBJECTIVES,SectionGenerationPolicy.PROJECT_DERIVED_AI,false,false),
            new SectionGenerationChild(specific.getId(),"1.4.2",specific.getHeading(),SectionSemanticPurpose.OBJECTIVES,SectionGenerationPolicy.PROJECT_DERIVED_AI,false,false)));
        when(sections.findWithChapterReportProjectById(general.getId())).thenReturn(Optional.of(general));when(sections.findWithChapterReportProjectById(specific.getId())).thenReturn(Optional.of(specific));
        var preview=new GeneratedDraftResponse(draft,List.of(),"PREVIEW",List.of(),null,OffsetDateTime.now(),queryId);
        doReturn(preview).when(workflow).generateSection(eq(general.getId()),eq(user),any());
        doThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"Provider unavailable")).when(workflow).generateSection(eq(specific.getId()),eq(user),any());
        var results=workflow.generateSubsections(section.getId(),user,new GenerateSectionRequest(null,null,section.getId(),section.getHeading(),"NONE","Temporary instructions",4,"PREVIEW"));
        assertThat(results).hasSize(2);assertThat(results.getFirst().draft()).isEqualTo(preview);assertThat(results.get(1).errorCode()).isEqualTo("SUBSECTION_GENERATION_FAILED");
        var request=org.mockito.ArgumentCaptor.forClass(GenerateSectionRequest.class);
        verify(workflow).generateSection(eq(general.getId()),eq(user),request.capture());
        assertThat(request.getValue().targetNodeId()).isEqualTo(general.getId());assertThat(request.getValue().applyMode()).isEqualTo("PREVIEW");
        assertThat(request.getValue().instructions()).isEqualTo("Temporary instructions");verify(sections,never()).save(any());
    }
    @Test void savingPreviewUsesStoredAnswerAndNeverCallsGenerationAgain() {
        var preview=service.generate(context("PREVIEW"),user);
        var conversation=new RagConversation();conversation.setProject(project);var query=new RagQuery();query.setConversation(conversation);
        var stored=new GroundedAnswer();stored.setId(UUID.randomUUID());stored.setQuery(query);stored.setStatus(GroundedAnswerStatus.VERIFIED);stored.setAnswerText(draft);
        ReflectionTestUtils.setField(service,"rawAnswerRepository",raw);when(raw.findByQueryId(queryId)).thenReturn(Optional.of(stored));
        var renderer=mock(UserFacingCitationRenderer.class);when(renderer.renderBindings(eq(draft),anyList())).thenReturn(draft);
        ReflectionTestUtils.setField(service,"citationRenderer",renderer);ReflectionTestUtils.setField(service,"answerCitationRepository",mock(AnswerCitationRepository.class));
        when(rag.get(queryId,user)).thenReturn(answer);
        var saved=service.savePreview(section.getId(),user,new SaveGeneratedPreviewRequest(preview.previewQueryId(),5));
        assertThat(saved.draftText()).isEqualTo(preview.draftText());assertThat(section.getContent()).isEqualTo(draft);assertThat(section.getRevisionNumber()).isEqualTo(6);
        verify(rag,times(1)).submitProjectContext(eq(project.getId()),eq(user),any(),anyString());verify(rag).get(queryId,user);
        assertThatThrownBy(()->service.savePreview(section.getId(),user,new SaveGeneratedPreviewRequest(queryId,5))).hasMessageContaining("Section changed");
    }
    @Test void directSaveStillPersistsAndObjectivesCapabilitiesExcludePapers() {
        service.generate(context("REPLACE"),user);assertThat(section.getContent()).isEqualTo(draft);
        var capabilities=service.capabilities(section.getId(),user);assertThat(capabilities.requiresSourceRetrieval()).isFalse();
        section.setSemanticPurpose(SectionSemanticPurpose.LITERATURE_REVIEW);section.setGenerationPolicy(SectionGenerationPolicy.SOURCE_GROUNDED_AI);
        assertThat(service.capabilities(section.getId(),user).requiresSourceRetrieval()).isTrue();
    }
    @Test void savingReviewedLiteratureDoesNotExtractTablesOrTransformFiguresAfterReview() {
        section.setType(ReportSectionType.LITERATURE_REVIEW);section.setSemanticPurpose(SectionSemanticPurpose.LITERATURE_REVIEW);section.setGenerationPolicy(SectionGenerationPolicy.SOURCE_GROUNDED_AI);section.setHeading("Literature Review");
        String reviewed = "Reviewed thematic synthesis.\n\n### Source-level evidence assessment\n\n| Source | Relevance |\n| --- | --- |\n| Review | Agricultural markets |";
        var conversation=new RagConversation();conversation.setProject(project);var query=new RagQuery();query.setConversation(conversation);
        var stored=new GroundedAnswer();stored.setId(UUID.randomUUID());stored.setQuery(query);stored.setStatus(GroundedAnswerStatus.VERIFIED);stored.setAnswerText(reviewed);
        ReflectionTestUtils.setField(service,"rawAnswerRepository",raw);when(raw.findByQueryId(queryId)).thenReturn(Optional.of(stored));
        var renderer=mock(UserFacingCitationRenderer.class);when(renderer.renderBindings(eq(reviewed),anyList())).thenReturn(reviewed);
        ReflectionTestUtils.setField(service,"citationRenderer",renderer);ReflectionTestUtils.setField(service,"answerCitationRepository",mock(AnswerCitationRepository.class));
        var figures=mock(AcademicGeneratedFigureService.class);ReflectionTestUtils.setField(service,"generatedFigureService",figures);
        when(rag.get(queryId,user)).thenReturn(new GroundedAnswerResponse(queryId,UUID.randomUUID(),reviewed,RagQueryStatus.COMPLETED,List.of(),null,OffsetDateTime.now()));
        service.savePreview(section.getId(),user,new SaveGeneratedPreviewRequest(queryId,5));
        assertThat(section.getContent()).isEqualTo(reviewed);
        verifyNoInteractions(figures);verify(rag,never()).submitLiteratureReviewForProject(any(),any(),any(),anyString());
    }
    @Test void citationWarningStaysOutOfAcademicTextButTheBindingSurvives() {
        var rich=new ReportRichTextService();String id=UUID.randomUUID().toString();
        String encoded=Base64.getUrlEncoder().encodeToString("Citation metadata needs review".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String document=rich.markdownToDocumentJson("Claim **Citation metadata needs review** [[citation:"+id+":"+encoded+"]].");
        assertThat(document).contains(id,"metadataReviewRequired").doesNotContain("Citation metadata needs review");
        assertThat(rich.documentJsonToMarkdown(document)).contains("[[citation:"+id+"]]");
        assertThat(rich.plainTextFromDocumentJson(document)).doesNotContain("Citation metadata needs review");
    }
}
