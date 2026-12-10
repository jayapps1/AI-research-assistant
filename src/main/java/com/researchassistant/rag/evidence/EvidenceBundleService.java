package com.researchassistant.rag.evidence;

import com.researchassistant.rag.config.RagProperties;
import com.researchassistant.rag.scope.RetrievalScope;
import com.researchassistant.rag.service.RagContextBudgetService;
import com.researchassistant.ai.config.AiProperties;
import com.researchassistant.retrieval.dto.EvidenceCandidate;
import com.researchassistant.retrieval.dto.RetrievalSearchResponse;

import org.springframework.stereotype.Service;

import com.researchassistant.document.chunk.ChunkHygieneService;
import com.researchassistant.document.entity.ChunkSemanticType;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class EvidenceBundleService {

    private final RagProperties properties;
    private final AiProperties aiProperties;
    private final RagContextBudgetService contextBudgetService;
    private final ChunkHygieneService chunkHygieneService;

    public EvidenceBundleService(
            RagProperties properties,
            AiProperties aiProperties,
            RagContextBudgetService contextBudgetService,
            ChunkHygieneService chunkHygieneService
    ) {
        this.properties = properties;
        this.aiProperties = aiProperties;
        this.contextBudgetService = contextBudgetService;
        this.chunkHygieneService = chunkHygieneService;
    }

    public EvidenceBundle build(
            String query,
            RetrievalScope scope,
            RetrievalSearchResponse retrieval,
            int requestedLimit,
            String embeddingModel,
            String rerankerName
    ) {
        boolean perSourceLiteraturePass = rerankerName != null && rerankerName.toLowerCase(java.util.Locale.ROOT).contains("persource");
        boolean isBibliographyQuery = query != null && (query.toLowerCase(java.util.Locale.ROOT).contains("references") || query.toLowerCase(java.util.Locale.ROOT).contains("bibliography"));
        int configuredMax = properties.evidence().maxItems();
        int effectiveMax = perSourceLiteraturePass
                ? Math.max(configuredMax, Math.min(Math.max(requestedLimit, configuredMax), 60))
                : configuredMax;
        int itemLimit = requestedLimit <= 0
                ? configuredMax
                : Math.min(requestedLimit, effectiveMax);
        RagContextBudgetService.Budget budget = contextBudgetService.calculate(
                aiProperties.generation().model(),
                query,
                null,
                null
        );
        int totalRemainingTokens = budget.maxEvidenceTokens();
        int totalRemaining = properties.evidence().maxTotalCharacters();
        List<EvidenceItem> items = new ArrayList<>();
        Set<UUID> seenChunks = new LinkedHashSet<>();
        int selectedEvidenceTokens = 0;
        List<EvidenceCandidate> diversified = diversifiedCandidates(retrieval.candidates(), itemLimit);
        for (EvidenceCandidate candidate : diversified) {
            if (items.size() >= itemLimit || totalRemaining <= 0 || totalRemainingTokens <= 0) {
                break;
            }
            if (!seenChunks.add(candidate.chunkId())) {
                continue;
            }

            // Chunk Hygiene: classify chunk semantics and exclude non-substantive chunks (footers, headers, metadata, references)
            ChunkSemanticType semanticType = chunkHygieneService.classify(candidate.text(), candidate.pageNumber(), candidate.chunkNumber());
            if (!isBibliographyQuery && !chunkHygieneService.isSubstantiveEvidence(semanticType)) {
                continue;
            }

            // Sanitize text by stripping running headers, "Available online...", DOIs, ISSNs, and copyright notices
            String sanitizedRaw = chunkHygieneService.sanitizeEvidenceText(candidate.text());
            String text = trim(sanitizedRaw, Math.min(
                    properties.evidence().maxItemCharacters(),
                    totalRemaining
            ));
            if (text.isBlank()) {
                continue;
            }
            int evidenceTokens = contextBudgetService.estimateEvidenceTokens(text);
            if (evidenceTokens > totalRemainingTokens) {
                text = trimToTokenBudget(text, totalRemainingTokens);
                evidenceTokens = contextBudgetService.estimateEvidenceTokens(text);
            }
            if (text.isBlank() || evidenceTokens > totalRemainingTokens) {
                continue;
            }
            int ordinal = items.size() + 1;
            String cleanDocTitle = cleanDocumentTitle(candidate.documentTitle());
            items.add(new EvidenceItem(
                    UUID.randomUUID(),
                    ordinal,
                    candidate.chunkId(),
                    candidate.workspaceId(),
                    candidate.projectId(),
                    candidate.documentId(),
                    candidate.documentCode(),
                    cleanDocTitle,
                    candidate.documentVersionId(),
                    candidate.versionNumber(),
                    candidate.pageNumber(),
                    candidate.chunkNumber(),
                    text,
                    candidate.lexicalScore(),
                    candidate.semanticScore(),
                    candidate.fusedScore(),
                    candidate.rerankScore(),
                    ordinal
            ));
            totalRemaining -= text.length();
            totalRemainingTokens -= evidenceTokens;
            selectedEvidenceTokens += evidenceTokens;
        }
        int truncatedEvidenceCount = Math.max(0, retrieval.candidates().size() - items.size());
        return new EvidenceBundle(
                query,
                scope,
                items,
                retrieval.lexicalUsed() ? retrieval.candidates().size() : 0,
                retrieval.semanticUsed() ? retrieval.candidates().size() : 0,
                retrieval.candidates().size(),
                items.size(),
                budget.maxEvidenceTokens(),
                selectedEvidenceTokens,
                truncatedEvidenceCount,
                retrieval.semanticUsed() ? "HYBRID" : "LEXICAL",
                embeddingModel,
                rerankerName,
                OffsetDateTime.now()
        );
    }

    public boolean insufficient(EvidenceBundle bundle) {
        return bundle.items().size() < Math.max(1, properties.evidence().minimumItems());
    }

    private String trim(String value, int max) {
        if (value == null) {
            return "";
        }
        String normalized = value.trim();
        if (normalized.length() <= max) {
            return normalized;
        }
        return normalized.substring(0, max);
    }

    static List<EvidenceCandidate> diversifiedCandidates(List<EvidenceCandidate> candidates, int itemLimit) {
        if (candidates == null || candidates.size() <= 1 || itemLimit <= 1) {
            return candidates == null ? List.of() : candidates;
        }
        Map<UUID, EvidenceCandidate> bestByDocument = new LinkedHashMap<>();
        for (EvidenceCandidate candidate : candidates) {
            bestByDocument.putIfAbsent(candidate.documentId(), candidate);
        }
        if (bestByDocument.size() <= 1) {
            return candidates;
        }
        List<UUID> documents = bestByDocument.values().stream()
                .sorted(Comparator.comparing(EvidenceCandidate::fusedScore, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(EvidenceCandidate::documentId).toList();
        Map<UUID, java.util.ArrayDeque<EvidenceCandidate>> queues = new LinkedHashMap<>();
        Set<UUID> used = new LinkedHashSet<>();
        for (EvidenceCandidate candidate : candidates) {
            if (used.add(candidate.chunkId())) queues.computeIfAbsent(candidate.documentId(), ignored -> new java.util.ArrayDeque<>()).add(candidate);
        }
        // Round-robin only the already authorized/relevant candidates. Preserve ranking within
        // each source while preventing a highly similar paper from consuming the whole budget.
        List<EvidenceCandidate> result = new ArrayList<>();
        while (queues.values().stream().anyMatch(queue -> !queue.isEmpty())) {
            for (UUID document : documents) {
                var queue = queues.get(document);
                if (queue != null && !queue.isEmpty()) result.add(queue.removeFirst());
            }
        }
        return result;
    }

    private String trimToTokenBudget(String text, int tokenBudget) {
        if (text == null || tokenBudget <= 0) {
            return "";
        }
        int maxChars = Math.max(0, tokenBudget * 4);
        return trim(text, Math.min(text.length(), maxChars));
    }

    public String cleanDocumentTitle(String docTitle) {
        return com.researchassistant.document.util.DocumentTitleNormalizer.normalizeDisplayTitle(docTitle);
    }
}
