package com.researchassistant.analysis.service;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ReportRichTextServiceTest {

    private final ReportRichTextService service = new ReportRichTextService();

    @Test
    void markdownFigureTokenBecomesStructuredFigureNodeWithReference() {
        UUID figureId = UUID.randomUUID();
        String markdown = """
                The reviewed factors are summarized in [[figure-ref:%s]].

                [[figure:%s]]

                [[figure-ref:%s]] illustrates how placement and interference affect coverage.
                """.formatted(figureId, figureId, figureId);
        Map<UUID, ReportRichTextService.FigureRenderData> figures = Map.of(
                figureId,
                new ReportRichTextService.FigureRenderData(
                        figureId,
                        "Figure 2.1",
                        "Factors Affecting Wi-Fi Coverage",
                        "/api/v1/storage-objects/test/download",
                        "Factors Affecting Wi-Fi Coverage",
                        "flowchart LR\nA[Placement] --> B[Coverage]",
                        "MERMAID"
                )
        );

        String json = service.markdownToDocumentJson(markdown, figures);

        assertThat(json).contains("\"type\":\"figure\"");
        assertThat(json).contains("\"type\":\"figureReference\"");
        assertThat(json).contains("\"figureLabel\":\"Figure 2.1\"");
        assertThat(json).contains("\"definitionFormat\":\"MERMAID\"");
        assertThat(service.plainTextFromDocumentJson(json)).contains("Figure 2.1: Factors Affecting Wi-Fi Coverage");
        assertThat(service.plainTextFromDocumentJson(json)).contains("Figure 2.1 illustrates");
    }
}
