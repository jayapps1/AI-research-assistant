package com.researchassistant.academic.quality;

import java.util.*;
import java.util.regex.*;

/**
 * Keeps distinct methodology concepts distinct: development methodology, research design, data collection,
 * sampling, evaluation and testing strategy. Detection reads the current canonical document text; sentences that
 * say a detail is still pending never count as the detail being supplied.
 */
public final class MethodologyDimensions {
    public enum Dimension { DEVELOPMENT_METHODOLOGY, RESEARCH_DESIGN, DATA_COLLECTION, SAMPLING, EVALUATION, TESTING_STRATEGY }
    /** Concrete details that may legitimately remain pending in a proposal. */
    public enum Detail {
        SAMPLING_METHOD("Sampling method"), PARTICIPANT_NUMBER("Participant number or sample size"), INSTRUMENT("Data collection instrument");
        private final String label;
        Detail(String label) { this.label = label; }
        public String label() { return label; }
    }

    private static final Map<Dimension, Pattern> DIMENSIONS = new EnumMap<>(Map.of(
            Dimension.DEVELOPMENT_METHODOLOGY, Pattern.compile("(?i)\\b(?:agile|scrum|kanban|waterfall|sdlc|system development life ?cycle|iterative(?: development)?|incremental|extreme programming|rapid application development|rad|devops|prototyp(?:e|ing)|spiral model|v-model)\\b"),
            Dimension.RESEARCH_DESIGN, Pattern.compile("(?i)\\b(?:design[- ]and[- ]development|design[- ]science|research design|survey design|experimental design|quasi-experimental|case study|mixed[- ]methods?|qualitative|quantitative|descriptive|exploratory|cross-sectional|longitudinal|action research|design-based)\\b"),
            Dimension.DATA_COLLECTION, Pattern.compile("(?i)\\b(?:data[- ]collection|collect(?:ing|ed|s)?\\s+(?:requirements?|data|information)|requirements?[- ]gathering|requirements? elicitation|interviews?|questionnaires?|surveys?|focus groups?|observations?|stakeholder (?:input|consultation|engagement))\\b"),
            Dimension.SAMPLING, Pattern.compile("(?i)\\b(?:sampling|sample size|participants?|respondents?|census|population)\\b"),
            Dimension.EVALUATION, Pattern.compile("(?i)\\b(?:evaluat(?:e|ion|ing)|usability|user acceptance|acceptance criteria|performance measures?|success criteria|assessment)\\b"),
            Dimension.TESTING_STRATEGY, Pattern.compile("(?i)\\b(?:unit tests?|integration tests?|system tests?|user acceptance testing|uat|test cases?|test plan|testing (?:strategy|approach|activities|will)|functional testing|security testing|regression testing|testing)\\b")));

    private static final Pattern PENDING = Pattern.compile("(?i)(?:not\\s+(?:yet\\s+)?(?:been\\s+)?(?:specified|supplied|provided|decided|determined|defined|finali[sz]ed|selected|stated|available|confirmed)|has not been|have not been|to be (?:confirmed|defined|determined|approved|decided|agreed|selected)|will (?:be )?(?:confirmed|defined|determined|agreed|approved|selected) (?:with|by|before|after)|pending|not yet|does not specify|do not specify|remain(?:s)? (?:open|undefined|unspecified))");
    private static final Pattern PARTICIPANTS = Pattern.compile("(?i)(?:\\b\\d{1,5}\\s+(?:participants|respondents|stakeholders|users|farmers|buyers|interviewees|students|people|persons)\\b|\\bsample(?:\\s+size)?\\s*(?:of|is|will be|:|=)\\s*\\d+|\\bn\\s*=\\s*\\d+|\\bcensus\\b)");
    private static final Pattern INSTRUMENT = Pattern.compile("(?i)\\b(?:structured|semi-structured)?\\s*(?:questionnaire|interview guide|interview schedule|survey instrument|observation checklist|focus group guide|survey form|checklist)\\b");
    private static final Pattern SAMPLING_METHOD = Pattern.compile("(?i)\\b(?:purposive|convenience|stratified|(?:simple )?random|snowball|quota|systematic|cluster|judgment|judgement)\\s+(?:sampling|sample)\\b|\\bsampling\\s+(?:technique|method|strategy|frame)\\s+(?:is|will be|of|was)\\b|\\bcensus\\b");

    private MethodologyDimensions() {}

    /** Text with sentences that declare a detail pending removed, so promises of later definition never count as supplied. */
    public static String withoutPending(String text) {
        if (text == null) return "";
        var kept = new StringBuilder();
        for (String sentence : text.split("(?<=[.!?])\\s+|\\n+")) if (!PENDING.matcher(sentence).find()) kept.append(sentence).append(' ');
        return kept.toString();
    }

    public static Set<Dimension> present(String text) {
        var result = EnumSet.noneOf(Dimension.class);
        String body = text == null ? "" : text;
        for (var entry : DIMENSIONS.entrySet()) if (entry.getValue().matcher(body).find()) result.add(entry.getKey());
        return result;
    }

    public static boolean pendingDetailsDeclared(String text) {
        if (text == null) return false;
        for (String sentence : text.split("(?<=[.!?])\\s+|\\n+"))
            if (PENDING.matcher(sentence).find() && (INSTRUMENT.matcher(sentence).find() || sentence.matches("(?is).*\\b(?:instruments?|sampl(?:e|ing)|participants?|respondents?)\\b.*"))) return true;
        return false;
    }

    /** Details that are neither stated in the document (outside pending sentences) nor present as approved project facts. */
    public static Set<Detail> missingDetails(String documentText, String approvedFacts) {
        String settled = withoutPending(documentText) + " " + Objects.toString(approvedFacts, "");
        var missing = EnumSet.noneOf(Detail.class);
        if (!SAMPLING_METHOD.matcher(settled).find() && !factHas(approvedFacts, "sampling")) missing.add(Detail.SAMPLING_METHOD);
        if (!PARTICIPANTS.matcher(settled).find() && !factHas(approvedFacts, "samplesize|sample size|populationsize|population size|participants")) missing.add(Detail.PARTICIPANT_NUMBER);
        if (!INSTRUMENT.matcher(settled).find() && !factHas(approvedFacts, "instrument|questionnaire|interview guide|data source")) missing.add(Detail.INSTRUMENT);
        return missing;
    }

    private static boolean factHas(String facts, String keys) {
        return facts != null && facts.toLowerCase(Locale.ROOT).matches("(?s).*(?:" + keys + ").*");
    }
}
