package com.researchassistant.template.formatting;

import com.researchassistant.template.dto.AcademicTemplateDtos.TemplateFormattingRulesDto;
import com.researchassistant.template.dto.AcademicTemplateDtos.TemplateMarginsDto;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.regex.Pattern;

import static com.researchassistant.template.dto.AcademicTemplateDtos.NOT_SPECIFIED;
import static com.researchassistant.template.dto.AcademicTemplateDtos.SOURCE_DEFAULT_FALLBACK;
import static com.researchassistant.template.dto.AcademicTemplateDtos.SOURCE_EXTRACTED;
import static com.researchassistant.template.dto.AcademicTemplateDtos.SOURCE_NOT_SPECIFIED;
import static com.researchassistant.template.dto.AcademicTemplateDtos.SOURCE_USER_OVERRIDE;

/**
 * Deterministic validation + canonicalisation of reviewer-supplied formatting rules, and provenance tracking.
 * Never calls AI. Impossible formatting is rejected with structured field errors instead of silently accepted.
 */
public final class TemplateFormattingValidator {

    private static final Pattern FONT_NAME = Pattern.compile("^[\\p{L}\\p{N} \\-_.,'()&]{1,100}$");

    private TemplateFormattingValidator() {
    }

    /** Result of {@link #reviewRules}: canonical rules with provenance, and any field errors. */
    public record Reviewed(TemplateFormattingRulesDto rules, Map<String, String> errors) {
        public boolean valid() {
            return errors.isEmpty();
        }
    }

    /**
     * Validates {@code submitted} and returns canonical rules whose {@code ruleSources} are derived from the
     * comparison with the original extraction: unchanged values keep EXTRACTED / NOT_SPECIFIED, changed values
     * become USER_OVERRIDE. A value the client already flagged USER_OVERRIDE stays sticky.
     */
    public static Reviewed reviewRules(TemplateFormattingRulesDto submitted, TemplateFormattingRulesDto original) {
        TemplateFormattingRulesDto in = submitted != null ? submitted : TemplateFormattingRulesDto.defaultUnspecified();
        TemplateFormattingRulesDto raw = original != null ? original : TemplateFormattingRulesDto.defaultUnspecified();
        TemplateMarginsDto m = in.margins();
        TemplateMarginsDto rm = raw.margins();
        Map<String, String> errors = new LinkedHashMap<>();

        String font = canonicalFont(in.fontFamily(), "formattingRules.fontFamily", errors);
        String body = canonicalSize(in.bodyFontSize(), "formattingRules.bodyFontSize", "Body font size", errors);
        String h1 = canonicalSize(in.heading1FontSize(), "formattingRules.heading1FontSize", "Heading 1 font size", errors);
        String h2 = canonicalSize(in.heading2FontSize(), "formattingRules.heading2FontSize", "Heading 2 font size", errors);
        String spacing = canonicalSpacing(in.lineSpacing(), errors);
        String top = canonicalMargin(m.topMargin(), "formattingRules.margins.top", "Top margin", errors);
        String bottom = canonicalMargin(m.bottomMargin(), "formattingRules.margins.bottom", "Bottom margin", errors);
        String left = canonicalMargin(m.leftMargin(), "formattingRules.margins.left", "Left margin", errors);
        String right = canonicalMargin(m.rightMargin(), "formattingRules.margins.right", "Right margin", errors);

        String numbering = FormattingRuleSupport.normalizePageNumbering(in.pageNumbering());
        if (numbering == null) {
            errors.put("formattingRules.pageNumbering",
                    "Page numbering must be one of ARABIC, ROMAN_FRONT_MATTER_ARABIC_BODY, NONE or NOT_SPECIFIED.");
            numbering = NOT_SPECIFIED;
        }
        String chapterBreak = FormattingRuleSupport.normalizeChapterBreak(in.chapterBreak());
        if (chapterBreak == null) {
            errors.put("formattingRules.chapterBreak", "Chapter break must be NEW_PAGE, CONTINUOUS or NOT_SPECIFIED.");
            chapterBreak = NOT_SPECIFIED;
        }

        validateMarginBudget(top, bottom, left, right, errors);

        String numberingStyle = in.numberingStyle() != null && !in.numberingStyle().isBlank()
                ? in.numberingStyle() : NOT_SPECIFIED;

        Map<String, String> clientSources = in.ruleSources();
        Map<String, String> sources = new LinkedHashMap<>();
        source(sources, ReportFormattingProfile.KEY_FONT_FAMILY, font, canonicalFontQuiet(raw.fontFamily()), clientSources);
        source(sources, ReportFormattingProfile.KEY_BODY_SIZE, body, canonicalSizeQuiet(raw.bodyFontSize()), clientSources);
        source(sources, ReportFormattingProfile.KEY_H1_SIZE, h1, canonicalSizeQuiet(raw.heading1FontSize()), clientSources);
        source(sources, ReportFormattingProfile.KEY_H2_SIZE, h2, canonicalSizeQuiet(raw.heading2FontSize()), clientSources);
        source(sources, ReportFormattingProfile.KEY_LINE_SPACING, spacing, canonicalSpacingQuiet(raw.lineSpacing()), clientSources);
        source(sources, ReportFormattingProfile.KEY_MARGIN_TOP, top, canonicalMarginQuiet(rm.topMargin()), clientSources);
        source(sources, ReportFormattingProfile.KEY_MARGIN_BOTTOM, bottom, canonicalMarginQuiet(rm.bottomMargin()), clientSources);
        source(sources, ReportFormattingProfile.KEY_MARGIN_LEFT, left, canonicalMarginQuiet(rm.leftMargin()), clientSources);
        source(sources, ReportFormattingProfile.KEY_MARGIN_RIGHT, right, canonicalMarginQuiet(rm.rightMargin()), clientSources);
        String rawNumbering = FormattingRuleSupport.normalizePageNumbering(raw.pageNumbering());
        source(sources, ReportFormattingProfile.KEY_PAGE_NUMBERING, numbering, rawNumbering != null ? rawNumbering : NOT_SPECIFIED, clientSources);
        String rawBreak = FormattingRuleSupport.normalizeChapterBreak(raw.chapterBreak());
        source(sources, ReportFormattingProfile.KEY_CHAPTER_BREAK, chapterBreak, rawBreak != null ? rawBreak : NOT_SPECIFIED, clientSources);

        TemplateFormattingRulesDto canonical = new TemplateFormattingRulesDto(
                font, body, h1, h2, spacing, new TemplateMarginsDto(left, right, top, bottom),
                numberingStyle, numbering, chapterBreak, sources);
        return new Reviewed(canonical, errors);
    }

    private static void source(Map<String, String> out, String key, String submitted, String original,
                               Map<String, String> clientSources) {
        boolean specified = FormattingRuleSupport.isSpecified(submitted);
        if (!specified) {
            out.put(key, SOURCE_NOT_SPECIFIED);
            return;
        }
        if (SOURCE_USER_OVERRIDE.equals(clientSources.get(key))) {
            out.put(key, SOURCE_USER_OVERRIDE);
            return;
        }
        out.put(key, submitted.equalsIgnoreCase(original) ? SOURCE_EXTRACTED : SOURCE_USER_OVERRIDE);
    }

    private static String canonicalFont(String raw, String field, Map<String, String> errors) {
        if (!FormattingRuleSupport.isSpecified(raw)) {
            return NOT_SPECIFIED;
        }
        String trimmed = raw.trim();
        if (!FONT_NAME.matcher(trimmed).matches()) {
            errors.put(field, "Font family must be 1-100 characters of letters, digits, spaces or basic punctuation.");
            return NOT_SPECIFIED;
        }
        return trimmed;
    }

    private static String canonicalFontQuiet(String raw) {
        return FormattingRuleSupport.isSpecified(raw) ? raw.trim() : NOT_SPECIFIED;
    }

    private static String canonicalSize(String raw, String field, String label, Map<String, String> errors) {
        if (!FormattingRuleSupport.isSpecified(raw)) {
            return NOT_SPECIFIED;
        }
        OptionalDouble pts = FormattingRuleSupport.parsePoints(raw);
        if (pts.isEmpty() || pts.getAsDouble() <= 0) {
            errors.put(field, label + " must be a number of points greater than 0.");
            return NOT_SPECIFIED;
        }
        if (pts.getAsDouble() > FormattingRuleSupport.MAX_FONT_SIZE_PT) {
            errors.put(field, label + " must not exceed " + (int) FormattingRuleSupport.MAX_FONT_SIZE_PT + " pt.");
            return NOT_SPECIFIED;
        }
        return FormattingRuleSupport.formatPoints(pts.getAsDouble());
    }

    private static String canonicalSizeQuiet(String raw) {
        OptionalDouble pts = FormattingRuleSupport.parsePoints(raw);
        return pts.isPresent() && pts.getAsDouble() > 0 ? FormattingRuleSupport.formatPoints(pts.getAsDouble()) : NOT_SPECIFIED;
    }

    private static String canonicalSpacing(String raw, Map<String, String> errors) {
        if (!FormattingRuleSupport.isSpecified(raw)) {
            return NOT_SPECIFIED;
        }
        OptionalDouble value = FormattingRuleSupport.parseLineSpacing(raw);
        if (value.isEmpty() || !FormattingRuleSupport.isSupportedLineSpacing(value.getAsDouble())) {
            errors.put("formattingRules.lineSpacing",
                    "Unsupported line spacing. Use one of " + FormattingRuleSupport.SUPPORTED_LINE_SPACING + ".");
            return NOT_SPECIFIED;
        }
        return FormattingRuleSupport.formatLineSpacing(value.getAsDouble());
    }

    private static String canonicalSpacingQuiet(String raw) {
        OptionalDouble value = FormattingRuleSupport.parseLineSpacing(raw);
        return value.isPresent() && FormattingRuleSupport.isSupportedLineSpacing(value.getAsDouble())
                ? FormattingRuleSupport.formatLineSpacing(value.getAsDouble()) : NOT_SPECIFIED;
    }

    private static String canonicalMargin(String raw, String field, String label, Map<String, String> errors) {
        if (!FormattingRuleSupport.isSpecified(raw)) {
            return NOT_SPECIFIED;
        }
        OptionalDouble mm = FormattingRuleSupport.parseMillimetres(raw);
        if (mm.isEmpty() || mm.getAsDouble() <= 0) {
            errors.put(field, label + " must be a length greater than 0 (for example 25 mm).");
            return NOT_SPECIFIED;
        }
        if (mm.getAsDouble() > FormattingRuleSupport.MAX_SINGLE_MARGIN_MM) {
            errors.put(field, label + " must not exceed " + (int) FormattingRuleSupport.MAX_SINGLE_MARGIN_MM + " mm.");
            return NOT_SPECIFIED;
        }
        return FormattingRuleSupport.formatMillimetres(mm.getAsDouble());
    }

    private static String canonicalMarginQuiet(String raw) {
        OptionalDouble mm = FormattingRuleSupport.parseMillimetres(raw);
        return mm.isPresent() && mm.getAsDouble() > 0 ? FormattingRuleSupport.formatMillimetres(mm.getAsDouble()) : NOT_SPECIFIED;
    }

    /** Margins together (using neutral fallbacks for unspecified sides) must not consume the A4 page. */
    private static void validateMarginBudget(String top, String bottom, String left, String right,
                                             Map<String, String> errors) {
        double t = mm(top, 25.4);
        double b = mm(bottom, 25.4);
        double l = mm(left, 31.75);
        double r = mm(right, 25.4);
        if (!errors.containsKey("formattingRules.margins.top") && !errors.containsKey("formattingRules.margins.bottom")
                && FormattingRuleSupport.A4_HEIGHT_MM - t - b < FormattingRuleSupport.MIN_BODY_HEIGHT_MM) {
            errors.put("formattingRules.margins.vertical",
                    "Top and bottom margins leave less than " + (int) FormattingRuleSupport.MIN_BODY_HEIGHT_MM
                            + " mm of printable height on A4.");
        }
        if (!errors.containsKey("formattingRules.margins.left") && !errors.containsKey("formattingRules.margins.right")
                && FormattingRuleSupport.A4_WIDTH_MM - l - r < FormattingRuleSupport.MIN_BODY_WIDTH_MM) {
            errors.put("formattingRules.margins.horizontal",
                    "Left and right margins leave less than " + (int) FormattingRuleSupport.MIN_BODY_WIDTH_MM
                            + " mm of printable width on A4.");
        }
    }

    /** Tags freshly extracted rules with provenance: specified values EXTRACTED, the rest NOT_SPECIFIED. */
    public static TemplateFormattingRulesDto annotateExtracted(TemplateFormattingRulesDto rules) {
        if (rules == null) {
            return null;
        }
        TemplateMarginsDto m = rules.margins();
        Map<String, String> sources = new LinkedHashMap<>();
        extracted(sources, ReportFormattingProfile.KEY_FONT_FAMILY, rules.fontFamily());
        extracted(sources, ReportFormattingProfile.KEY_BODY_SIZE, rules.bodyFontSize());
        extracted(sources, ReportFormattingProfile.KEY_H1_SIZE, rules.heading1FontSize());
        extracted(sources, ReportFormattingProfile.KEY_H2_SIZE, rules.heading2FontSize());
        extracted(sources, ReportFormattingProfile.KEY_LINE_SPACING, rules.lineSpacing());
        extracted(sources, ReportFormattingProfile.KEY_MARGIN_TOP, m.topMargin());
        extracted(sources, ReportFormattingProfile.KEY_MARGIN_BOTTOM, m.bottomMargin());
        extracted(sources, ReportFormattingProfile.KEY_MARGIN_LEFT, m.leftMargin());
        extracted(sources, ReportFormattingProfile.KEY_MARGIN_RIGHT, m.rightMargin());
        extracted(sources, ReportFormattingProfile.KEY_PAGE_NUMBERING, rules.pageNumbering());
        extracted(sources, ReportFormattingProfile.KEY_CHAPTER_BREAK, rules.chapterBreak());
        return rules.withRuleSources(sources);
    }

    private static void extracted(Map<String, String> out, String key, String value) {
        out.put(key, FormattingRuleSupport.isSpecified(value) ? SOURCE_EXTRACTED : SOURCE_NOT_SPECIFIED);
    }
    private static double mm(String canonical, double fallback) {
        OptionalDouble v = FormattingRuleSupport.parseMillimetres(canonical);
        return v.isPresent() ? v.getAsDouble() : fallback;
    }
}
