package com.researchassistant.analysis.service;

import com.researchassistant.analysis.entity.*;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Document meaning is independent of project type and never changes the template tree. */
public final class AcademicDocumentPolicy {
    private AcademicDocumentPolicy() {}

    public static ResearchReportType resolve(ResearchReport report) {
        if (report.isDocumentTypeConfirmed()) return report.getType();
        var guideline = report.getActiveTemplateSource() == TemplateSource.UPLOADED_INSTITUTION
                ? report.getActiveGuideline() : null;
        if (guideline != null && guideline.getApprovedAt() != null) {
            ResearchReportType detected = parse(guideline.getDocumentType());
            if (detected != null) return detected;
        }
        return report.getType();
    }

    public static ResearchReportType parse(String text) {
        if (text == null) return null;
        String value = text.trim().toUpperCase(Locale.ROOT).replaceAll("[ -]+", "_");
        if (value.equals("PROJECT_REPORT")) return ResearchReportType.FINAL_PROJECT_REPORT;
        if (value.equals("FINAL_RESEARCH_REPORT")) return ResearchReportType.RESEARCH_REPORT;
        try { return ResearchReportType.valueOf(value); }
        catch (IllegalArgumentException ignored) { return null; }
    }

    public static boolean proposal(String type) {
        return "PROJECT_PROPOSAL".equals(type) || "RESEARCH_PROPOSAL".equals(type);
    }

    public static String guidance(String type) {
        if (proposal(type)) return """
                DOCUMENT CLAIM POLICY — PROPOSAL:
                Write the student's work in future/proposed terms: proposed approach, will be undertaken,
                intends to, expected contribution. Methodology is a proposed approach; implementation
                and testing are plans, never completed functionality or observed outcomes. A proposal
                conclusion summarizes intended contribution and scope, not achieved project outcomes.
                Prior studies may be described in past tense with evidence. Do not convert planned
                activities, participants, designs or features into executed/tested/verified facts. Separate any supplied preliminary
                evidence explicitly from proposed work; do not report completed project success.
                """;
        return "DOCUMENT CLAIM POLICY: Planned scope is not implementation evidence. Distinguish PLANNED, IMPLEMENTED, TESTED and VERIFIED. Completed-work claims require actual supplied project records; scholarly papers cannot prove this project's completion.\n";
    }

    private static final Pattern COMPLETION = Pattern.compile(
            "(?i)\\b(?:(?:the|our|this)\\s+)?(?:proposed\\s+)?(?:system|application|platform|project|study|research|prototype|structure|business|intervention|data|survey|experiment)\\s+(?:(?:was|were|has\\s+been|have\\s+been|is)\\s+(?:successfully\\s+)?(?:implemented|completed|deployed|developed|tested|validated|conducted|collected|analysed|analyzed)|(?:reduced|improved|achieved)\\b)|\\b(?:(?:testing|tests|analysis)\\s+(?:demonstrated|showed|confirmed)|the\\s+results\\s+(?:showed|demonstrated)|we\\s+(?:collected|conducted|implemented|tested|analysed|analyzed)|(?:participants|respondents)\\s+(?:were\\s+(?:recruited|surveyed|interviewed)|completed\\s+the))\\b");
    private static final Pattern ATTRIBUTED = Pattern.compile("(?is)^(?:according to|prior (?:studies|research)|previous (?:studies|research)|the reviewed study|a published study|in the cited study|[\\p{L}][\\p{L}'-]+(?:\\s+et\\s+al\\.|\\s+(?:and|&)\\s+[\\p{L}'-]+)?\\s*(?:\\([12]\\d{3}[a-z]?\\)|\\[\\[citation:[^]]+]]|\\[\\d+])\\s*(?:found|reported|showed|demonstrated|observed|concluded|evaluated|tested|implemented)).*");
    public static java.util.List<String> completionClaims(String body) {
        if(body==null)return java.util.List.of();
        return java.util.Arrays.stream(body.split("(?<!al\\.)(?<=[.!?])\\s+|\\n+"))
                .filter(s->!ATTRIBUTED.matcher(s.strip()).matches())
                .filter(s->COMPLETION.matcher(s).find()).toList();
    }

    public static void validate(String type, String body) {
        if (proposal(type) && !completionClaims(body).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "The draft reports completed study/project outcomes in a proposal. Regenerate using proposed work and planned evaluation; no section was changed.");
        }
    }
}
