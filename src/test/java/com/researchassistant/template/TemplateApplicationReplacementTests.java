package com.researchassistant.template;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.IntegrationTestSupport;
import com.researchassistant.analysis.dto.AnalysisDtos.ChapterStructureResponse;
import com.researchassistant.analysis.dto.AnalysisDtos.CreateChapterRequest;
import com.researchassistant.analysis.dto.AnalysisDtos.CreateSectionRequest;
import com.researchassistant.analysis.dto.AnalysisDtos.ReportResponse;
import com.researchassistant.analysis.dto.AnalysisDtos.ReportStructureResponse;
import com.researchassistant.analysis.dto.AnalysisDtos.SectionStructureResponse;
import com.researchassistant.analysis.dto.AnalysisDtos.UpdateSectionRequest;
import com.researchassistant.analysis.entity.AcademicDocumentGuideline;
import com.researchassistant.analysis.entity.RecoveredReportSection;
import com.researchassistant.analysis.entity.ReportChapterType;
import com.researchassistant.analysis.entity.ReportSectionStatus;
import com.researchassistant.analysis.entity.ReportSectionType;
import com.researchassistant.analysis.entity.ResearchReport;
import com.researchassistant.analysis.entity.ResearchReportChapter;
import com.researchassistant.analysis.entity.ResearchReportSection;
import com.researchassistant.analysis.entity.SectionGenerationPolicy;
import com.researchassistant.analysis.entity.SectionRequirementLevel;
import com.researchassistant.analysis.entity.SectionSemanticPurpose;
import com.researchassistant.analysis.entity.TemplateApplicationRecord;
import com.researchassistant.analysis.entity.TemplateSource;
import com.researchassistant.analysis.repository.AcademicDocumentGuidelineRepository;
import com.researchassistant.analysis.repository.RecoveredReportSectionRepository;
import com.researchassistant.analysis.repository.ResearchReportChapterRepository;
import com.researchassistant.analysis.repository.ResearchReportRepository;
import com.researchassistant.analysis.repository.ResearchReportSectionRepository;
import com.researchassistant.analysis.repository.TemplateApplicationRecordRepository;
import com.researchassistant.analysis.service.AnalysisWorkflowService;
import com.researchassistant.analysis.service.ReportDocumentCompiler;
import com.researchassistant.identity.dto.CreateUserRequest;
import com.researchassistant.identity.dto.UserResponse;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.identity.service.UserService;
import com.researchassistant.project.dto.CreateResearchProjectRequest;
import com.researchassistant.project.dto.ResearchProjectResponse;
import com.researchassistant.project.entity.AcademicProjectType;
import com.researchassistant.project.entity.AcademicWorkspaceType;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.project.repository.ResearchProjectRepository;
import com.researchassistant.project.service.ResearchProjectService;
import com.researchassistant.template.dto.AcademicTemplateDtos.ApproveGuidelineRequest;
import com.researchassistant.template.dto.AcademicTemplateDtos.DynamicTableOfContentsResponse;
import com.researchassistant.template.dto.AcademicTemplateDtos.ExtractedAcademicTemplate;
import com.researchassistant.template.dto.AcademicTemplateDtos.TemplateChapterDefinitionDto;
import com.researchassistant.template.dto.AcademicTemplateDtos.TemplateFormattingRulesDto;
import com.researchassistant.template.dto.AcademicTemplateDtos.TemplateSectionDefinitionDto;
import com.researchassistant.template.service.AcademicTemplateService;
import com.researchassistant.template.service.ReportDynamicTocService;
import com.researchassistant.workspace.entity.Workspace;
import com.researchassistant.workspace.service.PersonalWorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="
})
@Transactional
class TemplateApplicationReplacementTests extends IntegrationTestSupport {
    @Autowired org.springframework.jdbc.core.JdbcTemplate subscriptionFixtureJdbc;

    @Autowired private UserService userService;
    @Autowired private UserRepository userRepository;
    @Autowired private PersonalWorkspaceService personalWorkspaceService;
    @Autowired private ResearchProjectService projectService;
    @Autowired private ResearchProjectRepository projectRepository;
    @Autowired private AnalysisWorkflowService analysisWorkflowService;
    @Autowired private AcademicTemplateService academicTemplateService;
    @Autowired private com.researchassistant.template.service.AcademicTemplateExtractionService extractionService;
    @Autowired private ReportDocumentCompiler reportDocumentCompiler;
    @Autowired private ReportDynamicTocService reportDynamicTocService;
    @Autowired private ResearchReportRepository reportRepository;
    @Autowired private ResearchReportChapterRepository chapterRepository;
    @Autowired private ResearchReportSectionRepository sectionRepository;
    @Autowired private AcademicDocumentGuidelineRepository guidelineRepository;
    @Autowired private RecoveredReportSectionRepository recoveredSectionRepository;
    @Autowired private TemplateApplicationRecordRepository applicationRecordRepository;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    private User primaryUser;
    private Workspace primaryWorkspace;

    @BeforeEach
    void setUp() {
        String email = "tpl-replace-" + UUID.randomUUID() + "@example.edu";
        UserResponse created = userService.createUser(new CreateUserRequest(
                email, "Password@123", "Template", "Tester", "en"
        ));
        primaryUser = userRepository.findById(created.id()).orElseThrow();
        primaryWorkspace = personalWorkspaceService.ensurePersonalWorkspace(primaryUser);
        com.researchassistant.subscription.SubscriptionTestAccess.grantResearcher(subscriptionFixtureJdbc, primaryWorkspace.getId());
    }

    private ResearchProjectResponse createProject(String title, TemplateSource templateSource) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("workspaceId", primaryWorkspace.getId().toString());
        body.put("title", title);
        body.put("description", "Template replacement regression verification");
        body.put("workspaceType", AcademicWorkspaceType.ACADEMIC_PROJECT.name());
        body.put("projectType", AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT.name());
        body.put("citationStyle", "APA_7");
        if (templateSource != null) {
            body.put("activeTemplateSource", templateSource.name());
        }
        CreateResearchProjectRequest req = objectMapper.readValue(
                objectMapper.writeValueAsString(body),
                CreateResearchProjectRequest.class
        );
        return projectService.createProject(primaryWorkspace.getId(), primaryUser, req);
    }

    private AcademicDocumentGuideline createGuideline(ResearchProject project, ExtractedAcademicTemplate template) throws Exception {
        AcademicDocumentGuideline g = new AcademicDocumentGuideline();
        g.setWorkspace(primaryWorkspace);
        g.setProject(project);
        g.setOriginalFileName("institution-guideline.docx");
        g.setSource("UPLOADED");
        g.setVersion(1);
        g.setStatus("EXTRACTED");
        g.setInstitution(template.institution());
        g.setDepartment(template.department());
        g.setProgramme(template.programme());
        g.setDocumentType(template.documentType());
        g.setCitationStyle(template.citationStyle());
        String json = objectMapper.writeValueAsString(template);
        g.setRawExtractionJson(json);
        g.setApprovedStructureJson(json);
        g.setFormattingRulesJson(objectMapper.writeValueAsString(template.formattingRules()));
        return guidelineRepository.save(g);
    }

    private ExtractedAcademicTemplate sampleInstitutionTemplate() {
        return new ExtractedAcademicTemplate(
                "Takoradi Technical University",
                "Computer Science",
                "BTech Information Technology",
                "Project Report",
                "IEEE",
                List.of(
                        new TemplateSectionDefinitionDto(null, "Declaration", SectionRequirementLevel.REQUIRED,
                                SectionSemanticPurpose.DECLARATION, SectionGenerationPolicy.USER_AUTHORED_FRONT_MATTER, null, List.of()),
                        new TemplateSectionDefinitionDto(null, "Abstract", SectionRequirementLevel.REQUIRED,
                                SectionSemanticPurpose.ABSTRACT, SectionGenerationPolicy.PROJECT_DERIVED_AI, null, List.of())
                ),
                List.of(
                        new TemplateChapterDefinitionDto(1, "CHAPTER ONE: INTRODUCTION", ReportChapterType.INTRODUCTION, true, List.of(
                                new TemplateSectionDefinitionDto("1.1", "Introduction", SectionRequirementLevel.REQUIRED,
                                        SectionSemanticPurpose.CUSTOM, SectionGenerationPolicy.PROJECT_DERIVED_AI, null, List.of()),
                                new TemplateSectionDefinitionDto("1.2", "Background to the Study", SectionRequirementLevel.REQUIRED,
                                        SectionSemanticPurpose.BACKGROUND, SectionGenerationPolicy.SOURCE_GROUNDED_AI, null, List.of()),
                                new TemplateSectionDefinitionDto("1.3", "Problem Definition", SectionRequirementLevel.REQUIRED,
                                        SectionSemanticPurpose.PROBLEM_STATEMENT, SectionGenerationPolicy.PROJECT_DERIVED_AI, null, List.of()),
                                new TemplateSectionDefinitionDto("1.4", "Aim and Objectives", SectionRequirementLevel.REQUIRED,
                                        SectionSemanticPurpose.OBJECTIVES, SectionGenerationPolicy.PROJECT_DERIVED_AI, null, List.of(
                                                new TemplateSectionDefinitionDto("1.4.1", "Main Aim", SectionRequirementLevel.REQUIRED,
                                                        SectionSemanticPurpose.CUSTOM, SectionGenerationPolicy.PROJECT_DERIVED_AI, null, List.of()),
                                                new TemplateSectionDefinitionDto("1.4.2", "Specific Objectives", SectionRequirementLevel.REQUIRED,
                                                        SectionSemanticPurpose.CUSTOM, SectionGenerationPolicy.PROJECT_DERIVED_AI, null, List.of())
                                        ))
                        )),
                        new TemplateChapterDefinitionDto(2, "CHAPTER TWO: REVIEW OF RELATED SYSTEMS", ReportChapterType.LITERATURE_REVIEW, true, List.of(
                                new TemplateSectionDefinitionDto("2.1", "Overview of Existing Systems", SectionRequirementLevel.REQUIRED,
                                        SectionSemanticPurpose.RELATED_SYSTEMS, SectionGenerationPolicy.SOURCE_GROUNDED_AI, null, List.of()),
                                new TemplateSectionDefinitionDto("2.2", "Gap Analysis", SectionRequirementLevel.REQUIRED,
                                        SectionSemanticPurpose.CUSTOM, SectionGenerationPolicy.SOURCE_GROUNDED_AI, null, List.of())
                        )),
                        new TemplateChapterDefinitionDto(3, "CHAPTER THREE: SYSTEM ANALYSIS AND ARCHITECTURE", ReportChapterType.METHODOLOGY, true, List.of(
                                new TemplateSectionDefinitionDto("3.1", "Requirements Specification", SectionRequirementLevel.REQUIRED,
                                        SectionSemanticPurpose.SYSTEM_REQUIREMENTS, SectionGenerationPolicy.PROJECT_DERIVED_AI, null, List.of()),
                                new TemplateSectionDefinitionDto("3.2", "Architectural Blueprint", SectionRequirementLevel.REQUIRED,
                                        SectionSemanticPurpose.SYSTEM_DESIGN, SectionGenerationPolicy.PROJECT_EVIDENCE_REQUIRED, null, List.of())
                        )),
                        // Deliberately include a References chapter in the template to ensure no duplicate References is created
                        new TemplateChapterDefinitionDto(null, "REFERENCES", ReportChapterType.CUSTOM, true, List.of())
                ),
                List.of(
                        new TemplateSectionDefinitionDto(null, "Appendix A: Source Code", SectionRequirementLevel.OPTIONAL,
                                SectionSemanticPurpose.APPENDIX, SectionGenerationPolicy.PROJECT_EVIDENCE_REQUIRED, null, List.of())
                ),
                TemplateFormattingRulesDto.defaultUnspecified(),
                List.of()
        );
    }

    @Test
    @DisplayName("Scenario A: Skilite default project initializes cleanly with SKILITE_DEFAULT and single References")
    void scenarioA_skiliteDefaultInitializesCleanly() throws Exception {
        ResearchProjectResponse project = createProject("Default Skilite Study", TemplateSource.SKILITE_DEFAULT);
        assertThat(project.activeTemplateSource()).isEqualTo(TemplateSource.SKILITE_DEFAULT);
        assertThat(project.activeGuidelineId()).isNull();

        ReportResponse report = analysisWorkflowService.ensureReportInitialized(project.id(), primaryUser);
        ReportStructureResponse structure = analysisWorkflowService.getReportStructure(report.id(), primaryUser);

        assertThat(structure.activeTemplateSource()).isEqualTo(TemplateSource.SKILITE_DEFAULT);
        assertThat(structure.chapters()).isNotEmpty();
        long referencesChapters = structure.chapters().stream()
                .filter(ch -> ch.type() == ReportChapterType.REFERENCES || "references".equalsIgnoreCase(ch.title()))
                .count();
        assertThat(referencesChapters).isEqualTo(1);
    }

    @Test
    @DisplayName("Scenario B & E: Uploaded institution template completely replaces unwritten default structure with exact hierarchy and single References")
    void scenarioBAndE_uploadedTemplateReplacesDefaultStructureCompletely() throws Exception {
        ResearchProjectResponse projectRes = createProject("Marketplace Portal", TemplateSource.SKILITE_DEFAULT);
        ReportResponse reportRes = analysisWorkflowService.ensureReportInitialized(projectRes.id(), primaryUser);

        ReportStructureResponse before = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);
        assertThat(before.chapters()).isNotEmpty();

        ResearchProject project = projectRepository.findById(projectRes.id()).orElseThrow();
        AcademicDocumentGuideline guideline = createGuideline(project, sampleInstitutionTemplate());

        academicTemplateService.approveAndApplyGuideline(
                guideline.getId(), project.getId(),
                new ApproveGuidelineRequest(project.getId(), true, true),
                primaryUser
        );

        ReportStructureResponse after = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);
        ResearchProject reloadedProject = projectRepository.findById(project.getId()).orElseThrow();
        ResearchReport reloadedReport = reportRepository.findById(reportRes.id()).orElseThrow();

        // Single authoritative template invariant
        assertThat(reloadedProject.getActiveTemplateSource()).isEqualTo(TemplateSource.UPLOADED_INSTITUTION);
        assertThat(reloadedProject.getActiveGuideline().getId()).isEqualTo(guideline.getId());
        assertThat(reloadedProject.getReportTemplate()).isNull();
        assertThat(reloadedReport.getActiveTemplateSource()).isEqualTo(TemplateSource.UPLOADED_INSTITUTION);
        assertThat(reloadedReport.getActiveGuideline().getId()).isEqualTo(guideline.getId());
        assertThat(reloadedReport.getTemplate()).isNull();
        assertThat(after.activeTemplateSource()).isEqualTo(TemplateSource.UPLOADED_INSTITUTION);
        assertThat(after.activeGuidelineId()).isEqualTo(guideline.getId());

        // Exact chapters: PRELIMINARY, CH 1, CH 2, CH 3, REFERENCES, APPENDICES (6 total, zero Skilite default leftovers)
        List<String> chapterTitles = after.chapters().stream().map(ChapterStructureResponse::title).toList();
        assertThat(chapterTitles).containsExactly(
                "PRELIMINARY PAGES",
                "INTRODUCTION",
                "REVIEW OF RELATED SYSTEMS",
                "SYSTEM ANALYSIS AND ARCHITECTURE",
                "REFERENCES",
                "APPENDICES"
        );

        // Exactly ONE References chapter
        long refCount = after.chapters().stream().filter(ch -> ch.type() == ReportChapterType.REFERENCES).count();
        assertThat(refCount).isEqualTo(1);

        // Verify Chapter 1 sections & nested subsections computed strictly from hierarchy
        ChapterStructureResponse ch1 = after.chapters().get(1);
        assertThat(ch1.chapterNumber()).isEqualTo(1);
        assertThat(ch1.sections()).extracting(SectionStructureResponse::heading)
                .containsExactly("Introduction", "Background to the Study", "Problem Definition", "Aim and Objectives");
        assertThat(ch1.sections()).extracting(SectionStructureResponse::sectionNumber)
                .containsExactly("1.1", "1.2", "1.3", "1.4");
        SectionStructureResponse sec14 = ch1.sections().get(3);
        assertThat(sec14.subsections()).extracting(SectionStructureResponse::heading)
                .containsExactly("Main Aim", "Specific Objectives");
        assertThat(sec14.subsections()).extracting(SectionStructureResponse::sectionNumber)
                .containsExactly("1.4.1", "1.4.2");

        // Zero recovered sections because old default sections were unwritten
        assertThat(recoveredSectionRepository.findAllByProjectIdAndStatusOrderByCreatedAtDesc(project.getId(), "RECOVERED"))
                .isEmpty();

        // Audit trail recorded
        List<TemplateApplicationRecord> records = applicationRecordRepository.findAllByProjectIdOrderByAppliedAtDesc(project.getId());
        assertThat(records).hasSize(1);
        assertThat(records.get(0).getNewTemplateSource()).isEqualTo(TemplateSource.UPLOADED_INSTITUTION);
    }

    @Test
    @DisplayName("Scenario C: CUSTOM_BLANK ('Start Blank') injects zero default chapters, sections, or References")
    void scenarioC_customBlankInjectsZeroDefaultNodes() throws Exception {
        ResearchProjectResponse projectRes = createProject("Blank Canvas Thesis", TemplateSource.CUSTOM_BLANK);
        assertThat(projectRes.activeTemplateSource()).isEqualTo(TemplateSource.CUSTOM_BLANK);
        assertThat(projectRes.reportTemplateId()).isNull();

        ReportResponse reportRes = analysisWorkflowService.ensureReportInitialized(projectRes.id(), primaryUser);
        ReportStructureResponse structure = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);

        assertThat(structure.activeTemplateSource()).isEqualTo(TemplateSource.CUSTOM_BLANK);
        assertThat(structure.chapters()).isEmpty();
        assertThat(analysisWorkflowService.listChapters(reportRes.id(), primaryUser)).isEmpty();

        // Adding a user custom chapter works and still does not inject Skilite defaults
        analysisWorkflowService.createChapter(reportRes.id(), primaryUser,
                new CreateChapterRequest(ReportChapterType.CUSTOM, "My Custom Chapter", 1, null, false, false));

        ReportStructureResponse afterAdd = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);
        assertThat(afterAdd.chapters()).hasSize(1);
        assertThat(afterAdd.chapters().get(0).title()).isEqualTo("My Custom Chapter");
    }

    @Test
    @DisplayName("Scenario D: Re-applying same uploaded template revision is idempotent with zero duplicates")
    void scenarioD_reapplyIsIdempotent() throws Exception {
        ResearchProjectResponse projectRes = createProject("Idempotency Check", TemplateSource.SKILITE_DEFAULT);
        ReportResponse reportRes = analysisWorkflowService.ensureReportInitialized(projectRes.id(), primaryUser);

        // Write content in an unmapped Skilite default section (e.g., Methodology or Research Questions)
        ReportStructureResponse initial = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);
        SectionStructureResponse anySection = initial.chapters().stream()
                .flatMap(ch -> ch.sections().stream())
                .filter(sec -> sec.semanticPurpose() == SectionSemanticPurpose.METHODOLOGY
                        || sec.semanticPurpose() == SectionSemanticPurpose.METHODOLOGY
                        || sec.semanticPurpose() == SectionSemanticPurpose.RESEARCH_QUESTIONS)
                .findFirst()
                .orElseThrow();

        analysisWorkflowService.updateSection(anySection.id(), primaryUser,
                new UpdateSectionRequest(null, null, "Unique user-authored text that has no match in uploaded template.", null, null, null, null, null, null, null, null, null, null, null));

        ResearchProject project = projectRepository.findById(projectRes.id()).orElseThrow();
        AcademicDocumentGuideline guideline = createGuideline(project, sampleInstitutionTemplate());

        // Apply #1
        academicTemplateService.approveAndApplyGuideline(
                guideline.getId(), project.getId(),
                new ApproveGuidelineRequest(project.getId(), true, true),
                primaryUser
        );
        ReportStructureResponse afterFirst = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);
        List<RecoveredReportSection> recoveredFirst =
                recoveredSectionRepository.findAllByProjectIdAndStatusOrderByCreatedAtDesc(project.getId(), "RECOVERED");

        // Apply #2 (same revision)
        academicTemplateService.approveAndApplyGuideline(
                guideline.getId(), project.getId(),
                new ApproveGuidelineRequest(project.getId(), true, true),
                primaryUser
        );
        ReportStructureResponse afterSecond = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);
        List<RecoveredReportSection> recoveredSecond =
                recoveredSectionRepository.findAllByProjectIdAndStatusOrderByCreatedAtDesc(project.getId(), "RECOVERED");

        assertThat(afterSecond.chapters()).extracting(ChapterStructureResponse::title)
                .containsExactlyElementsOf(afterFirst.chapters().stream().map(ChapterStructureResponse::title).toList());
        assertThat(afterSecond.chapters().stream().filter(ch -> ch.type() == ReportChapterType.REFERENCES).count()).isEqualTo(1);
        assertThat(recoveredSecond).hasSize(recoveredFirst.size());
    }

    @Test
    @DisplayName("Scenario F: Written content maps deterministically, unmapped content is recovered, and custom nodes are preserved")
    void scenarioF_contentMappingRecoveryAndCustomNodesPreserved() throws Exception {
        ResearchProjectResponse projectRes = createProject("Content Preservation Project", TemplateSource.SKILITE_DEFAULT);
        ReportResponse reportRes = analysisWorkflowService.ensureReportInitialized(projectRes.id(), primaryUser);
        ReportStructureResponse initial = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);

        // 1. Write content to Background (should deterministically map to "Background to the Study" via BACKGROUND purpose)
        SectionStructureResponse bgSec = initial.chapters().stream()
                .flatMap(ch -> ch.sections().stream())
                .filter(s -> s.semanticPurpose() == SectionSemanticPurpose.PROBLEM_STATEMENT)
                .findFirst().orElseThrow();
        analysisWorkflowService.updateSection(bgSec.id(), primaryUser,
                new UpdateSectionRequest(null, null, "Detailed scholarly background written by the student.", null, null, null, null, null, null, null, null, null, null, null));

        // 2. Write content to Limitations or Research Questions (NOT in uploaded template -> must go to recovered_report_sections)
        SectionStructureResponse unmappedSec = initial.chapters().stream()
                .flatMap(ch -> ch.sections().stream())
                .filter(s -> s.semanticPurpose() == SectionSemanticPurpose.METHODOLOGY
                        || s.semanticPurpose() == SectionSemanticPurpose.RESEARCH_QUESTIONS
                        || s.semanticPurpose() == SectionSemanticPurpose.METHODOLOGY)
                .findFirst().orElseThrow();
        analysisWorkflowService.updateSection(unmappedSec.id(), primaryUser,
                new UpdateSectionRequest(null, null, "Critical authored analysis that must never be silently deleted.", null, null, null, null, null, null, null, null, null, null, null));

        // 3. Add a legitimate user-created custom chapter and custom section inside Chapter 1
        analysisWorkflowService.createChapter(reportRes.id(), primaryUser,
                new CreateChapterRequest(ReportChapterType.CUSTOM, "Ethical Reflections", null, null, false, false));

        ChapterStructureResponse introChapter = initial.chapters().stream()
                .filter(ch -> ch.type() == ReportChapterType.INTRODUCTION)
                .findFirst().orElseThrow();
        analysisWorkflowService.createSection(introChapter.id(), primaryUser,
                new CreateSectionRequest(ReportSectionType.CUSTOM, "Field Study Notes", "My field study notes inside intro.",
                        null, null, null, null, null, null, null, null, null, false, false, true));

        ResearchProject project = projectRepository.findById(projectRes.id()).orElseThrow();
        AcademicDocumentGuideline guideline = createGuideline(project, sampleInstitutionTemplate());

        academicTemplateService.approveAndApplyGuideline(
                guideline.getId(), project.getId(),
                new ApproveGuidelineRequest(project.getId(), true, true),
                primaryUser
        );

        ReportStructureResponse after = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);

        // Verify Background content migrated deterministically
        List<ResearchReportSection> allActiveSections =
                sectionRepository.findAllByReportIdOrderByChapterDisplayOrderAscDisplayOrderAsc(reportRes.id());
        ResearchReportSection migratedBg = allActiveSections.stream()
                .filter(s -> "Problem Definition".equals(s.getHeading()))
                .findFirst().orElseThrow();
        assertThat(migratedBg.getContent()).contains("Detailed scholarly background written by the student.");

        // Verify CUSTOM sections (1.1 Introduction, 1.4.1 Main Aim, 1.4.2 Specific Objectives, 2.2 Gap Analysis) did NOT receive unmapped content
        assertThat(allActiveSections.stream()
                .filter(s -> s.getContent() != null && s.getContent().contains("Critical authored analysis"))
                .count()).isZero();

        // Verify unmapped content was safely archived in recovered_report_sections
        List<RecoveredReportSection> recovered =
                recoveredSectionRepository.findAllByProjectIdAndStatusOrderByCreatedAtDesc(project.getId(), "RECOVERED");
        assertThat(recovered).hasSize(1);
        assertThat(recovered.get(0).getContent()).contains("Critical authored analysis that must never be silently deleted.");

        // Verify user-created custom chapter and custom section survived
        assertThat(after.chapters()).extracting(ChapterStructureResponse::title).contains("Ethical Reflections");
        assertThat(allActiveSections).extracting(ResearchReportSection::getHeading).contains("Field Study Notes");
    }

    @Test
    @DisplayName("Scenario G: Initializers never recreate default nodes after upload apply, and duplicate References are self-healed")
    void scenarioG_initializersRespectAuthorityAndSelfHealDuplicateReferences() throws Exception {
        ResearchProjectResponse projectRes = createProject("Authority Guard Project", TemplateSource.SKILITE_DEFAULT);
        ReportResponse reportRes = analysisWorkflowService.ensureReportInitialized(projectRes.id(), primaryUser);
        ResearchProject project = projectRepository.findById(projectRes.id()).orElseThrow();
        AcademicDocumentGuideline guideline = createGuideline(project, sampleInstitutionTemplate());

        academicTemplateService.approveAndApplyGuideline(
                guideline.getId(), project.getId(),
                new ApproveGuidelineRequest(project.getId(), true, true),
                primaryUser
        );

        List<String> expectedTitles = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser)
                .chapters().stream().map(ChapterStructureResponse::title).toList();

        // Simulate legacy corrupted duplicate REFERENCES chapter in DB
        ResearchReport report = reportRepository.findById(reportRes.id()).orElseThrow();
        ResearchReportChapter dupRef = new ResearchReportChapter();
        dupRef.setReport(report);
        dupRef.setType(ReportChapterType.REFERENCES);
        dupRef.setTitle("References");
        dupRef.setDisplayOrder(99);
        dupRef.setRequired(true);
        dupRef.setSystemDefined(true);
        chapterRepository.saveAndFlush(dupRef);

        // Calling ensureReportInitialized, listChapters, getReportStructure must NOT re-inject defaults AND must heal duplicate References
        analysisWorkflowService.ensureReportInitialized(project.getId(), primaryUser);
        analysisWorkflowService.listChapters(reportRes.id(), primaryUser);
        ReportStructureResponse after = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);

        assertThat(after.chapters()).extracting(ChapterStructureResponse::title).containsExactlyElementsOf(expectedTitles);
        assertThat(after.chapters().stream().filter(ch -> ch.type() == ReportChapterType.REFERENCES).count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Scenario H: Apply Template Formatting NEVER mutates report hierarchy or adds default nodes")
    void scenarioH_applyTemplateFormattingNeverMutatesHierarchy() throws Exception {
        // 1. Uploaded institution project
        ResearchProjectResponse uploadedProjRes = createProject("Formatting Uploaded", TemplateSource.SKILITE_DEFAULT);
        ReportResponse uploadedReport = analysisWorkflowService.ensureReportInitialized(uploadedProjRes.id(), primaryUser);
        ResearchProject uploadedProj = projectRepository.findById(uploadedProjRes.id()).orElseThrow();
        AcademicDocumentGuideline guideline = createGuideline(uploadedProj, sampleInstitutionTemplate());
        academicTemplateService.approveAndApplyGuideline(
                guideline.getId(), uploadedProj.getId(),
                new ApproveGuidelineRequest(uploadedProj.getId(), true, true),
                primaryUser
        );

        ReportStructureResponse beforeUploadFmt = analysisWorkflowService.getReportStructure(uploadedReport.id(), primaryUser);
        List<UUID> beforeChapterIds = beforeUploadFmt.chapters().stream().map(ChapterStructureResponse::id).toList();
        List<UUID> beforeSectionIds = sectionRepository.findAllByReportIdOrderByChapterDisplayOrderAscDisplayOrderAsc(uploadedReport.id())
                .stream().map(ResearchReportSection::getId).toList();

        analysisWorkflowService.applyTemplateFormatting(uploadedReport.id(), primaryUser);

        ReportStructureResponse afterUploadFmt = analysisWorkflowService.getReportStructure(uploadedReport.id(), primaryUser);
        List<UUID> afterChapterIds = afterUploadFmt.chapters().stream().map(ChapterStructureResponse::id).toList();
        List<UUID> afterSectionIds = sectionRepository.findAllByReportIdOrderByChapterDisplayOrderAscDisplayOrderAsc(uploadedReport.id())
                .stream().map(ResearchReportSection::getId).toList();

        assertThat(afterChapterIds).containsExactlyElementsOf(beforeChapterIds);
        assertThat(afterSectionIds).containsExactlyElementsOf(beforeSectionIds);

        // 2. CUSTOM_BLANK project
        ResearchProjectResponse blankProjRes = createProject("Formatting Blank", TemplateSource.CUSTOM_BLANK);
        ReportResponse blankReport = analysisWorkflowService.ensureReportInitialized(blankProjRes.id(), primaryUser);
        assertThat(analysisWorkflowService.getReportStructure(blankReport.id(), primaryUser).chapters()).isEmpty();

        analysisWorkflowService.applyTemplateFormatting(blankReport.id(), primaryUser);

        assertThat(analysisWorkflowService.getReportStructure(blankReport.id(), primaryUser).chapters()).isEmpty();
    }

    @Test
    @DisplayName("Scenario I: ReportDocumentCompiler and ReportDynamicTocService reflect only canonical uploaded tree and exclude recovered content")
    void scenarioI_compilerAndTocExcludeRecoveredAndReflectCanonicalTree() throws Exception {
        ResearchProjectResponse projectRes = createProject("Compiler & TOC Verification", TemplateSource.SKILITE_DEFAULT);
        ReportResponse reportRes = analysisWorkflowService.ensureReportInitialized(projectRes.id(), primaryUser);
        ReportStructureResponse initial = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);

        SectionStructureResponse unmappedSec = initial.chapters().stream()
                .flatMap(ch -> ch.sections().stream())
                .filter(s -> s.semanticPurpose() == SectionSemanticPurpose.METHODOLOGY
                        || s.semanticPurpose() == SectionSemanticPurpose.RESEARCH_QUESTIONS
                        || s.semanticPurpose() == SectionSemanticPurpose.METHODOLOGY)
                .findFirst().orElseThrow();
        analysisWorkflowService.updateSection(unmappedSec.id(), primaryUser,
                new UpdateSectionRequest(null, null, "ARCHIVED_MARKER_MUST_NOT_APPEAR_IN_COMPILED_OUTPUT", null, null, null, null, null, null, null, null, null, null, null));

        ResearchProject project = projectRepository.findById(projectRes.id()).orElseThrow();
        AcademicDocumentGuideline guideline = createGuideline(project, sampleInstitutionTemplate());
        academicTemplateService.approveAndApplyGuideline(
                guideline.getId(), project.getId(),
                new ApproveGuidelineRequest(project.getId(), true, true),
                primaryUser
        );

        ResearchReport report = reportRepository.findById(reportRes.id()).orElseThrow();
        ReportDocumentCompiler.CompiledAcademicDocument compiled = reportDocumentCompiler.compile(report);
        DynamicTableOfContentsResponse toc = reportDynamicTocService.generateDynamicToc(project.getId());

        assertThat(compiled.plainText()).doesNotContain("ARCHIVED_MARKER_MUST_NOT_APPEAR_IN_COMPILED_OUTPUT");
        assertThat(compiled.markdown()).contains("REVIEW OF RELATED SYSTEMS");
        assertThat(compiled.markdown()).contains("SYSTEM ANALYSIS AND ARCHITECTURE");

        long tocReferencesCount = toc.chapters().stream()
                .filter(ch -> ch.type() == ReportChapterType.REFERENCES || "references".equalsIgnoreCase(ch.title()))
                .count();
        assertThat(tocReferencesCount).isEqualTo(1);
    }

    @Test
    @DisplayName("Scenario J: TTU proposal template extracted from its real text becomes the sole tree (exact hierarchy, one References, idempotent)")
    void scenarioJ_extractedInstitutionTemplateProducesExactCanonicalTree() throws Exception {
        ResearchProjectResponse projectRes = createProject("Farmer-to-Buyer Agricultural Marketplace", TemplateSource.SKILITE_DEFAULT);
        ReportResponse reportRes = analysisWorkflowService.ensureReportInitialized(projectRes.id(), primaryUser);
        ReportStructureResponse oldTree = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);
        printTree("OLD ACTIVE TREE", oldTree);

        SectionStructureResponse background = oldTree.chapters().stream()
                .flatMap(ch -> ch.sections().stream())
                .filter(s -> s.semanticPurpose() == SectionSemanticPurpose.PROBLEM_STATEMENT)
                .findFirst().orElseThrow();
        analysisWorkflowService.updateSection(background.id(), primaryUser,
                new UpdateSectionRequest(null, null, "Student-written background that must survive the template switch.", null, null, null, null, null, null, null, null, null, null, null));

        ExtractedAcademicTemplate extracted = extractionService.extractFromText(
                AcademicTemplateExtractionHierarchyTests.ttuProposalText(), "TTU_CS_Project_Proposal_Template.pdf");
        ResearchProject project = projectRepository.findById(projectRes.id()).orElseThrow();
        AcademicDocumentGuideline guideline = createGuideline(project, extracted);

        for (int i = 0; i < 2; i++) {
            academicTemplateService.approveAndApplyGuideline(
                    guideline.getId(), project.getId(), new ApproveGuidelineRequest(project.getId(), true, true), primaryUser);
            // Re-run every initializer: none may bring back default structure or a second References node.
            analysisWorkflowService.ensureReportInitialized(projectRes.id(), primaryUser);
            analysisWorkflowService.applyTemplateFormatting(reportRes.id(), primaryUser);
        }

        ReportStructureResponse after = analysisWorkflowService.getReportStructure(reportRes.id(), primaryUser);
        printTree("FINAL ACTIVE TREE", after);

        assertThat(after.chapters()).extracting(ChapterStructureResponse::title).containsExactly(
                "PRELIMINARY PAGES",
                "INTRODUCTION",
                "LITERATURE REVIEW / RELATED WORKS",
                "METHODOLOGY",
                "EXPECTED RESULTS / DELIVERABLES",
                "CONCLUSION",
                "References");
        assertThat(after.chapters().stream().filter(ch -> ch.type() == ReportChapterType.REFERENCES).count()).isEqualTo(1);
        assertThat(after.chapters()).extracting(ChapterStructureResponse::chapterNumber)
                .containsExactly(null, 1, 2, 3, 4, 5, null);

        ChapterStructureResponse ch1 = after.chapters().get(1);
        assertThat(ch1.sections()).extracting(SectionStructureResponse::heading).containsExactly(
                "Background to the Study", "Problem Statement", "Justification / Rationale",
                "Main Objectives", "Research Questions", "Scope of the Project");
        assertThat(ch1.sections()).extracting(SectionStructureResponse::sectionNumber)
                .containsExactly("1.1", "1.2", "1.3", "1.4", "1.5", "1.6");
        assertThat(ch1.sections().get(3).subsections()).extracting(SectionStructureResponse::heading)
                .containsExactly("General Objective", "Specific Objectives");
        assertThat(ch1.sections().get(3).subsections()).extracting(SectionStructureResponse::sectionNumber)
                .containsExactly("1.4.1", "1.4.2");

        ChapterStructureResponse ch3 = after.chapters().get(3);
        assertThat(ch3.sections()).extracting(SectionStructureResponse::heading).containsExactly(
                "Research Design", "Data Collection Methods", "System Design and Architecture", "Project Plan / Timeline");

        // No heading anywhere is duplicated or carries a page number, and no default-only section leaked in.
        List<String> allHeadings = after.chapters().stream()
                .filter(ch -> ch.type() != ReportChapterType.PRELIMINARY && ch.type() != ReportChapterType.REFERENCES)
                .flatMap(ch -> ch.sections().stream())
                .flatMap(s -> java.util.stream.Stream.concat(java.util.stream.Stream.of(s), s.subsections().stream()))
                .map(SectionStructureResponse::heading)
                .toList();
        assertThat(allHeadings).doesNotHaveDuplicates();
        assertThat(allHeadings).noneMatch(h -> h.matches(".*\\s\\d+$"));

        // Safely mapped written content survived on the matching template node.
        ResearchReportSection mapped = sectionRepository.findById(ch1.sections().get(1).id()).orElseThrow();
        assertThat(mapped.getPlainText() != null ? mapped.getPlainText() : mapped.getContent())
                .contains("Student-written background");
    }

    private void printTree(String label, ReportStructureResponse tree) {
        StringBuilder sb = new StringBuilder("\n").append(label).append(":\n");
        for (ChapterStructureResponse ch : tree.chapters()) {
            sb.append("  ").append(ch.chapterNumber() == null ? "-" : ch.chapterNumber()).append(' ').append(ch.title()).append('\n');
            for (SectionStructureResponse s : ch.sections()) {
                appendSection(sb, s, 2);
            }
        }
        System.out.println(sb);
    }

    private void appendSection(StringBuilder sb, SectionStructureResponse s, int depth) {
        sb.append("  ".repeat(depth)).append(s.sectionNumber() == null ? "-" : s.sectionNumber()).append(' ').append(s.heading()).append('\n');
        for (SectionStructureResponse sub : s.subsections()) {
            appendSection(sb, sub, depth + 1);
        }
    }
}