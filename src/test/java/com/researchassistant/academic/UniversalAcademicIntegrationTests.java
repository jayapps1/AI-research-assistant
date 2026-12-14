package com.researchassistant.academic;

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
class UniversalAcademicIntegrationTests {
    @Autowired UserService users; @Autowired UserRepository userRepository;
    @Autowired PersonalWorkspaceService workspaces; @Autowired ResearchProjectService projects;
    @Autowired ReportExportService exports;
    @Autowired ReportDocumentCompiler compiler;
    @Autowired com.researchassistant.common.storage.ObjectStorageService artifactStorage;
    @Autowired AnalysisWorkflowService reports; @Autowired AcademicSectionGenerationService generation;
    @Autowired ResearchReportSectionRepository sections; @Autowired ResearchReportChapterRepository chapters;
    @Autowired ResearchReportRepository reportRepository; @Autowired JdbcTemplate jdbc;
    @Autowired com.researchassistant.reference.service.ReferenceLibraryService library;
    @Autowired EntityManager entities; @Autowired PlatformTransactionManager transactions;
    @Autowired com.researchassistant.academic.context.AcademicContextService contexts;
    @Autowired com.researchassistant.academic.context.ProjectContextSelector selector;
    @Autowired com.researchassistant.academic.quality.AcademicQualityService quality;
    @Autowired com.researchassistant.academic.context.ProjectDecisionService decisions;
    @Autowired com.researchassistant.evidence.service.ProjectEvidenceNumberingService numbering;
    @Autowired com.researchassistant.methodology.service.MethodologyService methodologies;
    @Autowired com.researchassistant.rag.scope.RetrievalScopeService scopes;
    @MockitoSpyBean RagQueryService rag;
    final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    UUID projectId, reportId, chapterId; User user; TransactionTemplate tx;
    final List<SubmitRagQueryRequest> requests=new ArrayList<>();
    final Map<UUID,GroundedAnswerResponse> answers=new HashMap<>();
    @BeforeEach void setup() {
        tx=new TransactionTemplate(transactions);
        var u=users.createUser(new CreateUserRequest("universal-"+UUID.randomUUID()+"@example.test","Password@123","Universal","Researcher","en"));
        user=userRepository.findById(u.id()).orElseThrow();workspaces.ensurePersonalWorkspace(user);
        doAnswer(call->answer(call.getArgument(2))).when(rag).submitProjectContext(any(UUID.class),eq(user),any(),anyString());
        doAnswer(call->answer(call.getArgument(2))).when(rag).submitForProject(any(UUID.class),eq(user),any(),anyString());
        doAnswer(call->answer(call.getArgument(2))).when(rag).submitLiteratureReviewForProject(any(UUID.class),eq(user),any(),anyString());
        doAnswer(call->answers.get(call.getArgument(0))).when(rag).get(any(UUID.class),eq(user));
    }
    void project(String workspace,String type,String document,String label,String value) throws Exception {
        var payload=new LinkedHashMap<String,Object>();payload.put("title","Cross-discipline acceptance");payload.put("workspaceType",workspace);if(workspace.equals("ACADEMIC_PROJECT"))payload.put("projectType",type);payload.put("documentType",document);
        payload.put("projectBrief",Map.of("problemBeingAddressed","A supplied and bounded problem","customDetails",List.of(Map.of("label",label,"value",value))));
        projectId=projects.createProject(workspaces.ensurePersonalWorkspace(user).getId(),user,json.readValue(json.writeValueAsString(payload),CreateResearchProjectRequest.class)).id();
        reportId=reports.ensureReportInitialized(projectId,user).id();
        chapterId=tx.execute(status->{var c=new ResearchReportChapter();c.setReport(reportRepository.findById(reportId).orElseThrow());c.setTitle("Template-defined approach");return chapters.saveAndFlush(c).getId();});
    }
    private void grantStudentForMultiProjectFixture() {
        jdbc.update("""
                insert into complimentary_access_grants(id,scope,workspace_id,plan_id,type,status,reason,granted_by,starts_at)
                select gen_random_uuid(),'WORKSPACE',?,id,'TESTER_ACCESS','ACTIVE','Multi-project isolation test fixture',?,CURRENT_TIMESTAMP
                from subscription_plans where code='STUDENT'
                """, workspaces.ensurePersonalWorkspace(user).getId(), user.getId());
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
            s.setTemplateGuidance("A short parent introduction is permitted where child nodes exist.");s.setType(purpose.defaultSectionType());s.setSemanticPurpose(purpose);s.setGenerationPolicy(purpose.defaultPolicy());s.setCreatedBy(user);
            return sections.saveAndFlush(s).getId();});
    }
    GenerateSectionRequest preview(UUID id,String scope,Set<UUID> sources) {return new GenerateSectionRequest(List.copyOf(sources),"PARENT_INTRODUCTION",id,null,scope,"Current generation only",5,"PREVIEW");}
    @AfterEach void cleanup() {if(projectId!=null){projects.trashProject(projectId,user);projects.permanentlyDeleteProject(projectId,user,"DELETE");}}


    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"ACADEMIC_PROJECT,SOFTWARE_SYSTEM_DEVELOPMENT,PROJECT_PROPOSAL,Programming Language,Java",
        "ACADEMIC_RESEARCH,RESEARCH_BASED_PROJECT,RESEARCH_PROPOSAL,Sampling Technique,Stratified Random Sampling",
        "ACADEMIC_PROJECT,ENGINEERING_PROJECT,PROJECT_PROPOSAL,Construction Material,Reinforced Concrete",
        "ACADEMIC_PROJECT,BUSINESS_PROJECT,PROJECT_PROPOSAL,Revenue Model,Transaction Commission",
        "COURSEWORK,GENERAL_ACADEMIC_PROJECT,COURSEWORK_REPORT,Case Context,Community case",
        "ACADEMIC_PROJECT,OTHER,OTHER,Fire Appliance Type,Water Tender"})
    void sameCanonicalEnginePropagatesTypeFactsAndDocumentToRootChildAndGrandchild(String workspace,String type,String document,String label,String value) throws Exception {
        project(workspace,type,document,label,value);
        UUID root=node(null,"Approach",null,SectionSemanticPurpose.METHODOLOGY), child=node(root,"Detailed approach","A.2",SectionSemanticPurpose.METHODOLOGY), grand=node(child,"Procedure",null,SectionSemanticPurpose.METHODOLOGY);
        for(UUID id:List.of(root,child,grand))assertThat(reports.generateSection(id,user,preview(id,"NONE",Set.of())).draftText()).contains("proposed");
        assertThat(requests).hasSize(3);
        for(var r:requests)assertThat(r.question()).contains(value,workspace,document,"CANONICAL PROJECT CONTEXT","STRUCTURAL ANCESTOR PATH").doesNotContain("Ghana/Africa","Mobile Money/payment completion");
        assertThat(jdbc.queryForObject("select count(*) from research_report_sections where chapter_id=? and content is not null",Long.class,chapterId)).isZero();
        verify(rag,never()).submitForProject(eq(projectId),eq(user),any(),anyString());
    }
    @Test void savedPreviewIsExactAndContextChangesWarnWithoutMutatingParentOrSibling() throws Exception {
        project("ACADEMIC_PROJECT","ENGINEERING_PROJECT","PROJECT_PROPOSAL","Material","Declared material A");
        UUID parent=node(null,"Design method",null,SectionSemanticPurpose.METHODOLOGY), child=node(parent,"Component design",null,SectionSemanticPurpose.METHODOLOGY), sibling=node(parent,"Evaluation approach",null,SectionSemanticPurpose.METHODOLOGY);
        var draft=reports.generateSection(child,user,preview(child,"NONE",Set.of()));generation.savePreview(child,user,new SaveGeneratedPreviewRequest(draft.previewQueryId(),1));
        assertThat(requests).hasSize(1);assertThat(jdbc.queryForObject("select content from research_report_sections where id=?",String.class,child)).isEqualTo(draft.draftText());
        assertThat(quality.validate(reportId,user).findings()).noneMatch(i->i.code().equals("STALE_PROJECT_CONTEXT"));
        projects.updateProjectBrief(projectId,user,json.readValue("{\"customDetails\":[{\"label\":\"Material\",\"value\":\"Declared material B\"}]}",ProjectBriefDto.class));
        assertThat(quality.validate(reportId,user).findings()).anyMatch(i->i.code().equals("STALE_PROJECT_CONTEXT")&&i.artifactId().equals(child));
        assertThat(jdbc.queryForObject("select content from research_report_sections where id=?",String.class,child)).isEqualTo(draft.draftText());
        assertThat(jdbc.queryForObject("select count(*) from research_report_sections where id in (?,?) and content is not null",Long.class,parent,sibling)).isZero();
    }
    @Test void qualityReviewIsVersionBoundCannotIgnoreErrorsAndNeverRewritesProse() throws Exception {
        project("ACADEMIC_PROJECT","BUSINESS_PROJECT","PROJECT_PROPOSAL","Revenue Model","Declared subscription model");
        UUID first=node(null,"Context",null,SectionSemanticPurpose.BACKGROUND),second=node(null,"Need",null,SectionSemanticPurpose.PROBLEM_STATEMENT);
        String body="The assessment of the proposed approach examines the relationship between the defined components and their operational constraints. The analysis of these relationships determines the evaluation criteria and provides a consistent basis for interpreting the available observations and documenting the declared limitations of the approach.";
        jdbc.update("update research_report_sections set content=? where id in (?,?)",body,first,second);
        var view=quality.validate(reportId,user);var issue=view.findings().stream().filter(i->i.code().equals("SUBSTANTIAL_SECTION_REPETITION")).findFirst().orElseThrow();
        var reviewed=quality.review(reportId,user,new com.researchassistant.academic.quality.AcademicQualityService.ReviewRequest(issue.key(),view.fingerprint(),"IGNORE","Intentional quotation under review"));
        assertThat(reviewed.findings()).anyMatch(i->i.key().equals(issue.key())&&i.ignored());
        assertThat(jdbc.queryForObject("select content from research_report_sections where id=?",String.class,first)).isEqualTo(body);
        jdbc.update("update research_report_sections set content=? where id=?",body+" Additional context.",second);
        assertThat(quality.validate(reportId,user).findings()).anyMatch(i->i.key().equals(issue.key())&&!i.ignored());
        UUID required=node(null,"Required template item",null,SectionSemanticPurpose.CUSTOM);jdbc.update("update research_report_sections set required=true where id=?",required);
        var current=quality.validate(reportId,user);var error=current.findings().stream().filter(i->i.severity().equals("ERROR")).findFirst().orElseThrow();
        assertThatThrownBy(()->quality.review(reportId,user,new com.researchassistant.academic.quality.AcademicQualityService.ReviewRequest(error.key(),current.fingerprint(),"IGNORE",null))).hasMessageContaining("cannot be ignored");
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"ACADEMIC_RESEARCH,RESEARCH_BASED_PROJECT,RESEARCH_PROPOSAL","ACADEMIC_PROJECT,ENGINEERING_PROJECT,PROJECT_PROPOSAL","COURSEWORK,GENERAL_ACADEMIC_PROJECT,COURSEWORK_REPORT"})
    void sourceGroundedPathPreservesExplicitSelectionsAcrossDisciplines(String workspace,String type,String document) throws Exception {
        project(workspace,type,document,"Declared Approach","Approach chosen by researcher");
        UUID root=node(null,"Relevant literature",null,SectionSemanticPurpose.CUSTOM),child=node(root,"Theme",null,SectionSemanticPurpose.LITERATURE_REVIEW);
        UUID selected=UUID.randomUUID();reports.generateSection(child,user,preview(child,"SELECTED_DOCUMENTS",Set.of(selected)));
        assertThat(requests.getFirst().documentIds()).containsExactly(selected);
        assertThat(requests.getFirst().question()).contains(workspace,document,"CANONICAL PROJECT CONTEXT");
        verify(rag).submitLiteratureReviewForProject(eq(projectId),eq(user),any(),anyString());
        assertThat(jdbc.queryForObject("select content from research_report_sections where id=?",String.class,root)).isNull();
    }
    @Test void finalEditorProseParticipatesInValidationWithoutRewritingOrPersistingPreflight() throws Exception {
        project("ACADEMIC_RESEARCH","RESEARCH_BASED_PROJECT","RESEARCH_PROPOSAL","Sampling Technique","Declared approach");
        UUID target=node(null,"Approach",null,SectionSemanticPurpose.METHODOLOGY);
        jdbc.update("update research_report_sections set content='The study will follow the proposed approach.' where id=?",target);
        var prepared=reports.prepareFinalDocument(reportId,user);
        String content="{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"The study was conducted successfully.\"}]}]}";
        var checked=quality.previewDocument(reportId,user,new com.researchassistant.academic.quality.AcademicQualityService.DocumentCheckRequest(content));
        assertThat(checked.findings()).anyMatch(i->i.code().equals("PROPOSAL_COMPLETED_WORK_CLAIM")&&i.artifactId().equals(reportId));
        assertThat(reports.getFinalDocument(reportId,user).contentJson()).isEqualTo(prepared.contentJson());
        reports.updateFinalDocument(reportId,user,new UpdateFinalDocumentRequest(content,null,null));
        assertThat(reports.validateReport(reportId,user).errors()).anyMatch(i->i.code().equals("PROPOSAL_COMPLETED_WORK_CLAIM"));
        assertThat(reports.getFinalDocument(reportId,user).contentJson()).isEqualTo(content);
    }
    @Test void optionalSectionCanBeDeletedAfterGenerationWithoutDeletingQueryHistory() throws Exception {
        project("ACADEMIC_PROJECT","OTHER","PROJECT_PROPOSAL","Unknown Detail","User decision");
        UUID target=node(null,"Optional approach",null,SectionSemanticPurpose.METHODOLOGY);
        var draft=reports.generateSection(target,user,preview(target,"NONE",Set.of()));
        generation.savePreview(target,user,new SaveGeneratedPreviewRequest(draft.previewQueryId(),1));
        reports.deleteSection(target,user);
        assertThat(sections.findById(target)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from academic_section_contexts where section_id=?",Long.class,target)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from academic_generation_contexts where query_id=? and section_id is null",Long.class,draft.previewQueryId())).isOne();
        assertThat(jdbc.queryForObject("select count(*) from rag_queries where id=?",Long.class,draft.previewQueryId())).isOne();
    }
    @Test void finalEditorChecksProjectCitationScopeAndRetainsIncompleteReferences() throws Exception {
        project("ACADEMIC_PROJECT","OTHER","PROJECT_PROPOSAL","Unknown Detail","User decision");
        var metadata=json.readValue("{\"type\":\"REPORT\",\"title\":\"Useful source awaiting bibliographic review\"}",com.researchassistant.reference.dto.ReferenceDtos.CreateReferenceRequest.class);
        var own=library.create(projectId,user,metadata);
        String content=json.writeValueAsString(Map.of("type","doc","content",List.of(Map.of("type","paragraph","content",List.of(Map.of("type","citation","attrs",Map.of("referenceId",own.id())))))));
        assertThat(quality.previewDocument(reportId,user,new com.researchassistant.academic.quality.AcademicQualityService.DocumentCheckRequest(content)).findings()).anyMatch(i->i.code().equals("INCOMPLETE_CITED_REFERENCE_METADATA"));
        assertThat(library.get(own.projectReferenceId(),user).id()).isEqualTo(own.id());
        grantStudentForMultiProjectFixture();
        var other=projects.createProject(workspaces.ensurePersonalWorkspace(user).getId(),user,json.readValue("{\"title\":\"Other citation project\"}",CreateResearchProjectRequest.class)).id();
        try {
            var foreign=library.create(other,user,metadata);
            String foreignContent=content.replace(own.id().toString(),foreign.id().toString());
            assertThat(quality.previewDocument(reportId,user,new com.researchassistant.academic.quality.AcademicQualityService.DocumentCheckRequest(foreignContent)).findings()).anyMatch(i->i.code().equals("CITATION_SCOPE_INVALID"));
        } finally {projects.trashProject(other,user);projects.permanentlyDeleteProject(other,user,"DELETE");}
    }
    @Test void sharedContextAndQualityViewsRejectUnrelatedUsers() throws Exception {
        project("ACADEMIC_PROJECT","OTHER","PROJECT_PROPOSAL","Private decision","Owner information");
        var strangerId=users.createUser(new CreateUserRequest("outsider-"+UUID.randomUUID()+"@example.test","Password@123","Other","User","en")).id();
        User stranger=userRepository.findById(strangerId).orElseThrow();
        assertThatThrownBy(()->contexts.load(projectId,reportId,stranger,false)).isInstanceOf(com.researchassistant.workspace.exception.WorkspaceNotFoundException.class);
        assertThatThrownBy(()->quality.validate(reportId,stranger)).isInstanceOf(com.researchassistant.workspace.exception.WorkspaceNotFoundException.class);
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"ACADEMIC_PROJECT,SOFTWARE_SYSTEM_DEVELOPMENT","ACADEMIC_RESEARCH,RESEARCH_BASED_PROJECT","ACADEMIC_PROJECT,ENGINEERING_PROJECT","ACADEMIC_PROJECT,BUSINESS_PROJECT","COURSEWORK,GENERAL_ACADEMIC_PROJECT","ACADEMIC_PROJECT,OTHER"})
    void artifactCommandsPersistExactNestedPreviewAcrossDisciplinesAndKeepPartialSuccess(String workspace,String type) throws Exception {
        project(workspace,type,workspace.equals("COURSEWORK")?"COURSEWORK_REPORT":"PROJECT_PROPOSAL","Declared Approach","Approved method");
        projects.updateProjectBrief(projectId,user,json.readValue("{\"proposedSolution\":\"Supplied project approach\",\"coreFeatures\":[\"First declared activity\",\"Second declared activity\"],\"customDetails\":[{\"label\":\"Data Collection Method\",\"value\":\"Approved method\"}]}",ProjectBriefDto.class));
        UUID parent=node(null,"Approach",null,SectionSemanticPurpose.METHODOLOGY),target=node(parent,"Procedure",null,SectionSemanticPurpose.METHODOLOGY),sibling=node(parent,"Other approach",null,SectionSemanticPurpose.METHODOLOGY);
        String temporary="Keep this concise.\n/table summarize the supplied methods\n/diagram create a proposed process diagram\n/chart show participant responses";
        var request=new GenerateSectionRequest(List.of(),null,target,null,"NONE",temporary,5,"PREVIEW");
        var draft=reports.generateSection(target,user,request);
        assertThat(draft.artifacts()).extracting(com.researchassistant.academic.artifact.SectionArtifactService.Outcome::status).containsExactly("READY","READY","FAILED");
        assertThat(draft.artifacts().get(2).code()).isEqualTo("CHART_DATA_REQUIRED");
        assertThat(draft.draftContentJson()).contains("\"type\":\"table\"","\"type\":\"figure\"","data:image/png;base64,");
        assertThat(requests.getFirst().question()).contains("Keep this concise.").doesNotContain("/table","/diagram","/chart");
        assertThat(jdbc.queryForObject("select count(*) from project_evidence where project_id=?",Long.class,projectId)).isZero();
        assertThatThrownBy(()->generation.savePreview(sibling,user,new SaveGeneratedPreviewRequest(draft.previewQueryId(),1))).hasMessageContaining("different section");
        generation.savePreview(target,user,new SaveGeneratedPreviewRequest(draft.previewQueryId(),1));
        assertThat(jdbc.queryForObject("select content_json from research_report_sections where id=?",String.class,target)).isEqualTo(draft.draftContentJson());
        assertThat(jdbc.queryForObject("select count(*) from project_evidence where project_id=?",Long.class,projectId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from research_report_sections where id in (?,?) and content is not null",Long.class,parent,sibling)).isZero();
        assertThat(requests).hasSize(1);
        assertThat(projects.getProject(projectId,user).projectBrief().getContextSummary()).doesNotContain("Keep this concise","/table");
        UUID next=node(parent,"Future procedure",null,SectionSemanticPurpose.METHODOLOGY);reports.generateSection(next,user,preview(next,"NONE",Set.of()));
        assertThat(requests.getLast().question()).doesNotContain("Keep this concise.");
        var compiled=reports.prepareFinalDocument(reportId,user);
        assertThat(compiled.contentJson()).contains("\"type\":\"table\"","\"type\":\"figure\"","Approved method","data:image/png;base64,");
    }
    @Test void explicitBranchesTakePriorityOverInvalidModelGeneratedDefinition() throws Exception {
        project("ACADEMIC_PROJECT","ENGINEERING_PROJECT","PROJECT_PROPOSAL","Process","Review Approval");
        UUID section=node(null,"Proposed procedure",null,SectionSemanticPurpose.METHODOLOGY);
        doAnswer(invocation->{
            var original=answer(invocation.getArgument(2));
            String body="The proposed process will follow the supplied workflow.\n```academic_diagram\n{\"artifactIndex\":0,\"nodes\":[{\"id\":\"a\",\"label\":\"Review\",\"type\":\"DECISION\"},{\"id\":\"b\",\"label\":\"Approval\"}],\"edges\":[{\"from\":\"a\",\"to\":\"b\"}]}\n```";
            return new GroundedAnswerResponse(original.queryId(),null,body,RagQueryStatus.COMPLETED,List.of(),null,OffsetDateTime.now());
        }).when(rag).submitProjectContext(eq(projectId),eq(user),any(),anyString());
        var request=new GenerateSectionRequest(List.of(),null,section,null,"NONE","/flowchart Start([Start]) --> Review{Valid?}; Review -->|Yes| Approval([Approval]); Review -->|No| Start",5,"PREVIEW");
        var draft=reports.generateSection(section,user,request);
        assertThat(draft.artifacts()).hasSize(1);
        var artifact=draft.artifacts().getFirst();
        assertThat(artifact.status()).isEqualTo("READY");
        assertThat(artifact.provenance().path("diagramDefinition").path("edges").toString()).contains("Yes","No");
        assertThat(jdbc.queryForObject("select count(*) from project_evidence where project_id=?",Integer.class,projectId)).isZero();
    }

    @Test void unavailableIllustrationProviderFailsBeforeAnyTextCall() throws Exception {
        project("ACADEMIC_PROJECT","OTHER","PROJECT_PROPOSAL","Method","Declared method");
        UUID target=node(null,"Methods",null,SectionSemanticPurpose.METHODOLOGY);
        assertThatThrownBy(()->reports.generateSection(target,user,new GenerateSectionRequest(List.of(),null,target,null,"NONE","/image explain the project concept",5,"PREVIEW")))
            .isInstanceOfSatisfying(com.researchassistant.common.error.CodedApiException.class,e->assertThat(e.getCode()).isEqualTo("IMAGE_GENERATION_UNAVAILABLE"));
        assertThat(requests).isEmpty();
    }
    @Test void chartsUseSuppliedNumbersAndEmpiricalImagesAreNeverFabricated() throws Exception {
        project("ACADEMIC_RESEARCH","RESEARCH_BASED_PROJECT","RESEARCH_PROPOSAL","Method","Declared method");
        UUID target=node(null,"Methods",null,SectionSemanticPurpose.METHODOLOGY);
        var draft=reports.generateSection(target,user,new GenerateSectionRequest(List.of(),null,target,null,"NONE","/chart Yes=12, No=8\n/diagram show the actual study location",5,"PREVIEW"));
        assertThat(draft.artifacts().getFirst().status()).isEqualTo("READY");
        assertThat(draft.artifacts().getFirst().provenance().path("values").toString()).isEqualTo("[12.0,8.0]");
        assertThat(draft.artifacts().get(1).code()).isEqualTo("EMPIRICAL_IMAGE_REQUIRED");
        generation.savePreview(target,user,new SaveGeneratedPreviewRequest(draft.previewQueryId(),1));
        assertThat(jdbc.queryForObject("select evidence_type from project_evidence where project_id=?",String.class,projectId)).isEqualTo("CHART");
    }
    @Test void generatedArtifactsSurvivePhysicalDocxPdfAndProjectPurge() throws Exception {
        project("ACADEMIC_PROJECT","ENGINEERING_PROJECT","PROJECT_PROPOSAL","Material","Declared material");
        projects.updateProjectBrief(projectId,user,json.readValue("{\"proposedSolution\":\"Proposed design\",\"coreFeatures\":[\"Component A\",\"Component B\"],\"customDetails\":[{\"label\":\"Method\",\"value\":\"Approved method\"}]}",ProjectBriefDto.class));
        UUID target=node(null,"Design procedure",null,SectionSemanticPurpose.METHODOLOGY);
        var draft=reports.generateSection(target,user,new GenerateSectionRequest(List.of(),null,target,null,"NONE","/table describe supplied methods\n/diagram show the proposed process\n/chart Yes=12, No=8",5,"PREVIEW"));
        generation.savePreview(target,user,new SaveGeneratedPreviewRequest(draft.previewQueryId(),1));
        var keys=jdbc.queryForList("select storage_key from project_evidence where project_id=? and storage_key is not null",String.class,projectId);
        assertThat(keys).hasSize(2);assertThat(keys).allMatch(artifactStorage::exists);
        byte[] docx=tx.execute(status->{var report=reportRepository.findById(reportId).orElseThrow();return org.springframework.test.util.ReflectionTestUtils.invokeMethod(exports,"renderDocx",compiler.compile(report),report,true);});
        try(var word=new org.apache.poi.xwpf.usermodel.XWPFDocument(new java.io.ByteArrayInputStream(docx))) {
            assertThat(word.getAllPictures()).hasSize(2);assertThat(word.getTables()).isNotEmpty();assertThat(word.getTables().stream().map(org.apache.poi.xwpf.usermodel.XWPFTable::getText).toList()).anyMatch(value->value.contains("Approved method"));
        }
        byte[] pdf=tx.execute(status->{var report=reportRepository.findById(reportId).orElseThrow();return org.springframework.test.util.ReflectionTestUtils.invokeMethod(exports,"renderPdf",compiler.compile(report),report,true);});
        try(var document=org.apache.pdfbox.Loader.loadPDF(pdf)) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(document)).contains("Approved method");
            long images=0;for(var page:document.getPages())for(var name:page.getResources().getXObjectNames())if(page.getResources().isImageXObject(name))images++;
            assertThat(images).isEqualTo(2);
        }
        UUID deleted=projectId;projects.trashProject(projectId,user);projects.permanentlyDeleteProject(projectId,user,"DELETE");projectId=null;
        assertThat(keys).noneMatch(artifactStorage::exists);
        assertThat(jdbc.queryForObject("select count(*) from academic_artifact_previews where project_id=?",Long.class,deleted)).isZero();
    }
    @Test void appendingArtifactsPreservesLegacySectionProseWithoutJson() throws Exception {
        project("ACADEMIC_PROJECT","OTHER","PROJECT_PROPOSAL","Study Method","Declared interview approach");
        UUID target=node(null,"Methodology",null,SectionSemanticPurpose.METHODOLOGY);
        String original="Existing approved context remains part of the working draft.";
        jdbc.update("update research_report_sections set content=?,plain_text=?,content_json=null where id=?",original,original,target);
        reports.generateSection(target,user,new GenerateSectionRequest(List.of(),null,target,null,"NONE","/table summarize the supplied methods",5,"APPEND"));
        String document=jdbc.queryForObject("select content_json from research_report_sections where id=?",String.class,target);
        assertThat(document).contains(original,"Declared interview approach","\"type\":\"table\"");
        assertThat(document.indexOf(original)).isEqualTo(document.lastIndexOf(original));assertThat(requests).hasSize(1);
    }
    @Test void chartsUseActualDatasetCountsAndRelevantCompletedAnalysis() throws Exception {
        project("ACADEMIC_RESEARCH","RESEARCH_BASED_PROJECT","RESEARCH_PROPOSAL","Study Context","Declared context");
        UUID dataset=UUID.randomUUID(),variable=UUID.randomUUID(),run=UUID.randomUUID(),result=UUID.randomUUID();
        jdbc.update("insert into research_datasets(id,project_id,name,source_type,status,origin,created_by) values(?,?,'Survey','MANUAL','READY','USER',?)",dataset,projectId,user.getId());
        jdbc.update("insert into dataset_variables(id,dataset_id,variable_name,label,type,measurement_level,display_order) values(?,?,'response','Response','STRING','NOMINAL',1)",variable,dataset);
        for(int i=1;i<=3;i++){UUID record=UUID.randomUUID();jdbc.update("insert into dataset_records(id,dataset_id,row_number) values(?,?,?)",record,dataset,i);jdbc.update("insert into dataset_values(id,record_id,variable_id,string_value) values(?,?,?,?)",UUID.randomUUID(),record,variable,i<=2?"Yes":"No");}
        UUID target=node(null,"Data analysis plan",null,SectionSemanticPurpose.METHODOLOGY);
        var counts=reports.generateSection(target,user,new GenerateSectionRequest(List.of(),null,target,null,"NONE","/chart show response counts",5,"PREVIEW")).artifacts().getFirst();
        assertThat(counts.status()).isEqualTo("READY");assertThat(counts.provenance().path("datasetId").asText()).isEqualTo(dataset.toString());
        assertThat(counts.provenance().path("aggregation").asText()).isEqualTo("COUNT_NON_MISSING_RECORDS");
        assertThat(counts.provenance().path("fieldsUsed").toString()).isEqualTo("[\"No\",\"Yes\"]");assertThat(counts.provenance().path("values").toString()).isEqualTo("[1.0,2.0]");
        jdbc.update("insert into analysis_runs(id,project_id,dataset_id,title,analysis_type,status,initiated_by,started_at) values(?,?,?,'Reviewed satisfaction','CUSTOM','COMPLETED',?,now())",run,projectId,dataset,user.getId());
        jdbc.update("insert into analysis_results(id,analysis_run_id,project_id,summary,result_payload_json,generated_by,created_by) values(?,?,?,'Satisfaction findings',?,'USER',?)",result,run,projectId,"{\"labels\":[\"Satisfied\",\"Dissatisfied\"],\"values\":[7,3]}",user.getId());
        var completed=reports.generateSection(target,user,new GenerateSectionRequest(List.of(),null,target,null,"NONE","/chart show satisfaction findings",5,"PREVIEW")).artifacts().getFirst();
        assertThat(completed.status()).isEqualTo("READY");assertThat(completed.provenance().path("analysisResultId").asText()).isEqualTo(result.toString());
        var unrelated=reports.generateSection(target,user,new GenerateSectionRequest(List.of(),null,target,null,"NONE","/chart show temperature",5,"PREVIEW")).artifacts().getFirst();
        assertThat(unrelated.code()).isEqualTo("CHART_DATA_REQUIRED");
    }
    @Test void literatureTableKeepsCanonicalCitationUsageAndEvidenceQuote() throws Exception {
        project("ACADEMIC_RESEARCH","RESEARCH_BASED_PROJECT","RESEARCH_PROPOSAL","Topic","Declared topic");
        var reference=library.create(projectId,user,json.readValue("{\"type\":\"REPORT\",\"title\":\"Evidence on community services\",\"publicationYear\":2024,\"publisher\":\"Research Press\",\"authors\":[{\"familyName\":\"Mensah\",\"givenName\":\"Ama\"}]}",com.researchassistant.reference.dto.ReferenceDtos.CreateReferenceRequest.class));
        UUID document=UUID.randomUUID(),version=UUID.randomUUID(),page=UUID.randomUUID(),chunk=UUID.randomUUID();String passage="The study was conducted using a documented evaluation method.";
        jdbc.update("insert into documents(id,project_id,document_number,document_code,title,type,status,created_by) values(?,?,1,'DOC-001','Evidence on community services','PDF','READY',?)",document,projectId,user.getId());
        jdbc.update("insert into document_versions(id,document_id,version_number,original_filename,storage_key,mime_type,file_size_bytes,checksum_sha256,status,uploaded_by,uploaded_at) values(?,?,1,'source.pdf',?,'application/pdf',8,?,'READY',?,now())",version,document,"fixture/"+version,"a".repeat(64),user.getId());
        jdbc.update("insert into document_pages(id,document_version_id,page_number,text_content,character_count,content_checksum_sha256) values(?,?,1,?,?,?)",page,version,passage,passage.length(),"a".repeat(64));
        jdbc.update("insert into document_chunks(id,document_version_id,page_id,chunk_number,text_content,character_start,character_end,character_count,content_checksum_sha256,semantic_type) values(?,?,?,1,?,0,?,?,?,'BODY')",chunk,version,page,passage,passage.length(),passage.length(),"a".repeat(64));
        jdbc.update("update documents set current_version_id=? where id=?",version,document);
        jdbc.update("insert into reference_source_links(id,reference_id,document_id,document_version_id,type) values(?,?,?,?,'FULL_TEXT')",UUID.randomUUID(),reference.id(),document,version);
        doAnswer(call->{var original=answer(call.getArgument(2));UUID evidence=UUID.randomUUID();
            jdbc.update("insert into rag_query_evidence(id,query_id,chunk_id,document_id,document_code,document_title,document_version_id,version_number,page_number,chunk_number,evidence_ordinal,text_snapshot) values(?,?,?,?,'DOC-001','Evidence on community services',?,1,1,1,1,?)",evidence,original.queryId(),chunk,document,version,passage);
            UUID answer=jdbc.queryForObject("select id from grounded_answers where query_id=?",UUID.class,original.queryId());
            jdbc.update("insert into answer_citations(id,answer_id,query_evidence_id,citation_ordinal) values(?,?,?,1)",UUID.randomUUID(),answer,evidence);
            var cited=new GroundedAnswerResponse(original.queryId(),original.conversationId(),original.answer(),original.status(),List.of(new com.researchassistant.rag.dto.response.CitationResponse(1,document,"DOC-001","Evidence on community services",version,1,1,1,passage,"(Mensah, 2024)",true,null)),null,original.createdAt());answers.put(cited.queryId(),cited);return cited;
        }).when(rag).submitLiteratureReviewForProject(eq(projectId),eq(user),any(),anyString());
        UUID target=node(null,"Reviewed methods",null,SectionSemanticPurpose.LITERATURE_REVIEW);
        var draft=reports.generateSection(target,user,new GenerateSectionRequest(List.of(document),null,target,null,"SELECTED_DOCUMENTS","/table compare the reviewed studies",5,"PREVIEW"));
        assertThat(draft.artifacts().getFirst().status()).isEqualTo("READY");assertThat(draft.draftContentJson()).contains(reference.id().toString(),"Mensah",passage);
        generation.savePreview(target,user,new SaveGeneratedPreviewRequest(draft.previewQueryId(),1));
        assertThat(jdbc.queryForObject("select claim_text from research_report_citations where section_id=? and project_reference_id=?",String.class,target,reference.projectReferenceId())).contains(passage);
        assertThat(quality.validate(reportId,user).findings()).noneMatch(issue->issue.code().equals("PROPOSAL_COMPLETED_WORK_CLAIM")&&issue.artifactId().equals(target));
    }
    @Test void draftPreflightAndOtherProjectContextStayIsolated() throws Exception {
        project("ACADEMIC_PROJECT","OTHER","PROJECT_PROPOSAL","Unusual User Detail","Project A private decision");
        UUID target=node(null,"Approach",null,SectionSemanticPurpose.METHODOLOGY);
        var check=quality.preview(reportId,user,new com.researchassistant.academic.quality.AcademicQualityService.CheckRequest(target,"The study was conducted successfully.",null));
        assertThat(check.findings()).anyMatch(i->i.code().equals("PROPOSAL_COMPLETED_WORK_CLAIM"));
        assertThat(jdbc.queryForObject("select content from research_report_sections where id=?",String.class,target)).isNull();
        grantStudentForMultiProjectFixture();
        var other=projects.createProject(workspaces.ensurePersonalWorkspace(user).getId(),user,json.readValue("{\"title\":\"Project B\",\"workspaceType\":\"ACADEMIC_PROJECT\",\"projectType\":\"OTHER\"}",CreateResearchProjectRequest.class)).id();
        try {
            assertThat(selector.summary(contexts.load(other,null,user,false))).doesNotContain("Project A private decision");
            assertThatThrownBy(()->contexts.load(other,reportId,user,false)).hasMessageContaining("outside this project");
        } finally {projects.trashProject(other,user);projects.permanentlyDeleteProject(other,user,"DELETE");}
    }
    @Test void decisionApprovalPersistsReachesDeepSectionsAndNeverChangesBriefOrSavedProse() throws Exception {
        project("ACADEMIC_PROJECT","SOFTWARE_SYSTEM_DEVELOPMENT","PROJECT_PROPOSAL","Study Context","Declared context");
        var proposed=decisions.create(projectId,user,new com.researchassistant.academic.context.ProjectDecisionService.Request("Development Methodology","Agile",com.researchassistant.academic.context.ProjectDecisionService.Origin.AI_PROPOSED));
        String before=contexts.fingerprint(contexts.load(projectId,reportId,user,false));
        assertThat(selector.select(contexts.load(projectId,reportId,user,false),SectionSemanticPurpose.METHODOLOGY,"")).doesNotContain("Agile");
        var approved=decisions.review(projectId,proposed.id(),user,true);assertThat(approved.approvedBy()).isEqualTo(user.getId());
        assertThat(contexts.fingerprint(contexts.load(projectId,reportId,user,false))).isNotEqualTo(before);
        UUID root=node(null,"Methodology",null,SectionSemanticPurpose.METHODOLOGY),child=node(root,"Planning",null,SectionSemanticPurpose.METHODOLOGY),deep=node(child,"Sprint planning",null,SectionSemanticPurpose.METHODOLOGY);
        var draft=reports.generateSection(deep,user,new GenerateSectionRequest(List.of(),null,deep,null,"NONE","/table summarize the approved planning approach",5,"PREVIEW"));assertThat(requests.getLast().question()).contains("USER-APPROVED DECISION / Development Methodology: Agile");assertThat(draft.artifacts().getFirst().status()).isEqualTo("READY");assertThat(draft.draftContentJson()).contains("Agile","User-approved project decision");assertThat(draft.artifacts().getFirst().provenance().path("sectionId").asText()).isEqualTo(deep.toString());
        generation.savePreview(deep,user,new SaveGeneratedPreviewRequest(draft.previewQueryId(),1));String saved=jdbc.queryForObject("select content from research_report_sections where id=?",String.class,deep);
        decisions.create(projectId,user,new com.researchassistant.academic.context.ProjectDecisionService.Request("Development Methodology","Recorded alternative",com.researchassistant.academic.context.ProjectDecisionService.Origin.USER_APPROVED));
        assertThat(decisions.list(projectId,user)).anyMatch(d->d.id().equals(proposed.id())&&d.status().equals("SUPERSEDED"));
        assertThat(jdbc.queryForObject("select content from research_report_sections where id=?",String.class,deep)).isEqualTo(saved);
        assertThat(contexts.write(contexts.load(projectId,reportId,user,false).brief())).doesNotContain("Agile","Recorded alternative");
    }
    @Test void metadataRepairCannotTurnAnExistingReferenceIntoADifferentWork() throws Exception {
        project("ACADEMIC_RESEARCH","RESEARCH_BASED_PROJECT","RESEARCH_PROPOSAL","Study Area","Declared context");
        var ref=library.create(projectId,user,json.readValue("{\"type\":\"REPORT\",\"title\":\"Evaluation of community transport access\",\"publicationYear\":2024,\"authors\":[{\"familyName\":\"Mensah\",\"givenName\":\"Ama\"}]}",com.researchassistant.reference.dto.ReferenceDtos.CreateReferenceRequest.class));
        assertThat(jdbc.queryForObject("select count(*) from project_reference_identities where project_reference_id=?",Long.class,ref.projectReferenceId())).isEqualTo(1);
        var replacement=json.readValue("{\"title\":\"Marine biodiversity measurement procedures\",\"publicationYear\":2011,\"authors\":[{\"familyName\":\"Jones\",\"givenName\":\"Anna\"}]}",com.researchassistant.reference.dto.ReferenceDtos.UpdateReferenceRequest.class);
        assertThatThrownBy(()->library.update(ref.projectReferenceId(),user,replacement)).hasMessageContaining("REFERENCE_IDENTITY_MISMATCH");
        assertThat(library.get(ref.projectReferenceId(),user).title()).isEqualTo(ref.title());
    }
    @Test void allocatedTableAssetDoesNotSatisfyAnUnplacedDocumentReference() throws Exception {
        project("ACADEMIC_PROJECT","OTHER","PROJECT_PROPOSAL","Study Method","Declared method");UUID target=node(null,"Approach",null,SectionSemanticPurpose.METHODOLOGY);
        var draft=reports.generateSection(target,user,new GenerateSectionRequest(List.of(),null,target,null,"NONE","/table summarize project methods",5,"PREVIEW"));generation.savePreview(target,user,new SaveGeneratedPreviewRequest(draft.previewQueryId(),1));
        String label=numbering.computeDynamicLabelsForReport(reportId).values().stream().filter(v->v.startsWith("Table")).findFirst().orElseThrow();
        String prose=label+" presents the planned methods.";String body=json.writeValueAsString(Map.of("type","doc","content",List.of(Map.of("type","paragraph","content",List.of(Map.of("type","text","text",prose))))));
        jdbc.update("update research_report_sections set content=?,plain_text=?,content_json=? where id=?",prose,prose,body,target);
        assertThat(quality.validate(reportId,user).findings()).anyMatch(i->i.artifactId().equals(target)&&i.code().equals("MISSING_REFERENCED_TABLE")&&i.severity().equals("ERROR"));
    }
    @Test void existingMarketplaceReportsCanBeReviewedWithoutRewritingEitherSameTitleProject() {
        var existing=jdbc.queryForList("select id from research_projects where title='Farmer-to-Buyer Agricultural Marketplace' and status='ACTIVE'",UUID.class);
        for(UUID id:existing){var owner=jdbc.queryForObject("select created_by from research_projects where id=?",UUID.class,id);var actor=userRepository.findById(owner).orElseThrow();
            if(id.equals(UUID.fromString("0906132e-5549-42e9-ad2f-122e6fec08a9"))){var approvedContext=contexts.load(id,null,actor,false);assertThat(approvedContext.decisions()).anyMatch(d->d.label().equals("Development Methodology")&&d.value().equals("Agile")&&d.origin().equals("USER_APPROVED")&&d.status().equals("APPROVED"));assertThat(selector.select(approvedContext,SectionSemanticPurpose.METHODOLOGY,"")).contains("USER-APPROVED DECISION / Development Methodology: Agile");}
            for(UUID report:jdbc.queryForList("select id from research_reports where project_id=?",UUID.class,id)){
                String before=jdbc.queryForObject("select md5(coalesce(string_agg(s.id::text||coalesce(s.content,'')||coalesce(s.content_json,'')||s.updated_at::text,'' order by s.id),'')) from research_report_sections s join research_report_chapters ch on ch.id=s.chapter_id where ch.report_id=?",String.class,report);
                var view=quality.validate(report,actor);assertThat(view.reportId()).isEqualTo(report);
                String after=jdbc.queryForObject("select md5(coalesce(string_agg(s.id::text||coalesce(s.content,'')||coalesce(s.content_json,'')||s.updated_at::text,'' order by s.id),'')) from research_report_sections s join research_report_chapters ch on ch.id=s.chapter_id where ch.report_id=?",String.class,report);
                assertThat(after).isEqualTo(before);System.out.println("Existing marketplace review: project="+id+" report="+report+" findings="+view.findings().size()+" documentType="+view.documentType());
            }
        }
    }
    @Test void methodologyEntryPointUsesCanonicalPreviewAndOnlyExplicitSaveApprovesDetails() throws Exception {
        project("ACADEMIC_PROJECT","ENGINEERING_PROJECT","PROJECT_PROPOSAL","Material","Declared material");
        long before=jdbc.queryForObject("select count(*) from methodologies where project_id=?",Long.class,projectId);
        var preview=methodologies.generateMethodology(projectId,user);assertThat(preview).containsEntry("persisted",false).containsEntry("status","AI_PROPOSED");assertThat(preview).doesNotContainKeys("sampleSize","targetPopulation","techStack");
        assertThat(jdbc.queryForObject("select count(*) from methodologies where project_id=?",Long.class,projectId)).isEqualTo(before);
        var proposed=json.readValue("{\"designDescription\":\"An optional proposed approach\",\"origin\":\"AI_GENERATED\",\"projectDetails\":[{\"label\":\"Testing Method\",\"value\":\"Suggested measurement approach\"}]}",com.researchassistant.methodology.dto.MethodologyRequests.CreateMethodologyRequest.class);
        methodologies.create(projectId,user,proposed);assertThat(contexts.write(contexts.load(projectId,reportId,user,false).brief())).doesNotContain("Suggested measurement approach");
        assertThat(decisions.list(projectId,user)).anyMatch(d->d.value().equals("Suggested measurement approach")&&d.status().equals("PROPOSED"));
        var explicit=json.readValue("{\"designDescription\":\"The reviewed design approach\",\"origin\":\"USER\",\"projectDetails\":[{\"label\":\"Testing Method\",\"value\":\"Approved measurement approach\"}]}",com.researchassistant.methodology.dto.MethodologyRequests.CreateMethodologyRequest.class);
        var saved=methodologies.create(projectId,user,explicit);assertThat(saved.revisionNumber()).isEqualTo(2);
        assertThat(selector.select(contexts.load(projectId,reportId,user,false),SectionSemanticPurpose.METHODOLOGY,"")).contains("Approved measurement approach","reviewed design approach").doesNotContain("Suggested measurement approach");
        assertThat(contexts.write(contexts.load(projectId,reportId,user,false).brief())).contains("Declared material","Approved measurement approach");
        var approved=decisions.create(projectId,user,new com.researchassistant.academic.context.ProjectDecisionService.Request("Development Methodology","Agile",com.researchassistant.academic.context.ProjectDecisionService.Origin.USER_APPROVED));
        methodologies.create(projectId,user,json.readValue("{\"designDescription\":\"An unrelated manual edit\",\"origin\":\"USER\",\"projectDetails\":[{\"label\":\"Development Methodology\",\"value\":\"\"},{\"label\":\"Testing Method\",\"value\":\"\"}]}",com.researchassistant.methodology.dto.MethodologyRequests.CreateMethodologyRequest.class));
        assertThat(decisions.list(projectId,user)).anyMatch(d->d.id().equals(approved.id())&&d.status().equals("APPROVED"));
        assertThat(contexts.write(contexts.load(projectId,reportId,user,false).brief())).contains("Approved measurement approach");
    }
    @Test void draftAssistantCapabilitiesAndEveryCommandHaveRealExecutionPaths() throws Exception {
        project("ACADEMIC_PROJECT","ENGINEERING_PROJECT","PROJECT_PROPOSAL","Construction Material","Approved material");
        projects.updateProjectBrief(projectId,user,json.readValue("{\"proposedSolution\":\"Proposed coordination process\",\"coreFeatures\":[\"Intake\",\"Review\"]}",ProjectBriefDto.class));
        UUID target=node(null,"Methodology",null,SectionSemanticPurpose.METHODOLOGY);
        var capability=generation.capabilities(target,user);
        assertThat(capability.guidance().purpose()).isEqualTo("METHODOLOGY");
        assertThat(capability.guidance().helperText()).contains("methodology");
        assertThat(capability.supportedCommands()).isEqualTo(com.researchassistant.academic.artifact.CommandDefinitionRegistry.ALL_COMMANDS.stream().filter(c->!c.executionType().equals("IMAGE")).toList());
        for(var command:capability.supportedCommands()) {
            assertThat(com.researchassistant.academic.artifact.CommandDefinitionRegistry.find(command.command())).contains(command);
            assertThat(command.argumentPolicy()).isNotBlank();assertThat(command.artifactType()).isNotBlank();
        }
        String commands=capability.supportedCommands().stream().map(c->c.command()+(c.executionType().equals("FLOWCHART")?" Start -> Intake -> Review -> End":" Yes=12, No=8")).collect(java.util.stream.Collectors.joining("\n"));
        var draft=reports.generateSection(target,user,new GenerateSectionRequest(List.of(),null,target,null,"ALL_PROJECT_DOCUMENTS",commands,5,"PREVIEW"));
        assertThat(draft.artifacts()).hasSize(capability.supportedCommands().size());
        for(var artifact:draft.artifacts()) {
            assertThat(artifact.code()).isNotIn("UNKNOWN_GENERATION_COMMAND","ARTIFACT_GENERATION_FAILED");
            if(artifact.type().equals("CITATION"))assertThat(artifact.code()).isEqualTo("CITATION_SOURCE_REQUIRED");
            else assertThat(artifact.status()).as(artifact.type()+": "+artifact.message()).isEqualTo("READY");
        }
        assertThat(draft.artifacts()).filteredOn(a->a.type().equals("DIAGRAM")||a.type().equals("FLOWCHART")).allSatisfy(a->assertThat(a.node().path("attrs").path("src").asText()).startsWith("data:image/png;base64,"));
        assertThat(requests.getFirst().question()).doesNotContain("/diagram","/flowchart","/cite");
        assertThat(projects.getProject(projectId,user).projectBrief().getContextSummary()).doesNotContain("Yes=12");
    }

}
