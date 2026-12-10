package com.researchassistant.common.error;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * Domain failure that carries a stable machine-readable code. Clients must branch on {@link #getCode()}
 * (never on the human-readable message). Handled centrally by {@link GlobalExceptionHandler}.
 */
public class CodedApiException extends RuntimeException {
    public static final String PROJECT_PURGE_EXTERNAL_REFERENCE = "PROJECT_PURGE_EXTERNAL_REFERENCE";
    public static final String PROJECT_PURGE_DEPENDENCY_FAILURE = "PROJECT_PURGE_DEPENDENCY_FAILURE";
    public static final String REFERENCE_IDENTITY_MISMATCH = "REFERENCE_IDENTITY_MISMATCH";
    public static final String DOI_IDENTITY_MISMATCH = "DOI_IDENTITY_MISMATCH";
    public static final String METADATA_RECONCILIATION_CONFLICT = "METADATA_RECONCILIATION_CONFLICT";
    public static final String CITATION_SOURCE_REQUIRED = "CITATION_SOURCE_REQUIRED";
    public static final String TIMELINE_DATA_REQUIRED = "TIMELINE_DATA_REQUIRED";
    public static final String QUALITY_CHECK_INCONCLUSIVE = "QUALITY_CHECK_INCONCLUSIVE";

    private final String code;
    private final HttpStatus status;
    private final Map<String, String> details;

    public CodedApiException(HttpStatus status, String code, String message) {
        this(status, code, message, Map.of(), null);
    }

    public CodedApiException(HttpStatus status, String code, String message, Map<String, String> details, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
        this.details = details == null ? Map.of() : Map.copyOf(details);
    }

    public String getCode() { return code; }
    public HttpStatus getStatus() { return status; }
    public Map<String, String> getDetails() { return details; }
}
