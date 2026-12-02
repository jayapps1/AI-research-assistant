package com.researchassistant.template.exception;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reviewer-supplied template formatting that is impossible or unsupported. Carries per-field messages. */
public class TemplateFormattingValidationException extends RuntimeException {

    public static final String CODE = "TEMPLATE_FORMATTING_INVALID";

    private final Map<String, String> fieldErrors;

    public TemplateFormattingValidationException(Map<String, String> fieldErrors) {
        super("Template formatting rules are invalid: " + String.join("; ", fieldErrors.values()));
        this.fieldErrors = Collections.unmodifiableMap(new LinkedHashMap<>(fieldErrors));
    }

    public Map<String, String> getFieldErrors() {
        return fieldErrors;
    }
}
