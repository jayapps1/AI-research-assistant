package com.researchassistant.template.service;

import java.util.regex.Pattern;

/**
 * Cleans heading text lifted from institution guideline documents (PDF/DOCX tables of contents in
 * particular) so that dot leaders and trailing page numbers never become part of a section title.
 */
public final class TemplateHeadingNormalizer {

    /** Matches TOC style leaders such as {@code "Background . . . . . . 2"} or {@code "Scope.....3"}. */
    private static final Pattern TRAILING_LEADER_PAGE = Pattern.compile(
            "\\s*(?:[.\\u2026]\\s*){2,}\\d+\\s*$"
    );

    private TemplateHeadingNormalizer() {
    }

    public static boolean hasLeaderAndPage(String line) {
        return line != null && TRAILING_LEADER_PAGE.matcher(line.trim()).find();
    }

    public static String cleanHeading(String raw) {
        if (raw == null) {
            return null;
        }
        String cleaned = TRAILING_LEADER_PAGE.matcher(raw.trim()).replaceAll("").trim();
        return cleaned.isEmpty() ? raw.trim() : cleaned;
    }
}
