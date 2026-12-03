package com.researchassistant.analysis.service;

import com.researchassistant.analysis.entity.*;
import com.researchassistant.common.enums.ContentOrigin;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.text.Normalizer;
import java.util.*;
import java.util.function.Function;

/** Generation boundaries over the existing canonical parent/child relationships. */
final class SectionGenerationHierarchy {
    record View(List<ResearchReportSection> children, List<String> descendantTitles, boolean introductionAllowed) {
        boolean container() { return !children.isEmpty(); }
        String contract() {
            if (!container()) return "\nHIERARCHY: LEAF SECTION. Write only this node's content, without repeating its heading.\n";
            return "\nHIERARCHY: STRUCTURAL_CONTAINER. Existing descendants: " + String.join("; ", descendantTitles)
                    + ". Generate ONLY one short introductory/bridging paragraph (at most 120 words)."
                    + " Do not generate any descendant heading, list, objectives, design specification, or substantive subsection content."
                    + " The report compiler renders those existing nodes separately.\n";
        }
        void requireGenerationAllowed() {
            if (container() && !introductionAllowed) throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This section contains subsections. Generate its subsections separately; the parent is a structural container.");
        }
    }

    static View inspect(ResearchReportSection section, Function<UUID, List<ResearchReportSection>> childrenFor) {
        List<ResearchReportSection> children = childrenFor.apply(section.getId());
        var titles = new ArrayList<String>(); var visited = new HashSet<UUID>(); visited.add(section.getId());
        collect(section, children, childrenFor, visited, titles);
        String guidance = Objects.toString(section.getTemplateGuidance(), "").toLowerCase(Locale.ROOT);
        boolean introduction = section.resolveSemanticPurpose() == SectionSemanticPurpose.LITERATURE_REVIEW
                || section.resolveSemanticPurpose() == SectionSemanticPurpose.SYSTEM_DESIGN
                || guidance.matches("(?s).*(introductory paragraph|bridging paragraph|parent introduction).*" );
        if (guidance.matches("(?s).*(no introduction|heading only|container only).*")) introduction = false;
        return new View(List.copyOf(children), List.copyOf(titles), introduction);
    }

    private static void collect(ResearchReportSection parent, List<ResearchReportSection> children,
                                Function<UUID,List<ResearchReportSection>> childrenFor, Set<UUID> visited, List<String> titles) {
        for (var child : children) {
            if (!visited.add(child.getId()) || child.getParentSection() == null || !parent.getId().equals(child.getParentSection().getId())
                    || !parent.getChapter().getId().equals(child.getChapter().getId()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Section hierarchy is inconsistent. Review the report structure.");
            titles.add(child.getHeading());
            collect(child, childrenFor.apply(child.getId()), childrenFor, visited, titles);
        }
    }

    static String objectiveRole(ResearchReportSection section) {
        return objectiveRole(section.resolveSemanticPurpose(), section.getHeading(), section.getTemplateGuidance());
    }

    static String objectiveRole(SectionSemanticPurpose purpose, String heading, String templateGuidance) {
        if (purpose != SectionSemanticPurpose.OBJECTIVES) return "NONE";
        String title = normalizeHeading(heading);
        if (title.matches(".*\\b(general|main|overall) objective\\b.*") && !title.contains("objectives")) return "GENERAL";
        if (title.matches(".*\\bspecific objectives?\\b.*")) return "SPECIFIC";
        String guidance = Objects.toString(templateGuidance, "").toLowerCase(Locale.ROOT);
        if (guidance.matches("(?s).*(one general objective|single overarching objective).*")) return "GENERAL";
        if (guidance.matches("(?s).*specific objectives only.*")) return "SPECIFIC";
        return "COMBINED";
    }

    static String objectiveContract(String role) {
        return switch (role) {
            case "GENERAL" -> "Write exactly ONE concise overarching general objective derived from the Project Brief, approved problem and aim. No specific objectives, lists, citations, or repeated heading.";
            case "SPECIFIC" -> "Write ONLY approximately 3-6 measurable, project-specific objectives, as a numbered list, following approved objectives and template requirements. Derive them from the Project Brief and approved problem. No general objective, citations, or repeated heading.";
            default -> "Formulate one General Objective and approximately 3-6 Specific Objectives from the Project Brief, approved problem and aim. Preserve approved objectives. Internal general/specific headings are allowed because this node has no child nodes for them.";
        };
    }

    static void validateBody(ResearchReportSection section, View hierarchy, String body) {
        hierarchy.requireGenerationAllowed();
        String role = objectiveRole(section);
        for (String line : body.split("\\R")) {
            String normalized = normalizeHeading(line);
            if (hierarchy.descendantTitles().stream().map(SectionGenerationHierarchy::normalizeHeading)
                    .anyMatch(title -> !title.isBlank() && (normalized.equals(title) || normalized.startsWith(title + ":") || normalized.startsWith(title + " :"))))
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Generated parent content repeats an existing subsection heading. Generate the subsections separately.");
            if ((role.equals("GENERAL") && normalized.matches("specific objectives?"))
                    || (role.equals("SPECIFIC") && normalized.matches("general objective")))
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Generated objectives include content belonging to another objective section. Regenerate for this subsection only.");
            if (section.getParentSection() != null && normalized.equals(normalizeHeading(section.getParentSection().getHeading())))
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Generated subsection content repeats its parent heading. Generate only this subsection's body.");
        }
        if (role.equals("GENERAL") && (body.split("\\n\\s*\\n").length > 1 || body.matches("(?s).*(?:^|\\n)\\s*(?:[-*+]\\s|\\d+[.)]\\s).*")))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The general objective must be one concise overarching objective, without a list of specific objectives.");
        if (hierarchy.container() && (body.split("\\s+").length > 180 || body.split("\\n\\s*\\n").length > 1
                || body.contains("```") || body.matches("(?s).*(?:^|\\n)\\s*(?:#{1,6}\\s|[-*+]\\s|\\d+[.)]\\s).*")))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "A parent introduction must be a short bridging paragraph without subsection content or lists.");
    }

    static String normalizeHeading(String text) {
        return Normalizer.normalize(Objects.toString(text, ""), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[#__*`]+", "").replaceFirst("^\\s*\\d+(?:\\.\\d+)*[.)]?\\s+", "")
                .replaceAll("[:.\\s]+$", "").replaceAll("\\s+", " ").trim();
    }

    static boolean hasBody(ResearchReportSection s) {
        return (s.getContent() != null && !s.getContent().isBlank()) || (s.getPlainText() != null && !s.getPlainText().isBlank())
                || (s.getContentJson() != null && !new ReportRichTextService().plainTextFromDocumentJson(s.getContentJson()).isBlank());
    }

    /** Only the unambiguous legacy two-block case can be repaired without editorial decisions. */
    static Map<UUID,String> objectiveRepairPlan(ResearchReportSection parent, View hierarchy, ReportRichTextService rich) {
        if (parent.resolveSemanticPurpose() != SectionSemanticPurpose.OBJECTIVES || parent.getOrigin() != ContentOrigin.AI_GENERATED
                || parent.isManuallyEdited() || parent.getStatus() == ReportSectionStatus.ACCEPTED || hierarchy.children().size() != 2
                || hierarchy.children().stream().anyMatch(s -> hasBody(s) || s.isManuallyEdited() || s.getStatus() == ReportSectionStatus.ACCEPTED)) return Map.of();
        var general = hierarchy.children().stream().filter(s -> objectiveRole(s).equals("GENERAL")).findFirst();
        var specific = hierarchy.children().stream().filter(s -> objectiveRole(s).equals("SPECIFIC")).findFirst();
        if (general.isEmpty() || specific.isEmpty()) return Map.of();
        String body = parent.getContent() != null ? parent.getContent() : rich.documentJsonToMarkdown(parent.getContentJson());
        if (body.contains("[[") || body.contains("```")) return Map.of();
        String[] lines = body.split("\\R"); int generalLine = -1, specificLine = -1;
        for (int i = 0; i < lines.length; i++) {
            String title = normalizeHeading(lines[i]);
            if (lines[i].stripLeading().startsWith("#") && !List.of("general objective", "specific objectives", normalizeHeading(parent.getHeading())).contains(title)) return Map.of();
            if (title.equals("general objective")) { if (generalLine >= 0) return Map.of(); generalLine = i; }
            if (title.equals("specific objectives")) { if (specificLine >= 0) return Map.of(); specificLine = i; }
        }
        if (generalLine < 0 || specificLine <= generalLine) return Map.of();
        String prefix = String.join("\n", Arrays.copyOfRange(lines, 0, generalLine)).trim();
        if (!prefix.isBlank() && !normalizeHeading(prefix).equals(normalizeHeading(parent.getHeading()))) return Map.of();
        String generalBody = String.join("\n", Arrays.copyOfRange(lines, generalLine + 1, specificLine)).trim();
        String specificBody = String.join("\n", Arrays.copyOfRange(lines, specificLine + 1, lines.length)).trim();
        if (generalBody.isBlank() || specificBody.isBlank() || generalBody.contains("\n\n")
                || !specificBody.matches("(?s).*(?:^|\\n)\\s*(?:\\d+[.)]|[-*+])\\s+.+")) return Map.of();
        return Map.of(general.get().getId(), generalBody, specific.get().getId(), specificBody);
    }
}
