package com.researchassistant.template.formatting;

import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.researchassistant.template.dto.AcademicTemplateDtos.NOT_SPECIFIED;

/**
 * Deterministic parsing / normalisation of the human-readable formatting rule strings stored on an uploaded
 * academic guideline. Nothing in here calls AI; user edits of formatting rules are pure data changes.
 *
 * <p>Canonical stored forms: sizes {@code "12 pt"}, line spacing {@code "1.5"}, margins {@code "25 mm"},
 * page numbering one of {@link #PAGE_NUMBERING_VALUES}, chapter break one of {@link #CHAPTER_BREAK_VALUES}.
 */
public final class FormattingRuleSupport {

    public static final String PAGE_ARABIC = "ARABIC";
    public static final String PAGE_ROMAN_FRONT_ARABIC_BODY = "ROMAN_FRONT_MATTER_ARABIC_BODY";
    public static final String PAGE_NONE = "NONE";

    public static final String BREAK_NEW_PAGE = "NEW_PAGE";
    public static final String BREAK_CONTINUOUS = "CONTINUOUS";

    public static final Set<String> PAGE_NUMBERING_VALUES =
            Set.of(NOT_SPECIFIED, PAGE_ARABIC, PAGE_ROMAN_FRONT_ARABIC_BODY, PAGE_NONE);
    public static final Set<String> CHAPTER_BREAK_VALUES =
            Set.of(NOT_SPECIFIED, BREAK_NEW_PAGE, BREAK_CONTINUOUS);

    /** Line spacings the report engine can render. */
    public static final List<Double> SUPPORTED_LINE_SPACING = List.of(1.0, 1.15, 1.25, 1.5, 2.0, 2.5, 3.0);

    public static final double A4_WIDTH_MM = 210.0;
    public static final double A4_HEIGHT_MM = 297.0;
    public static final double MAX_SINGLE_MARGIN_MM = 100.0;
    /** The printable area must keep at least this much width/height. */
    public static final double MIN_BODY_WIDTH_MM = 50.0;
    public static final double MIN_BODY_HEIGHT_MM = 50.0;
    public static final double MAX_FONT_SIZE_PT = 72.0;

    private static final Pattern POINTS = Pattern.compile("^(\\d+(?:[.,]\\d+)?)\\s*(?:pt|pts|points?)?$");
    private static final Pattern LENGTH = Pattern.compile(
            "^(\\d+(?:[.,]\\d+)?)\\s*(mm|millimet(?:re|er)s?|cm|centimet(?:re|er)s?|in|inch(?:es)?|\"|pt|points?)?$");
    private static final Pattern SPACING = Pattern.compile("^(\\d+(?:[.,]\\d+)?)\\s*(?:x|lines?)?$");

    private FormattingRuleSupport() {
    }

    public static boolean isSpecified(String value) {
        return value != null && !value.isBlank() && !NOT_SPECIFIED.equalsIgnoreCase(value.trim());
    }

    public static OptionalDouble parsePoints(String raw) {
        if (!isSpecified(raw)) {
            return OptionalDouble.empty();
        }
        Matcher m = POINTS.matcher(raw.trim().toLowerCase(Locale.ROOT));
        if (!m.matches()) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(Double.parseDouble(m.group(1).replace(',', '.')));
    }

    /** Parses a length into millimetres. A bare number is interpreted as millimetres. */
    public static OptionalDouble parseMillimetres(String raw) {
        if (!isSpecified(raw)) {
            return OptionalDouble.empty();
        }
        Matcher m = LENGTH.matcher(raw.trim().toLowerCase(Locale.ROOT));
        if (!m.matches()) {
            return OptionalDouble.empty();
        }
        double amount = Double.parseDouble(m.group(1).replace(',', '.'));
        String unit = m.group(2) == null ? "mm" : m.group(2);
        if (unit.startsWith("cm") || unit.startsWith("centi")) {
            return OptionalDouble.of(amount * 10.0);
        }
        if (unit.startsWith("in") || unit.equals("\"")) {
            return OptionalDouble.of(amount * 25.4);
        }
        if (unit.startsWith("pt") || unit.startsWith("point")) {
            return OptionalDouble.of(amount * 25.4 / 72.0);
        }
        return OptionalDouble.of(amount);
    }

    public static OptionalDouble parseLineSpacing(String raw) {
        if (!isSpecified(raw)) {
            return OptionalDouble.empty();
        }
        String text = raw.trim().toLowerCase(Locale.ROOT);
        switch (text) {
            case "single":
                return OptionalDouble.of(1.0);
            case "double":
                return OptionalDouble.of(2.0);
            case "one and a half":
            case "1.5 lines":
                return OptionalDouble.of(1.5);
            default:
                break;
        }
        Matcher m = SPACING.matcher(text);
        if (!m.matches()) {
            return OptionalDouble.empty();
        }
        return OptionalDouble.of(Double.parseDouble(m.group(1).replace(',', '.')));
    }

    public static boolean isSupportedLineSpacing(double value) {
        return SUPPORTED_LINE_SPACING.stream().anyMatch(s -> Math.abs(s - value) < 1e-6);
    }

    /** @return canonical page numbering enum value, or {@code null} when the text is not recognised. */
    public static String normalizePageNumbering(String raw) {
        if (raw == null || raw.isBlank()) {
            return NOT_SPECIFIED;
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (PAGE_NUMBERING_VALUES.contains(upper)) {
            return upper;
        }
        if ("FRONT_ROMAN_MAIN_ARABIC".equals(upper)) {
            return PAGE_ROMAN_FRONT_ARABIC_BODY;
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("roman")) {
            return PAGE_ROMAN_FRONT_ARABIC_BODY;
        }
        if (lower.equals("none") || lower.startsWith("no page") || lower.startsWith("no numbering")) {
            return PAGE_NONE;
        }
        if (lower.contains("arabic")) {
            return PAGE_ARABIC;
        }
        return null;
    }

    /** @return canonical chapter break enum value, or {@code null} when the text is not recognised. */
    public static String normalizeChapterBreak(String raw) {
        if (raw == null || raw.isBlank()) {
            return NOT_SPECIFIED;
        }
        String upper = raw.trim().toUpperCase(Locale.ROOT);
        if (CHAPTER_BREAK_VALUES.contains(upper)) {
            return upper;
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("new page") || lower.contains("fresh page") || lower.contains("separate page")) {
            return BREAK_NEW_PAGE;
        }
        if (lower.contains("continu") || lower.contains("same page") || lower.contains("no break")) {
            return BREAK_CONTINUOUS;
        }
        return null;
    }

    public static String formatPoints(double value) {
        return trimNumber(value) + " pt";
    }

    public static String formatMillimetres(double value) {
        return trimNumber(Math.round(value * 100.0) / 100.0) + " mm";
    }

    public static String formatLineSpacing(double value) {
        return trimNumber(value, true);
    }

    public static String trimNumber(double value) {
        return trimNumber(value, false);
    }

    private static String trimNumber(double value, boolean keepOneDecimal) {
        if (value == Math.rint(value)) {
            return keepOneDecimal ? String.format(Locale.ROOT, "%.1f", value) : String.valueOf((long) value);
        }
        String text = String.format(Locale.ROOT, "%.2f", value);
        while (text.endsWith("0")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }
}
