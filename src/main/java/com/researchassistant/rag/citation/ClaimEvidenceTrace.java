package com.researchassistant.rag.citation;

import com.researchassistant.rag.generation.GeneratedAnswerDraft;
import java.util.*;
import java.util.regex.Pattern;

/** Claim snapshots come from the actual answer, not invented provenance labels. */
public final class ClaimEvidenceTrace {
    private ClaimEvidenceTrace() {}
    public static String claims(GeneratedAnswerDraft draft, int ordinal) {
        String body = Objects.toString(draft.answerText(), "");
        Pattern marker = Pattern.compile("(?i)\\[E" + ordinal + "]|(?<![\\w])E" + ordinal + "(?!\\d)");
        Set<String> claims = new LinkedHashSet<>();
        // Keep cited paragraph boundaries: abbreviations and decimal values are not sentence ends.
        for (String paragraph : body.split("\\R\\s*\\R")) {
            if (marker.matcher(paragraph).find()) claims.add(paragraph.trim());
        }
        for (var citation : draft.citations()) {
            if (citation.evidenceOrdinal() == ordinal && citation.claimText() != null
                    && !citation.claimText().isBlank() && body.contains(citation.claimText())) claims.add(citation.claimText().trim());
        }
        return String.join("\n\n", claims);
    }
}
