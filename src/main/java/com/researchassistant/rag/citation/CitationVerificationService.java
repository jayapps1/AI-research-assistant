package com.researchassistant.rag.citation;

import com.researchassistant.rag.entity.RagQueryEvidence;
import com.researchassistant.rag.generation.GeneratedAnswerDraft;
import com.researchassistant.rag.generation.GeneratedCitation;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class CitationVerificationService {

    private static final Pattern DOC_REFERENCE =
            Pattern.compile("\\bDOC-\\d{3,}\\b");
    private final CitationMarkerParser markerParser;

    public CitationVerificationService() {
        this(new CitationMarkerParser());
    }

    public CitationVerificationService(CitationMarkerParser markerParser) {
        this.markerParser = markerParser;
    }

    public CitationVerificationResult verify(
            GeneratedAnswerDraft draft,
            List<RagQueryEvidence> evidence
    ) {
        return verify(draft, evidence, true);
    }

    public CitationVerificationResult verify(GeneratedAnswerDraft draft, List<RagQueryEvidence> evidence, boolean requireCitation) {
        List<String> errors = new ArrayList<>();
        String prose = draft.answerText() == null ? "" : draft.answerText();
        if (Pattern.compile("\\[\\d+(?:\\s*[,;-]\\s*\\d+)*]").matcher(prose).find()
                || Pattern.compile("\\([\\p{L}][^()\\n]{1,100},\\s*(?:19|20)\\d{2}[a-z]?\\)").matcher(prose).find())
            errors.add("Use supplied evidence bindings rather than AI-authored citation formatting.");
        Map<Integer, RagQueryEvidence> byOrdinal = evidence.stream()
                .collect(Collectors.toMap(
                        RagQueryEvidence::getEvidenceOrdinal,
                        Function.identity()
                ));
        CitationMarkerParser.ParsedCitationMarkers parsedMarkers =
                markerParser.parse(draft.answerText());
        Set<Integer> citedOrdinals = new LinkedHashSet<>(parsedMarkers.evidenceOrdinals());
        for (GeneratedCitation citation : draft.citations()) {
            citedOrdinals.add(citation.evidenceOrdinal());
        }

        List<Integer> missingOrdinals = citedOrdinals.stream()
                .filter(ordinal -> !byOrdinal.containsKey(ordinal))
                .toList();
        List<String> invalidMarkers = missingOrdinals.stream()
                .map(ordinal -> "[E" + ordinal + "]")
                .distinct()
                .toList();
        if (!missingOrdinals.isEmpty()) {
            errors.add("Citation references evidence that was not supplied.");
        }
        for (GeneratedCitation citation : draft.citations()) {
            if (citation.evidenceOrdinal() <= 0) {
                errors.add("Citation references an invalid evidence identifier.");
            }
        }
        if (requireCitation && citedOrdinals.isEmpty()) {
            errors.add("Generated answer did not cite any supplied evidence.");
        }
        Matcher matcher = DOC_REFERENCE.matcher(draft.answerText() == null ? "" : draft.answerText());
        while (matcher.find()) {
            String code = matcher.group();
            boolean present = evidence.stream()
                    .anyMatch(item -> item.getDocumentCode().equals(code));
            if (!present) {
                errors.add("Answer contains a fabricated document reference.");
                break;
            }
        }
        if (draft.answerText() == null || draft.answerText().isBlank()) {
            errors.add("Generated answer is empty.");
        }
        List<Integer> verifiedOrdinals = citedOrdinals.stream()
                .filter(byOrdinal::containsKey)
                .toList();
        for(int ordinal:verifiedOrdinals){String claim=ClaimEvidenceTrace.claims(draft,ordinal);var item=byOrdinal.get(ordinal);var support=ClaimSupportValidator.assess(claim,item.getTextSnapshot());if(support.status()==ClaimSupportValidator.Status.UNSUPPORTED&&!claim.matches("(?is).*\\b(?:proposed|planned|this project will)\\b.*")&&(support.reason().contains("quantitative")||support.reason().contains("context/location")))errors.add("Claim support failed for [E"+ordinal+"]: "+support.reason());}
        return new CitationVerificationResult(
                errors.isEmpty(),
                errors,
                verifiedOrdinals,
                parsedMarkers.markers(),
                invalidMarkers,
                missingOrdinals
        );
    }
}
