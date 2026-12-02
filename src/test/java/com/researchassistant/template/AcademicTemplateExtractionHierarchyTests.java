package com.researchassistant.template;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.template.dto.AcademicTemplateDtos.ExtractedAcademicTemplate;
import com.researchassistant.template.dto.AcademicTemplateDtos.TemplateChapterDefinitionDto;
import com.researchassistant.template.dto.AcademicTemplateDtos.TemplateSectionDefinitionDto;
import com.researchassistant.template.service.AcademicTemplateExtractionService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression for the mixed-hierarchy defect: a table of contents full of dot leaders must not become a
 * synthetic "Chapter One", and chapter identity must come from the chapter heading, not from counting.
 */
class AcademicTemplateExtractionHierarchyTests {

    private final AcademicTemplateExtractionService extractionService =
            new AcademicTemplateExtractionService(null, null, new ObjectMapper());

    static String ttuProposalText() throws IOException {
        try (var in = AcademicTemplateExtractionHierarchyTests.class.getResourceAsStream("/template/ttu-project-proposal.txt")) {
            assertThat(in).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    @DisplayName("TOC leader lines never leak into the body hierarchy; each section lands under its own chapter")
    void tocIsIgnoredAndHierarchyIsExact() throws IOException {
        ExtractedAcademicTemplate template = extractionService.extractFromText(ttuProposalText(), "TTU_CS_Project_Proposal_Template.pdf");

        List<TemplateChapterDefinitionDto> chapters = template.chapters();
        assertThat(chapters).extracting(TemplateChapterDefinitionDto::chapterNumber).containsExactly(1, 2, 3, 4, 5);
        assertThat(chapters).extracting(TemplateChapterDefinitionDto::title).containsExactly(
                "CHAPTER ONE — INTRODUCTION",
                "CHAPTER TWO — LITERATURE REVIEW / RELATED WORKS",
                "CHAPTER THREE — METHODOLOGY",
                "CHAPTER FOUR — EXPECTED RESULTS / DELIVERABLES",
                "CHAPTER FIVE — CONCLUSION"
        );

        assertThat(headings(chapters.get(0).sections())).containsExactly(
                "Background to the Study", "Problem Statement", "Justification / Rationale",
                "Main Objectives", "Research Questions", "Scope of the Project");
        TemplateSectionDefinitionDto objectives = chapters.get(0).sections().get(3);
        assertThat(headings(objectives.subsections())).containsExactly("General Objective", "Specific Objectives");

        assertThat(headings(chapters.get(1).sections())).containsExactly(
                "Introduction", "Review of Relevant Concepts", "Existing Systems / Previous Work", "Conceptual Framework");

        assertThat(headings(chapters.get(2).sections())).containsExactly(
                "Research Design", "Data Collection Methods", "System Design and Architecture", "Project Plan / Timeline");
        TemplateSectionDefinitionDto design = chapters.get(2).sections().get(2);
        assertThat(headings(design.subsections())).containsExactly(
                "Functional Requirements", "Non-Functional Requirements", "Architecture");

        assertThat(headings(chapters.get(3).sections())).containsExactly("Expected Outputs", "Evaluation Strategy");
        assertThat(chapters.get(4).sections()).isEmpty();
    }

    @Test
    @DisplayName("No heading carries dot leaders or page numbers and no heading is repeated across chapters")
    void headingsAreCleanAndUnique() throws IOException {
        ExtractedAcademicTemplate template = extractionService.extractFromText(ttuProposalText(), "t.pdf");
        List<String> all = template.chapters().stream()
                .flatMap(ch -> flatten(ch.sections()).stream())
                .map(TemplateSectionDefinitionDto::heading)
                .toList();
        assertThat(all).noneMatch(h -> h.contains(". .") || h.matches(".*\\s\\d+$"));
        assertThat(all).doesNotHaveDuplicates();
    }

    private static List<String> headings(List<TemplateSectionDefinitionDto> sections) {
        return sections.stream().map(TemplateSectionDefinitionDto::heading).toList();
    }

    private static List<TemplateSectionDefinitionDto> flatten(List<TemplateSectionDefinitionDto> sections) {
        return sections.stream()
                .flatMap(s -> java.util.stream.Stream.concat(java.util.stream.Stream.of(s), flatten(s.subsections()).stream()))
                .toList();
    }
}
