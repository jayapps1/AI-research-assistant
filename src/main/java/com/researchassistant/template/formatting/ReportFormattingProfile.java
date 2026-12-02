package com.researchassistant.template.formatting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.analysis.entity.ResearchReport;
import com.researchassistant.analysis.entity.ResearchReportTemplate;
import com.researchassistant.analysis.entity.TemplateSource;
import com.researchassistant.template.dto.AcademicTemplateDtos.ExtractedAcademicTemplate;
import com.researchassistant.template.dto.AcademicTemplateDtos.TemplateFormattingRulesDto;
import com.researchassistant.analysis.entity.AcademicDocumentGuideline;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;

import static com.researchassistant.template.dto.AcademicTemplateDtos.NOT_SPECIFIED;
import static com.researchassistant.template.dto.AcademicTemplateDtos.SOURCE_DEFAULT_FALLBACK;
import static com.researchassistant.template.dto.AcademicTemplateDtos.SOURCE_EXTRACTED;
import static com.researchassistant.template.dto.AcademicTemplateDtos.SOURCE_USER_OVERRIDE;

/**
 * THE canonical formatting profile of a report. Structure/Section editor, Final Document editor, A4 preview,
 * DOCX and PDF all read the same resolved profile; no consumer keeps its own formatting rules.
 *
 * <p>Rules are stored in physical units (points / millimetres). {@code ruleSources} distinguishes real
 * institution rules (EXTRACTED / USER_OVERRIDE) from neutral rendering fallbacks (DEFAULT_FALLBACK) so a
 * fallback is never presented as an institution rule.
 */
public record ReportFormattingProfile(
        String profileSource,
        String fontFamily,
        double bodyFontSizePt,
        double heading1FontSizePt,
        double heading2FontSizePt,
        double lineSpacing,
        double marginTopMm,
        double marginBottomMm,
        double marginLeftMm,
        double marginRightMm,
        String pageNumbering,
        String chapterBreak,
        Map<String, String> ruleSources
) {
    public static final String SOURCE_UPLOADED_GUIDELINE = "UPLOADED_GUIDELINE";
    public static final String SOURCE_SKILITE_TEMPLATE = "SKILITE_TEMPLATE";
    public static final String SOURCE_SKILITE_DEFAULT = "SKILITE_DEFAULT";

    public static final String KEY_FONT_FAMILY = "fontFamily";
    public static final String KEY_BODY_SIZE = "bodyFontSize";
    public static final String KEY_H1_SIZE = "heading1FontSize";
    public static final String KEY_H2_SIZE = "heading2FontSize";
    public static final String KEY_LINE_SPACING = "lineSpacing";
    public static final String KEY_MARGIN_TOP = "marginTop";
    public static final String KEY_MARGIN_BOTTOM = "marginBottom";
    public static final String KEY_MARGIN_LEFT = "marginLeft";
    public static final String KEY_MARGIN_RIGHT = "marginRight";
    public static final String KEY_PAGE_NUMBERING = "pageNumbering";
    public static final String KEY_CHAPTER_BREAK = "chapterBreak";

    // Neutral rendering fallbacks. These are NOT institution rules.
    static final String FALLBACK_FONT = "Times New Roman";
    static final double FALLBACK_BODY_PT = 12.0;
    static final double FALLBACK_H1_PT = 14.0;
    static final double FALLBACK_H2_PT = 13.0;
    static final double FALLBACK_LINE_SPACING = 1.5;
    static final double FALLBACK_MARGIN_TB_MM = 25.4;
    static final double FALLBACK_MARGIN_LEFT_MM = 31.75;
    static final double FALLBACK_MARGIN_RIGHT_MM = 25.4;

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public ReportFormattingProfile {
        ruleSources = ruleSources != null ? Map.copyOf(ruleSources) : Map.of();
    }

    public static ReportFormattingProfile defaults() {
        Map<String, String> sources = new LinkedHashMap<>();
        for (String key : allKeys()) {
            sources.put(key, SOURCE_DEFAULT_FALLBACK);
        }
        return new ReportFormattingProfile(SOURCE_SKILITE_DEFAULT, FALLBACK_FONT, FALLBACK_BODY_PT, FALLBACK_H1_PT,
                FALLBACK_H2_PT, FALLBACK_LINE_SPACING, FALLBACK_MARGIN_TB_MM, FALLBACK_MARGIN_TB_MM,
                FALLBACK_MARGIN_LEFT_MM, FALLBACK_MARGIN_RIGHT_MM,
                FormattingRuleSupport.PAGE_ROMAN_FRONT_ARABIC_BODY, FormattingRuleSupport.BREAK_NEW_PAGE, sources);
    }

    public static java.util.List<String> allKeys() {
        return java.util.List.of(KEY_FONT_FAMILY, KEY_BODY_SIZE, KEY_H1_SIZE, KEY_H2_SIZE, KEY_LINE_SPACING,
                KEY_MARGIN_TOP, KEY_MARGIN_BOTTOM, KEY_MARGIN_LEFT, KEY_MARGIN_RIGHT, KEY_PAGE_NUMBERING,
                KEY_CHAPTER_BREAK);
    }

    public boolean isUploadedGuideline() {
        return SOURCE_UPLOADED_GUIDELINE.equals(profileSource);
    }

    public double marginTopPt() {
        return marginTopMm * 72.0 / 25.4;
    }

    public double marginBottomPt() {
        return marginBottomMm * 72.0 / 25.4;
    }

    public double marginLeftPt() {
        return marginLeftMm * 72.0 / 25.4;
    }

    public double marginRightPt() {
        return marginRightMm * 72.0 / 25.4;
    }

    /** Twentieths of a point, the unit Word uses for page margins. */
    public long marginTwips(double mm) {
        return Math.round(mm / 25.4 * 1440.0);
    }

    /**
     * Resolves the effective profile from the rules of an uploaded guideline. Unspecified rules use a neutral
     * fallback tagged DEFAULT_FALLBACK; they are never copied into the stored institution rules.
     */
    public static ReportFormattingProfile fromRules(TemplateFormattingRulesDto rules) {
        TemplateFormattingRulesDto r = rules != null ? rules : TemplateFormattingRulesDto.defaultUnspecified();
        Map<String, String> declared = r.ruleSources();
        Map<String, String> sources = new LinkedHashMap<>();

        String font = FALLBACK_FONT;
        if (FormattingRuleSupport.isSpecified(r.fontFamily())) {
            font = r.fontFamily().trim();
            sources.put(KEY_FONT_FAMILY, specifiedSource(declared, KEY_FONT_FAMILY));
        } else {
            sources.put(KEY_FONT_FAMILY, SOURCE_DEFAULT_FALLBACK);
        }

        double body = size(r.bodyFontSize(), FALLBACK_BODY_PT, KEY_BODY_SIZE, declared, sources);
        double h1 = size(r.heading1FontSize(), FALLBACK_H1_PT, KEY_H1_SIZE, declared, sources);
        double h2 = size(r.heading2FontSize(), FALLBACK_H2_PT, KEY_H2_SIZE, declared, sources);

        double spacing = FALLBACK_LINE_SPACING;
        OptionalDouble parsedSpacing = FormattingRuleSupport.parseLineSpacing(r.lineSpacing());
        if (parsedSpacing.isPresent() && parsedSpacing.getAsDouble() > 0) {
            spacing = parsedSpacing.getAsDouble();
            sources.put(KEY_LINE_SPACING, specifiedSource(declared, KEY_LINE_SPACING));
        } else {
            sources.put(KEY_LINE_SPACING, SOURCE_DEFAULT_FALLBACK);
        }

        var m = r.margins();
        double top = margin(m.topMargin(), FALLBACK_MARGIN_TB_MM, KEY_MARGIN_TOP, declared, sources);
        double bottom = margin(m.bottomMargin(), FALLBACK_MARGIN_TB_MM, KEY_MARGIN_BOTTOM, declared, sources);
        double left = margin(m.leftMargin(), FALLBACK_MARGIN_LEFT_MM, KEY_MARGIN_LEFT, declared, sources);
        double right = margin(m.rightMargin(), FALLBACK_MARGIN_RIGHT_MM, KEY_MARGIN_RIGHT, declared, sources);

        String pageNumbering = FormattingRuleSupport.PAGE_ROMAN_FRONT_ARABIC_BODY;
        String normalizedNumbering = FormattingRuleSupport.normalizePageNumbering(r.pageNumbering());
        if (normalizedNumbering != null && !NOT_SPECIFIED.equals(normalizedNumbering)) {
            pageNumbering = normalizedNumbering;
            sources.put(KEY_PAGE_NUMBERING, specifiedSource(declared, KEY_PAGE_NUMBERING));
        } else {
            sources.put(KEY_PAGE_NUMBERING, SOURCE_DEFAULT_FALLBACK);
        }

        String chapterBreak = FormattingRuleSupport.BREAK_NEW_PAGE;
        String normalizedBreak = FormattingRuleSupport.normalizeChapterBreak(r.chapterBreak());
        if (normalizedBreak != null && !NOT_SPECIFIED.equals(normalizedBreak)) {
            chapterBreak = normalizedBreak;
            sources.put(KEY_CHAPTER_BREAK, specifiedSource(declared, KEY_CHAPTER_BREAK));
        } else {
            sources.put(KEY_CHAPTER_BREAK, SOURCE_DEFAULT_FALLBACK);
        }

        return new ReportFormattingProfile(SOURCE_UPLOADED_GUIDELINE, font, body, h1, h2, spacing,
                top, bottom, left, right, pageNumbering, chapterBreak, sources);
    }

    private static String specifiedSource(Map<String, String> declared, String key) {
        String source = declared.get(key);
        return SOURCE_USER_OVERRIDE.equals(source) ? SOURCE_USER_OVERRIDE : SOURCE_EXTRACTED;
    }

    private static double size(String raw, double fallback, String key, Map<String, String> declared,
                               Map<String, String> sources) {
        OptionalDouble parsed = FormattingRuleSupport.parsePoints(raw);
        if (parsed.isPresent() && parsed.getAsDouble() > 0) {
            sources.put(key, specifiedSource(declared, key));
            return parsed.getAsDouble();
        }
        sources.put(key, SOURCE_DEFAULT_FALLBACK);
        return fallback;
    }

    private static double margin(String raw, double fallback, String key, Map<String, String> declared,
                                 Map<String, String> sources) {
        OptionalDouble parsed = FormattingRuleSupport.parseMillimetres(raw);
        if (parsed.isPresent() && parsed.getAsDouble() > 0) {
            sources.put(key, specifiedSource(declared, key));
            return parsed.getAsDouble();
        }
        sources.put(key, SOURCE_DEFAULT_FALLBACK);
        return fallback;
    }

    /** Resolves the single canonical profile that every report consumer must use. */
    public static ReportFormattingProfile forReport(ResearchReport report) {
        if (report == null) {
            return defaults();
        }
        try {
            AcademicDocumentGuideline guideline = report.getActiveGuideline();
            if (report.getActiveTemplateSource() == TemplateSource.UPLOADED_INSTITUTION && guideline != null) {
                TemplateFormattingRulesDto rules = rulesOf(guideline);
                if (rules != null) {
                    return fromRules(rules);
                }
            }
            ResearchReportTemplate template = report.getTemplate();
            if (template != null) {
                return fromSkiliteTemplate(template);
            }
        } catch (RuntimeException ignored) {
            // A formatting lookup problem must never break rendering; fall back to the neutral default.
        }
        return defaults();
    }

    public static TemplateFormattingRulesDto rulesOf(AcademicDocumentGuideline guideline) {
        try {
            if (guideline.getFormattingRulesJson() != null && !guideline.getFormattingRulesJson().isBlank()) {
                return MAPPER.readValue(guideline.getFormattingRulesJson(), TemplateFormattingRulesDto.class);
            }
            String structure = guideline.getApprovedStructureJson() != null
                    ? guideline.getApprovedStructureJson() : guideline.getRawExtractionJson();
            if (structure != null && !structure.isBlank()) {
                ExtractedAcademicTemplate tpl = MAPPER.readValue(structure, ExtractedAcademicTemplate.class);
                return tpl.formattingRules();
            }
        } catch (Exception ignored) {
            // fall through
        }
        return null;
    }

    static ReportFormattingProfile fromSkiliteTemplate(ResearchReportTemplate template) {
        String json = template.getConfigurationJson();
        if (json == null || json.isBlank()) {
            return defaults();
        }
        try {
            JsonNode fp = MAPPER.readTree(json).get("formatProfile");
            if (fp == null || !fp.isObject()) {
                return defaults();
            }
            ReportFormattingProfile d = defaults();
            double top = inchesToMm(fp.path("margins").path("topInches"), d.marginTopMm);
            double right = inchesToMm(fp.path("margins").path("rightInches"), d.marginRightMm);
            double bottom = inchesToMm(fp.path("margins").path("bottomInches"), d.marginBottomMm);
            double left = inchesToMm(fp.path("margins").path("leftInches"), d.marginLeftMm);
            String font = fp.path("defaultFont").asText(d.fontFamily);
            double body = fp.path("bodyFontSize").asDouble(d.bodyFontSizePt);
            double spacing = fp.path("lineSpacing").asDouble(d.lineSpacing);
            String chapterStart = fp.path("chapterStart").asText("NEW_PAGE").toUpperCase(Locale.ROOT);
            String chapterBreak = chapterStart.contains("CONTINU") || chapterStart.contains("SAME")
                    ? FormattingRuleSupport.BREAK_CONTINUOUS : FormattingRuleSupport.BREAK_NEW_PAGE;
            String pageNumbering = d.pageNumbering;
            JsonNode pn = fp.get("pageNumbering");
            if (pn != null && pn.isObject()) {
                String front = pn.path("frontMatter").asText("ROMAN_LOWER").toUpperCase(Locale.ROOT);
                pageNumbering = front.contains("ROMAN")
                        ? FormattingRuleSupport.PAGE_ROMAN_FRONT_ARABIC_BODY : FormattingRuleSupport.PAGE_ARABIC;
            }
            return new ReportFormattingProfile(SOURCE_SKILITE_TEMPLATE, font, body, d.heading1FontSizePt,
                    d.heading2FontSizePt, spacing, top, bottom, left, right, pageNumbering, chapterBreak,
                    d.ruleSources);
        } catch (Exception ignored) {
            return defaults();
        }
    }

    private static double inchesToMm(JsonNode node, double fallbackMm) {
        return node != null && node.isNumber() ? node.asDouble() * 25.4 : fallbackMm;
    }

    /**
     * The profile as the frontend consumes it (CSS-ready lengths). Heading sizes are only exposed for uploaded
     * guideline profiles so Skilite default documents keep their established look.
     */
    public View toView() {
        boolean uploaded = isUploadedGuideline();
        return new View(
                "A4",
                new ViewMargins(
                        FormattingRuleSupport.trimNumber(round2(marginTopMm)) + "mm",
                        FormattingRuleSupport.trimNumber(round2(marginRightMm)) + "mm",
                        FormattingRuleSupport.trimNumber(round2(marginBottomMm)) + "mm",
                        FormattingRuleSupport.trimNumber(round2(marginLeftMm)) + "mm"),
                fontFamily,
                FormattingRuleSupport.trimNumber(bodyFontSizePt) + "pt",
                uploaded ? FormattingRuleSupport.trimNumber(heading1FontSizePt) + "pt" : null,
                uploaded ? FormattingRuleSupport.trimNumber(heading2FontSizePt) + "pt" : null,
                FormattingRuleSupport.formatLineSpacing(lineSpacing),
                chapterBreak,
                pageNumbering,
                profileSource,
                ruleSources);
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    public record ViewMargins(String top, String right, String bottom, String left) {}

    public record View(
            String pageSize,
            ViewMargins margins,
            String fontFamily,
            String bodyFontSize,
            String heading1FontSize,
            String heading2FontSize,
            String lineSpacing,
            String chapterBreak,
            String pageNumbering,
            String profileSource,
            Map<String, String> ruleSources
    ) {}
}
