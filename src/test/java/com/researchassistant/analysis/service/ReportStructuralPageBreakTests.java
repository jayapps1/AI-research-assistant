package com.researchassistant.analysis.service;

import com.fasterxml.jackson.databind.*;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.repository.*;
import com.researchassistant.project.entity.*;
import com.researchassistant.literature.repository.LiteratureMatrixRepository;
import com.researchassistant.reference.repository.ProjectReferenceRepository;
import com.researchassistant.reference.service.CitationFormattingService;
import com.researchassistant.template.formatting.ReportFormattingProfile;
import org.junit.jupiter.api.*;
import java.util.*;
import static com.researchassistant.analysis.service.ReportRichTextService.DocumentRole.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReportStructuralPageBreakTests {
    final ObjectMapper json=new ObjectMapper(); final ReportRichTextService rich=new ReportRichTextService();
    final ResearchReportChapterRepository chapters=mock(ResearchReportChapterRepository.class);
    final ResearchReportSectionRepository sections=mock(ResearchReportSectionRepository.class);
    final ResearchReportCitationRepository citations=mock(ResearchReportCitationRepository.class);
    final ResearchProject project=new ResearchProject();final ResearchReport report=new ResearchReport();
    final List<ResearchReportChapter> chapterList=new ArrayList<>();final List<ResearchReportSection> sectionList=new ArrayList<>();
    ResearchReportChapter prelim,one,two,appendix;ResearchReportSection title,declaration,abstractSection,background,objectives,general,specific,review,appendixA,appendixB;
    ReportDocumentCompiler compiler;
    @BeforeEach void setup() {
        project.setId(UUID.randomUUID());project.setTitle("Farmer-to-Buyer Agricultural Marketplace");project.setWorkspaceType(AcademicWorkspaceType.ACADEMIC_PROJECT);
        report.setId(UUID.randomUUID());report.setProject(project);report.setTitle(project.getTitle());report.setCitationStyle(CitationStyle.APA_7);report.setActiveTemplateSource(TemplateSource.CUSTOM_BLANK);
        prelim=chapter("Preliminaries",ReportChapterType.PRELIMINARY,null);one=chapter("Introduction",ReportChapterType.INTRODUCTION,1);
        two=chapter("Literature Review",ReportChapterType.LITERATURE_REVIEW,2);chapter("References",ReportChapterType.REFERENCES,null);appendix=chapter("Appendices",ReportChapterType.APPENDICES,null);
        title=section(prelim,"Title Page",SectionSemanticPurpose.TITLE_PAGE,null,null,"");
        declaration=section(prelim,"Declaration",SectionSemanticPurpose.DECLARATION,null,null,"Declaration body.");
        abstractSection=section(prelim,"Abstract",SectionSemanticPurpose.ABSTRACT,null,null,"Abstract body.");
        background=section(one,"Background",SectionSemanticPurpose.BACKGROUND,null,"1.1","Agricultural background context.");
        objectives=section(one,"Main Objectives",SectionSemanticPurpose.OBJECTIVES,null,"1.4","");
        general=section(one,"General Objective",SectionSemanticPurpose.OBJECTIVES,objectives,"1.4.1","To develop the marketplace.");
        specific=section(one,"Specific Objectives",SectionSemanticPurpose.OBJECTIVES,objectives,"1.4.2","1. Analyse requirements.\n2. Design the system.");
        review=section(two,"Digital Agriculture",SectionSemanticPurpose.LITERATURE_REVIEW,null,"2.1","Thematic literature synthesis.");
        appendixA=section(appendix,"Appendix A",SectionSemanticPurpose.APPENDIX,null,null,"Supporting material A.");
        appendixB=section(appendix,"Appendix B",SectionSemanticPurpose.APPENDIX,null,null,"Supporting material B.");
        when(chapters.findAllByReportIdOrderByDisplayOrderAsc(report.getId())).thenReturn(chapterList);
        when(sections.findAllByChapterReportId(report.getId())).thenReturn(sectionList);
        when(sections.findAllByChapterIdOrderByDisplayOrderAsc(any())).thenAnswer(a->sectionList.stream().filter(s->s.getChapter().getId().equals(a.getArgument(0))).toList());
        when(sections.findAllByChapterIdAndParentSectionIsNullOrderByDisplayOrderAsc(any())).thenAnswer(a->sectionList.stream().filter(s->s.getChapter().getId().equals(a.getArgument(0))&&s.getParentSection()==null).toList());
        when(sections.findAllByParentSectionIdOrderByDisplayOrderAsc(any())).thenAnswer(a->sectionList.stream().filter(s->s.getParentSection()!=null&&s.getParentSection().getId().equals(a.getArgument(0))).toList());
        var extractors=mock(DocumentStructureExtractors.class);when(extractors.extractFigures(any())).thenReturn(List.of());when(extractors.extractTables(any())).thenReturn(List.of());
        when(extractors.renderListOfFiguresMarkdown(any())).thenReturn("No figures.");when(extractors.renderListOfTablesMarkdown(any())).thenReturn("No tables.");
        compiler=new ReportDocumentCompiler(chapters,sections,citations,mock(ProjectReferenceRepository.class),mock(LiteratureMatrixRepository.class),rich,mock(CitationFormattingService.class),new TitlePageRenderer(),extractors);
    }
    ResearchReportChapter chapter(String heading,ReportChapterType type,Integer number) { var c=new ResearchReportChapter();c.setId(UUID.randomUUID());c.setReport(report);c.setTitle(heading);c.setType(type);c.setChapterNumber(number);c.setDisplayOrder(chapterList.size()+1);chapterList.add(c);return c; }
    ResearchReportSection section(ResearchReportChapter c,String heading,SectionSemanticPurpose purpose,ResearchReportSection parent,String number,String body) {
        var s=new ResearchReportSection();s.setId(UUID.randomUUID());s.setChapter(c);s.setHeading(heading);s.setParentSection(parent);s.setSectionNumber(number);s.setSemanticPurpose(purpose);s.setContent(body);s.setContentJson(rich.markdownToDocumentJson(body));s.setPlainText(rich.plainTextFromDocumentJson(s.getContentJson()));s.setDisplayOrder(sectionList.size()+1);sectionList.add(s);return s;
    }
    List<JsonNode> nodes(String document) throws Exception { var result=new ArrayList<JsonNode>();json.readTree(document).path("content").forEach(result::add);return result; }
    String text(JsonNode node) { return rich.plainTextFromDocumentJson(node.toString()); }
    // TOC chapter entries also have headings; the actual body chapter is the final occurrence.
    int heading(List<JsonNode> nodes,String label) { for(int i=nodes.size()-1;i>=0;i--)if(nodes.get(i).path("type").asText().equals("heading")&&text(nodes.get(i)).equals(label))return i;throw new AssertionError("Missing heading: "+label); }
    boolean breakBefore(List<JsonNode> nodes,String label) { int i=heading(nodes,label);return i>0&&nodes.get(i-1).path("type").asText().equals("pageBreak"); }
    String chapterHeading(ResearchReportChapter c) { return DocumentNumberingPolicy.fromReport(report).chapterHeading(c.getChapterNumber(),c.getTitle()); }

    @Test void titleIsIsolatedWithoutTheCompilerLabelAndAllMajorPartsHaveBoundaries() throws Exception {
        var compiled=compiler.compile(report);var nodes=nodes(compiled.contentJson());
        assertThat(nodes.getFirst().path("type").asText()).isNotEqualTo("pageBreak");
        assertThat(nodes.stream().filter(n->n.path("type").asText().equals("heading")).map(this::text)).doesNotContain("Title Page");
        int firstBreak=0;while(!nodes.get(firstBreak).path("type").asText().equals("pageBreak"))firstBreak++;
        assertThat(nodes.subList(0,firstBreak).stream().map(this::text)).anyMatch(t->t.contains(project.getTitle().toUpperCase(Locale.ROOT))).noneMatch(t->t.contains("Declaration"));
        for(String label:List.of("Declaration","Abstract","Table of Contents","List of Figures","List of Tables",chapterHeading(one),chapterHeading(two),"References","Appendices"))
            assertThat(breakBefore(nodes,label)).as(label+" begins a new page").isTrue();
        assertThat(heading(nodes,"Table of Contents")).isLessThan(heading(nodes,"List of Figures"));
        assertThat(heading(nodes,"List of Figures")).isLessThan(heading(nodes,"List of Tables"));
        assertThat(heading(nodes,"List of Tables")).isLessThan(heading(nodes,chapterHeading(one)));
    }
    @Test void ordinarySectionsAndSubsectionsFlowWithoutAutomaticBreaks() throws Exception {
        var nodes=nodes(compiler.compile(report).contentJson());
        for(String label:List.of("1.1 Background","1.4 Main Objectives","1.4.1 General Objective","1.4.2 Specific Objectives","2.1 Digital Agriculture")) assertThat(breakBefore(nodes,label)).as(label).isFalse();
    }
    @Test void manualBreaksArePreservedAndLeadingBreakIsMovedBeforeItsSectionHeading() throws Exception {
        specific.setContentJson(rich.markdownToDocumentJson("<!-- PAGE_BREAK -->\n\nSpecific objective body."));
        review.setContentJson(rich.markdownToDocumentJson("Before manual break.\n\n<!-- PAGE_BREAK -->\n\nAfter manual break."));
        var nodes=nodes(compiler.compile(report).contentJson());assertThat(breakBefore(nodes,"1.4.2 Specific Objectives")).isTrue();
        int before=0;while(!text(nodes.get(before)).equals("Before manual break."))before++;
        assertThat(nodes.get(before+1).path("type").asText()).isEqualTo("pageBreak");assertThat(text(nodes.get(before+2))).isEqualTo("After manual break.");
    }
    @Test void consecutiveBreaksDeduplicateIncludingAtStructuralBoundaries() throws Exception {
        var titlePart=new ReportRichTextService.DocumentPart("Title Page",1,rich.markdownToDocumentJson("Title body.\n\n<!-- PAGE_BREAK -->"),null).layout(TITLE_PAGE,false,true);
        var toc=new ReportRichTextService.DocumentPart("Table of Contents",1,rich.markdownToDocumentJson("<!-- PAGE_BREAK -->\n\n<!-- PAGE_BREAK -->\n\nEntries."),null).layout(TOC,true,false);
        var result=nodes(rich.assembleDocumentJson(List.of(titlePart,toc)));
        assertThat(result.stream().filter(n->n.path("type").asText().equals("pageBreak"))).hasSize(1);
        assertThat(breakBefore(result,"Table of Contents")).isTrue();
        assertThat(rich.documentJsonToMarkdown(rich.assembleDocumentJson(List.of(titlePart,toc)))).contains("<!-- PAGE_BREAK -->");
    }
    @Test void titleStillOccupiesItsOwnPageWhenNextFrontMatterRequestsContinuousFlow() throws Exception {
        declaration.setTemplateGuidance("Continue on the same page");abstractSection.setTemplateGuidance("Continue on the same page");
        var result=nodes(compiler.compile(report).contentJson());assertThat(breakBefore(result,"Declaration")).isTrue();assertThat(breakBefore(result,"Abstract")).isFalse();
    }
    @Test void explicitlyRequiredTitlePageLabelCanBeDisplayed() throws Exception {
        title.setTemplateGuidance("Include the literal heading Title Page");
        assertThat(nodes(compiler.compile(report).contentJson()).stream().filter(n->n.path("type").asText().equals("heading")).map(this::text)).contains("Title Page");
    }
    @Test void activeUploadedChapterRulesWinOverTheSupersededTemplate() throws Exception {
        var old=new ResearchReportTemplate();old.setConfigurationJson("{\"formatProfile\":{\"chapterStart\":\"NEW_PAGE\"}}");report.setTemplate(old);
        var active=new AcademicDocumentGuideline();active.setFormattingRulesJson("{\"chapterBreak\":\"CONTINUOUS\"}");report.setActiveGuideline(active);report.setActiveTemplateSource(TemplateSource.UPLOADED_INSTITUTION);
        assertThat(breakBefore(nodes(compiler.compile(report).contentJson()),chapterHeading(two))).isFalse();
        active.setFormattingRulesJson("{\"chapterBreak\":\"NEW_PAGE\"}");assertThat(breakBefore(nodes(compiler.compile(report).contentJson()),chapterHeading(two))).isTrue();
    }
    @Test void missingUploadedRulesUseNeutralFallbacksAndNeverSupersededDefaults() throws Exception {
        var old=new ResearchReportTemplate();old.setConfigurationJson("{\"formatProfile\":{\"chapterStart\":\"CONTINUOUS\"}}");report.setTemplate(old);
        report.setActiveTemplateSource(TemplateSource.UPLOADED_INSTITUTION);report.setActiveGuideline(new AcademicDocumentGuideline());
        assertThat(breakBefore(nodes(compiler.compile(report).contentJson()),chapterHeading(two))).isTrue();
        assertThat(ReportFormattingProfile.forReport(report).ruleSources().get(ReportFormattingProfile.KEY_CHAPTER_BREAK)).isEqualTo("DEFAULT_FALLBACK");
    }
    @Test void appendixGroupsHonorExplicitContinuationAndStartPageGuidance() throws Exception {
        assertThat(breakBefore(nodes(compiler.compile(report).contentJson()),"Appendix B")).isTrue();
        appendixB.setTemplateGuidance("Continue on the same page");assertThat(breakBefore(nodes(compiler.compile(report).contentJson()),"Appendix B")).isFalse();
        appendixA.setTemplateGuidance("Begin on a new page");assertThat(breakBefore(nodes(compiler.compile(report).contentJson()),"Appendix A")).isTrue();
    }
    @Test void selectedChapterStartsWithoutABlankPageOrUnrequestedPreliminaries() throws Exception {
        var scope=ReportDocumentCompiler.DocumentCompilationScope.selected(Set.of(two.getId()),false,false,false,false,false,false,false,ReportDocumentCompiler.ReferenceScope.NONE);
        var compiled=compiler.compile(report,scope);var result=nodes(compiled.contentJson());
        assertThat(text(result.getFirst())).isEqualTo(chapterHeading(two));assertThat(compiled.plainText()).contains("2.1 Digital Agriculture").doesNotContain("Table of Contents","Title Page","Declaration","1.1 Background");
        assertThat(result.stream().filter(n->n.path("type").asText().equals("pageBreak"))).isEmpty();
    }
}
