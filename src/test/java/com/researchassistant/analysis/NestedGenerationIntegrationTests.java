package com.researchassistant.analysis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.dto.AnalysisDtos.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.repository.*;
import com.researchassistant.analysis.service.*;
import com.researchassistant.identity.dto.CreateUserRequest;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.identity.service.UserService;
import com.researchassistant.project.dto.*;
import com.researchassistant.project.service.*;
import com.researchassistant.rag.service.RagQueryService;
import com.researchassistant.rag.dto.request.SubmitRagQueryRequest;
import com.researchassistant.rag.dto.response.GroundedAnswerResponse;
import com.researchassistant.rag.entity.RagQueryStatus;
import com.researchassistant.workspace.service.PersonalWorkspaceService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** No test transaction and no OSIV: exercise the same detached boundaries as API calls. */
@SpringBootTest(properties="spring.jpa.open-in-view=false")
class NestedGenerationIntegrationTests {
    @Autowired UserService users; @Autowired UserRepository userRepository;
    @Autowired PersonalWorkspaceService workspaces; @Autowired ResearchProjectService projects;
    @Autowired AnalysisWorkflowService reports; @Autowired AcademicSectionGenerationService generation;
    @Autowired ResearchReportSectionRepository sections; @Autowired ResearchReportChapterRepository chapters;
    @Autowired ResearchReportRepository reportRepository; @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entities; @Autowired PlatformTransactionManager transactions;
    @MockitoSpyBean RagQueryService rag;
    final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    UUID projectId, reportId, chapterId; User user; TransactionTemplate tx;
    final List<SubmitRagQueryRequest> requests=new ArrayList<>();
    final Map<UUID,GroundedAnswerResponse> answers=new HashMap<>();
    @BeforeEach void setup() throws Exception {
        tx=new TransactionTemplate(transactions);
        var u=users.createUser(new CreateUserRequest("nested-"+UUID.randomUUID()+"@example.test","Password@123","Nested","Author","en"));
        user=userRepository.findById(u.id()).orElseThrow();var workspace=workspaces.ensurePersonalWorkspace(user);
        com.researchassistant.subscription.SubscriptionTestAccess.grantResearcher(jdbc, workspace.getId());
        var request=json.readValue("""
            {"title":"Generic nested project","description":"A proposed system supporting district workflows","workspaceType":"ACADEMIC_PROJECT","projectType":"SOFTWARE_SYSTEM_DEVELOPMENT","documentType":"PROJECT_PROPOSAL",
             "projectBrief":{"developmentType":"WEB_APPLICATION","problemBeingAddressed":"Fragmented coordination","targetUsers":[" Farmer ","Buyer","Farmer",""],"coreFeatures":["Ordering","Payments"],"scopeBoundaries":["Ghana"],"expectedOutputs":["Web application","Proposal"],"customDetails":[{"label":"Deployment Context","value":"District agricultural offices"},{"label":"Programming Language","value":"Java"},{"label":"Frontend","value":"React"},{"label":"Backend Framework","value":"Spring Boot"},{"label":"Database","value":"PostgreSQL"},{"label":"Fire Appliance Type","value":"Water Tender"},{"label":"Undecided Detail","value":""}]}}
            """,CreateResearchProjectRequest.class);
        projectId=projects.createProject(workspace.getId(),user,request).id();reportId=reports.ensureReportInitialized(projectId,user).id();
        chapterId=tx.execute(status->{var c=new ResearchReportChapter();c.setReport(reportRepository.findById(reportId).orElseThrow());c.setTitle("Generic Template Chapter");return chapters.saveAndFlush(c).getId();});
        doAnswer(call->answer(call.getArgument(2))).when(rag).submitProjectContext(eq(projectId),eq(user),any(),anyString());
        doAnswer(call->answer(call.getArgument(2))).when(rag).submitForProject(eq(projectId),eq(user),any(),anyString());
        doAnswer(call->answer(call.getArgument(2))).when(rag).submitLiteratureReviewForProject(eq(projectId),eq(user),any(),anyString());
        doAnswer(call->answers.get(call.getArgument(0))).when(rag).get(any(UUID.class),eq(user));
    }
    GroundedAnswerResponse answer(SubmitRagQueryRequest request) {
        requests.add(request); UUID query=UUID.randomUUID(), conversation=UUID.randomUUID();
        String body="The proposed work will address the approved scope through a planned and evidence-aware approach.";
        jdbc.update("insert into rag_conversations(id,project_id,created_by,status) values (?,?,?,'ACTIVE')",conversation,projectId,user.getId());
        jdbc.update("insert into rag_queries(id,conversation_id,created_by,question,scope_type,status) values (?,?,?,?,'PROJECT_ALL_DOCUMENTS','COMPLETED')",query,conversation,user.getId(),request.question());
        jdbc.update("insert into grounded_answers(id,query_id,answer_text,status) values (?,?,?,'VERIFIED')",UUID.randomUUID(),query,body);
        var result=new GroundedAnswerResponse(query,conversation,body,RagQueryStatus.COMPLETED,List.of(),null,OffsetDateTime.now());answers.put(query,result);return result;
    }
    UUID node(UUID parent,String heading,String number,SectionSemanticPurpose purpose) {
        return tx.execute(status->{var s=new ResearchReportSection();s.setChapter(chapters.findById(chapterId).orElseThrow());
            if(parent!=null)s.setParentSection(sections.findById(parent).orElseThrow());s.setHeading(heading);s.setSectionNumber(number);
            s.setType(purpose.defaultSectionType());s.setSemanticPurpose(purpose);s.setGenerationPolicy(purpose.defaultPolicy());s.setCreatedBy(user);
            return sections.saveAndFlush(s).getId();});
    }
    GenerateSectionRequest preview(UUID id,String scope,Set<UUID> sources) {return new GenerateSectionRequest(List.copyOf(sources),"PARENT_INTRODUCTION",id,null,scope,"Current generation only",5,"PREVIEW");}
    @AfterEach void cleanup() {if(projectId!=null){projects.trashProject(projectId,user);projects.permanentlyDeleteProject(projectId,user,"DELETE");}}

    @Test void detachedParentWasTheGenericFailureAndCanonicalPreparationSupportsEveryDepth() {
        UUID root=node(null,"Design",null,SectionSemanticPurpose.SYSTEM_DESIGN);
        UUID child=node(root,"Architecture","A.2.1",SectionSemanticPurpose.SYSTEM_DESIGN);
        UUID grand=node(child,"Application Architecture","I.B.3",SectionSemanticPurpose.SYSTEM_DESIGN);
        UUID deep=node(grand,"Backend Architecture","3.2.1.1",SectionSemanticPurpose.SYSTEM_DESIGN);
        var detached=sections.findWithChapterReportProjectById(deep).orElseThrow();
        var detachedFailure=catchThrowable(()->detached.getParentSection().getHeading());
        assertThat(detachedFailure).isInstanceOf(org.hibernate.LazyInitializationException.class);
        org.slf4j.LoggerFactory.getLogger(getClass()).info("Reproduced detached parent access: projectId={} reportId={} chapterId={} parentId={} childId={} exception={}",
                projectId,reportId,chapterId,grand,deep,detachedFailure.getMessage(),detachedFailure);
        for(UUID id:List.of(root,child,grand,deep)) assertThat(reports.generateSection(id,user,preview(id,"NONE",Set.of())).draftText()).contains("proposed");
        assertThat(requests).hasSize(4);
        for(var r:requests)assertThat(r.question()).contains("Farmer","Buyer","Ordering","Payments","Deployment Context","District agricultural offices","WEB_APPLICATION","PROJECT_PROPOSAL","SOFTWARE_SYSTEM_DEVELOPMENT","STRUCTURAL ANCESTOR PATH","Java","React","Spring Boot","PostgreSQL","Water Tender","PLANNED").doesNotContain("Undecided Detail");
        assertThat(jdbc.queryForObject("select count(*) from research_report_sections where chapter_id=? and content is not null",Long.class,chapterId)).isZero();
        verify(rag,never()).submitForProject(eq(projectId),eq(user),any(),anyString());
    }
    @Test void briefArraysPersistUpdateAndSavePreviewChangesOnlyTheSelectedNodeWithoutAiRegeneration() throws Exception {
        assertThat(projects.getProject(projectId,user).projectBrief().targetUsers()).containsExactly("Farmer","Buyer");
        UUID earlier=node(null,"Earlier saved section",null,SectionSemanticPurpose.SCOPE);
        jdbc.update("update research_report_sections set content='Previously saved project prose.' where id=?",earlier);
        var brief=json.readValue("{\"targetUsers\":[\"Farmer\",\"Buyer\",\"Logistics Provider\"],\"customDetails\":[{\"label\":\"Deployment Context\",\"value\":\"District offices\"}]}",ProjectBriefDto.class);
        projects.updateProjectBrief(projectId,user,brief);
        assertThat(projects.getProject(projectId,user).projectBrief()).isEqualTo(brief);
        assertThat(jdbc.queryForObject("select content from research_report_sections where id=?",String.class,earlier)).isEqualTo("Previously saved project prose.");
        UUID parent=node(null,"Scope",null,SectionSemanticPurpose.SCOPE), child=node(parent,"Geographical Boundary",null,SectionSemanticPurpose.SCOPE), sibling=node(parent,"Functional Boundary",null,SectionSemanticPurpose.SCOPE);
        var draft=reports.generateSection(child,user,preview(child,"NONE",Set.of()));
        assertThat(requests.getFirst().question()).contains("Logistics Provider","District offices");
        generation.savePreview(child,user,new SaveGeneratedPreviewRequest(draft.previewQueryId(),1));
        assertThat(requests).hasSize(1);
        assertThat(jdbc.queryForObject("select content from research_report_sections where id=?",String.class,child)).isEqualTo(draft.draftText());
        assertThat(jdbc.queryForObject("select count(*) from research_report_sections where id in (?,?) and content is not null",Long.class,parent,sibling)).isZero();
    }
    @Test void researchDetailsReachNestedMethodologyAndAnotherProjectRemainsEmpty() throws Exception {
        projects.updateProject(projectId,user,json.readValue("{\"projectType\":\"RESEARCH_BASED_PROJECT\",\"description\":\"A proposed study of smallholder farming communities\"}",UpdateResearchProjectRequest.class));
        projects.updateProjectBrief(projectId,user,json.readValue("""
                {"customDetails":[{"label":"Study Population","value":"Smallholder Farmers"},
                  {"label":"Sampling Technique","value":"Stratified Random Sampling"},
                  {"label":"Data Collection Instrument","value":"Questionnaire"}]}
                """,ProjectBriefDto.class));
        UUID root=node(null,"Methodology",null,SectionSemanticPurpose.METHODOLOGY);
        reports.generateSection(root,user,preview(root,"NONE",Set.of()));
        UUID child=node(root,"Study Design",null,SectionSemanticPurpose.METHODOLOGY);
        reports.generateSection(child,user,preview(child,"NONE",Set.of()));
        UUID grandchild=node(child,"Sampling Approach",null,SectionSemanticPurpose.POPULATION_SAMPLING);
        reports.generateSection(grandchild,user,preview(grandchild,"NONE",Set.of()));
        assertThat(requests).hasSize(3);
        for(var request:requests)assertThat(request.question()).contains("Smallholder Farmers","Stratified Random Sampling","Questionnaire","RESEARCH_BASED_PROJECT","PROJECT_PROPOSAL")
                .doesNotContain("PostgreSQL","Spring Boot","Programming Language:");
        UUID workspace=tx.execute(status->reportRepository.findById(reportId).orElseThrow().getProject().getWorkspace().getId());
        UUID other=projects.createProject(workspace,user,json.readValue("{\"title\":\"No inherited details\"}",CreateResearchProjectRequest.class)).id();
        try {
            var brief=projects.getProject(other,user).projectBrief();
            assertThat(brief==null||brief.customDetails().isEmpty()).isTrue();
            assertThat(brief==null?"":brief.getContextSummary()).doesNotContain("Smallholder Farmers","PostgreSQL");
        }finally{projects.trashProject(other,user);projects.permanentlyDeleteProject(other,user,"DELETE");}
    }
    @Test void conflictingBriefValuesRequireReviewBeforeAnyProviderCall() throws Exception {
        var brief=json.readValue("{\"projectContext\":\"Ghana\",\"customFields\":[{\"label\":\"Location\",\"value\":\"Kenya\"}]}",ProjectBriefDto.class);
        projects.updateProjectBrief(projectId,user,brief);
        UUID target=node(null,"System Design",null,SectionSemanticPurpose.SYSTEM_DESIGN);
        assertThatThrownBy(()->reports.generateSection(target,user,preview(target,"NONE",Set.of()))).hasMessageContaining("conflicting details");
        assertThat(requests).isEmpty();
        assertThat(jdbc.queryForObject("select content from research_report_sections where id=?",String.class,target)).isNull();
    }
    @Test void sourceGroundedDescendantsKeepSelectedSourcesAndEmptyRelativesDoNotBlockThem() {
        UUID root=node(null,"Concepts",null,SectionSemanticPurpose.CUSTOM), child=node(root,"Related Concepts",null,SectionSemanticPurpose.LITERATURE_REVIEW);
        UUID selected=UUID.randomUUID();reports.generateSection(child,user,preview(child,"SELECTED_DOCUMENTS",Set.of(selected)));
        assertThat(requests.getFirst().documentIds()).containsExactly(selected);
        verify(rag).submitLiteratureReviewForProject(eq(projectId),eq(user),any(),anyString());
    }
    @Test void orchestrationKeepsSuccessfulPreviewsAndPreservesProviderErrorClassification() {
        UUID parent=node(null,"Related Concepts",null,SectionSemanticPurpose.CUSTOM);
        node(parent,"Requirements",null,SectionSemanticPurpose.SYSTEM_REQUIREMENTS);node(parent,"Design",null,SectionSemanticPurpose.SYSTEM_DESIGN);
        doAnswer(call->{if(requests.size()==1)throw new com.researchassistant.rag.exception.RagCapabilityUnavailableException("disabled");return answer(call.getArgument(2));}).when(rag).submitProjectContext(eq(projectId),eq(user),any(),anyString());
        var results=reports.generateSubsections(parent,user,preview(parent,"NONE",Set.of()));
        assertThat(results).hasSize(2);assertThat(results.getFirst().draft()).isNotNull();
        assertThat(results.get(1).errorCode()).isEqualTo("AI_PROVIDER_NOT_CONFIGURED");
        assertThat(jdbc.queryForObject("select count(*) from research_report_sections where chapter_id=? and content is not null",Long.class,chapterId)).isZero();
    }

    @Test void objectiveChildrenUseCanonicalGenerationAndSaveIntoTheirOwnNodes() {
        UUID parent=node(null,"Main Objectives","1.4",SectionSemanticPurpose.OBJECTIVES);
        UUID general=node(parent,"General Objective","1.4.1",SectionSemanticPurpose.OBJECTIVES);
        UUID specific=node(parent,"Specific Objectives","1.4.2",SectionSemanticPurpose.OBJECTIVES);
        var drafts=reports.generateSubsections(parent,user,preview(parent,"NONE",Set.of()));
        assertThat(drafts).hasSize(2).allMatch(d->d.draft()!=null);
        for(var draft:drafts)generation.savePreview(draft.sectionId(),user,new SaveGeneratedPreviewRequest(draft.draft().previewQueryId(),draft.expectedRevision()));
        assertThat(requests).hasSize(2);
        assertThat(jdbc.queryForObject("select content from research_report_sections where id=?",String.class,parent)).isNull();
        assertThat(jdbc.queryForObject("select count(*) from research_report_sections where id in (?,?) and content is not null",Long.class,general,specific)).isEqualTo(2);
    }

    @Test void proposalMethodologyRequirementsAndTestingPlansDoNotRequirePapers() {
        UUID parent=node(null,"Methodology",null,SectionSemanticPurpose.CUSTOM);
        for(var purpose:List.of(SectionSemanticPurpose.METHODOLOGY,SectionSemanticPurpose.SYSTEM_REQUIREMENTS,SectionSemanticPurpose.TESTING)) {
            UUID child=node(parent,purpose.name(),null,purpose);
            assertThat(reports.generateSection(child,user,preview(child,"NONE",Set.of())).draftText()).contains("will");
        }
        assertThat(requests).hasSize(3);
        for(var request:requests)assertThat(request.question()).contains("PROJECT_PROPOSAL","future/proposed");
        verify(rag,never()).submitForProject(eq(projectId),eq(user),any(),anyString());
    }

    @Test void emptyOptionalBriefAllowsCreationAndNestedGeneration() throws Exception {
        UUID original=projectId;
        UUID workspace=projects.getProject(original,user).workspaceId();
        UUID empty=projects.createProject(workspace,user,json.readValue("{\"title\":\"Empty optional brief\",\"workspaceType\":\"ACADEMIC_PROJECT\",\"projectType\":\"GENERAL_ACADEMIC_PROJECT\"}",CreateResearchProjectRequest.class)).id();
        try {
            projectId=empty;reportId=reports.ensureReportInitialized(empty,user).id();
            chapterId=tx.execute(status->{var chapter=new ResearchReportChapter();chapter.setReport(reportRepository.findById(reportId).orElseThrow());chapter.setTitle("Empty Brief Chapter");return chapters.saveAndFlush(chapter).getId();});
            doAnswer(call->answer(call.getArgument(2))).when(rag).submitProjectContext(eq(empty),eq(user),any(),anyString());
            UUID parent=node(null,"Scope",null,SectionSemanticPurpose.SCOPE),child=node(parent,"Boundaries",null,SectionSemanticPurpose.SCOPE);
            assertThat(reports.generateSection(child,user,preview(child,"NONE",Set.of())).draftText()).isNotBlank();
        } finally {projects.trashProject(empty,user);projects.permanentlyDeleteProject(empty,user,"DELETE");projectId=original;}
    }
}
