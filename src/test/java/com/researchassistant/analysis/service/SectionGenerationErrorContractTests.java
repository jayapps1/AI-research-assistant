package com.researchassistant.analysis.service;

import com.researchassistant.common.error.GlobalExceptionHandler;
import com.researchassistant.common.web.RequestCorrelationFilter;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SectionGenerationErrorContractTests {
    @RestController static class BoundaryProbe {
        @GetMapping("/preview/conflict") String conflict() { throw new ResponseStatusException(HttpStatus.CONFLICT,"Section changed since preview. Reopen the assistant before saving."); }
        @GetMapping("/preview/hierarchy") String hierarchy() { throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Generated parent content repeats an existing subsection heading."); }
        @GetMapping("/preview/unexpected") String unexpected() { throw new NullPointerException("Unexpected server defect"); }
    }
    @Test void stalePreviewReturns409WithTheRequestIdInsteadOfInternalServerError() throws Exception {
        var mvc=MockMvcBuilders.standaloneSetup(new BoundaryProbe()).setControllerAdvice(new GlobalExceptionHandler()).addFilters(new RequestCorrelationFilter()).build();
        mvc.perform(get("/preview/conflict").header("X-Request-ID","hierarchy-contract-test"))
                .andExpect(status().isConflict()).andExpect(jsonPath("errorCode").value("CONFLICT"))
                .andExpect(jsonPath("requestId").value("hierarchy-contract-test"))
                .andExpect(jsonPath("message").value("Section changed since preview. Reopen the assistant before saving."));
    }
    @Test void invalidGeneratedHierarchyReturns422InsteadOfInternalServerError() throws Exception {
        var mvc=MockMvcBuilders.standaloneSetup(new BoundaryProbe()).setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/preview/hierarchy")).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("errorCode").value("UNPROCESSABLE_CONTENT"));
    }
    @Test void unexpectedExceptionsStillReturn500WithoutExposingTheirInternals() throws Exception {
        var mvc=MockMvcBuilders.standaloneSetup(new BoundaryProbe()).setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(get("/preview/unexpected")).andExpect(status().isInternalServerError()).andExpect(jsonPath("errorCode").value("INTERNAL_SERVER_ERROR"))
                .andExpect(jsonPath("message").value("An unexpected internal error occurred."));
    }
}
