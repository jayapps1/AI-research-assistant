package com.researchassistant.analysis.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.entity.*;
import com.researchassistant.analysis.repository.*;
import com.researchassistant.literature.repository.LiteratureMatrixRepository;
import com.researchassistant.reference.dto.ReferenceDtos.CitationContext;
import com.researchassistant.reference.entity.ProjectReference;
import com.researchassistant.reference.entity.ProjectReferenceStatus;
import com.researchassistant.reference.entity.ReferenceEntry;
import com.researchassistant.reference.repository.ProjectReferenceRepository;
import com.researchassistant.reference.service.CitationFormattingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.researchassistant.analysis.service.ReportRichTextService.DocumentRole;
import com.researchassistant.template.formatting.ReportFormattingProfile;
import com.researchassistant.template.formatting.FormattingRuleSupport;

@Component
public class ReportDocumentCompiler {
    private static final Logger log = LoggerFactory.getLogger(ReportDocumentCompiler.class);

    private final ResearchReportChapterRepository chapterRepository;
    private final ResearchReportSectionRepository sectionRepository;
    private final ResearchReportCitationRepository citationRepository;
    private final ProjectReferenceRepository projectReferenceRepository;
    private final LiteratureMatrixRepository literatureMatrixRepository;
    private final ReportRichTextService richTextService;
    private final CitationFormattingService citationFormattingService;
    private final TitlePageRenderer titlePageRenderer;
    private final DocumentStructureExtractors structureExtractors;
    private final com.researchassistant.evidence.repository.ProjectEvidenceRepository evidenceRepository;
    private final com.researchassistant.evidence.service.ProjectEvidenceNumberingService evidenceNumberingService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final com.researchassistant.academic.quality.AcademicDocumentBindings documentBindings =
            new com.researchassistant.academic.quality.AcademicDocumentBindings();

    public ReportDocumentCompiler(ResearchReportChapterRepository chapterRepository,
            ResearchReportSectionRepository sectionRepository,
            ResearchReportCitationRepository citationRepository,
            ProjectReferenceRepository projectReferenceRepository,
            LiteratureMatrixRepository literatureMatrixRepository,
            ReportRichTextService richTextService,
            CitationFormattingService citationFormattingService,
            TitlePageRenderer titlePageRenderer,
            DocumentStructureExtractors structureExtractors) {
        this(chapterRepository, sectionRepository, citationRepository, projectReferenceRepository,
                literatureMatrixRepository, richTextService, citationFormattingService, titlePageRenderer,
                structureExtractors, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ReportDocumentCompiler(ResearchReportChapterRepository chapterRepository,
            ResearchReportSectionRepository sectionRepository,
            ResearchReportCitationRepository citationRepository,
            ProjectReferenceRepository projectReferenceRepository,
            LiteratureMatrixRepository literatureMatrixRepository,
            ReportRichTextService richTextService,
            CitationFormattingService citationFormattingService,
            TitlePageRenderer titlePageRenderer,
            DocumentStructureExtractors structureExtractors,
            com.researchassistant.evidence.repository.ProjectEvidenceRepository evidenceRepository,
            com.researchassistant.evidence.service.ProjectEvidenceNumberingService evidenceNumberingService) {
        this.chapterRepository = chapterRepository;
        this.sectionRepository = sectionRepository;
        this.citationRepository = citationRepository;
        this.projectReferenceRepository = projectReferenceRepository;
        this.literatureMatrixRepository = literatureMatrixRepository;
        this.richTextService = richTextService;
        this.citationFormattingService = citationFormattingService;
        this.titlePageRenderer = titlePageRenderer;
        this.structureExtractors = structureExtractors;
        this.evidenceRepository = evidenceRepository;
        this.evidenceNumberingService = evidenceNumberingService;
    }

    public CompiledAcademicDocument compile(ResearchReport report) {
        return compile(report, DocumentCompilationScope.full());
    }

    public CompiledAcademicDocument compile(ResearchReport report, DocumentCompilationScope scope) {
        DocumentCompilationScope effectiveScope = scope == null ? DocumentCompilationScope.full() : scope;
        List<ResearchReportChapter> chapters = chapterRepository.findAllByReportIdOrderByDisplayOrderAsc(report.getId());
        List<ResearchReportSection> allSections = sectionRepository.findAllByChapterReportId(report.getId()).stream()
                .sorted(Comparator
                        .comparing((ResearchReportSection section) -> section.getChapter().getDisplayOrder())
                        .thenComparingInt(ResearchReportSection::getDisplayOrder))
                .toList();
        int selectedNodeCount = effectiveScope.mode() == CompilationMode.SELECTED && effectiveScope.selectedNodeIds() != null
                ? effectiveScope.selectedNodeIds().size()
                : 0;
        Set<UUID> includedSectionIds = includedSectionIds(report, chapters, effectiveScope);
        List<ResearchReportSection> scopedSections = allSections.stream()
                .filter(section -> includedSectionIds.contains(section.getId()))
                .toList();
        ReferenceScope referenceScope = effectiveScope.mode() == CompilationMode.FULL
                && effectiveScope.referenceScope() == ReferenceScope.CITED_IN_SELECTION
                ? ReferenceScope.ALL_PROJECT_REFERENCES : effectiveScope.referenceScope();
        Map<UUID, Integer> referenceNumbers = citationNumberMap(report, includedSectionIds, referenceScope);
        Map<String, Object> sectionRevisions = new LinkedHashMap<>();
        List<ReportRichTextService.DocumentPart> parts = new ArrayList<>();

        if (effectiveScope.includeCoverPage()) {
            boolean visibleTitleLabel = chapters.stream().filter(c -> c.getType() == ReportChapterType.PRELIMINARY)
                    .flatMap(c -> sectionRepository.findAllByChapterIdOrderByDisplayOrderAsc(c.getId()).stream())
                    .filter(s -> s.resolveSemanticPurpose() == SectionSemanticPurpose.TITLE_PAGE)
                    .map(s -> Objects.toString(s.getTemplateGuidance(), "").toLowerCase(Locale.ROOT))
                    .anyMatch(g -> g.matches("(?s).*(?:show|include|display|render|print)\\s+(?:the\\s+)?(?:literal\\s+)?heading\\s*[:'\" ]*title page.*"));
            parts.add(markdownPart("Title Page", 1, titlePageRenderer.renderMarkdown(titlePageRenderer.resolveData(report)))
                    .layout(DocumentRole.TITLE_PAGE, false, !visibleTitleLabel));
        }

        if (effectiveScope.includeFrontMatter()) {
            appendUserFrontMatter(report, chapters, parts, sectionRevisions, referenceNumbers);
        }
        String tocMarkdown = renderTableOfContents(chapters, report, effectiveScope, includedSectionIds);
        int tocEntries = countTocEntries(chapters, effectiveScope, includedSectionIds);
        if (effectiveScope.includeToc()) {
            parts.add(markdownPart("Table of Contents", 1, tocMarkdown).layout(DocumentRole.TOC, true, false));
        }

        List<DocumentStructureExtractors.FigureEntry> figures = structureExtractors.extractFigures(scopedSections);
        List<DocumentStructureExtractors.TableEntry> tables = structureExtractors.extractTables(scopedSections);
        if (effectiveScope.includeListOfFigures()) {
            parts.add(markdownPart("List of Figures", 1, structureExtractors.renderListOfFiguresMarkdown(figures)).layout(DocumentRole.LIST_OF_FIGURES, true, false));
        }
        if (effectiveScope.includeListOfTables()) {
            parts.add(markdownPart("List of Tables", 1, structureExtractors.renderListOfTablesMarkdown(tables)).layout(DocumentRole.LIST_OF_TABLES, true, false));
        }

        int compiledSections = appendBody(report, chapters, parts, sectionRevisions, referenceNumbers, effectiveScope, includedSectionIds);
        int referenceCount = effectiveScope.includeReferences() ? appendReferences(report, parts, includedSectionIds, referenceScope) : 0;
        if (effectiveScope.includeAppendices()) {
            compiledSections += appendAppendices(report, chapters, parts, sectionRevisions, referenceNumbers, effectiveScope, includedSectionIds);
        }

        String contentJson = richTextService.assembleDocumentJson(parts);
        String plainText = richTextService.plainTextFromDocumentJson(contentJson);
        String markdown = richTextService.documentJsonToRenderedMarkdown(contentJson);
        CompiledAcademicDocument compiled = new CompiledAcademicDocument(
                report.getId(),
                report.getProject().getId(),
                report.getTitle(),
                report.getCitationStyle(),
                contentJson,
                plainText,
                markdown,
                scopedSections.size(),
                (int) scopedSections.stream().filter(this::hasContent).count(),
                compiledSections,
                tocEntries,
                figures.size(),
                tables.size(),
                referenceCount,
                writeJson(sectionRevisions),
                writeJson(referenceNumbers),
                report.getTemplate() == null ? "{}" : nullToEmpty(report.getTemplate().getConfigurationJson()),
                com.researchassistant.template.formatting.ReportFormattingProfile.forReport(report).toView()
        );
        log.info(
                "Compiled final report document: reportId={} scopeMode={} sourceSectionCount={} selectedNodeCount={} compiledSectionCount={} nonEmptySectionCount={} bodyNodeCount={} tocEntryCount={} figureCount={} tableCount={} referenceCount={} compiledContentLength={}",
                compiled.reportId(),
                effectiveScope.mode(),
                compiled.sourceSectionCount(),
                selectedNodeCount,
                compiled.compiledSectionCount(),
                compiled.nonEmptySectionCount(),
                compiled.compiledSectionCount(),
                compiled.tocEntryCount(),
                compiled.figureCount(),
                compiled.tableCount(),
                compiled.referenceCount(),
                compiled.contentJson() == null ? 0 : compiled.contentJson().length()
        );
        return compiled;
    }

    private void appendUserFrontMatter(ResearchReport report, List<ResearchReportChapter> chapters,
            List<ReportRichTextService.DocumentPart> parts, Map<String, Object> sectionRevisions,
            Map<UUID, Integer> referenceNumbers) {
        for (ResearchReportChapter chapter : chapters) {
            if (chapter.getType() != ReportChapterType.PRELIMINARY) {
                continue;
            }
            for (ResearchReportSection section : sectionRepository.findAllByChapterIdOrderByDisplayOrderAsc(chapter.getId())) {
                SectionSemanticPurpose purpose = section.resolveSemanticPurpose();
                if (purpose == SectionSemanticPurpose.TITLE_PAGE
                        || purpose == SectionSemanticPurpose.TABLE_OF_CONTENTS
                        || purpose == SectionSemanticPurpose.LIST_OF_FIGURES
                        || purpose == SectionSemanticPurpose.LIST_OF_TABLES) {
                    continue;
                }
                appendSectionPart(section, 1, parts, sectionRevisions, report.getCitationStyle(), referenceNumbers);
                int last = parts.size() - 1;
                if (section.getParentSection() == null) parts.set(last, parts.get(last).layout(DocumentRole.FRONT_MATTER,
                        startsNewPage(section.getTemplateGuidance(), true), false));
            }
        }
    }

    private int appendBody(ResearchReport report, List<ResearchReportChapter> chapters,
            List<ReportRichTextService.DocumentPart> parts, Map<String, Object> sectionRevisions,
            Map<UUID, Integer> referenceNumbers, DocumentCompilationScope scope, Set<UUID> includedSectionIds) {
        int count = 0;
        boolean coursework = isCourseworkReport(report);
        DocumentNumberingPolicy numbering = DocumentNumberingPolicy.fromReport(report);
        ReportFormattingProfile profile = ReportFormattingProfile.forReport(report);
        boolean firstChapter = true;
        for (ResearchReportChapter chapter : chapters) {
            if (chapter.getType() == ReportChapterType.PRELIMINARY
                    || chapter.getType() == ReportChapterType.REFERENCES
                    || chapter.getType() == ReportChapterType.APPENDICES) {
                continue;
            }
            if (!includeChapter(chapter, scope, includedSectionIds)) {
                continue;
            }
            boolean newPage = firstChapter || (!coursework || !"DEFAULT_FALLBACK".equals(profile.ruleSources().get(ReportFormattingProfile.KEY_CHAPTER_BREAK)))
                    && !FormattingRuleSupport.BREAK_CONTINUOUS.equals(profile.chapterBreak());
            parts.add(new ReportRichTextService.DocumentPart(coursework ? null : numbering.chapterHeading(chapter.getChapterNumber(), chapter.getTitle()), 1, null, null)
                    .layout(DocumentRole.CHAPTER, newPage, coursework));
            firstChapter = false;
            for (ResearchReportSection section : sectionRepository.findAllByChapterIdAndParentSectionIsNullOrderByDisplayOrderAsc(chapter.getId())) {
                count += appendSectionTree(section, coursework ? 1 : 2, parts, sectionRevisions, report.getCitationStyle(), referenceNumbers, scope, includedSectionIds, false);
            }
            if (chapter.getType() == ReportChapterType.LITERATURE_REVIEW && "CHAPTER_TWO".equalsIgnoreCase(report.getLiteratureMatrixInclusion())) {
                literatureMatrixRepository.findFirstByProjectIdOrderByCreatedAtDesc(report.getProject().getId())
                        .ifPresent(matrix -> {
                            if (matrix.getMarkdownTable() != null && !matrix.getMarkdownTable().isBlank()) {
                                parts.add(markdownPart("Literature Evidence Assessment Matrix", 2, matrix.getMarkdownTable()));
                            }
                        });
            }
        }
        return count;
    }

    private int appendAppendices(ResearchReport report, List<ResearchReportChapter> chapters,
            List<ReportRichTextService.DocumentPart> parts, Map<String, Object> sectionRevisions,
            Map<UUID, Integer> referenceNumbers, DocumentCompilationScope scope, Set<UUID> includedSectionIds) {
        int count = 0;
        for (ResearchReportChapter chapter : chapters) {
            if (chapter.getType() != ReportChapterType.APPENDICES) {
                continue;
            }
            if (!includeChapter(chapter, scope, includedSectionIds)) {
                continue;
            }
            parts.add(new ReportRichTextService.DocumentPart(chapter.getTitle(), 1, null, null).layout(DocumentRole.APPENDIX, true, false));
            if ("APPENDIX".equalsIgnoreCase(report.getLiteratureMatrixInclusion())) {
                literatureMatrixRepository.findFirstByProjectIdOrderByCreatedAtDesc(report.getProject().getId())
                        .ifPresent(matrix -> {
                            if (matrix.getMarkdownTable() != null && !matrix.getMarkdownTable().isBlank()) {
                                parts.add(markdownPart("Appendix: Literature Evidence Assessment Matrix", 2, matrix.getMarkdownTable()));
                            }
                        });
            }
            boolean firstAppendix = true;
            for (ResearchReportSection section : sectionRepository.findAllByChapterIdAndParentSectionIsNullOrderByDisplayOrderAsc(chapter.getId())) {
                int start = parts.size();
                count += appendSectionTree(section, 2, parts, sectionRevisions, report.getCitationStyle(), referenceNumbers, scope, includedSectionIds, false);
                if (parts.size() > start) {
                    parts.set(start, parts.get(start).layout(DocumentRole.APPENDIX, startsNewPage(section.getTemplateGuidance(), !firstAppendix), false));
                    firstAppendix = false;
                }
            }
        }
        return count;
    }

    private int appendSectionTree(ResearchReportSection section, int headingLevel,
            List<ReportRichTextService.DocumentPart> parts, Map<String, Object> sectionRevisions,
            CitationStyle citationStyle, Map<UUID, Integer> referenceNumbers, DocumentCompilationScope scope,
            Set<UUID> includedSectionIds, boolean ancestorOnly) {
        boolean includeContent = includedSectionIds.contains(section.getId());
        boolean hasIncludedDescendant = hasIncludedDescendant(section, includedSectionIds);
        if (!includeContent && !hasIncludedDescendant) {
            return 0;
        }
        if (includeContent) {
            appendSectionPart(section, Math.min(headingLevel, 4), parts, sectionRevisions, citationStyle, referenceNumbers);
        } else {
            parts.add(new ReportRichTextService.DocumentPart(
                    DocumentNumberingPolicy.fromReport(section.getChapter().getReport()).sectionHeading(section.getSectionNumber(), section.getHeading()),
                    Math.min(headingLevel, 4), null, null));
        }
        int count = includeContent && !ancestorOnly ? 1 : 0;
        for (ResearchReportSection child : sectionRepository.findAllByParentSectionIdOrderByDisplayOrderAsc(section.getId())) {
            count += appendSectionTree(child, headingLevel + 1, parts, sectionRevisions, citationStyle, referenceNumbers, scope, includedSectionIds, ancestorOnly || !includeContent);
        }
        return count;
    }

    private void appendSectionPart(ResearchReportSection section, int level,
            List<ReportRichTextService.DocumentPart> parts, Map<String, Object> sectionRevisions,
            CitationStyle citationStyle, Map<UUID, Integer> referenceNumbers) {
        sectionRevisions.put(section.getId().toString(), section.getRevisionNumber());
        String heading = DocumentNumberingPolicy.fromReport(section.getChapter().getReport())
                .sectionHeading(section.getSectionNumber(), section.getHeading());
        String contentJson = contentJsonForSection(section, citationStyle, referenceNumbers);
        String plainText = richTextService.plainTextFromDocumentJson(contentJson);
        parts.add(new ReportRichTextService.DocumentPart(heading, level, contentJson, plainText));
    }

    public String renderSectionContentJson(ResearchReportSection section) {
        return contentJsonForSection(section, section.getChapter().getReport().getCitationStyle(), citationNumberMap(section.getChapter().getReport()));
    }

    private String contentJsonForSection(ResearchReportSection section, CitationStyle style, Map<UUID, Integer> referenceNumbers) {
        if (section.getContentJson() != null
                && !section.getContentJson().isBlank()
                && richTextService.isValidDocumentJson(section.getContentJson())
                && !richTextService.plainTextFromDocumentJson(section.getContentJson()).isBlank()) {
            String resolved = richTextService.resolveFigureLabels(section.getContentJson(), figureRenderDataForSection(section));
            try {
                var document = objectMapper.readTree(resolved);
                refreshCitationLabels(document, section, style, referenceNumbers);
                com.researchassistant.reference.service.CitationClusters.document(document);
                return objectMapper.writeValueAsString(document);
            } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
                throw new IllegalStateException("Could not render section citations", exception);
            }
        }
        String renderedMarkdown = exportText(section, style, referenceNumbers);
        return richTextService.markdownToDocumentJson(renderedMarkdown, figureRenderDataForSection(section));
    }

    private void refreshCitationLabels(com.fasterxml.jackson.databind.JsonNode node, ResearchReportSection section,
            CitationStyle style, Map<UUID, Integer> numbers) {
        if ("citation".equals(node.path("type").asText()) && node instanceof com.fasterxml.jackson.databind.node.ObjectNode object) {
            String referenceId = node.path("attrs").path("referenceId").asText("");
            String label = replaceInlineCitationTokens("[[citation:" + referenceId + "]]", section, style, numbers);
            object.withObject("/attrs").put("label", label).put("metadataReviewRequired", label.isBlank());
        }
        node.path("content").forEach(child -> refreshCitationLabels(child, section, style, numbers));
    }

    /** Read-time projection: user prose and immutable approved snapshots are never rewritten. */
    public String refreshWorkingDocumentMetadata(ReportDocumentVersion version) {
        if(version.getReport().getStatus()==ResearchReportStatus.FINAL || version.getStatus()==ReportDocumentVersionStatus.APPROVED
                ||version.getStatus()==ReportDocumentVersionStatus.ARCHIVED)return version.getContentJson();
        try {
            var root=objectMapper.readTree(version.getContentJson());
            var report=version.getReport();var numbers=citationNumberMap(report);
            refreshWorkingNodes(root,report,numbers);
            if(root.path("content") instanceof com.fasterxml.jackson.databind.node.ArrayNode nodes) {
                int at=-1;
                for(int i=nodes.size()-1;i>=0;i--)if(nodes.get(i).path("attrs").path("generatedBibliography").asBoolean()) {at=i;nodes.remove(i);}
                if(at>=0) {
                    var parts=new ArrayList<ReportRichTextService.DocumentPart>();appendReferences(report,parts,Set.of(),ReferenceScope.ALL_PROJECT_REFERENCES);
                    var generated=objectMapper.readTree(parts.getFirst().contentJson()).path("content");
                    for(var node:generated) {var replacement=node.deepCopy();if(replacement instanceof com.fasterxml.jackson.databind.node.ObjectNode o)o.withObject("/attrs").put("generatedBibliography",true);nodes.insert(at++,replacement);}
                }
            }
            com.researchassistant.reference.service.CitationClusters.document(root);
            return objectMapper.writeValueAsString(root);
        }catch(com.fasterxml.jackson.core.JsonProcessingException invalid){throw new IllegalStateException("Could not refresh working document metadata",invalid);}
    }
    private void refreshWorkingNodes(com.fasterxml.jackson.databind.JsonNode node,ResearchReport report,Map<UUID,Integer> numbers) {
        if("citation".equals(node.path("type").asText())&&node instanceof com.fasterxml.jackson.databind.node.ObjectNode o) {
            ProjectReference pr=null;
            try {UUID id=UUID.fromString(node.path("attrs").path("referenceId").asText());UUID project=report.getProject().getId();
                pr=projectReferenceRepository.findById(id).filter(p->p.getProject().getId().equals(project))
                    .or(()->projectReferenceRepository.findByProjectIdAndReferenceId(project,id))
                    .or(()->projectReferenceRepository.findByProjectIdAndAliasId(project,id)).orElse(null);
            }catch(IllegalArgumentException ignored) { }
            String label=pr==null?"":displayProjectCitation(pr,report.getCitationStyle(),numbers);
            o.withObject("/attrs").put("label",label).put("metadataReviewRequired",label.isBlank());
        }
        node.path("content").forEach(child->refreshWorkingNodes(child,report,numbers));
    }

    private Map<UUID, ReportRichTextService.FigureRenderData> figureRenderDataForSection(ResearchReportSection section) {
        if (evidenceRepository == null || evidenceNumberingService == null || section == null || section.getId() == null) {
            return Map.of();
        }
        Map<UUID, String> labels = section.getChapter() != null && section.getChapter().getReport() != null
                ? evidenceNumberingService.computeDynamicLabelsForReport(section.getChapter().getReport().getId())
                : Map.of();
        Map<UUID, ReportRichTextService.FigureRenderData> data = new LinkedHashMap<>();
        for (var e : evidenceRepository.findAllBySectionIdOrderByDisplayOrderAscCreatedAtAsc(section.getId())) {
            String label = labels.getOrDefault(e.getId(), e.getFigureLabel() != null ? e.getFigureLabel() : "Figure");
            String src = e.getStorageObject() != null ? "/api/v1/storage-objects/" + e.getStorageObject().getId() + "/download" : "";
            data.put(e.getId(), new ReportRichTextService.FigureRenderData(e.getId(), label, e.getCaption(), src,
                    e.getAltText(), e.getStructuredDefinition(), "MERMAID"));
        }
        return data;
    }

    private int appendReferences(ResearchReport report, List<ReportRichTextService.DocumentPart> parts,
            Set<UUID> includedSectionIds, ReferenceScope referenceScope) {
        Map<UUID, ReferenceEntry> references = citedReferences(report, includedSectionIds, referenceScope);
        StringBuilder markdown = new StringBuilder();
        int number = 1;
        for (ReferenceEntry reference : references.values()) {
            var link=projectReferenceRepository.findByProjectIdAndReferenceId(report.getProject().getId(),reference.getId());
            var formatted = link.isPresent()?citationFormattingService.format(link.get(),report.getCitationStyle(),CitationContext.REFERENCE_LIST,number++):citationFormattingService.format(reference,report.getCitationStyle(),CitationContext.REFERENCE_LIST,number++);
            String text = formatted.metadataComplete() ? formatted.text() : "";
            if (text != null && !text.isBlank()) {
                markdown.append(text.trim()).append("\n\n");
            }
        }
        if (markdown.isEmpty()) {
            markdown.append("*No cited references have been added to this report.*");
        }
        parts.add(markdownPart("References", 1, markdown.toString().trim()).layout(DocumentRole.REFERENCES, true, false));
        return references.size();
    }

    private String renderTableOfContents(List<ResearchReportChapter> chapters, ResearchReport report,
            DocumentCompilationScope scope, Set<UUID> includedSectionIds) {
        StringBuilder md = new StringBuilder();
        boolean coursework = isCourseworkReport(report);
        DocumentNumberingPolicy numbering = DocumentNumberingPolicy.fromReport(report);
        for (ResearchReportChapter chapter : chapters) {
            if (chapter.getType() == ReportChapterType.PRELIMINARY
                    || chapter.getType() == ReportChapterType.REFERENCES
                    || chapter.getType() == ReportChapterType.APPENDICES) {
                continue;
            }
            if (!includeChapter(chapter, scope, includedSectionIds)) {
                continue;
            }
            if (!coursework) {
                md.append("### ").append(numbering.chapterHeading(chapter.getChapterNumber(), chapter.getTitle())).append("\n");
            }
            for (ResearchReportSection section : sectionRepository.findAllByChapterIdAndParentSectionIsNullOrderByDisplayOrderAsc(chapter.getId())) {
                appendTocLine(md, section, 0, includedSectionIds, numbering);
            }
            md.append("\n");
        }
        return md.toString().trim();
    }

    private void appendTocLine(StringBuilder md, ResearchReportSection section, int depth,
            Set<UUID> includedSectionIds, DocumentNumberingPolicy numbering) {
        if (!includedSectionIds.contains(section.getId()) && !hasIncludedDescendant(section, includedSectionIds)) {
            return;
        }
        md.append("  ".repeat(Math.max(0, depth)));
        if (section.getSectionNumber() != null && !section.getSectionNumber().isBlank()) {
            md.append(numbering.sectionNumber(section.getSectionNumber())).append(" ");
        }
        md.append(section.getHeading()).append("\n");
        for (ResearchReportSection child : sectionRepository.findAllByParentSectionIdOrderByDisplayOrderAsc(section.getId())) {
            appendTocLine(md, child, depth + 1, includedSectionIds, numbering);
        }
    }

    private int countTocEntries(List<ResearchReportChapter> chapters, DocumentCompilationScope scope, Set<UUID> includedSectionIds) {
        int count = 0;
        for (ResearchReportChapter chapter : chapters) {
            if (chapter.getType() == ReportChapterType.PRELIMINARY
                    || chapter.getType() == ReportChapterType.REFERENCES
                    || chapter.getType() == ReportChapterType.APPENDICES) {
                continue;
            }
            if (!includeChapter(chapter, scope, includedSectionIds)) {
                continue;
            }
            count++;
            for (ResearchReportSection section : sectionRepository.findAllByChapterIdAndParentSectionIsNullOrderByDisplayOrderAsc(chapter.getId())) {
                count += countSectionTree(section, includedSectionIds);
            }
        }
        return count;
    }

    private int countSectionTree(ResearchReportSection section, Set<UUID> includedSectionIds) {
        if (!includedSectionIds.contains(section.getId()) && !hasIncludedDescendant(section, includedSectionIds)) {
            return 0;
        }
        int count = includedSectionIds.contains(section.getId()) ? 1 : 0;
        for (ResearchReportSection child : sectionRepository.findAllByParentSectionIdOrderByDisplayOrderAsc(section.getId())) {
            count += countSectionTree(child, includedSectionIds);
        }
        return count;
    }

    private ReportRichTextService.DocumentPart markdownPart(String heading, int level, String markdown) {
        String json = richTextService.markdownToDocumentJson(markdown);
        return new ReportRichTextService.DocumentPart(heading, level, json, richTextService.plainTextFromDocumentJson(json));
    }

    /** Per-node guidance comes from the active canonical template; absence means a neutral rendering fallback. */
    private boolean startsNewPage(String guidance, boolean fallback) {
        String rule = Objects.toString(guidance, "").toLowerCase(Locale.ROOT).replace('_', ' ').replace('-', ' ');
        if (rule.matches("(?s).*(?:same page|continuous|no page break).*")) return false;
        if (rule.matches("(?s).*(?:new page|fresh page|separate page|own page|next page).*")) return true;
        return fallback;
    }

    private boolean hasContent(ResearchReportSection section) {
        if (section.getContentJson() != null
                && richTextService.isValidDocumentJson(section.getContentJson())
                && !richTextService.plainTextFromDocumentJson(section.getContentJson()).isBlank()) {
            return true;
        }
        return section.getContent() != null && !section.getContent().isBlank()
                || section.getPlainText() != null && !section.getPlainText().isBlank();
    }

    private String resolveSectionRawText(ResearchReportSection section) {
        if (section.getContentJson() != null && !section.getContentJson().isBlank() && richTextService.isValidDocumentJson(section.getContentJson())) {
            String md = richTextService.documentJsonToMarkdown(section.getContentJson());
            if (md != null && !md.isBlank()) {
                return md;
            }
        }
        if (section.getContent() != null && !section.getContent().isBlank()) {
            return section.getContent();
        }
        if (section.getPlainText() != null && !section.getPlainText().isBlank()) {
            return section.getPlainText();
        }
        return "";
    }

    private String exportText(ResearchReportSection section, CitationStyle style, Map<UUID, Integer> referenceNumbers) {
        String text = resolveSectionRawText(section);
        text = text.replace("[citation metadata incomplete]", "")
                .replace("[Citation metadata incomplete]", "")
                .replace("REFERENCE_METADATA_INCOMPLETE", "");
        List<ResearchReportCitation> citations = citationRepository.findAllBySectionIdOrderByCitationOrdinalAsc(section.getId());
        for (ResearchReportCitation citation : citations) {
            String display = displayCitation(citation, style, referenceNumbers);
            if (display == null || display.isBlank()) display = "";
            int ordinal = citation.getCitationOrdinal();
            text = text.replaceAll("\\[E" + ordinal + "]", Matcher.quoteReplacement(display));
            text = text.replaceAll("\\bE" + ordinal + "\\b", Matcher.quoteReplacement(display));
            if (citation.getDocumentCode() != null) {
                text = text.replaceAll("\\[?" + Pattern.quote(citation.getDocumentCode()) + "(?:\\s*,\\s*p\\.?\\s*\\d+)?]?", Matcher.quoteReplacement(display));
            }
        }
        return replaceInlineCitationTokens(text, section, style, referenceNumbers)
                .replaceAll("(?i)\\[E\\d+(?:\\s*[,;]\\s*E\\d+)*]|(?<![\\w:-])E\\d+(?![\\w-])", "")
                .replaceAll("(?i)\\[?DOC-\\d{3,}(?:\\s*,\\s*p\\.?\\s*\\d+)?]?", "")
                .replaceAll("[ \\t]{2,}", " ")
                .trim();
    }

    private String replaceInlineCitationTokens(String text, ResearchReportSection section, CitationStyle style, Map<UUID, Integer> referenceNumbers) {
        if (text == null || text.isBlank() || !text.contains("[[citation:")) {
            return text;
        }
        Pattern tokenPattern = Pattern.compile("\\[\\[citation:([a-fA-F0-9-]{36})(?::[^\\]]+)?]]");
        Matcher matcher = tokenPattern.matcher(text);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            UUID referenceOrProjectReferenceId;
            try {
                referenceOrProjectReferenceId = UUID.fromString(matcher.group(1));
            } catch (IllegalArgumentException ignored) {
                matcher.appendReplacement(out, "");
                continue;
            }
            UUID projectId = section.getChapter().getReport().getProject().getId();
            ProjectReference projectReference = projectReferenceRepository.findById(referenceOrProjectReferenceId)
                    .filter(pr -> pr.getProject().getId().equals(projectId))
                    .or(() -> projectReferenceRepository.findByProjectIdAndReferenceId(projectId, referenceOrProjectReferenceId))
                    .or(() -> projectReferenceRepository.findByProjectIdAndAliasId(projectId, referenceOrProjectReferenceId))
                    .orElse(null);
            String replacement = "";
            if (projectReference != null && projectReference.getReference() != null) {
                replacement = displayProjectCitation(projectReference, style, referenceNumbers);
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private Map<UUID, ReferenceEntry> citedReferences(ResearchReport report) {
        return citedReferences(report, Set.of(), ReferenceScope.ALL_PROJECT_REFERENCES);
    }

    /** Canonical editor citations and legacy document citations share one bibliography. */
    public Map<UUID, ReferenceEntry> referencedEntries(ResearchReport report) {
        return Collections.unmodifiableMap(citedReferences(report));
    }

    private Map<UUID, ReferenceEntry> citedReferences(ResearchReport report, Set<UUID> includedSectionIds, ReferenceScope referenceScope) {
        if (referenceScope == ReferenceScope.NONE) {
            return Map.of();
        }
        Map<UUID, ReferenceEntry> references = new LinkedHashMap<>();
        // Manual references need no uploaded document. Resolve their editor bindings only
        // through the current project's reference registry, in document order.
        sectionRepository.findAllByChapterReportId(report.getId()).stream()
                .filter(section -> referenceScope != ReferenceScope.CITED_IN_SELECTION
                        || includedSectionIds.contains(section.getId()))
                .sorted(Comparator.comparingInt((ResearchReportSection section) -> section.getChapter().getDisplayOrder())
                        .thenComparingInt(ResearchReportSection::getDisplayOrder)
                        .thenComparing(ResearchReportSection::getId))
                .forEach(section -> documentBindings.inspect(section.getContentJson()).references().forEach(id -> {
                    UUID projectId = report.getProject().getId();
                    Optional<ProjectReference> link = projectReferenceRepository.findById(id)
                            .filter(candidate -> candidate.getProject().getId().equals(projectId))
                            .or(() -> projectReferenceRepository.findByProjectIdAndReferenceId(projectId, id))
                            .or(() -> projectReferenceRepository.findByProjectIdAndAliasId(projectId, id));
                    link.filter(candidate -> candidate.getStatus() == ProjectReferenceStatus.ACTIVE
                                    && candidate.isAvailableForCitation() && candidate.isIncludeWhenCitedInBibliography())
                            .map(ProjectReference::getReference)
                            .ifPresent(reference -> references.putIfAbsent(reference.getId(), reference));
                }));
        for (ResearchReportCitation citation : citationRepository.findAllBySectionChapterReportIdOrderByCitationOrdinalAsc(report.getId())) {
            if (referenceScope == ReferenceScope.CITED_IN_SELECTION
                    && (citation.getSection() == null || !includedSectionIds.contains(citation.getSection().getId()))) {
                continue;
            }
            ReferenceEntry reference = citation.getProjectReference() != null ? citation.getProjectReference().getReference() : citation.getReference();
            if (reference != null) {
                references.putIfAbsent(reference.getId(), reference);
            }
        }

        return references;
    }

    private Map<UUID, Integer> citationNumberMap(ResearchReport report) {
        return citationNumberMap(report, Set.of(), ReferenceScope.ALL_PROJECT_REFERENCES);
    }

    private Map<UUID, Integer> citationNumberMap(ResearchReport report, Set<UUID> includedSectionIds, ReferenceScope referenceScope) {
        Map<UUID, Integer> numbers = new LinkedHashMap<>();
        int next = 1;
        for (ReferenceEntry reference : citedReferences(report, includedSectionIds, referenceScope).values()) {
            numbers.putIfAbsent(reference.getId(), next++);
        }
        return numbers;
    }

    private Set<UUID> includedSectionIds(ResearchReport report, List<ResearchReportChapter> chapters, DocumentCompilationScope scope) {
        if (scope.mode() == CompilationMode.FULL) {
            return sectionRepository.findAllByChapterReportId(report.getId()).stream()
                    .map(ResearchReportSection::getId)
                    .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        }
        Set<UUID> selected = scope.selectedNodeIds() == null ? Set.of() : new LinkedHashSet<>(scope.selectedNodeIds());
        Set<UUID> included = new LinkedHashSet<>();
        for (ResearchReportChapter chapter : chapters) {
            if (selected.contains(chapter.getId())) {
                for (ResearchReportSection section : sectionRepository.findAllByChapterIdOrderByDisplayOrderAsc(chapter.getId())) {
                    included.add(section.getId());
                }
                continue;
            }
            for (ResearchReportSection root : sectionRepository.findAllByChapterIdAndParentSectionIsNullOrderByDisplayOrderAsc(chapter.getId())) {
                collectSelectedSectionTree(root, selected, included);
            }
        }
        return included;
    }

    private boolean collectSelectedSectionTree(ResearchReportSection section, Set<UUID> selected, Set<UUID> included) {
        boolean include = selected.contains(section.getId());
        for (ResearchReportSection child : sectionRepository.findAllByParentSectionIdOrderByDisplayOrderAsc(section.getId())) {
            if (collectSelectedSectionTree(child, selected, included)) {
                include = true;
            }
        }
        if (include && selected.contains(section.getId())) {
            collectDescendants(section, included);
        } else if (include) {
            included.add(section.getId());
        }
        return include;
    }

    private void collectDescendants(ResearchReportSection section, Set<UUID> included) {
        included.add(section.getId());
        for (ResearchReportSection child : sectionRepository.findAllByParentSectionIdOrderByDisplayOrderAsc(section.getId())) {
            collectDescendants(child, included);
        }
    }

    private boolean includeChapter(ResearchReportChapter chapter, DocumentCompilationScope scope, Set<UUID> includedSectionIds) {
        if (scope.mode() == CompilationMode.FULL) {
            return true;
        }
        Set<UUID> selected = scope.selectedNodeIds() == null ? Set.of() : new LinkedHashSet<>(scope.selectedNodeIds());
        if (selected.contains(chapter.getId())) {
            return true;
        }
        return sectionRepository.findAllByChapterIdOrderByDisplayOrderAsc(chapter.getId()).stream()
                .anyMatch(section -> includedSectionIds.contains(section.getId()));
    }

    private boolean hasIncludedDescendant(ResearchReportSection section, Set<UUID> includedSectionIds) {
        for (ResearchReportSection child : sectionRepository.findAllByParentSectionIdOrderByDisplayOrderAsc(section.getId())) {
            if (includedSectionIds.contains(child.getId()) || hasIncludedDescendant(child, includedSectionIds)) {
                return true;
            }
        }
        return false;
    }

    private String displayCitation(ResearchReportCitation citation, CitationStyle style, Map<UUID, Integer> referenceNumbers) {
        ReferenceEntry reference = citation.getProjectReference() != null ? citation.getProjectReference().getReference() : citation.getReference();
        return reference == null ? "" : citation.getProjectReference()!=null?displayProjectCitation(citation.getProjectReference(),style,referenceNumbers):displayCitation(reference,style,referenceNumbers);
    }

    private String displayProjectCitation(ProjectReference link,CitationStyle style,Map<UUID,Integer> numbers) {
        var context=style==CitationStyle.IEEE||style==CitationStyle.VANCOUVER||style==CitationStyle.NUMERIC_APA?CitationContext.NUMERIC:CitationContext.IN_TEXT_PARENTHETICAL;
        var formatted=citationFormattingService.format(link,style,context,numbers.get(link.getReference().getId()));return formatted.metadataComplete()?formatted.text():"";
    }
    private String displayCitation(ReferenceEntry reference, CitationStyle style, Map<UUID, Integer> referenceNumbers) {
        Integer number = referenceNumbers.get(reference.getId());
        CitationContext context = style == CitationStyle.IEEE || style == CitationStyle.VANCOUVER || style == CitationStyle.NUMERIC_APA
                ? CitationContext.NUMERIC
                : CitationContext.IN_TEXT_PARENTHETICAL;
        var formatted = citationFormattingService.format(reference, style, context, number);
        return formatted.metadataComplete() ? formatted.text() : "";
    }

    private boolean isCourseworkReport(ResearchReport report) {
        return report.getType() == ResearchReportType.COURSEWORK
                || (report.getProject() != null
                && report.getProject().getWorkspaceType() == com.researchassistant.project.entity.AcademicWorkspaceType.COURSEWORK);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ignored) {
            return "{}";
        }
    }

    private String nullToEmpty(String value) {
        return value == null || value.isBlank() ? "{}" : value;
    }

    public record CompiledAcademicDocument(
            UUID reportId,
            UUID projectId,
            String title,
            CitationStyle citationStyle,
            String contentJson,
            String plainText,
            String markdown,
            int sourceSectionCount,
            int nonEmptySectionCount,
            int compiledSectionCount,
            int tocEntryCount,
            int figureCount,
            int tableCount,
            int referenceCount,
            String sectionRevisionSnapshotJson,
            String referencesSnapshotJson,
            String templateSnapshotJson,
            com.researchassistant.template.formatting.ReportFormattingProfile.View formattingProfile
    ) {
        public CompiledAcademicDocument(
                UUID reportId, UUID projectId, String title, CitationStyle citationStyle, String contentJson,
                String plainText, String markdown, int sourceSectionCount, int nonEmptySectionCount,
                int compiledSectionCount, int tocEntryCount, int figureCount, int tableCount, int referenceCount,
                String sectionRevisionSnapshotJson, String referencesSnapshotJson, String templateSnapshotJson
        ) {
            this(reportId, projectId, title, citationStyle, contentJson, plainText, markdown, sourceSectionCount,
                    nonEmptySectionCount, compiledSectionCount, tocEntryCount, figureCount, tableCount, referenceCount,
                    sectionRevisionSnapshotJson, referencesSnapshotJson, templateSnapshotJson, null);
        }
    }

    public enum CompilationMode { FULL, SELECTED }
    public enum ReferenceScope { CITED_IN_SELECTION, ALL_PROJECT_REFERENCES, NONE }

    public record DocumentCompilationScope(
            CompilationMode mode,
            Set<UUID> selectedNodeIds,
            boolean includeCoverPage,
            boolean includeFrontMatter,
            boolean includeToc,
            boolean includeListOfFigures,
            boolean includeListOfTables,
            boolean includeReferences,
            boolean includeAppendices,
            ReferenceScope referenceScope
    ) {
        public static DocumentCompilationScope full() {
            return new DocumentCompilationScope(CompilationMode.FULL, Set.of(), true, true, true, true, true, true, true, ReferenceScope.CITED_IN_SELECTION);
        }

        public static DocumentCompilationScope selected(Set<UUID> selectedNodeIds, boolean includeCoverPage, boolean includeFrontMatter,
                boolean includeToc, boolean includeListOfFigures, boolean includeListOfTables, boolean includeReferences,
                boolean includeAppendices, ReferenceScope referenceScope) {
            return new DocumentCompilationScope(CompilationMode.SELECTED,
                    selectedNodeIds == null ? Set.of() : selectedNodeIds,
                    includeCoverPage, includeFrontMatter, includeToc, includeListOfFigures, includeListOfTables,
                    includeReferences, includeAppendices, referenceScope == null ? ReferenceScope.CITED_IN_SELECTION : referenceScope);
        }
    }
}
