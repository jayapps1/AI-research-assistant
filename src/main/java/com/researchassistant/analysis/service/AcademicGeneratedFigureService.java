package com.researchassistant.analysis.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.researchassistant.analysis.entity.ReportSectionType;
import com.researchassistant.analysis.entity.ResearchReportSection;
import com.researchassistant.analysis.entity.SectionGenerationPolicy;
import com.researchassistant.analysis.entity.SectionSemanticPurpose;
import com.researchassistant.common.storage.ObjectStorageService;
import com.researchassistant.common.storage.StorageObjectCategory;
import com.researchassistant.common.storage.StorageObjectEntity;
import com.researchassistant.common.storage.StorageObjectMetadataService;
import com.researchassistant.common.storage.StoredObject;
import com.researchassistant.evidence.entity.EvidenceAnalysisStatus;
import com.researchassistant.evidence.entity.EvidenceType;
import com.researchassistant.evidence.entity.ProjectEvidence;
import com.researchassistant.evidence.repository.ProjectEvidenceRepository;
import com.researchassistant.evidence.service.ProjectEvidenceNumberingService;
import com.researchassistant.identity.entity.User;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AcademicGeneratedFigureService {

    private static final Pattern FIGURE_BLOCK = Pattern.compile("(?s)```(?:academic_figure|generated_figure|section_figure)\\s*(\\{.*?})\\s*```");
    private static final int MAX_DEFINITION_CHARS = 8000;

    private final ProjectEvidenceRepository evidenceRepository;
    private final ProjectEvidenceNumberingService numberingService;
    private final StorageObjectMetadataService storageObjectMetadataService;
    private final ObjectStorageService objectStorageService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public AcademicGeneratedFigureService(
            ProjectEvidenceRepository evidenceRepository,
            ProjectEvidenceNumberingService numberingService,
            StorageObjectMetadataService storageObjectMetadataService,
            ObjectStorageService objectStorageService
    ) {
        this.evidenceRepository = evidenceRepository;
        this.numberingService = numberingService;
        this.storageObjectMetadataService = storageObjectMetadataService;
        this.objectStorageService = objectStorageService;
    }

    public FigureProcessingResult process(ResearchReportSection section, String markdown, User user) {
        if (section == null || markdown == null || markdown.isBlank()) {
            return new FigureProcessingResult(markdown == null ? "" : markdown, Map.of());
        }
        if (looksLikeStructuredBlocks(markdown)) {
            return processStructuredBlocks(section, markdown, user);
        }
        if (!markdown.contains("```")) {
            return new FigureProcessingResult(markdown, Map.of());
        }
        Matcher matcher = FIGURE_BLOCK.matcher(markdown);
        StringBuffer out = new StringBuffer();
        Map<UUID, ReportRichTextService.FigureRenderData> renderData = new LinkedHashMap<>();
        while (matcher.find()) {
            GeneratedFigureSpec spec = parseSpec(matcher.group(1));
            if (spec == null || !isAllowedByFigurePolicy(spec, section) || isUnsupportedEmpiricalFigure(spec, section)) {
                matcher.appendReplacement(out, "");
                continue;
            }
            ProjectEvidence figure = createFigure(section, spec, user);
            Map<UUID, String> labels = numberingService.computeDynamicLabelsForReport(section.getChapter().getReport().getId());
            String label = numberingService.resolveLabel(figure, labels);
            figure.setFigureLabel(label);
            evidenceRepository.save(figure);
            renderData.put(figure.getId(), renderData(figure));
            matcher.appendReplacement(out, Matcher.quoteReplacement(figurePlaceholderWithAcademicScaffold(figure.getId(), spec)));
        }
        matcher.appendTail(out);
        String processed = renderData.isEmpty() ? out.toString().trim() : removeHardcodedFigureNumbers(out.toString()).trim();
        return new FigureProcessingResult(processed, renderData);
    }

    private FigureProcessingResult processStructuredBlocks(ResearchReportSection section, String raw, User user) {
        try {
            JsonNode root = objectMapper.readTree(unwrapJson(raw));
            JsonNode blocks = root.path("blocks");
            if (!blocks.isArray()) {
                return new FigureProcessingResult(raw, Map.of());
            }
            StringBuilder markdown = new StringBuilder();
            Map<UUID, ReportRichTextService.FigureRenderData> renderData = new LinkedHashMap<>();
            boolean previousWasIntro = false;
            for (JsonNode block : blocks) {
                String type = block.path("type").asText("").toLowerCase(Locale.ROOT);
                if ("paragraph".equals(type)) {
                    appendParagraph(markdown, clean(block.path("content").asText("")));
                    previousWasIntro = true;
                } else if ("heading".equals(type)) {
                    appendParagraph(markdown, "### " + clean(block.path("content").asText("")));
                    previousWasIntro = false;
                } else if ("figure".equals(type)) {
                    GeneratedFigureSpec spec = parseSpec(block.toString());
                    if (spec == null || !isAllowedByFigurePolicy(spec, section) || isUnsupportedEmpiricalFigure(spec, section)) {
                        continue;
                    }
                    ProjectEvidence figure = createFigure(section, spec, user);
                    Map<UUID, String> labels = numberingService.computeDynamicLabelsForReport(section.getChapter().getReport().getId());
                    String label = numberingService.resolveLabel(figure, labels);
                    figure.setFigureLabel(label);
                    evidenceRepository.save(figure);
                    renderData.put(figure.getId(), renderData(figure));
                    if (!previousWasIntro) {
                        appendParagraph(markdown, "The synthesized relationship is summarized in [[figure-ref:" + figure.getId() + "]].");
                    }
                    appendParagraph(markdown, "[[figure:" + figure.getId() + "]]");
                    appendParagraph(markdown, "[[figure-ref:" + figure.getId() + "]] " + explanationText(spec));
                    previousWasIntro = false;
                }
            }
            String processed = renderData.isEmpty() ? markdown.toString().trim() : removeHardcodedFigureNumbers(markdown.toString()).trim();
            return new FigureProcessingResult(processed, renderData);
        } catch (Exception ignored) {
            return new FigureProcessingResult(raw, Map.of());
        }
    }

    private boolean looksLikeStructuredBlocks(String value) {
        String trimmed = value == null ? "" : value.trim();
        return (trimmed.startsWith("{") || trimmed.startsWith("```")) && trimmed.contains("\"blocks\"") && trimmed.contains("\"type\"");
    }

    private String unwrapJson(String raw) {
        String trimmed = clean(raw);
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("(?is)^```(?:json)?\\s*", "");
            trimmed = trimmed.replaceFirst("(?is)\\s*```$", "");
        }
        return trimmed;
    }

    private void appendParagraph(StringBuilder markdown, String text) {
        if (text == null || text.isBlank()) return;
        if (!markdown.isEmpty()) markdown.append("\n\n");
        markdown.append(text.trim());
    }

    private GeneratedFigureSpec parseSpec(String rawJson) {
        try {
            JsonNode node = objectMapper.readTree(rawJson);
            String figureType = clean(node.path("figureType").asText(node.path("type").asText("DIAGRAM")));
            String title = clean(node.path("title").asText(""));
            String caption = clean(node.path("caption").asText(title));
            String definition = cleanDefinition(node.path("definition").asText(node.path("structuredDefinition").asText("")));
            String description = clean(node.path("description").asText(""));
            List<String> evidenceIds = new ArrayList<>();
            JsonNode evidence = node.path("evidenceIds");
            if (evidence.isArray()) {
                evidence.forEach(item -> evidenceIds.add(item.asText()));
            }
            if (caption.isBlank() || definition.isBlank() || !isSupportedMermaid(definition)) {
                return null;
            }
            return new GeneratedFigureSpec(figureType, title.isBlank() ? caption : title, caption, definition, description, evidenceIds);
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean isUnsupportedEmpiricalFigure(GeneratedFigureSpec spec, ResearchReportSection section) {
        String type = spec.figureType().toUpperCase(Locale.ROOT);
        boolean empirical = type.contains("CHART") || type.contains("PLOT") || type.contains("HEATMAP")
                || type.contains("BENCHMARK") || type.contains("RESULT") || type.contains("STATISTICAL");
        if (!empirical) {
            return false;
        }
        return !hasDataEvidence(section);
    }

    private boolean hasDataEvidence(ResearchReportSection section) {
        if (section == null || section.getChapter() == null || section.getChapter().getReport() == null) {
            return false;
        }
        UUID reportId = section.getChapter().getReport().getId();
        UUID projectId = section.getChapter().getReport().getProject() == null ? null : section.getChapter().getReport().getProject().getId();
        List<ProjectEvidence> evidence = reportId != null
                ? evidenceRepository.findAllByReportIdOrderByDisplayOrderAscCreatedAtAsc(reportId)
                : (projectId == null ? List.of() : evidenceRepository.findAllByProjectIdOrderByDisplayOrderAscCreatedAtAsc(projectId));
        return evidence.stream().anyMatch(e -> e.getEvidenceType() == EvidenceType.DATASET_RESULT
                || e.getEvidenceType() == EvidenceType.TEST_RESULT
                || e.getEvidenceType() == EvidenceType.CHART
                || e.getEvidenceType() == EvidenceType.TABLE);
    }

    private boolean isAllowedByFigurePolicy(GeneratedFigureSpec spec, ResearchReportSection section) {
        String type = spec.figureType() == null ? "" : spec.figureType().toUpperCase(Locale.ROOT);
        SectionSemanticPurpose purpose = section == null ? SectionSemanticPurpose.CUSTOM : section.resolveSemanticPurpose();
        ReportSectionType sectionType = section == null ? ReportSectionType.CUSTOM : section.getType();

        if (purpose == SectionSemanticPurpose.LITERATURE_REVIEW
                || sectionType == ReportSectionType.LITERATURE_REVIEW
                || sectionType == ReportSectionType.CONCEPTUAL_REVIEW
                || sectionType == ReportSectionType.THEORETICAL_REVIEW
                || sectionType == ReportSectionType.EMPIRICAL_REVIEW) {
            boolean allowed = type.contains("CONCEPTUAL")
                    || type.contains("THEMATIC")
                    || type.contains("THEORETICAL")
                    || type.contains("SYNTHESIS")
                    || type.contains("RELATIONSHIP");
            return allowed && section != null
                    && section.resolveGenerationPolicy() == SectionGenerationPolicy.SOURCE_GROUNDED_AI
                    && spec.evidenceIds() != null
                    && !spec.evidenceIds().isEmpty();
        }

        if (purpose == SectionSemanticPurpose.CONCEPTUAL_FRAMEWORK
                || purpose == SectionSemanticPurpose.THEORETICAL_FRAMEWORK) {
            return type.contains("CONCEPTUAL") || type.contains("THEORETICAL") || type.contains("FRAMEWORK")
                    || type.contains("MODEL") || type.contains("RELATIONSHIP") || type.contains("SYNTHESIS");
        }

        if (purpose == SectionSemanticPurpose.METHODOLOGY
                || purpose == SectionSemanticPurpose.POPULATION_SAMPLING
                || purpose == SectionSemanticPurpose.DATA_COLLECTION_METHOD
                || purpose == SectionSemanticPurpose.RESEARCH_INSTRUMENT) {
            return type.contains("WORKFLOW") || type.contains("PROCESS") || type.contains("FLOW")
                    || type.contains("METHOD") || type.contains("RESEARCH");
        }

        if (purpose == SectionSemanticPurpose.SYSTEM_REQUIREMENTS
                || purpose == SectionSemanticPurpose.SYSTEM_DESIGN
                || purpose == SectionSemanticPurpose.RELATED_SYSTEMS
                || sectionType == ReportSectionType.SYSTEM_DESIGN
                || sectionType == ReportSectionType.SYSTEM_REQUIREMENTS) {
            return type.contains("ARCHITECTURE") || type.contains("ERD") || type.contains("ENTITY")
                    || type.contains("USE_CASE") || type.contains("USE CASE") || type.contains("DFD")
                    || type.contains("DATA_FLOW") || type.contains("ACTIVITY") || type.contains("SEQUENCE")
                    || type.contains("DEPLOYMENT") || type.contains("WORKFLOW") || type.contains("FLOW");
        }

        if (purpose == SectionSemanticPurpose.FINDINGS
                || purpose == SectionSemanticPurpose.DISCUSSION
                || purpose == SectionSemanticPurpose.TESTING
                || sectionType == ReportSectionType.RESULTS
                || sectionType == ReportSectionType.FINDINGS
                || sectionType == ReportSectionType.DISCUSSION
                || sectionType == ReportSectionType.TESTING) {
            boolean empirical = type.contains("CHART") || type.contains("PLOT") || type.contains("HEATMAP")
                    || type.contains("BENCHMARK") || type.contains("RESULT") || type.contains("STATISTICAL");
            return !empirical || hasDataEvidence(section);
        }

        boolean empirical = type.contains("CHART") || type.contains("PLOT") || type.contains("HEATMAP")
                || type.contains("BENCHMARK") || type.contains("RESULT") || type.contains("STATISTICAL");
        return !empirical;
    }

    private ProjectEvidence createFigure(ResearchReportSection section, GeneratedFigureSpec spec, User user) {
        UUID figureId = UUID.randomUUID();
        byte[] imageBytes = renderSimplePng(spec);
        String filename = safeFilename(spec.title()) + ".png";
        String storageKey = "projects/" + section.getChapter().getReport().getProject().getId()
                + "/evidence/" + figureId + "/" + filename;

        StorageObjectEntity pending = storageObjectMetadataService.createPending(
                user.getId(),
                section.getChapter().getReport().getProject().getWorkspace().getId(),
                section.getChapter().getReport().getProject().getId(),
                StorageObjectCategory.IMAGE,
                storageKey,
                filename,
                filename,
                "image/png",
                imageBytes.length,
                null
        );
        StorageObjectEntity available;
        try {
            StoredObject stored = objectStorageService.store(storageKey, new ByteArrayInputStream(imageBytes), "image/png");
            available = storageObjectMetadataService.markAvailable(pending.getId(), stored);
        } catch (RuntimeException ex) {
            storageObjectMetadataService.markFailed(pending.getId(), "FIGURE_RENDER_FAILED", ex.getMessage());
            throw ex;
        }

        ProjectEvidence figure = new ProjectEvidence();
        figure.setId(figureId);
        figure.setProject(section.getChapter().getReport().getProject());
        figure.setWorkspace(section.getChapter().getReport().getProject().getWorkspace());
        figure.setReport(section.getChapter().getReport());
        figure.setSection(section);
        figure.setStorageObject(available);
        figure.setStorageKey(storageKey);
        figure.setOriginalFilename(filename);
        figure.setMimeType("image/png");
        figure.setFileSizeBytes(imageBytes.length);
        figure.setEvidenceType(toEvidenceType(spec.figureType()));
        figure.setCaption(spec.caption());
        figure.setDescription(spec.description().isBlank() ? "AI-generated academic synthesis figure." : spec.description());
        figure.setAltText(spec.caption());
        figure.setDisplayOrder((int) evidenceRepository.countByProjectId(figure.getProject().getId()) + 1);
        figure.setCreatedBy(user);
        figure.setAiAnalysisStatus(EvidenceAnalysisStatus.NOT_ANALYZED);
        figure.setSourceType("AI_SYNTHESIS");
        figure.setGenerationSource("SECTION_GENERATION");
        figure.setStructuredDefinition(spec.definition());
        figure.setEvidenceSourceIds(toJson(spec.evidenceIds()));
        figure.setMetadataJson(metadataJson(spec));
        return figure;
    }

    private EvidenceType toEvidenceType(String figureType) {
        String type = figureType == null ? "" : figureType.toUpperCase(Locale.ROOT);
        if (type.contains("ARCHITECTURE")) return EvidenceType.ARCHITECTURE_DIAGRAM;
        if (type.contains("USE_CASE")) return EvidenceType.USE_CASE_DIAGRAM;
        if (type.contains("ERD") || type.contains("ENTITY")) return EvidenceType.ER_DIAGRAM;
        if (type.contains("FLOW")) return EvidenceType.FLOWCHART;
        if (type.contains("CHART") || type.contains("PLOT") || type.contains("HEATMAP")) return EvidenceType.CHART;
        return EvidenceType.DIAGRAM;
    }

    private String figurePlaceholderWithAcademicScaffold(UUID figureId, GeneratedFigureSpec spec) {
        StringBuilder out = new StringBuilder();
        out.append("\n\n");
        out.append("The relationships discussed above are summarized in [[figure-ref:")
                .append(figureId)
                .append("]].\n\n");
        out.append("[[figure:").append(figureId).append("]]\n\n");
        out.append("[[figure-ref:")
                .append(figureId)
                .append("]] illustrates ")
                .append(explanationText(spec))
                .append("\n\n");
        return out.toString();
    }

    private String explanationText(GeneratedFigureSpec spec) {
        String text = spec.description().isBlank()
                ? "the synthesized relationship represented by " + spec.title()
                : spec.description();
        return text.endsWith(".") ? text : text + ".";
    }

    private String removeHardcodedFigureNumbers(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        return value.replaceAll("(?i)\\bFigure\\s+\\d+(?:\\.\\d+)+\\b", "the generated figure");
    }

    private ReportRichTextService.FigureRenderData renderData(ProjectEvidence figure) {
        return new ReportRichTextService.FigureRenderData(
                figure.getId(),
                figure.getFigureLabel(),
                figure.getCaption(),
                figure.getStorageObject() != null ? "/api/v1/storage-objects/" + figure.getStorageObject().getId() + "/download" : "",
                figure.getAltText(),
                figure.getStructuredDefinition(),
                "MERMAID"
        );
    }

    private String renderSimpleSvg(GeneratedFigureSpec spec) {
        List<String> labels = extractDiagramLabels(spec.definition());
        if (labels.isEmpty()) {
            labels = List.of(spec.title(), "Supported concepts", "Academic interpretation");
        }
        int boxWidth = 210;
        int boxHeight = 58;
        int gap = 28;
        int width = Math.max(760, labels.size() * (boxWidth + gap) + 80);
        int height = 260;
        StringBuilder svg = new StringBuilder();
        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(width).append("\" height=\"").append(height).append("\" viewBox=\"0 0 ").append(width).append(" ").append(height).append("\">");
        svg.append("<rect width=\"100%\" height=\"100%\" fill=\"#ffffff\"/>");
        svg.append("<text x=\"").append(width / 2).append("\" y=\"34\" text-anchor=\"middle\" font-family=\"Arial\" font-size=\"18\" font-weight=\"700\" fill=\"#111827\">")
                .append(escapeXml(spec.title())).append("</text>");
        int y = 96;
        int x = 40;
        for (int i = 0; i < labels.size(); i++) {
            svg.append("<rect x=\"").append(x).append("\" y=\"").append(y).append("\" width=\"").append(boxWidth).append("\" height=\"").append(boxHeight).append("\" rx=\"6\" fill=\"#eef2ff\" stroke=\"#475569\"/>");
            svg.append("<text x=\"").append(x + boxWidth / 2).append("\" y=\"").append(y + 34).append("\" text-anchor=\"middle\" font-family=\"Arial\" font-size=\"13\" fill=\"#111827\">")
                    .append(escapeXml(shortText(labels.get(i), 28))).append("</text>");
            if (i + 1 < labels.size()) {
                int x1 = x + boxWidth;
                int x2 = x + boxWidth + gap;
                svg.append("<line x1=\"").append(x1).append("\" y1=\"").append(y + boxHeight / 2).append("\" x2=\"").append(x2).append("\" y2=\"").append(y + boxHeight / 2).append("\" stroke=\"#334155\" stroke-width=\"2\" marker-end=\"url(#arrow)\"/>");
            }
            x += boxWidth + gap;
        }
        svg.append("<defs><marker id=\"arrow\" markerWidth=\"8\" markerHeight=\"8\" refX=\"8\" refY=\"4\" orient=\"auto\"><path d=\"M0,0 L8,4 L0,8 z\" fill=\"#334155\"/></marker></defs>");
        svg.append("<text x=\"").append(width / 2).append("\" y=\"220\" text-anchor=\"middle\" font-family=\"Arial\" font-size=\"12\" fill=\"#475569\">")
                .append(escapeXml(spec.caption())).append("</text>");
        svg.append("</svg>");
        return svg.toString();
    }

    private byte[] renderSimplePng(GeneratedFigureSpec spec) {
        List<String> labels = extractDiagramLabels(spec.definition());
        if (labels.isEmpty()) {
            labels = List.of(spec.title(), "Supported concepts", "Academic interpretation");
        }
        int width = Math.max(900, labels.size() * 230 + 120);
        int height = 320;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
            g.setFont(new Font("Arial", Font.BOLD, 22));
            g.setColor(new Color(17, 24, 39));
            drawCentered(g, spec.title(), width / 2, 42, width - 80);
            int boxWidth = 210;
            int boxHeight = 62;
            int gap = 38;
            int total = labels.size() * boxWidth + (labels.size() - 1) * gap;
            int x = Math.max(40, (width - total) / 2);
            int y = 120;
            for (int i = 0; i < labels.size(); i++) {
                g.setColor(new Color(238, 242, 255));
                g.fillRoundRect(x, y, boxWidth, boxHeight, 10, 10);
                g.setColor(new Color(71, 85, 105));
                g.drawRoundRect(x, y, boxWidth, boxHeight, 10, 10);
                g.setFont(new Font("Arial", Font.PLAIN, 14));
                g.setColor(new Color(17, 24, 39));
                drawCentered(g, shortText(labels.get(i), 32), x + boxWidth / 2, y + 38, boxWidth - 16);
                if (i + 1 < labels.size()) {
                    int x1 = x + boxWidth;
                    int x2 = x + boxWidth + gap;
                    int midY = y + boxHeight / 2;
                    g.setColor(new Color(51, 65, 85));
                    g.drawLine(x1, midY, x2, midY);
                    g.fillPolygon(new int[]{x2, x2 - 9, x2 - 9}, new int[]{midY, midY - 6, midY + 6}, 3);
                }
                x += boxWidth + gap;
            }
            g.setFont(new Font("Arial", Font.PLAIN, 13));
            g.setColor(new Color(71, 85, 105));
            drawCentered(g, spec.caption(), width / 2, 258, width - 100);
        } finally {
            g.dispose();
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (Exception exception) {
            return renderSimpleSvg(spec).getBytes(StandardCharsets.UTF_8);
        }
    }

    private void drawCentered(Graphics2D g, String text, int centerX, int baselineY, int maxWidth) {
        String clean = text == null ? "" : text;
        while (g.getFontMetrics().stringWidth(clean) > maxWidth && clean.length() > 8) {
            clean = clean.substring(0, clean.length() - 2).trim() + "...";
        }
        int width = g.getFontMetrics().stringWidth(clean);
        g.drawString(clean, centerX - width / 2, baselineY);
    }

    private List<String> extractDiagramLabels(String definition) {
        List<String> labels = new ArrayList<>();
        Matcher bracketed = Pattern.compile("\\[([^\\[\\]]{2,80})]").matcher(definition);
        while (bracketed.find() && labels.size() < 4) {
            labels.add(bracketed.group(1).trim());
        }
        if (!labels.isEmpty()) return labels;
        for (String line : definition.split("\\R")) {
            String cleaned = line.replaceAll("[-=]+>", " ").replaceAll("[();{}]", " ").replaceAll("\\s+", " ").trim();
            if (!cleaned.isBlank() && !cleaned.toLowerCase(Locale.ROOT).startsWith("flowchart") && labels.size() < 4) {
                labels.add(shortText(cleaned, 40));
            }
        }
        return labels;
    }

    private String metadataJson(GeneratedFigureSpec spec) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("definitionFormat", "MERMAID");
        node.put("figureType", spec.figureType());
        node.put("sourceType", "AI_SYNTHESIS");
        node.put("generationSource", "SECTION_GENERATION");
        node.put("structuredDefinition", spec.definition());
        node.set("evidenceIds", objectMapper.valueToTree(spec.evidenceIds()));
        return node.toString();
    }

    private String toJson(List<String> values) {
        try {
            return objectMapper.writeValueAsString(values == null ? List.of() : values);
        } catch (Exception ignored) {
            return "[]";
        }
    }

    private String clean(String value) {
        return value == null ? "" : value.replace("\r\n", "\n").replace('\r', '\n').trim();
    }

    private String cleanDefinition(String value) {
        String clean = clean(value)
                .replaceAll("(?is)<script.*?</script>", "")
                .replaceAll("(?i)javascript:", "")
                .replaceAll("(?i)on[a-z]+\\s*=", "");
        if (clean.length() > MAX_DEFINITION_CHARS) {
            clean = clean.substring(0, MAX_DEFINITION_CHARS);
        }
        return clean;
    }

    private boolean isSupportedMermaid(String value) {
        if (value == null || value.isBlank()) return false;
        String first = value.stripLeading().split("\\R", 2)[0].trim().toLowerCase(Locale.ROOT);
        return first.startsWith("flowchart ")
                || first.startsWith("graph ")
                || first.startsWith("sequencediagram")
                || first.startsWith("erdiagram")
                || first.startsWith("statediagram")
                || first.startsWith("journey");
    }

    private String safeFilename(String value) {
        String clean = value == null ? "generated-figure" : value.trim().toLowerCase(Locale.ROOT);
        clean = clean.replaceAll("[^a-z0-9._-]+", "-").replaceAll("-+", "-").replaceAll("^-|-$", "");
        return clean.isBlank() ? "generated-figure" : clean;
    }

    private String shortText(String value, int max) {
        if (value == null) return "";
        String clean = value.replaceAll("\\s+", " ").trim();
        return clean.length() <= max ? clean : clean.substring(0, Math.max(0, max - 1)).trim() + "...";
    }

    private String escapeXml(String value) {
        return value == null ? "" : value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    public record FigureProcessingResult(String markdown, Map<UUID, ReportRichTextService.FigureRenderData> figures) {}

    private record GeneratedFigureSpec(String figureType, String title, String caption, String definition,
                                       String description, List<String> evidenceIds) {}
}
