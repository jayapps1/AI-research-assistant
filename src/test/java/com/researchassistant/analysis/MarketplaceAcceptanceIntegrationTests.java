package com.researchassistant.analysis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.dto.AnalysisDtos.UpdateReportSettingsRequest;
import com.researchassistant.analysis.repository.*;
import com.researchassistant.analysis.service.*;
import com.researchassistant.document.entity.*;
import com.researchassistant.document.repository.DocumentRepository;
import com.researchassistant.identity.dto.CreateUserRequest;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.identity.service.UserService;
import com.researchassistant.project.dto.*;
import com.researchassistant.project.entity.*;
import com.researchassistant.project.service.ResearchProjectService;
import com.researchassistant.rag.entity.*;
import com.researchassistant.rag.service.RagQueryService;
import com.researchassistant.rag.dto.request.SubmitRagQueryRequest;
import com.researchassistant.rag.citation.UserFacingCitationRenderer;
import com.researchassistant.rag.evidence.EvidenceBundleService;
import com.researchassistant.rag.scope.*;
import com.researchassistant.reference.dto.ReferenceDtos.*;
import com.researchassistant.reference.entity.*;
import com.researchassistant.reference.service.*;
import com.researchassistant.retrieval.service.HybridDocumentRetrievalService;
import com.researchassistant.retrieval.dto.*;
import com.researchassistant.workspace.service.PersonalWorkspaceService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties={
 "app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
 "app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY="})
@Transactional
class MarketplaceAcceptanceIntegrationTests {
    @Autowired UserService users;
    @Autowired UserRepository userRepository;
    @Autowired PersonalWorkspaceService workspaces;
    @Autowired ResearchProjectService projects;
    @Autowired AnalysisWorkflowService reports;
    @Autowired AcademicSectionGenerationService generation;
    @Autowired ResearchReportRepository reportRepository;
    @Autowired ResearchReportChapterRepository chapters;
    @Autowired ResearchReportSectionRepository sections;
    @Autowired ResearchReportCitationRepository usages;
    @Autowired DocumentRepository documents;
    @Autowired ProjectReferenceRegistryService registry;
    @Autowired ReferenceLibraryService library;
    @Autowired com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService enrichment;
    @Autowired com.researchassistant.document.metadata.SourceCitationMetadataService metadataImports;
    @Autowired com.researchassistant.document.metadata.BibliographicMetadataExtractionService metadataExtraction;
    @Autowired CitationFormattingService formatting;
    @Autowired UserFacingCitationRenderer renderer;
    @Autowired ReportRichTextService rich;
    @Autowired ReportDocumentCompiler compiler;
    @Autowired ReportExportService exports;
    @Autowired ReportDocumentVersionRepository documentVersions;
    @Autowired EntityManager entityManager;
    @Autowired HybridDocumentRetrievalService retrieval;
    @Autowired RetrievalScopeService scopes;
    @Autowired EvidenceBundleService bundles;
    // Observation only: no provider overrides and no fabricated runtime generation responses.
    @MockitoSpyBean RagQueryService rag;
    private final ObjectMapper json=new ObjectMapper().findAndRegisterModules();

    @Test void briefReloadAndSixRealGenerationRequestsCarryPersistentAndTemporaryContext() throws Exception {
        var createdUser=users.createUser(new CreateUserRequest("marketplace-"+UUID.randomUUID()+"@example.test","Password@123","Market","Author","en"));
        User user=userRepository.findById(createdUser.id()).orElseThrow();
        var workspace=workspaces.ensurePersonalWorkspace(user);
        Map<String,Object> brief=Map.of("developmentType","WEB_APPLICATION","problemBeingAddressed","Farmers and buyers lack reliable market-access and coordination information",
                "proposedSolution","Develop a web-based agricultural marketplace connecting farmers directly with buyers",
                "targetUsers","Farmers; individual consumers; retailers; wholesalers; restaurants; hotels; food-processing companies; logistics providers; administrators",
                "coreFeatures","Registration; produce listings; location-based discovery; orders; inventory; price negotiation; digital payments; delivery coordination; market-price comparison; pre-harvest orders; ratings/reviews; analytics; Mobile Money (PLANNED)",
                "scope","Planned marketplace modules","projectContext","Ghana","expectedOutput","A functioning web application and an academic project report");
        var request=json.readValue(json.writeValueAsString(Map.of("title","Farmer-to-Buyer Agricultural Marketplace","description","A web-based agricultural marketplace connecting farmers and buyers in Ghana",
                "workspaceType","ACADEMIC_PROJECT","projectType","SOFTWARE_SYSTEM_DEVELOPMENT","projectBrief",brief)),CreateResearchProjectRequest.class);
        var project=projects.createProject(workspace.getId(),user,request);
        entityManager.flush(); entityManager.clear();
        var reloaded=projects.getProject(project.id(),user);
        assertThat(reloaded.projectBrief()).isEqualTo(json.convertValue(brief,ProjectBriefDto.class));
        assertThat(reloaded.projectType()).isEqualTo(AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT);
        projects.updateProject(project.id(),user,json.readValue("{\"researchAim\":\"Approved marketplace aim\"}",UpdateResearchProjectRequest.class));
        var objective=new com.researchassistant.researchdesign.entity.ResearchObjective();
        objective.setProject(entityManager.getReference(ResearchProject.class,project.id()));objective.setCreatedBy(user);objective.setText("Approved farmer-buyer objective");entityManager.persist(objective);entityManager.flush();
        var report=reports.ensureReportInitialized(project.id(),user);
        reports.updateReportSettings(report.id(),user,new UpdateReportSettingsRequest(null,null,null,ResearchReportType.PROJECT_PROPOSAL));
        var chapter=chapters.findAllByReportIdOrderByDisplayOrderAsc(report.id()).stream().filter(c->c.getChapterNumber()!=null).findFirst().orElseThrow();
        for(var purpose:List.of(SectionSemanticPurpose.BACKGROUND,SectionSemanticPurpose.PROBLEM_STATEMENT,SectionSemanticPurpose.LITERATURE_REVIEW,SectionSemanticPurpose.SYSTEM_REQUIREMENTS,SectionSemanticPurpose.SYSTEM_DESIGN,SectionSemanticPurpose.IMPLEMENTATION)) {
            var section=new ResearchReportSection(); section.setChapter(chapter); section.setType(purpose.defaultSectionType()); section.setSemanticPurpose(purpose); section.setHeading(purpose.name()); section.setCreatedBy(user); section=sections.saveAndFlush(section);
            var context=new AcademicSectionGenerationService.AcademicSectionGenerationContext(workspace.getId(),AcademicWorkspaceType.ACADEMIC_PROJECT,project.id(),AcademicProjectType.SOFTWARE_SYSTEM_DEVELOPMENT,report.id(),section.getId(),purpose.defaultSectionType(),purpose,purpose.defaultPolicy(),purpose.name(),null,chapter.getTitle(),project.title(),project.description(),"Approved marketplace aim",List.of("Approved farmer-buyer objective"),List.of("Approved project question"),"Approved market-access problem","Ghana",null,null,0,0,"Institution section requirements", "ALL_PROJECT_DOCUMENTS",Set.of(),"Focus on Ghanaian smallholder farmers for this generation only",4,"PREVIEW");
            // No papers exist in this rollback-created project: source-grounded paths report insufficient evidence,
            // project-derived paths reach the configured disabled provider. Neither is a successful live generation.
            try { generation.generate(context,user); }
            catch (com.researchassistant.rag.exception.RagCapabilityUnavailableException expected) { /* configuration is intentionally unchanged */ }
        }
        var requests=ArgumentCaptor.forClass(SubmitRagQueryRequest.class);
        verify(rag,times(2)).submitForProject(eq(project.id()),eq(user),requests.capture(),anyString());
        verify(rag,times(1)).submitLiteratureReviewForProject(eq(project.id()),eq(user),requests.capture(),anyString());
        verify(rag,times(3)).submitProjectContext(eq(project.id()),eq(user),requests.capture(),anyString());
        assertThat(requests.getAllValues()).hasSize(6);
        for(var value:requests.getAllValues()) assertThat(value.question()).contains("DOCUMENT TYPE: PROJECT_PROPOSAL", "future/proposed", "never completed");
        for(var value:requests.getAllValues()) assertThat(value.question()).contains(project.title(),"ACADEMIC_PROJECT","SOFTWARE_SYSTEM_DEVELOPMENT",project.description(),"Farmers and buyers lack", "Ghana","Approved marketplace aim","Approved farmer-buyer objective",chapter.getTitle(),"TARGET SECTION:","Institution section requirements","this generation only");
        // Broad scholarly sections receive the need/context; design/execution sections also receive planned project decisions.
        for(var value:requests.getAllValues().subList(0,3))assertThat(value.question()).doesNotContain("Mobile Money (PLANNED)","Development Type: WEB_APPLICATION");
        for(var value:requests.getAllValues().subList(3,6))assertThat(value.question()).contains("WEB_APPLICATION","logistics providers","Mobile Money","A functioning web application and an academic project report");
        assertThat(projects.getProject(project.id(),user).projectBrief()).isEqualTo(reloaded.projectBrief());
    }

    private Document uploadedReview() {
        var candidates=documents.findAll().stream().filter(d->d.getStatus()==DocumentStatus.READY && d.getCurrentVersion()!=null && Integer.valueOf(2018).equals(d.getPublicationYear())).toList();
        for(var document:candidates) {
            String page=(String) entityManager.createNativeQuery("select text_content from document_pages where document_version_id=:version and page_number=1")
                    .setParameter("version",document.getCurrentVersion().getId()).getResultStream().findFirst().orElse("");
            if(page.contains("Carlotta Ridolfi") && page.contains("Vivian Hoffmann") && page.contains("Siddhartha Baral")) return document;
        }
        Assumptions.abort("Local uploaded Ridolfi/Hoffmann/Baral review is unavailable"); return null;
    }

    @Test void uploadedReviewMetadataRendersThroughBindingsEditorAndCompilationAcrossStyles() throws Exception {
        var document=uploadedReview(); var project=document.getProject(); var user=project.getCreatedBy();
        var canonical=registry.ensureForDocument(document,document.getCurrentVersion(),user);
        UUID referenceId=canonical.getReference().getId();
        UUID versionId=document.getCurrentVersion().getId();
        // Exercise the same sidecar import path used after PDF upload, using metadata checked against its first page.
        for(var input:java.util.List.of(new String[]{"RIS","TY  - RPRT\nTI  - Post-Harvest Losses: Global Scale, Solutions, and Relevance to Ghana\nAU  - Ridolfi, Carlotta\nAU  - Hoffmann, Vivian\nAU  - Baral, Siddhartha\nPY  - 2018\nER  - "},
                new String[]{"BIBTEX","@techreport{ridolfi2018, title={Post-Harvest Losses: Global Scale, Solutions, and Relevance to Ghana}, author={Ridolfi, Carlotta and Hoffmann, Vivian and Baral, Siddhartha}, year={2018}}"})) {
            var preview=enrichment.preview(canonical.getId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.PreviewRequest(input[0],null,input[1],null));
            assertThat(preview.identityRelationship()).as("Local=%s; current=%s; proposed=%s",metadataExtraction.extractLocalOnly(document.getCurrentVersion()),preview.current(),preview.proposed()).isIn("SAME_PUBLICATION","PROBABLE_MATCH");
            enrichment.apply(canonical.getId(),user,new com.researchassistant.reference.metadata.ReferenceMetadataEnrichmentService.ApplyRequest(preview.proposalId(),preview.changes().stream().map(c->c.field()).toList(),true,false));
            assertThat(registry.ensureForDocument(document,document.getCurrentVersion(),user).getReference().getId()).isEqualTo(referenceId);
        }
        assertThat(document.getCurrentVersion().getId()).isEqualTo(versionId);
        // Manual confirmation is scoped to this rollback-only test and supported by the actual uploaded first page.
        var update=json.readValue("{\"type\":\"REPORT\",\"title\":\"Post-Harvest Losses: Global Scale, Solutions, and Relevance to Ghana\",\"publicationYear\":2018,\"authors\":[{\"familyName\":\"Ridolfi\",\"givenName\":\"Carlotta\"},{\"familyName\":\"Hoffmann\",\"givenName\":\"Vivian\"},{\"familyName\":\"Baral\",\"givenName\":\"Siddhartha\"}]}",UpdateReferenceRequest.class);
        library.update(canonical.getId(),user,update);
        registry.ensureForDocument(document,document.getCurrentVersion(),user);
        assertThat(canonical.getReference().getMetadataSource()).isEqualTo("USER_CONFIRMED");
        assertThatThrownBy(() -> metadataImports.apply(document.getId(),user,
                new com.researchassistant.document.metadata.SourceCitationMetadataService.ImportMetadataRequest(ReferenceImportFormat.RIS,"TY  - RPRT\nTI  - Incorrect replacement\nER  - ",null))).hasMessageContaining("protected");
        assertThat(formatting.format(canonical.getReference(),CitationStyle.APA_7,CitationContext.IN_TEXT_PARENTHETICAL,1).text()).isEqualTo("(Ridolfi et al., 2018)");
        var report=new ResearchReport();report.setProject(project);report.setTitle("Citation acceptance");report.setType(ResearchReportType.RESEARCH_REPORT);report.setCreatedBy(user);report.setActiveTemplateSource(TemplateSource.CUSTOM_BLANK);report.setCitationStyle(CitationStyle.APA_7);report=reportRepository.save(report);
        var chapter=new ResearchReportChapter();chapter.setReport(report);chapter.setTitle("Evidence");chapter.setType(ReportChapterType.INTRODUCTION);chapter.setChapterNumber(1);chapter=chapters.save(chapter);
        var conversation=new RagConversation(); conversation.setProject(project);var query=new RagQuery();query.setConversation(conversation);var answer=new GroundedAnswer();answer.setQuery(query);
        var evidence=new RagQueryEvidence();evidence.setDocumentId(document.getId());evidence.setEvidenceOrdinal(1);
        var binding=new AnswerCitation();binding.setAnswer(answer);binding.setEvidence(evidence);binding.setCitationOrdinal(1);
        project.setCitationStyle(CitationStyle.APA_7);
        String bound=renderer.renderBindings("The uploaded review discusses post-harvest losses [E1][E1].",List.of(binding));
        assertThat(renderer.renderAnswer("Supported context [E1, E1].",CitationStyle.APA_7,CitationPresentation.PARENTHETICAL,List.of(binding))).doesNotContain("[E", "here.,", "[(");
        var section=new ResearchReportSection();section.setChapter(chapter);section.setType(ReportSectionType.BACKGROUND);section.setHeading("Evidence discussion");section.setContent(bound);section.setContentJson(rich.markdownToDocumentJson(bound));section.setCreatedBy(user);section=sections.save(section);
        var usage=new ResearchReportCitation();usage.setSection(section);usage.setDocument(document);usage.setDocumentVersion(document.getCurrentVersion());usage.setDocumentCode(document.getDocumentCode());usage.setReference(canonical.getReference());usage.setProjectReference(canonical);usage.setSupportingTextSnapshot("Uploaded review provenance");usages.saveAndFlush(usage);
        String originalJson=section.getContentJson();
        for(var style:List.of(CitationStyle.APA_7,CitationStyle.HARVARD,CitationStyle.IEEE)) {
            report.setCitationStyle(style);var compiled=compiler.compile(report);
            assertThat(compiled.plainText()).contains(style==CitationStyle.IEEE?"[1]":"(Ridolfi et al., 2018)");
            assertThat(compiled.plainText()).doesNotContain("[E1]","here.,","[1][1]","[[citation:");
            assertThat(compiled.markdown()).doesNotContain("[[citation:","[E1]");
            assertThat(compiled.referenceCount()).isEqualTo(1);
            assertThat(section.getContentJson()).isEqualTo(originalJson);
        }
        assertThat(usages.findAllBySectionIdOrderByCitationOrdinalAsc(section.getId())).hasSize(1);
    }

    @Test void uploadedPublisherMetadataRepairsCitationExamplesWithoutRegeneratingParagraphs() throws Exception {
        for (String author : List.of("Gebresenbet", "Choruma")) {
            var document = documents.findAll().stream().filter(d -> d.getCurrentVersion() != null && d.getAuthors() != null && d.getAuthors().contains(author)).findFirst().orElse(null);
            Assumptions.assumeTrue(document != null, "Local uploaded source required: " + author);
            if(document.getProject().getStatus()==com.researchassistant.project.entity.ResearchProjectStatus.TRASHED)projects.restoreProject(document.getProject().getId(),document.getProject().getCreatedBy());
            var version = document.getCurrentVersion();
            var canonical = registry.ensureForDocument(document, version, document.getProject().getCreatedBy());
            var report = new ResearchReport(); report.setProject(document.getProject()); report.setCreatedBy(document.getProject().getCreatedBy()); report.setTitle("Metadata correction acceptance"); report.setType(ResearchReportType.RESEARCH_REPORT); report.setActiveTemplateSource(TemplateSource.CUSTOM_BLANK); report.setCitationStyle(CitationStyle.APA_7); report = reportRepository.save(report);
            var chapter = new ResearchReportChapter(); chapter.setReport(report); chapter.setTitle("Evidence"); chapter.setType(ReportChapterType.INTRODUCTION); chapter.setChapterNumber(1); chapter = chapters.save(chapter);
            String oldLabel = Base64.getUrlEncoder().withoutPadding().encodeToString("Citation metadata needs review".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            UUID originalReferenceId=canonical.getReference().getId();
            String paragraph = "Evidence supports this academic claim [[citation:" + canonical.getReference().getId() + ":" + oldLabel + "]].";
            var section = new ResearchReportSection(); section.setChapter(chapter); section.setHeading("Supported claim"); section.setType(ReportSectionType.BACKGROUND); section.setCreatedBy(report.getCreatedBy()); section.setContent(paragraph); section.setContentJson(rich.markdownToDocumentJson(paragraph)); section.setPlainText(rich.plainTextFromDocumentJson(section.getContentJson())); section = sections.save(section);
            var usage = new ResearchReportCitation(); usage.setSection(section); usage.setDocument(document); usage.setDocumentVersion(version); usage.setDocumentCode(document.getDocumentCode()); usage.setReference(canonical.getReference()); usage.setProjectReference(canonical); usage.setSupportingTextSnapshot("Publisher metadata from uploaded source"); usages.saveAndFlush(usage);
            String storedJson = section.getContentJson(); int revision = section.getRevisionNumber();
            var metadata = org.springframework.test.util.ReflectionTestUtils.<com.researchassistant.document.metadata.BibliographicMetadata>invokeMethod(metadataExtraction, "extractFrontMatter", version);
            assertThat(metadata).isNotNull();
            org.springframework.test.util.ReflectionTestUtils.invokeMethod(metadataExtraction, "apply", version, metadata);
            var refreshed = registry.ensureForDocument(document, version, document.getProject().getCreatedBy());
            assertThat(refreshed.getId()).isEqualTo(canonical.getId());
            // Front matter is a candidate, not authoritative proof. Confirm the values checked against the uploaded page.
            var values=com.researchassistant.reference.metadata.CitationMetadata.from(metadata);
            var confirmed=new java.util.LinkedHashMap<String,Object>();confirmed.put("title",values.title().replaceFirst("(?i)^\\s*(?:chapter\\s+)?\\d+(?:\\.\\d+)*[.:]?\\s+", ""));confirmed.put("publicationYear",values.year());confirmed.put("authors",values.authors());confirmed.put("type",values.type());
            confirmed.put("containerTitle",java.util.Objects.toString(values.containerTitle(),""));confirmed.put("publisher",java.util.Objects.toString(values.publisher(),""));
            confirmed.put("volume",java.util.Objects.toString(values.volume(),""));confirmed.put("issue",java.util.Objects.toString(values.issue(),""));confirmed.put("pages",java.util.Objects.toString(values.pages(),""));
            confirmed.put("doi",java.util.Objects.toString(values.doi(),""));confirmed.put("url",java.util.Objects.toString(values.url(),""));
            var confirmation=json.readValue(json.writeValueAsString(confirmed),UpdateReferenceRequest.class);
            library.update(refreshed.getId(),document.getProject().getCreatedBy(),confirmation);
            String rendered = formatting.format(refreshed.getReference(), CitationStyle.APA_7, CitationContext.IN_TEXT_PARENTHETICAL, 1).text();
            assertThat(rendered).as("Canonical metadata warnings: %s; candidate=%s; authors=%s",formatting.format(refreshed.getReference(), CitationStyle.APA_7,CitationContext.IN_TEXT_PARENTHETICAL,1).warnings(),metadata,values.authors()).isEqualTo(author.equals("Gebresenbet") ? "(Gebresenbet & Bosona, 2012)" : "(Choruma et al., 2024)");
            if (author.equals("Choruma")) assertThat(metadata.authors().split("; ")).hasSize(7);
            assertThat(rich.markdownToDocumentJson(paragraph)).contains(originalReferenceId.toString()).doesNotContain("Citation metadata needs review");
            assertThat(compiler.compile(report).plainText()).contains("Evidence supports this academic claim " + rendered).doesNotContain("Citation metadata needs review", "[E1]", "[[citation:");
            assertThat(reports.listSections(chapter.getId(), report.getCreatedBy()).getFirst().plainText()).contains(rendered).doesNotContain("Citation metadata needs review");
            assertThat(section.getContentJson()).isEqualTo(storedJson);
            assertThat(section.getRevisionNumber()).isEqualTo(revision);
            assertThat(document.getCurrentVersion().getId()).isEqualTo(version.getId());
        }
        verify(rag, never()).submitProjectContext(any(), any(), any(), anyString());
        verify(rag, never()).submitForProject(any(), any(), any(), anyString());
    }

    // Reproduce the observed legacy content in a rollback fixture, so this regression stays runnable after the real project is repaired.
    private ResearchReportSection marketplaceObjectiveHierarchy() throws Exception {
        var created=users.createUser(new CreateUserRequest("objective-tree-"+UUID.randomUUID()+"@example.test","Password@123","Project","Author","en"));
        var user=userRepository.findById(created.id()).orElseThrow();var workspace=workspaces.ensurePersonalWorkspace(user);
        var request=json.readValue("{\"title\":\"Farmer-to-Buyer Agricultural Marketplace\",\"description\":\"A web-based agricultural marketplace for farmers and buyers in Ghana\",\"workspaceType\":\"ACADEMIC_PROJECT\",\"projectType\":\"SOFTWARE_SYSTEM_DEVELOPMENT\"}",CreateResearchProjectRequest.class);
        var project=projects.createProject(workspace.getId(),user,request);
        var report=new ResearchReport();report.setProject(entityManager.getReference(ResearchProject.class,project.id()));report.setTitle(project.title());report.setCreatedBy(user);report.setActiveTemplateSource(TemplateSource.CUSTOM_BLANK);report=reportRepository.save(report);
        var chapter=new ResearchReportChapter();chapter.setReport(report);chapter.setTitle("Introduction");chapter.setChapterNumber(1);chapter.setType(ReportChapterType.INTRODUCTION);chapter=chapters.save(chapter);
        for(int i=1;i<=3;i++) { var before=new ResearchReportSection();before.setChapter(chapter);before.setHeading("Context "+i);before.setDisplayOrder(i);before.setSectionNumber("1."+i);before.setCreatedBy(user);sections.save(before); }
        var parent=new ResearchReportSection();parent.setChapter(chapter);parent.setCreatedBy(user);parent.setHeading("Main Objectives");parent.setType(ReportSectionType.OBJECTIVES);parent.setSemanticPurpose(SectionSemanticPurpose.OBJECTIVES);parent.setGenerationPolicy(SectionGenerationPolicy.PROJECT_DERIVED_AI);parent.setSectionNumber("1.4");parent.setDisplayOrder(4);parent.setOrigin(com.researchassistant.common.enums.ContentOrigin.AI_GENERATED);parent.setStatus(ReportSectionStatus.DRAFT);
        parent.setContent("### General Objective\n\nTo design and develop a web-based Farmer-to-Buyer Agricultural Marketplace for Ghana.\n\n### Specific Objectives\n\nThe project seeks to:\n\n1. Analyse stakeholder requirements.\n2. Design the marketplace.\n3. Develop produce discovery and ordering.\n4. Implement the approved project scope.\n5. Test and evaluate the implemented functions.");
        parent.setContentJson(rich.markdownToDocumentJson(parent.getContent()));parent.setPlainText(rich.plainTextFromDocumentJson(parent.getContentJson()));parent=sections.save(parent);
        for(int i=1;i<=2;i++) { var child=new ResearchReportSection();child.setChapter(chapter);child.setParentSection(parent);child.setCreatedBy(user);child.setHeading(i==1?"General Objective":"Specific Objectives");child.setType(ReportSectionType.OBJECTIVES);child.setSemanticPurpose(SectionSemanticPurpose.OBJECTIVES);child.setGenerationPolicy(SectionGenerationPolicy.PROJECT_DERIVED_AI);child.setDisplayOrder(i);child.setSectionNumber("1.4."+i);sections.save(child); }
        entityManager.flush();return parent;
    }

    @Test void marketplaceObjectivesRepairPreservesTheTreeAndCompilesAcrossOutputs() throws Exception {
        var parent=marketplaceObjectiveHierarchy();
        var report=parent.getChapter().getReport();var user=report.getProject().getCreatedBy();
        var children=sections.findAllByParentSectionIdOrderByDisplayOrderAsc(parent.getId());
        var ids=sections.findAllByChapterReportId(report.getId()).stream().map(ResearchReportSection::getId).toList();
        String original=parent.getContent();
        assertThat(generation.capabilities(parent.getId(),user).objectiveRepairAvailable()).isTrue();
        var repair=reports.repairObjectiveHierarchy(parent.getId(),user,new com.researchassistant.analysis.dto.AnalysisDtos.RepairSectionHierarchyRequest(parent.getRevisionNumber()));
        assertThat(parent.getContent()).isNullOrEmpty();assertThat(parent.getPlainText()).isNullOrEmpty();
        assertThat(reports.validateReport(report.getId(),user).warnings()).noneMatch(issue->parent.getId().equals(issue.artifactId()) && issue.code().equals("SECTION_INCOMPLETE"));
        var originalType=parent.getType(); parent.setType(ReportSectionType.LITERATURE_REVIEW);
        assertThat(reports.validateReport(report.getId(),user).errors()).noneMatch(issue->parent.getId().equals(issue.artifactId()) && issue.code().equals("MISSING_REQUIRED_SECTION"));
        parent.setType(originalType);
        assertThat(sections.findAllByChapterReportId(report.getId()).stream().map(ResearchReportSection::getId)).containsExactlyInAnyOrderElementsOf(ids);
        assertThat(children).allMatch(c->c.getParentSection().getId().equals(parent.getId()));
        var general=children.stream().filter(c->c.getHeading().equals("General Objective")).findFirst().orElseThrow();
        var specific=children.stream().filter(c->c.getHeading().equals("Specific Objectives")).findFirst().orElseThrow();
        assertThat(general.getContent()).startsWith("To design and develop").doesNotContain("Specific Objectives","General Objective");
        assertThat(specific.getContent()).contains("1. Analyse","5. Test").doesNotContain("### Specific Objectives","General Objective");
        assertThat(documentVersions.findById(repair.recoverySnapshotId()).orElseThrow().getPlainText()).contains("The project seeks to:");
        var full=compiler.compile(report);
        var selected=compiler.compile(report,ReportDocumentCompiler.DocumentCompilationScope.selected(Set.of(parent.getId()),false,false,false,false,false,false,false,ReportDocumentCompiler.ReferenceScope.NONE));
        for(var compiled:List.of(full,selected)) {
            var headings=json.readTree(compiled.contentJson()).findParents("type").stream().filter(n->n.path("type").asText().equals("heading"))
                    .map(n->rich.plainTextFromDocumentJson(n.toString())).toList();
            assertThat(headings.stream().filter(h->h.endsWith("General Objective"))).hasSize(1);
            assertThat(headings.stream().filter(h->h.endsWith("Specific Objectives"))).hasSize(1);
            assertThat(compiled.plainText()).contains(general.getPlainText(),specific.getPlainText());
        }
        var finalDocument=reports.getFinalDocument(report.getId(),user);
        assertThat(finalDocument.stale()).isFalse();
        assertThat(finalDocument.plainText()).contains(general.getPlainText(),specific.getPlainText());
        byte[] docx=org.springframework.test.util.ReflectionTestUtils.invokeMethod(exports,"renderDocx",selected,report,true);
        try(var doc=new org.apache.poi.xwpf.usermodel.XWPFDocument(new java.io.ByteArrayInputStream(docx))) {
            String text=doc.getParagraphs().stream().map(org.apache.poi.xwpf.usermodel.XWPFParagraph::getText).collect(java.util.stream.Collectors.joining("\n"));
            assertThat(text).contains("1.4.1 General Objective","1.4.2 Specific Objectives","To design and develop");
            assertThat(text.lines().filter(line->line.equals("General Objective")||line.equals("Specific Objectives"))).isEmpty();
        }
        byte[] pdf=org.springframework.test.util.ReflectionTestUtils.invokeMethod(exports,"renderPdf",selected,report,true);
        try(var doc=org.apache.pdfbox.Loader.loadPDF(pdf)) {
            String text=new org.apache.pdfbox.text.PDFTextStripper().getText(doc);
            assertThat(text).contains("1.4.1 General Objective","1.4.2 Specific Objectives","To design and develop");
        }
        verify(rag,never()).submitProjectContext(any(),any(),any(),anyString());
        assertThat(original).contains("### General Objective","### Specific Objectives");
    }

    @Test void manuallyEditedMarketplaceParentRequiresReviewAndIsNeverSplit() throws Exception {
        var parent=marketplaceObjectiveHierarchy();
        parent.setManuallyEdited(true);String original=parent.getContent();var user=parent.getChapter().getReport().getProject().getCreatedBy();
        assertThat(generation.capabilities(parent.getId(),user).objectiveRepairAvailable()).isFalse();
        assertThatThrownBy(()->reports.repairObjectiveHierarchy(parent.getId(),user,new com.researchassistant.analysis.dto.AnalysisDtos.RepairSectionHierarchyRequest(parent.getRevisionNumber())))
                .hasMessageContaining("Automatic repair is unsafe");
        assertThat(parent.getContent()).isEqualTo(original);
        assertThat(sections.findAllByParentSectionIdOrderByDisplayOrderAsc(parent.getId())).allMatch(c->c.getContent()==null || c.getContent().isBlank());
    }

    @Test void currentMarketplaceCanonicalBreaksReachFinalSnapshotWordAndPhysicalPdfPages() throws Exception {
        var report=reportRepository.findById(UUID.fromString("07fcfdb0-f350-4745-b024-3a3782f3d3d7")).orElse(null);
        Assumptions.assumeTrue(report!=null,"Local Farmer-to-Buyer report required");
        var user=report.getProject().getCreatedBy();
        var finalDocument=reports.prepareFinalDocument(report.getId(),user);
        var compiled=compiler.compile(report);
        assertThat(finalDocument.contentJson()).isEqualTo(compiled.contentJson());
        var nodes=json.readTree(compiled.contentJson()).path("content");
        int breaks=0;String previousType="";
        for(var node:nodes) {
            String type=node.path("type").asText();
            if(type.equals("pageBreak")) { assertThat(previousType).isNotEqualTo("pageBreak");breaks++; }
            previousType=type;
        }
        assertThat(breaks).isGreaterThanOrEqualTo(5);
        assertThat(nodes.get(0).path("type").asText()).isNotEqualTo("pageBreak");
        assertThat(json.readTree(compiled.contentJson()).findParents("type").stream().filter(n->n.path("type").asText().equals("heading")).map(n->rich.plainTextFromDocumentJson(n.toString())))
                .doesNotContain("Title Page");
        var finalVersion=documentVersions.findById(finalDocument.id()).orElseThrow();
        byte[] docx=org.springframework.test.util.ReflectionTestUtils.invokeMethod(exports,"renderDocx",finalVersion,report);
        try(var doc=new org.apache.poi.xwpf.usermodel.XWPFDocument(new java.io.ByteArrayInputStream(docx))) {
            assertThat(doc.getParagraphs().getFirst().getText()).contains("FARMER-TO-BUYER");
            long wordBreaks=doc.getParagraphs().stream().flatMap(p->p.getRuns().stream()).flatMap(r->r.getCTR().getBrList().stream())
                    .filter(b->org.openxmlformats.schemas.wordprocessingml.x2006.main.STBrType.PAGE.equals(b.getType())).count();
            assertThat(wordBreaks).isEqualTo(breaks);
            assertThat(doc.getParagraphs().stream().filter(p->p.getStyle()!=null&&p.getStyle().startsWith("Heading")))
                    .allSatisfy(p->assertThat(p.isKeepNext()).as("Heading stays with following content: %s",p.getText()).isTrue());
        }
        byte[] pdf=org.springframework.test.util.ReflectionTestUtils.invokeMethod(exports,"renderPdf",finalVersion,report);
        try(var doc=org.apache.pdfbox.Loader.loadPDF(pdf)) {
            assertThat(doc.getNumberOfPages()).isGreaterThanOrEqualTo(breaks+1);
            var pages=new ArrayList<String>();
            for(int i=1;i<=doc.getNumberOfPages();i++) { var stripper=new org.apache.pdfbox.text.PDFTextStripper();stripper.setStartPage(i);stripper.setEndPage(i);pages.add(stripper.getText(doc)); }
            assertThat(pages.getFirst()).contains("FARMER-TO-BUYER").doesNotContain("Table of Contents","List of Figures","List of Tables");
            int toc=-1,figures=-1,tables=-1;
            for(int i=0;i<pages.size();i++) {
                if(pages.get(i).contains("Table of Contents")) toc=i;
                if(pages.get(i).contains("List of Figures")) figures=i;
                if(pages.get(i).contains("List of Tables")) tables=i;
            }
            assertThat(toc).isGreaterThan(0);assertThat(figures).isGreaterThan(toc);assertThat(tables).isGreaterThan(figures);
            assertThat(pages.get(tables)).doesNotContain("CHAPTER ONE");
        }
        verify(rag,never()).submitProjectContext(any(),any(),any(),anyString());
    }

    @Test void actualUploadedPapersAreDiversifiedAndSelectedScopeIsRespected() {
        var first=uploadedReview();var project=first.getProject();var user=project.getCreatedBy();
        var ready=documents.findAllByProjectIdAndStatus(project.getId(),DocumentStatus.READY,org.springframework.data.domain.Pageable.unpaged()).getContent();
        Assumptions.assumeTrue(ready.size()>=2,"Need multiple local uploaded papers");
        var selected=new LinkedHashSet<UUID>();selected.add(first.getId());ready.stream().map(Document::getId).filter(id->!id.equals(first.getId())).limit(1).forEach(selected::add);
        String question="agriculture farmers food market Ghana post harvest losses logistics";
        var result=retrieval.retrieve(user,new DocumentRetrievalRequest(project.getWorkspace().getId(),project.getId(),selected,question,30,true,false,DocumentRetrievalMode.SELECTED_DOCUMENTS));
        assertThat(result.candidates()).isNotEmpty().allMatch(item->selected.contains(item.documentId()));
        var scope=scopes.resolve(user,project.getId(),RetrievalScopeType.SELECTED_DOCUMENTS,selected);
        var bundle=bundles.build(question,scope,result,10,null,"local-acceptance");
        assertThat(bundle.items().stream().map(item->item.documentId()).distinct().count()).isGreaterThanOrEqualTo(2);
    }
}
