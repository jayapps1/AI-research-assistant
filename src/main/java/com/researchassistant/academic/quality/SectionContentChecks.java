package com.researchassistant.academic.quality;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Detects a heading block that sits inside one section although another
 * section of the same document already owns that heading.
 *
 * Example:
 *
 * 3.3.1 Functional Requirements
 *     ## Non-Functional and Operational Requirements
 *     ...
 *
 * while another canonical section exists:
 *
 * 3.3.2 Non-Functional Requirements
 *
 * Detection is semantic and does not modify content automatically.
 */
public final class SectionContentChecks {

    public static final String REMOVE_DUPLICATE_BLOCK =
            "REMOVE_DUPLICATE_BLOCK";

    public static final String MOVE_BLOCK_TO_TARGET =
            "MOVE_BLOCK_TO_TARGET";

    public static final String REVIEW_MERGE =
            "REVIEW_MERGE";

    /**
     * Represents a nested heading and its body content.
     */
    public record Block(
            String heading,
            int level,
            String text
    ) {
    }

    /**
     * Common heading words that do not contribute much semantic meaning.
     */
    private static final Set<String> STOP = Set.of(
            "a",
            "an",
            "the",
            "of",
            "to",
            "and",
            "for",
            "in",
            "on",
            "or",
            "with",
            "study",
            "project"
    );

    /**
     * Matches Markdown-style headings:
     *
     * ## Heading
     * ### Heading
     * #### Heading
     */
    private static final Pattern MARKDOWN_HEADING =
            Pattern.compile(
                    "^(#{1,6})\\s+(.+?)\\s*#*\\s*$"
            );

    private SectionContentChecks() {
    }

    /**
     * Converts a heading into normalized semantic tokens.
     *
     * Examples:
     *
     * "3.3.2 Non-Functional Requirements"
     *
     * becomes approximately:
     *
     * [nonfunctional, requirement]
     */
    public static Set<String> tokens(String heading) {

        String normalizedHeading =
                Objects.toString(heading, "")
                        .toLowerCase(Locale.ROOT)
                        .replaceAll(
                                "^\\s*\\d+(?:\\.\\d+)*[.)]?\\s*",
                                ""
                        )
                        .replaceAll(
                                "non[\\s-]+functional",
                                "nonfunctional"
                        );

        var result = new TreeSet<String>();

        for (String token :
                normalizedHeading.split("[^a-z0-9]+")) {

            if (token.isBlank()) {
                continue;
            }

            if (STOP.contains(token)) {
                continue;
            }

            /*
             * Very small normalization for simple plurals.
             *
             * requirements -> requirement
             * systems      -> system
             *
             * Avoid removing "s" from words ending in "ss".
             */
            String normalizedToken =
                    token.length() > 3
                            && token.endsWith("s")
                            && !token.endsWith("ss")
                            ? token.substring(
                            0,
                            token.length() - 1
                    )
                            : token;

            result.add(normalizedToken);
        }

        return result;
    }

    /**
     * Determines whether two headings represent the same or overlapping
     * semantic section.
     *
     * Example:
     *
     * "Non-Functional and Operational Requirements"
     *
     * and
     *
     * "Non-Functional Requirements"
     *
     * are considered related.
     */
    public static boolean headingsMatch(
            String a,
            String b
    ) {

        var left = tokens(a);
        var right = tokens(b);

        if (left.isEmpty() || right.isEmpty()) {
            return false;
        }

        Set<String> smaller =
                left.size() <= right.size()
                        ? left
                        : right;

        Set<String> larger =
                smaller == left
                        ? right
                        : left;

        return larger.containsAll(smaller)
                && (
                smaller.size() >= 2
                        || left.equals(right)
        );
    }

    /**
     * Extracts nested Markdown-style blocks from the canonical section text.
     *
     * AcademicQualityEngine.Section currently exposes text(), not markdown().
     */
    public static List<Block> blocks(String text) {

        var blocks = new ArrayList<Block>();

        if (!meaningful(text)) {
            return blocks;
        }

        String currentHeading = null;
        int currentLevel = 0;

        var body = new StringBuilder();

        for (String line : text.split("\\R")) {

            var matcher =
                    MARKDOWN_HEADING.matcher(line);

            if (matcher.matches()) {

                int detectedLevel =
                        matcher.group(1).length();

                /*
                 * If the new heading is at the same level or above the
                 * currently collected heading, close the current block.
                 */
                if (
                        currentHeading != null
                                && detectedLevel <= currentLevel
                ) {

                    blocks.add(
                            new Block(
                                    currentHeading,
                                    currentLevel,
                                    body.toString().strip()
                            )
                    );

                    currentHeading = null;
                    currentLevel = 0;

                    body.setLength(0);
                }

                /*
                 * Only treat heading level 2 or deeper as an embedded section
                 * block.
                 */
                if (currentHeading == null) {

                    if (detectedLevel >= 2) {

                        currentHeading =
                                matcher.group(2)
                                        .replaceAll(
                                                "[*_`]",
                                                ""
                                        )
                                        .trim();

                        currentLevel =
                                detectedLevel;
                    }

                } else {

                    /*
                     * Preserve nested headings belonging to the current block.
                     */
                    body.append(line)
                            .append('\n');
                }

            } else if (currentHeading != null) {

                body.append(line)
                        .append('\n');
            }
        }

        /*
         * Add the final open block.
         */
        if (currentHeading != null) {

            blocks.add(
                    new Block(
                            currentHeading,
                            currentLevel,
                            body.toString().strip()
                    )
            );
        }

        return blocks;
    }

    /**
     * Detects content that appears to have been placed inside the wrong
     * canonical section.
     */
    public static List<AcademicQualityEngine.Issue> assess(
            List<AcademicQualityEngine.Section> sections,
            AcademicTextSimilarity similarity
    ) {

        var issues =
                new ArrayList<AcademicQualityEngine.Issue>();

        if (sections == null || sections.isEmpty()) {
            return issues;
        }

        /*
         * Index sections so ancestry can be determined efficiently.
         */
        var byId =
                new HashMap<UUID, AcademicQualityEngine.Section>();

        for (var section : sections) {

            if (
                    section != null
                            && section.id() != null
            ) {

                byId.put(
                        section.id(),
                        section
                );
            }
        }

        /*
         * Examine every canonical source section.
         */
        for (var source : sections) {

            if (source == null) {
                continue;
            }

            if (source.id() == null) {
                continue;
            }

            if (!meaningful(source.text())) {
                continue;
            }

            /*
             * Look for nested heading blocks inside the section body.
             */
            for (var block : blocks(source.text())) {

                if (!meaningful(block.text())) {
                    continue;
                }

                int blockWords =
                        wordCount(block.text());

                /*
                 * Very tiny blocks are not strong enough evidence for
                 * misplaced substantial section content.
                 */
                if (blockWords < 5) {
                    continue;
                }

                /*
                 * Compare the embedded block against canonical sections.
                 */
                for (var target : sections) {

                    if (target == null) {
                        continue;
                    }

                    if (target.id() == null) {
                        continue;
                    }

                    /*
                     * A section cannot be its own target.
                     */
                    if (
                            target.id()
                                    .equals(source.id())
                    ) {
                        continue;
                    }

                    /*
                     * Do not flag legitimate parent/child structure.
                     */
                    if (
                            related(
                                    source,
                                    target,
                                    byId
                            )
                    ) {
                        continue;
                    }

                    /*
                     * Embedded heading must semantically match the canonical
                     * target section.
                     */
                    if (
                            !headingsMatch(
                                    block.heading(),
                                    target.heading()
                            )
                    ) {
                        continue;
                    }

                    /*
                     * Prevent matching an embedded heading against the source
                     * section's own semantic heading.
                     */
                    if (
                            tokens(block.heading())
                                    .equals(
                                            tokens(source.heading())
                                    )
                    ) {
                        continue;
                    }

                    /*
                     * IMPORTANT:
                     *
                     * A heading by itself does NOT mean that a section is
                     * populated.
                     *
                     * Only actual body content counts.
                     */
                    boolean populated =
                            meaningful(target.text());

                    int targetWords =
                            populated
                                    ? wordCount(target.text())
                                    : 0;

                    double overlap =
                            populated && similarity != null
                                    ? similarity.score(
                                    block.text(),
                                    target.text()
                            )
                                    : 0.0;

                    String code;
                    String message;

                    /*
                     * CASE 1:
                     *
                     * Target canonical section exists but contains no actual
                     * content.
                     *
                     * This is strong evidence that the embedded block was
                     * placed in the wrong section.
                     */
                    if (!populated) {

                        code =
                                "MISPLACED_SECTION_CONTENT";

                        message =
                                "'"
                                        + safe(block.heading())
                                        + "' in '"
                                        + safe(source.heading())
                                        + "' appears to belong to the empty section '"
                                        + safe(target.heading())
                                        + "'. The content can be moved to that section without overwriting existing section text.";

                    }

                    /*
                     * CASE 2:
                     *
                     * Target already has content and the embedded block appears
                     * substantially similar.
                     *
                     * Treat as duplicate section material.
                     */
                    else if (
                            blockWords <= targetWords
                                    && overlap >= 0.30
                    ) {

                        code =
                                "DUPLICATED_SECTION_CONTENT";

                        message =
                                "'"
                                        + safe(block.heading())
                                        + "' in '"
                                        + safe(source.heading())
                                        + "' repeats material that '"
                                        + safe(target.heading())
                                        + "' already covers. Review the duplicate block before removing it; the populated canonical section remains unchanged.";

                    }

                    /*
                     * CASE 3:
                     *
                     * Heading indicates that content belongs with the target,
                     * but the target already contains materially different
                     * content.
                     *
                     * Human review is safer than an automatic move.
                     */
                    else {

                        code =
                                "MISPLACED_SECTION_CONTENT";

                        message =
                                "'"
                                        + safe(block.heading())
                                        + "' in '"
                                        + safe(source.heading())
                                        + "' appears to belong with '"
                                        + safe(target.heading())
                                        + "', but the target section already contains different content. Review and merge the material manually; nothing has been changed automatically.";
                    }

                    /*
                     * Stable semantic identity used as part of the Issue key.
                     */
                    String identity =
                            String.join(
                                    "-",
                                    tokens(block.heading())
                            );

                    /*
                     * AcademicQualityEngine.Issue currently has exactly:
                     *
                     * String key
                     * String severity
                     * String code
                     * String message
                     * UUID artifactId
                     * List<UUID> relatedIds
                     */
                    issues.add(
                            new AcademicQualityEngine.Issue(
                                    code
                                            + ":"
                                            + source.id()
                                            + ":"
                                            + target.id()
                                            + ":"
                                            + identity,
                                    "WARNING",
                                    code,
                                    message,
                                    source.id(),
                                    List.of(
                                            target.id()
                                    )
                            )
                    );

                    /*
                     * One embedded block should resolve to the first canonical
                     * matching target rather than generating duplicate
                     * findings for the same block.
                     */
                    break;
                }
            }
        }

        return issues;
    }

    /**
     * Returns true when at least one supplied value contains actual content.
     */
    private static boolean meaningful(
            String... values
    ) {

        if (
                values == null
                        || values.length == 0
        ) {
            return false;
        }

        for (String value : values) {

            if (value == null) {
                continue;
            }

            /*
             * Normalize non-breaking spaces because rich-text conversion may
             * leave them behind even when the visible section appears empty.
             */
            String normalized =
                    value
                            .replace(
                                    '\u00A0',
                                    ' '
                            )
                            .strip();

            if (!normalized.isBlank()) {
                return true;
            }
        }

        return false;
    }

    /**
     * Counts whitespace-separated words.
     */
    private static int wordCount(
            String value
    ) {

        if (!meaningful(value)) {
            return 0;
        }

        return value
                .trim()
                .split("\\s+")
                .length;
    }

    /**
     * Prevents null headings from becoming the text "null" inside user-facing
     * quality-review messages.
     */
    private static String safe(
            String value
    ) {

        return Objects.toString(
                value,
                ""
        ).trim();
    }

    /**
     * Returns true when the two sections are already structurally related as
     * parent/child or ancestor/descendant.
     */
    private static boolean related(
            AcademicQualityEngine.Section a,
            AcademicQualityEngine.Section b,
            Map<UUID, AcademicQualityEngine.Section> byId
    ) {

        return ancestor(
                a,
                b,
                byId
        )
                || ancestor(
                b,
                a,
                byId
        );
    }

    /**
     * Determines whether candidate is an ancestor of node.
     */
    private static boolean ancestor(
            AcademicQualityEngine.Section node,
            AcademicQualityEngine.Section candidate,
            Map<UUID, AcademicQualityEngine.Section> byId
    ) {

        if (
                node == null
                        || candidate == null
        ) {
            return false;
        }

        var current = node;

        /*
         * Depth guard prevents accidental cycles in malformed structure data
         * from causing an infinite loop.
         */
        for (
                int depth = 0;
                current != null
                        && current.parentId() != null
                        && depth < 12;
                depth++
        ) {

            if (
                    current.parentId()
                            .equals(candidate.id())
            ) {
                return true;
            }

            current =
                    byId.get(
                            current.parentId()
                    );
        }

        return false;
    }
}