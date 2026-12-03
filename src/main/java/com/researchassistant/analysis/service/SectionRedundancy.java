package com.researchassistant.analysis.service;
import java.util.*;
/** Conservative deterministic sentence overlap: continuity and short phrases do not trigger rejection. */
public final class SectionRedundancy {
    private SectionRedundancy() {}
    static Set<String> sentences(String text) {
        if (text == null) return Set.of();
        Set<String> result = new HashSet<>();
        for (String sentence : text.replaceAll("\\[\\[citation:[^]]+]]|\\[[^]]+]", "").toLowerCase(Locale.ROOT).split("[.!?]\\s+|\\n+")) {
            String normalized = sentence.replaceAll("[^\\p{L}\\p{N} ]", " ").replaceAll("\\s+", " ").trim();
            if (normalized.split(" ").length >= 12) result.add(normalized);
        }
        return result;
    }
    public static boolean substantialOverlap(String draft, String approved) {
        Set<String> proposed = sentences(draft), established = sentences(approved);
        if (proposed.size() < 3) return false;
        long shared = proposed.stream().filter(sentence -> established.stream().anyMatch(previous -> sameClaim(sentence, previous))).count();
        return shared >= 3 && shared >= proposed.size() * 0.5;
    }
    private static boolean sameClaim(String sentence, String previous) {
        if (sentence.equals(previous)) return true;
        Set<String> words = new HashSet<>(Arrays.asList(sentence.split(" ")));
        Set<String> oldWords = new HashSet<>(Arrays.asList(previous.split(" ")));
        // Similar wording cannot override changed measurements, negation, or implementation status.
        Set<String> facts = factTerms(words), oldFacts = factTerms(oldWords);
        if (!facts.equals(oldFacts)) return false;
        Set<String> shared = new HashSet<>(words); shared.retainAll(oldWords);
        Set<String> union = new HashSet<>(words); union.addAll(oldWords);
        return !union.isEmpty() && shared.size() >= union.size() * 0.94;
    }

    private static Set<String> factTerms(Set<String> words) {
        Set<String> terms = new HashSet<>();
        for (String word : words) {
            if (word.matches(".*\\d.*") || Set.of("no", "not", "never", "without", "planned", "implemented", "verified", "unknown").contains(word)) terms.add(word);
        }
        return terms;
    }
}
