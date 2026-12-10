package com.researchassistant.academic.quality;

import java.util.*;
import java.util.regex.*;

/**
 * Classifies the schedule actually present in a canonical timeline section.
 * <ul>
 *   <li>{@code ACTIVITY_SEQUENCE}: ordered activities (phases/stages) without any duration or numbered time period.</li>
 *   <li>{@code SPRINT_PLAN}: numbered sprints/weeks/months/iterations (a week-based schedule such as
 *       "Sprint 1 → Weeks 1–2"). Absolute calendar dates are not needed for it to be a valid schedule.</li>
 *   <li>{@code FULL_TIMELINE}: contains calendar dates (start/end or at least two dated points).</li>
 * </ul>
 * Whether calendar dates are mandatory is decided only by explicit template/institution wording.
 */
public final class TimelineClassifier {
    public enum Kind { NONE, ACTIVITY_SEQUENCE, SPRINT_PLAN, FULL_TIMELINE }
    public record Result(Kind kind, int numberedPeriods, int calendarDates, boolean weekBased) {
        public boolean validSchedule(boolean calendarDatesRequired) {
            return calendarDatesRequired ? kind == Kind.FULL_TIMELINE : kind == Kind.SPRINT_PLAN || kind == Kind.FULL_TIMELINE;
        }
    }

    private static final String NUMBER_WORDS = "one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|twenty|twenty-four";
    private static final Pattern PERIOD_LABEL = Pattern.compile("(?i)\\b(sprints?|weeks?|months?|days?|iterations?)\\s*(?:no\\.?\\s*|#)?(\\d{1,3})(?:\\s*(?:[-–—]|to|→)\\s*(\\d{1,3}))?\\b");
    private static final Pattern DURATION = Pattern.compile("(?i)\\b(\\d{1,3}|" + NUMBER_WORDS + ")[\\s-]*(?:day|week|month|year)s?\\b");
    private static final Pattern DATE = Pattern.compile("(?i)\\b(?:\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/\\d{2,4}|\\d{1,2}(?:st|nd|rd|th)?\\s+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?,?\\s+\\d{4}|(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\.?\\s+(?:\\d{1,2}(?:st|nd|rd|th)?,?\\s+)?\\d{4})\\b");
    private static final Pattern START_END = Pattern.compile("(?i)\\b(?:start|end|completion|submission|delivery)\\s+date\\b");
    private static final Pattern CALENDAR_REQUIRED = Pattern.compile("(?i)(?:calendar|actual|exact|specific|absolute)\\s+dates?|start\\s+and\\s+end\\s+dates?|dd\\s*[/-]\\s*mm\\s*[/-]\\s*yyyy|dated\\s+(?:gantt|schedule|timeline)|gantt\\s+chart\\s+with\\s+dates");

    private TimelineClassifier() {}

    public static Result classify(String text) {
        String body = text == null ? "" : text;
        if (body.isBlank()) return new Result(Kind.NONE, 0, 0, false);
        var periods = new HashSet<String>();
        boolean weeks = false;
        var labels = PERIOD_LABEL.matcher(body);
        while (labels.find()) {
            String unit = labels.group(1).toLowerCase(Locale.ROOT).replaceAll("s$", "");
            periods.add(unit + ":" + labels.group(2) + (labels.group(3) == null ? "" : "-" + labels.group(3)));
            if (unit.equals("week")) weeks = true;
        }
        int durations = 0;
        var d = DURATION.matcher(body);
        while (d.find()) { durations++; if (d.group().toLowerCase(Locale.ROOT).contains("week")) weeks = true; }
        var dates = new HashSet<String>();
        var date = DATE.matcher(body);
        while (date.find()) dates.add(date.group().toLowerCase(Locale.ROOT));
        int calendar = dates.size() + (START_END.matcher(body).find() ? 2 : 0);
        int numbered = periods.size();
        if (calendar >= 2) return new Result(Kind.FULL_TIMELINE, numbered, calendar, weeks);
        if (numbered >= 2 || numbered >= 1 && durations >= 1 || durations >= 2 || numbered + durations >= 1 && calendar >= 1)
            return new Result(Kind.SPRINT_PLAN, numbered, calendar, weeks);
        return new Result(Kind.ACTIVITY_SEQUENCE, numbered, calendar, weeks);
    }

    /** True only when the template/institution text explicitly demands calendar dates. */
    public static boolean calendarDatesRequired(String... templateTexts) {
        for (String text : templateTexts) if (text != null && CALENDAR_REQUIRED.matcher(text).find()) return true;
        return false;
    }

    public static boolean timelineHeading(String heading) {
        return heading != null && heading.matches("(?is).*(?:timeline|schedule|work\\s*plan|project\\s*plan|gantt).*");
    }
}
