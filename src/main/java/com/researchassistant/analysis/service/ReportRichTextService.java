package com.researchassistant.analysis.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.commonmark.ext.gfm.tables.TableBlock;
import org.commonmark.ext.gfm.tables.TableBody;
import org.commonmark.ext.gfm.tables.TableCell;
import org.commonmark.ext.gfm.tables.TableHead;
import org.commonmark.ext.gfm.tables.TableRow;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.BlockQuote;
import org.commonmark.node.BulletList;
import org.commonmark.node.Code;
import org.commonmark.node.Emphasis;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.Heading;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Link;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.OrderedList;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class ReportRichTextService {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private static final Pattern FIGURE_PLACEHOLDER = Pattern.compile("^\\s*\\[\\[figure:([a-fA-F0-9-]{36})]]\\s*$");
    private static final Pattern FIGURE_REF_TOKEN = Pattern.compile("\\[\\[figure-ref:([a-fA-F0-9-]{36})]]");
    private final Parser parser = Parser.builder()
            .extensions(List.of(TablesExtension.create()))
            .build();

    public static String cleanCitationStatusText(String text) {
        return text == null ? null : text.replaceAll("(?i)(?:\\*\\*|__)?Citation metadata needs review(?:\\*\\*|__)?", "");
    }

    private void cleanCitationStatusNodes(JsonNode node) {
        if (node instanceof ObjectNode object) {
            if (object.has("text")) object.put("text", cleanCitationStatusText(object.path("text").asText()));
            if ("citation".equals(object.path("type").asText())) {
                var attrs = object.withObject("/attrs");
                String label = cleanCitationStatusText(attrs.path("label").asText(""));
                attrs.put("label", label); attrs.put("metadataReviewRequired", label.isBlank()&&!attrs.path("clusterMember").asBoolean(false));
            }
        }
        node.path("content").forEach(this::cleanCitationStatusNodes);
    }

    public String markdownToDocumentJson(String markdown) {
        return markdownToDocumentJson(markdown, Map.of());
    }

    public String markdownToDocumentJson(String markdown, Map<UUID, FigureRenderData> figures) {
        ObjectNode doc = docNode();
        ArrayNode content = doc.putArray("content");
        String normalized = normalize(cleanCitationStatusText(markdown));
        if (normalized.isBlank()) {
            content.add(paragraphNode(""));
            return write(doc);
        }
        Node parsed = parser.parse(normalized);
        for (Node child = parsed.getFirstChild(); child != null; child = child.getNext()) {
            appendBlock(content, child, figures == null ? Map.of() : figures);
        }
        if (content.isEmpty()) {
            content.add(paragraphNode(""));
        }
        return write(doc);
    }

    public String plainTextFromMarkdown(String markdown) {
        return plainTextFromDocumentJson(markdownToDocumentJson(markdown));
    }

    public String plainTextFromDocumentJson(String contentJson) {
        try {
            JsonNode root = objectMapper.readTree(contentJson);
            StringBuilder out = new StringBuilder();
            appendPlain(root, out);
            return cleanCitationStatusText(out.toString()).replaceAll("[ \\t]+", " ").replaceAll("\\n{3,}", "\n\n").trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    public String documentJsonToMarkdown(String contentJson) {
        try {
            JsonNode root = objectMapper.readTree(contentJson);
            cleanCitationStatusNodes(root);
            StringBuilder out = new StringBuilder();
            JsonNode content = root.get("content");
            if (content != null && content.isArray()) {
                for (JsonNode node : content) {
                    appendMarkdownBlock(node, out, 0);
                }
            }
            return out.toString().trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    /** Display/export Markdown uses resolved labels; editable section Markdown keeps canonical bindings. */
    public String documentJsonToRenderedMarkdown(String contentJson) {
        try {
            var root = objectMapper.readTree(contentJson);
            com.researchassistant.reference.service.CitationClusters.document(root);
            replaceCitationNodesWithLabels(root);
            return documentJsonToMarkdown(objectMapper.writeValueAsString(root));
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid report document JSON", exception);
        }
    }

    private void replaceCitationNodesWithLabels(JsonNode node) {
        if ("citation".equals(node.path("type").asText()) && node instanceof ObjectNode object) {
            String label = cleanCitationStatusText(node.path("attrs").path("label").asText(""));
            object.removeAll(); object.put("type", "text"); object.put("text", label);
        }
        node.path("content").forEach(this::replaceCitationNodesWithLabels);
    }

    public boolean isValidDocumentJson(String contentJson) {
        try {
            JsonNode node = objectMapper.readTree(contentJson);
            return node != null && "doc".equals(text(node.get("type")));
        } catch (Exception ignored) {
            return false;
        }
    }

    public String assembleDocumentJson(List<DocumentPart> parts) {
        ObjectNode doc = docNode();
        ArrayNode content = doc.putArray("content");
        DocumentRole previousRole = null;
        for (DocumentPart part : parts) {
            ArrayNode body = objectMapper.createArrayNode();
            try {
                if (part.contentJson() != null && !part.contentJson().isBlank()) {
                    JsonNode partContent = objectMapper.readTree(part.contentJson()).path("content");
                    if (partContent.isArray()) partContent.forEach(node -> body.add(node.deepCopy()));
                }
            } catch (Exception ignored) {
                body.add(paragraphNode(part.plainText() == null ? "" : part.plainText()));
            }
            // A leading manual break belongs before the node heading, rather than between its heading and body.
            JsonNode manualBreak = null;
            while (!body.isEmpty() && "pageBreak".equals(body.get(0).path("type").asText())) manualBreak = body.remove(0);
            if (manualBreak != null) appendDocumentNode(content, manualBreak);
            else if (!content.isEmpty() && (part.breakBefore() || previousRole == DocumentRole.TITLE_PAGE)) appendDocumentNode(content, typed("pageBreak"));
            if (!part.suppressHeading() && part.heading() != null && !part.heading().isBlank()) content.add(headingNode(part.heading(), part.level()));
            body.forEach(node -> {
                if(part.role()==DocumentRole.REFERENCES && node instanceof ObjectNode o)o.withObject("/attrs").put("generatedBibliography",true);
                appendDocumentNode(content, node);
            });
            previousRole = part.role();
        }
        if (content.isEmpty()) {
            content.add(paragraphNode(""));
        }
        return write(doc);
    }

    private void appendDocumentNode(ArrayNode content, JsonNode node) {
        if ("pageBreak".equals(node.path("type").asText()) && !content.isEmpty()
                && "pageBreak".equals(content.get(content.size() - 1).path("type").asText())) {
            if (node.has("attrs")) content.set(content.size() - 1, node); // retain manual-break metadata
            return;
        }
        content.add(node);
    }

    public String resolveFigureLabels(String contentJson, Map<UUID, FigureRenderData> figures) {
        if (contentJson == null || contentJson.isBlank()) {
            return contentJson;
        }
        try {
            JsonNode root = objectMapper.readTree(contentJson);
            cleanCitationStatusNodes(root);
            updateFigureNodes(root, figures == null ? Map.of() : figures);
            return write(root);
        } catch (Exception ignored) {
            return contentJson;
        }
    }

    private void appendBlock(ArrayNode target, Node node, Map<UUID, FigureRenderData> figures) {
        if (node instanceof Heading heading) {
            target.add(headingNode(literalText(heading), heading.getLevel()));
            return;
        }
        if (node instanceof Paragraph paragraph) {
            String literal = literalText(paragraph);
            Matcher placeholder = FIGURE_PLACEHOLDER.matcher(literal);
            if (placeholder.matches()) {
                UUID figureId = parseUuid(placeholder.group(1));
                FigureRenderData data = figureId == null ? null : figures.get(figureId);
                target.add(figureNode(figureId, data));
                return;
            }
            ObjectNode p = paragraphNode(null);
            appendInline(p.putArray("content"), paragraph.getFirstChild(), figures);
            if (!p.has("content") || p.get("content").isEmpty()) {
                p.remove("content");
            }
            target.add(p);
            return;
        }
        if (node instanceof BulletList list) {
            ObjectNode listNode = typed("bulletList");
            ArrayNode items = listNode.putArray("content");
            appendListItems(items, list, false);
            target.add(listNode);
            return;
        }
        if (node instanceof OrderedList list) {
            ObjectNode listNode = typed("orderedList");
            ObjectNode attrs = listNode.putObject("attrs");
            attrs.put("start", list.getStartNumber());
            ArrayNode items = listNode.putArray("content");
            appendListItems(items, list, true);
            target.add(listNode);
            return;
        }
        if (node instanceof BlockQuote quote) {
            ObjectNode quoteNode = typed("blockquote");
            ArrayNode content = quoteNode.putArray("content");
            for (Node child = quote.getFirstChild(); child != null; child = child.getNext()) {
                appendBlock(content, child, figures);
            }
            target.add(quoteNode);
            return;
        }
        if (node instanceof FencedCodeBlock codeBlock) {
            target.add(codeBlockNode(codeBlock.getLiteral()));
            return;
        }
        if (node instanceof IndentedCodeBlock codeBlock) {
            target.add(codeBlockNode(codeBlock.getLiteral()));
            return;
        }
        if (node instanceof TableBlock table) {
            target.add(tableNode(table));
            return;
        }
        if (node instanceof HtmlBlock htmlBlock) {
            if (htmlBlock.getLiteral() != null && htmlBlock.getLiteral().toUpperCase(java.util.Locale.ROOT).contains("PAGE_BREAK")) {
                target.add(typed("pageBreak"));
            }
            return;
        }
        for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            appendBlock(target, child, figures);
        }
    }

    private void appendListItems(ArrayNode items, Node list, boolean ordered) {
        for (Node item = list.getFirstChild(); item != null; item = item.getNext()) {
            if (!(item instanceof ListItem)) {
                continue;
            }
            ObjectNode itemNode = typed("listItem");
            ArrayNode itemContent = itemNode.putArray("content");
            for (Node child = item.getFirstChild(); child != null; child = child.getNext()) {
                appendBlock(itemContent, child, Map.of());
            }
            if (itemContent.isEmpty()) {
                itemContent.add(paragraphNode(""));
            }
            items.add(itemNode);
        }
    }

    private void appendInline(ArrayNode target, Node node) {
        appendInline(target, node, null, Map.of());
    }

    private void appendInline(ArrayNode target, Node node, Map<UUID, FigureRenderData> figures) {
        appendInline(target, node, null, figures);
    }

    private void appendInline(ArrayNode target, Node node, ArrayNode inheritedMarks, Map<UUID, FigureRenderData> figures) {
        for (Node child = node; child != null; child = child.getNext()) {
            if (child instanceof Text text) {
                appendTextWithFigureRefs(target, text.getLiteral(), inheritedMarks, figures);
            } else if (child instanceof Code code) {
                ArrayNode marks = copyMarks(inheritedMarks);
                marks.add(mark("code"));
                target.add(textNode(code.getLiteral(), marks));
            } else if (child instanceof StrongEmphasis) {
                ArrayNode marks = copyMarks(inheritedMarks);
                marks.add(mark("bold"));
                appendInline(target, child.getFirstChild(), marks, figures);
            } else if (child instanceof Emphasis) {
                ArrayNode marks = copyMarks(inheritedMarks);
                marks.add(mark("italic"));
                appendInline(target, child.getFirstChild(), marks, figures);
            } else if (child instanceof Link link) {
                ArrayNode marks = copyMarks(inheritedMarks);
                ObjectNode linkMark = mark("link");
                linkMark.putObject("attrs").put("href", link.getDestination());
                marks.add(linkMark);
                appendInline(target, child.getFirstChild(), marks, figures);
            } else if (child instanceof SoftLineBreak) {
                target.add(textNode(" ", inheritedMarks));
            } else if (child instanceof HardLineBreak) {
                target.add(typed("hardBreak"));
            } else {
                appendInline(target, child.getFirstChild(), inheritedMarks, figures);
            }
        }
    }

    private ObjectNode tableNode(TableBlock tableBlock) {
        ObjectNode table = typed("table");
        ArrayNode rows = table.putArray("content");
        for (Node child = tableBlock.getFirstChild(); child != null; child = child.getNext()) {
            boolean header = child instanceof TableHead;
            if (child instanceof TableHead || child instanceof TableBody) {
                for (Node row = child.getFirstChild(); row != null; row = row.getNext()) {
                    if (row instanceof TableRow tableRow) {
                        rows.add(tableRowNode(tableRow, header));
                    }
                }
            }
        }
        return table;
    }

    private ObjectNode tableRowNode(TableRow row, boolean header) {
        ObjectNode rowNode = typed("tableRow");
        ArrayNode cells = rowNode.putArray("content");
        for (Node cell = row.getFirstChild(); cell != null; cell = cell.getNext()) {
            if (cell instanceof TableCell tableCell) {
                ObjectNode cellNode = typed(header ? "tableHeader" : "tableCell");
                ArrayNode cellContent = cellNode.putArray("content");
                ObjectNode p = paragraphNode(null);
                appendInline(p.putArray("content"), tableCell.getFirstChild(), Map.of());
                cellContent.add(p);
                cells.add(cellNode);
            }
        }
        return rowNode;
    }

    private void appendPlain(JsonNode node, StringBuilder out) {
        if (node == null) return;
        if (node.has("text")) {
            out.append(node.get("text").asText());
        }
        String type = text(node.get("type"));
        if ("citation".equals(type)) out.append(node.path("attrs").path("label").asText(""));
        if ("figure".equals(type)) {
            JsonNode attrs = node.path("attrs");
            String label = attrs.path("figureLabel").asText("Figure");
            String caption = attrs.path("caption").asText("");
            out.append(label);
            if (!caption.isBlank()) {
                out.append(": ").append(caption);
            }
        } else if ("figureReference".equals(type)) {
            out.append(node.path("attrs").path("label").asText("Figure"));
        }
        if ("hardBreak".equals(type)) {
            out.append('\n');
        }
        JsonNode content = node.get("content");
        if (content != null && content.isArray()) {
            for (JsonNode child : content) appendPlain(child, out);
        }
        if (isBlock(type)) {
            out.append('\n');
        }
    }

    private void appendMarkdownBlock(JsonNode node, StringBuilder out, int listLevel) {
        String type = text(node.get("type"));
        if ("heading".equals(type)) {
            int level = node.path("attrs").path("level").asInt(1);
            out.append("#".repeat(Math.max(1, Math.min(6, level)))).append(' ').append(inlineMarkdown(node)).append("\n\n");
            return;
        }
        if ("paragraph".equals(type) || "caption".equals(type)) {
            String value = inlineMarkdown(node);
            if (!value.isBlank()) out.append(value).append("\n\n");
            return;
        }
        if ("pageBreak".equals(type)) {
            out.append("<!-- PAGE_BREAK -->\n\n");
            return;
        }
        if ("bulletList".equals(type) || "orderedList".equals(type)) {
            boolean ordered = "orderedList".equals(type);
            int index = Math.max(1, node.path("attrs").path("start").asInt(1));
            for (JsonNode item : node.path("content")) {
                String prefix = "  ".repeat(Math.max(0, listLevel)) + (ordered ? (index++) + ". " : "- ");
                out.append(prefix).append(firstParagraphMarkdown(item)).append('\n');
                for (JsonNode child : item.path("content")) {
                    String childType = text(child.get("type"));
                    if ("bulletList".equals(childType) || "orderedList".equals(childType)) {
                        appendMarkdownBlock(child, out, listLevel + 1);
                    }
                }
            }
            out.append('\n');
            return;
        }
        if ("blockquote".equals(type)) {
            for (String line : inlineOrChildMarkdown(node).split("\\R")) {
                if (!line.isBlank()) out.append("> ").append(line).append('\n');
            }
            out.append('\n');
            return;
        }
        if ("codeBlock".equals(type)) {
            out.append("```\n").append(inlineMarkdown(node)).append("\n```\n\n");
            return;
        }
        if ("table".equals(type)) {
            appendMarkdownTable(node, out);
            return;
        }
        if ("figure".equals(type) || "image".equals(type)) {
            JsonNode attrs = node.path("attrs");
            String src = attrs.path("src").asText("");
            String label = attrs.path("figureLabel").asText("Figure");
            String caption = attrs.path("caption").asText("");
            String alt = attrs.path("alt").asText(caption == null || caption.isBlank() ? label : caption);
            if (!src.isBlank()) {
                out.append("![").append(escapeInline(alt)).append("](").append(src).append(")\n\n");
            }
            String renderedCaption = caption == null || caption.isBlank() ? label : label + ": " + caption;
            if (!renderedCaption.isBlank()) {
                out.append("*").append(escapeInline(renderedCaption)).append("*\n\n");
            }
            return;
        }
        for (JsonNode child : node.path("content")) {
            appendMarkdownBlock(child, out, listLevel);
        }
    }

    private String firstParagraphMarkdown(JsonNode item) {
        for (JsonNode child : item.path("content")) {
            if ("paragraph".equals(text(child.get("type")))) {
                return inlineMarkdown(child);
            }
        }
        return inlineMarkdown(item);
    }

    private String inlineOrChildMarkdown(JsonNode node) {
        String own = inlineMarkdown(node);
        if (!own.isBlank()) return own;
        StringBuilder b = new StringBuilder();
        for (JsonNode child : node.path("content")) appendMarkdownBlock(child, b, 0);
        return b.toString().trim();
    }

    private String inlineMarkdown(JsonNode node) {
        StringBuilder out = new StringBuilder();
        appendInlineMarkdown(node.path("content"), out);
        return out.toString().trim();
    }

    private void appendInlineMarkdown(JsonNode content, StringBuilder out) {
        if (content == null || !content.isArray()) return;
        for (JsonNode child : content) {
            String type = text(child.get("type"));
            if ("text".equals(type)) {
                String value = child.path("text").asText("");
                boolean bold = hasMark(child, "bold");
                boolean italic = hasMark(child, "italic");
                if (bold) value = "**" + value + "**";
                if (italic) value = "*" + value + "*";
                out.append(value);
            } else if ("hardBreak".equals(type)) {
                out.append('\n');
            } else if ("citation".equals(type)) {
                out.append("[[citation:")
                        .append(child.path("attrs").path("referenceId").asText(""))
                        .append("]]");
            } else if ("figureReference".equals(type)) {
                out.append(child.path("attrs").path("label").asText("Figure"));
            } else {
                appendInlineMarkdown(child.path("content"), out);
            }
        }
    }

    private boolean hasMark(JsonNode node, String markType) {
        for (JsonNode mark : node.path("marks")) {
            if (markType.equals(text(mark.get("type")))) return true;
        }
        return false;
    }

    private void appendMarkdownTable(JsonNode table, StringBuilder out) {
        boolean wroteSeparator = false;
        for (JsonNode row : table.path("content")) {
            List<String> cells = new java.util.ArrayList<>();
            boolean header = false;
            for (JsonNode cell : row.path("content")) {
                header = header || "tableHeader".equals(text(cell.get("type")));
                cells.add(inlineOrChildMarkdown(cell).replace("\n", " "));
            }
            out.append("| ").append(String.join(" | ", cells)).append(" |\n");
            if (header && !wroteSeparator) {
                out.append("| ").append(String.join(" | ", cells.stream().map(ignored -> "---").toList())).append(" |\n");
                wroteSeparator = true;
            }
        }
        out.append('\n');
    }

    private ObjectNode docNode() {
        return typed("doc");
    }

    private ObjectNode paragraphNode(String text) {
        ObjectNode node = typed("paragraph");
        if (text != null && !text.isEmpty()) {
            node.putArray("content").add(textNode(text, null));
        }
        return node;
    }

    private ObjectNode headingNode(String text, int level) {
        ObjectNode node = typed("heading");
        node.putObject("attrs").put("level", Math.max(1, Math.min(6, level)));
        if (text != null && !text.isBlank()) {
            node.putArray("content").add(textNode(text, null));
        }
        return node;
    }

    private ObjectNode codeBlockNode(String text) {
        ObjectNode node = typed("codeBlock");
        if (text != null && !text.isEmpty()) {
            node.putArray("content").add(textNode(text, null));
        }
        return node;
    }

    private ObjectNode figureNode(UUID figureId, FigureRenderData data) {
        ObjectNode node = typed("figure");
        ObjectNode attrs = node.putObject("attrs");
        if (figureId != null) {
            attrs.put("figureId", figureId.toString());
            attrs.put("evidenceId", figureId.toString());
        }
        attrs.put("src", data == null || data.src() == null ? "" : data.src());
        attrs.put("alt", data == null || data.alt() == null ? "" : data.alt());
        attrs.put("figureLabel", data == null || data.label() == null ? "Figure" : data.label());
        attrs.put("caption", data == null || data.caption() == null ? "" : data.caption());
        attrs.put("alignment", "center");
        if (data != null && data.definition() != null) attrs.put("structuredDefinition", data.definition());
        if (data != null && data.definitionFormat() != null) attrs.put("definitionFormat", data.definitionFormat());
        return node;
    }

    private ObjectNode figureReferenceNode(UUID figureId, FigureRenderData data) {
        ObjectNode node = typed("figureReference");
        ObjectNode attrs = node.putObject("attrs");
        if (figureId != null) {
            attrs.put("figureId", figureId.toString());
            attrs.put("evidenceId", figureId.toString());
        }
        attrs.put("label", data == null || data.label() == null ? "Figure" : data.label());
        return node;
    }

    private void appendTextWithFigureRefs(ArrayNode target, String value, ArrayNode marks, Map<UUID, FigureRenderData> figures) {
        if (value == null || value.isEmpty()) {
            return;
        }
        Matcher citations = Pattern.compile("\\[\\[citation:([a-fA-F0-9-]{36})(?::([^]]+))?]]").matcher(value);
        if (citations.find()) {
            int previous = 0;
            do {
                appendTextWithFigureRefs(target, value.substring(previous, citations.start()), marks, figures);
                ObjectNode citation = typed("citation");
                ObjectNode attrs = citation.putObject("attrs");
                attrs.put("referenceId", citations.group(1));
                String label = "";
                if (citations.group(2) != null) {
                    try { label = new String(java.util.Base64.getUrlDecoder().decode(citations.group(2)), java.nio.charset.StandardCharsets.UTF_8); }
                    catch (IllegalArgumentException ignored) { /* legacy citation keys need metadata rendering */ }
                }
                attrs.put("label", cleanCitationStatusText(label));
                attrs.put("metadataReviewRequired", cleanCitationStatusText(label).isBlank());
                target.add(citation);
                previous = citations.end();
            } while (citations.find());
            appendTextWithFigureRefs(target, value.substring(previous), marks, figures);
            return;
        }
        Matcher matcher = FIGURE_REF_TOKEN.matcher(value);
        int last = 0;
        while (matcher.find()) {
            if (matcher.start() > last) {
                target.add(textNode(value.substring(last, matcher.start()), marks));
            }
            UUID figureId = parseUuid(matcher.group(1));
            target.add(figureReferenceNode(figureId, figureId == null ? null : figures.get(figureId)));
            last = matcher.end();
        }
        if (last < value.length()) {
            target.add(textNode(value.substring(last), marks));
        }
    }

    private void updateFigureNodes(JsonNode node, Map<UUID, FigureRenderData> figures) {
        if (node == null || node.isNull()) return;
        if (node instanceof ObjectNode objectNode) {
            String type = text(objectNode.get("type"));
            if ("caption".equals(type)) {
                UUID captionId=parseUuid(objectNode.path("attrs").path("captionFor").asText());var data=captionId==null?null:figures.get(captionId);
                if(data!=null){var children=objectNode.putArray("content");children.addObject().put("type","text").put("text",data.label()+": "+data.caption());}
            }
            if ("table".equals(type)) {
                UUID tableId=parseUuid(objectNode.path("attrs").path("evidenceId").asText());var data=tableId==null?null:figures.get(tableId);if(data!=null)objectNode.withObject("/attrs").put("tableLabel",data.label());
            }
            if ("figure".equals(type) || "figureReference".equals(type)) {
                ObjectNode attrs = objectNode.withObject("/attrs");
                UUID id = parseUuid(attrs.path("figureId").asText(attrs.path("evidenceId").asText(null)));
                FigureRenderData data = id == null ? null : figures.get(id);
                if (data != null) {
                    attrs.put("figureId", id.toString());
                    attrs.put("evidenceId", id.toString());
                    attrs.put("figureLabel", data.label());
                    attrs.put("label", data.label());
                    attrs.put("caption", data.caption() == null ? "" : data.caption());
                    // Application artifacts carry the exact reviewed image bytes; keep them portable in editor/A4/print projections.
                    if(!attrs.path("src").asText().startsWith("data:image/"))attrs.put("src", data.src() == null ? "" : data.src());
                    attrs.put("alt", data.alt() == null ? "" : data.alt());
                }
            }
        }
        JsonNode content = node.get("content");
        if (content != null && content.isArray()) {
            for (JsonNode child : content) updateFigureNodes(child, figures);
        }
    }

    private ObjectNode textNode(String value, ArrayNode marks) {
        ObjectNode node = typed("text");
        node.put("text", value == null ? "" : value);
        if (marks != null && !marks.isEmpty()) {
            node.set("marks", marks.deepCopy());
        }
        return node;
    }

    private ObjectNode mark(String type) {
        return typed(type);
    }

    private ObjectNode typed(String type) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("type", type);
        return node;
    }

    private ArrayNode copyMarks(ArrayNode marks) {
        return marks == null ? objectMapper.createArrayNode() : marks.deepCopy();
    }

    private String literalText(Node node) {
        StringBuilder text = new StringBuilder();
        appendLiteral(node.getFirstChild(), text);
        return text.toString().replaceAll("\\s+", " ").trim();
    }

    private void appendLiteral(Node node, StringBuilder text) {
        for (Node child = node; child != null; child = child.getNext()) {
            if (child instanceof Text literal) {
                text.append(literal.getLiteral());
            } else if (child instanceof Code code) {
                text.append(code.getLiteral());
            } else if (child instanceof SoftLineBreak || child instanceof HardLineBreak) {
                text.append(' ');
            } else {
                appendLiteral(child.getFirstChild(), text);
            }
        }
    }

    private boolean isBlock(String type) {
        return type != null && switch (type) {
            case "paragraph", "caption", "heading", "listItem", "blockquote", "codeBlock", "tableRow" -> true;
            default -> false;
        };
    }

    private String normalize(String value) {
        return value == null ? "" : value.replace("\r\n", "\n").replace('\r', '\n').trim();
    }

    private String escapeInline(String value) {
        return value == null ? "" : value.replace("[", "\\[").replace("]", "\\]");
    }

    private String text(JsonNode node) {
        return node == null || node.isNull() ? null : node.asText();
    }

    private String write(JsonNode node) {
        try {
            return objectMapper.writeValueAsString(node);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Unable to serialize report rich text.");
        }
    }

    public enum DocumentRole { TITLE_PAGE, FRONT_MATTER, TOC, LIST_OF_FIGURES, LIST_OF_TABLES, CHAPTER, SECTION, REFERENCES, APPENDIX }
    public record DocumentPart(String heading, int level, String contentJson, String plainText,
                               boolean breakBefore, boolean suppressHeading, DocumentRole role) {
        public DocumentPart(String heading, int level, String contentJson, String plainText) {
            this(heading, level, contentJson, plainText, false, false, DocumentRole.SECTION);
        }
        public DocumentPart layout(DocumentRole role, boolean breakBefore, boolean suppressHeading) {
            return new DocumentPart(heading, level, contentJson, plainText, breakBefore, suppressHeading, role);
        }
    }
    public record FigureRenderData(UUID figureId, String label, String caption, String src, String alt,
                                   String definition, String definitionFormat) {}

    private UUID parseUuid(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
