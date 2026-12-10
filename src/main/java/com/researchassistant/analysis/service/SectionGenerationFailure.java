package com.researchassistant.analysis.service;

import com.researchassistant.ai.exception.AiGenerationException;
import com.researchassistant.rag.exception.RagCapabilityUnavailableException;
import org.springframework.web.server.ResponseStatusException;

/** Same provider codes as the direct API; batch generation retains successful siblings. */
record SectionGenerationFailure(String code, String message) {
    static SectionGenerationFailure classify(RuntimeException error) {
        if(error instanceof com.researchassistant.common.error.CodedApiException coded)return new SectionGenerationFailure(coded.getCode(),coded.getMessage());
        if(error instanceof AiGenerationException ai) return new SectionGenerationFailure(ai.getCode(),ai.getMessage());
        if(error instanceof RagCapabilityUnavailableException) return new SectionGenerationFailure("AI_PROVIDER_NOT_CONFIGURED","AI service is unavailable or disabled.");
        if(error instanceof com.researchassistant.rag.exception.RagVerificationException)
            return new SectionGenerationFailure("AI_CITATION_VERIFICATION_FAILED","The draft's citations could not be verified safely.");
        if(error instanceof com.researchassistant.analysis.exception.InsufficientProjectEvidenceException)
            return new SectionGenerationFailure("VALIDATION_FAILED",error.getMessage());
        if(error instanceof com.researchassistant.common.exception.ResourceNotFoundException)
            return new SectionGenerationFailure("SECTION_CONTEXT_INVALID","A section or required project context was not found.");
        if(error instanceof com.researchassistant.rag.exception.RagAccessDeniedException)
            return new SectionGenerationFailure("AUTHORIZATION_FAILED","The selected source or context is not accessible.");
        String kind=error.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
        if(kind.contains("budget") || kind.contains("credit"))return new SectionGenerationFailure("AI_BUDGET_EXCEEDED","Generation budget or credits are exhausted.");
        if(kind.contains("ratelimit"))return new SectionGenerationFailure("AI_RATE_LIMITED","Generation is rate limited. Retry later.");
        if(error instanceof ResponseStatusException status) {
            int code=status.getStatusCode().value();
            return new SectionGenerationFailure(code==429?"AI_RATE_LIMITED":code==402?"AI_BUDGET_EXCEEDED":code>=500?"AI_PROVIDER_ERROR":code==403?"AUTHORIZATION_FAILED":"VALIDATION_FAILED",status.getReason());
        }
        if(error instanceof IllegalArgumentException) return new SectionGenerationFailure(
                error.getMessage()!=null && error.getMessage().toLowerCase(java.util.Locale.ROOT).contains("source")?"SOURCE_SELECTION_INVALID":"SECTION_CONTEXT_INVALID", error.getMessage());
        return new SectionGenerationFailure("INTERNAL_SERVER_ERROR","Unable to generate this subsection. Successful previews remain available.");
    }
}
