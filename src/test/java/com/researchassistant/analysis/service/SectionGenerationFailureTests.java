package com.researchassistant.analysis.service;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;

class SectionGenerationFailureTests {
    @Test void batchFailuresRetainUsefulCodesAndNeverExposeUnexpectedInternalMessages() {
        assertThat(SectionGenerationFailure.classify(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Provider unavailable")).code()).isEqualTo("AI_PROVIDER_ERROR");
        assertThat(SectionGenerationFailure.classify(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Retry later")).code()).isEqualTo("AI_RATE_LIMITED");
        assertThat(SectionGenerationFailure.classify(new IllegalArgumentException("Select at least one source")).code()).isEqualTo("SOURCE_SELECTION_INVALID");
        assertThat(SectionGenerationFailure.classify(new IllegalArgumentException("Invalid section context")).code()).isEqualTo("SECTION_CONTEXT_INVALID");
        var unexpected=SectionGenerationFailure.classify(new IllegalStateException("sensitive database diagnostic"));
        assertThat(unexpected.code()).isEqualTo("INTERNAL_SERVER_ERROR");
        assertThat(unexpected.message()).doesNotContain("database diagnostic");
    }
}
