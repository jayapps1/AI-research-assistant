package com.researchassistant.common.error;

import com.researchassistant.common.exception.AuthenticationFailedException;
import com.researchassistant.common.exception.DuplicateResourceException;
import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.analysis.exception.ReportVersionConflictException;
import com.researchassistant.analysis.exception.ReportExportSelectionException;
import com.researchassistant.analysis.dto.AnalysisDtos.ValidationIssue;
import com.researchassistant.analysis.exception.ReportValidationException;
import com.researchassistant.collaboration.exception.ArtifactVersionConflictException;
import com.researchassistant.conversation.exception.ConversationAccessDeniedException;
import com.researchassistant.common.storage.StorageException;
import com.researchassistant.document.exception.DocumentAccessDeniedException;
import com.researchassistant.document.exception.DocumentStorageException;
import com.researchassistant.document.exception.DocumentUploadException;
import com.researchassistant.document.exception.InvalidDocumentOperationException;
import com.researchassistant.document.exception.UnsupportedDocumentTypeException;
import com.researchassistant.project.exception.InvalidProjectOperationException;
import com.researchassistant.project.exception.ProjectAccessDeniedException;
import com.researchassistant.methodology.exception.MethodologyValidationException;
import com.researchassistant.rag.exception.RagAccessDeniedException;
import com.researchassistant.rag.exception.RagCapabilityUnavailableException;
import com.researchassistant.rag.exception.RagVerificationException;
import com.researchassistant.template.exception.TemplateUploadException;
import com.researchassistant.workspace.exception.InvalidWorkspaceOperationException;
import com.researchassistant.workspace.exception.WorkspaceAccessDeniedException;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotWritableException;
import org.springframework.validation.FieldError;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.MDC;

/**
 * Central exception handler for REST API requests.
 *
 * <p>Controllers should generally allow domain and validation
 * exceptions to propagate. This component converts those
 * exceptions into consistent HTTP responses for clients.</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Converts authentication and token refresh failures into
     * HTTP 401 without exposing credential or token internals.
     */
    @ExceptionHandler(CodedApiException.class)
    public ResponseEntity<ApiErrorResponse> handleCodedFailure(CodedApiException exception, HttpServletRequest request) {
        return buildResponse(exception.getStatus(), exception.getCode(), exception.getMessage(),
                request.getRequestURI(), exception.getDetails());
    }

    @ExceptionHandler(AuthenticationFailedException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthenticationFailed(
            AuthenticationFailedException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.UNAUTHORIZED,
                exception.getErrorCode() != null ? exception.getErrorCode() : HttpStatus.UNAUTHORIZED.name(),
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(com.researchassistant.ai.exception.AiDevelopmentBudgetExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleAiDevelopmentBudgetExceeded(
            com.researchassistant.ai.exception.AiDevelopmentBudgetExceededException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.TOO_MANY_REQUESTS,
                "AI_DEVELOPMENT_BUDGET_EXCEEDED",
                exception.getMessage(),
                request.getRequestURI(),
                Map.of(
                        "budgetLimitUsd", String.valueOf(exception.getBudgetLimitUsd() != null ? exception.getBudgetLimitUsd() : java.math.BigDecimal.ZERO),
                        "currentSpendUsd", String.valueOf(exception.getCurrentSpendUsd() != null ? exception.getCurrentSpendUsd() : java.math.BigDecimal.ZERO)
                )
        );
    }

    @ExceptionHandler(com.researchassistant.billing.exception.InvalidPaymentReferenceException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidPaymentReference(
            com.researchassistant.billing.exception.InvalidPaymentReferenceException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                exception.getErrorCode() != null ? exception.getErrorCode() : "INVALID_PAYMENT_REFERENCE",
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    /**
     * Converts duplicate-resource failures into HTTP 409 Conflict.
     */
    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicateResource(
            DuplicateResourceException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.CONFLICT,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }


    /**
     * Converts missing-resource failures into HTTP 404 Not Found.
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleResourceNotFound(
            ResourceNotFoundException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.NOT_FOUND,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }


    @ExceptionHandler(WorkspaceAccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleWorkspaceAccessDenied(
            WorkspaceAccessDeniedException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.FORBIDDEN,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }


    @ExceptionHandler(InvalidWorkspaceOperationException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidWorkspaceOperation(
            InvalidWorkspaceOperationException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.CONFLICT,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }


    @ExceptionHandler(ProjectAccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleProjectAccessDenied(
            ProjectAccessDeniedException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.FORBIDDEN,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }


    @ExceptionHandler(InvalidProjectOperationException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidProjectOperation(
            InvalidProjectOperationException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.CONFLICT,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }


    @ExceptionHandler(DocumentAccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleDocumentAccessDenied(
            DocumentAccessDeniedException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.FORBIDDEN,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }


    @ExceptionHandler(InvalidDocumentOperationException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidDocumentOperation(
            InvalidDocumentOperationException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.CONFLICT,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }


    @ExceptionHandler(UnsupportedDocumentTypeException.class)
    public ResponseEntity<ApiErrorResponse> handleUnsupportedDocumentType(
            UnsupportedDocumentTypeException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }


    @ExceptionHandler(DocumentUploadException.class)
    public ResponseEntity<ApiErrorResponse> handleDocumentUpload(
            DocumentUploadException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.PAYLOAD_TOO_LARGE,
                exception.getErrorCode() != null ? exception.getErrorCode() : HttpStatus.PAYLOAD_TOO_LARGE.name(),
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(TemplateUploadException.class)
    public ResponseEntity<ApiErrorResponse> handleTemplateUpload(
            TemplateUploadException exception,
            HttpServletRequest request
    ) {
        HttpStatus status = switch (exception.getCode()) {
            case "TEMPLATE_FILE_REQUIRED", "TEMPLATE_FILE_TYPE_UNSUPPORTED", "TEMPLATE_UPLOAD_EXPIRED" -> HttpStatus.BAD_REQUEST;
            case "TEMPLATE_FILE_TOO_LARGE" -> HttpStatus.PAYLOAD_TOO_LARGE;
            case "TEMPLATE_ACCESS_DENIED" -> HttpStatus.FORBIDDEN;
            case "TEMPLATE_PARSE_FAILED", "TEMPLATE_ANALYSIS_FAILED", "TEMPLATE_PROCESSING_FAILED" -> HttpStatus.UNPROCESSABLE_ENTITY;
            case "TEMPLATE_STORAGE_FAILED", "TEMPLATE_UPLOAD_FAILED" -> HttpStatus.SERVICE_UNAVAILABLE;
            default -> HttpStatus.BAD_REQUEST;
        };
        if (status.is5xxServerError()) {
            logException(exception.getCode(), exception, request);
        }
        return buildResponse(
                status,
                exception.getCode(),
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(com.researchassistant.template.exception.TemplateFormattingValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleTemplateFormattingValidation(
            com.researchassistant.template.exception.TemplateFormattingValidationException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                com.researchassistant.template.exception.TemplateFormattingValidationException.CODE,
                exception.getMessage(),
                request.getRequestURI(),
                exception.getFieldErrors()
        );
    }

    @ExceptionHandler(com.researchassistant.analysis.exception.InsufficientProjectEvidenceException.class)
    public ResponseEntity<ApiErrorResponse> handleInsufficientProjectEvidence(
            com.researchassistant.analysis.exception.InsufficientProjectEvidenceException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "INSUFFICIENT_PROJECT_EVIDENCE",
                exception.getMessage(),
                request.getRequestURI(),
                exception.getRequiredEvidence() != null
                        ? Map.of("requiredEvidence", exception.getRequiredEvidence(), "sectionTitle", String.valueOf(exception.getSectionTitle()))
                        : Map.of()
        );
    }


    @ExceptionHandler(DocumentStorageException.class)
    public ResponseEntity<ApiErrorResponse> handleDocumentStorage(
            DocumentStorageException exception,
            HttpServletRequest request
    ) {

        return buildResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Document storage failed.",
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(StorageException.class)
    public ResponseEntity<ApiErrorResponse> handleStorage(
            StorageException exception,
            HttpServletRequest request
    ) {
        String code = exception.getErrorCode() == null
                ? "STORAGE_OPERATION_FAILED"
                : exception.getErrorCode();
        HttpStatus status = switch (code) {
            case "STORAGE_OBJECT_NOT_FOUND" -> HttpStatus.NOT_FOUND;
            case "INVALID_STORAGE_KEY" -> HttpStatus.BAD_REQUEST;
            case "GOOGLE_DRIVE_PERMISSION_DENIED" -> HttpStatus.FORBIDDEN;
            case "GOOGLE_DRIVE_AUTHENTICATION_FAILED", "GOOGLE_DRIVE_NOT_CONFIGURED",
                 "GOOGLE_DRIVE_UNAVAILABLE" -> HttpStatus.SERVICE_UNAVAILABLE;
            case "GOOGLE_DRIVE_RATE_LIMITED", "GOOGLE_DRIVE_QUOTA_EXCEEDED" -> HttpStatus.TOO_MANY_REQUESTS;
            case "GOOGLE_DRIVE_TIMEOUT" -> HttpStatus.GATEWAY_TIMEOUT;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
        logException(code, exception, request);
        return buildResponse(
                status,
                code,
                storageMessage(code),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(RagAccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleRagAccessDenied(
            RagAccessDeniedException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.NOT_FOUND,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(ConversationAccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleConversationAccessDenied(
            ConversationAccessDeniedException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.NOT_FOUND,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleHttpMessageNotReadable(
            org.springframework.http.converter.HttpMessageNotReadableException exception,
            HttpServletRequest request
    ) {
        logException("INVALID_REQUEST_PAYLOAD", exception, request);
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "INVALID_REQUEST_PAYLOAD",
                "Invalid request payload or malformed field values.",
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(RagCapabilityUnavailableException.class)
    public ResponseEntity<ApiErrorResponse> handleRagCapabilityUnavailable(
            RagCapabilityUnavailableException exception,
            HttpServletRequest request
    ) {
        logException("AI_PROVIDER_NOT_CONFIGURED", exception, request);
        return buildResponse(
                HttpStatus.SERVICE_UNAVAILABLE,
                "AI_PROVIDER_NOT_CONFIGURED",
                "AI service is currently unavailable or disabled.",
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(com.researchassistant.ai.exception.AiGenerationException.class)
    public ResponseEntity<ApiErrorResponse> handleAiGeneration(
            com.researchassistant.ai.exception.AiGenerationException exception,
            HttpServletRequest request
    ) {
        logException(exception.getCode(), exception, request);
        HttpStatus status = switch (exception.getCode()) {
            case "AI_PROVIDER_NOT_CONFIGURED", "AI_PROVIDER_AUTHENTICATION_FAILED", "AI_PROVIDER_UNAVAILABLE" -> HttpStatus.SERVICE_UNAVAILABLE;
            case "AI_PROVIDER_ACCESS_DENIED" -> HttpStatus.FORBIDDEN;
            case "AI_MODEL_UNAVAILABLE" -> HttpStatus.BAD_GATEWAY;
            case "AI_PROVIDER_RATE_LIMITED", "AI_PROVIDER_QUOTA_EXHAUSTED", "AI_PROVIDER_BILLING_UNAVAILABLE" -> HttpStatus.TOO_MANY_REQUESTS;
            case "AI_PROVIDER_TIMEOUT" -> HttpStatus.GATEWAY_TIMEOUT;
            case "AI_CONTEXT_BUDGET_EXCEEDED", "CONTEXT_TOO_LARGE" -> HttpStatus.UNPROCESSABLE_ENTITY;
            case "AI_PROVIDER_REQUEST_INVALID" -> HttpStatus.BAD_REQUEST;
            case "AI_CREDITS_EXHAUSTED" -> HttpStatus.PAYMENT_REQUIRED;
            case "AI_INSUFFICIENT_EVIDENCE", "AI_CITATION_VERIFICATION_FAILED" -> HttpStatus.UNPROCESSABLE_ENTITY;
            case "AI_RESPONSE_INVALID" -> HttpStatus.BAD_GATEWAY;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
        return buildResponse(
                status,
                exception.getCode(),
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(com.researchassistant.ai.exception.AiRateLimitExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleAiRateLimitExceeded(
            com.researchassistant.ai.exception.AiRateLimitExceededException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.TOO_MANY_REQUESTS,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(com.researchassistant.ai.exception.AiPolicyViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleAiPolicyViolation(
            com.researchassistant.ai.exception.AiPolicyViolationException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.FORBIDDEN,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(RagVerificationException.class)
    public ResponseEntity<ApiErrorResponse> handleRagVerification(
            RagVerificationException exception,
            HttpServletRequest request
    ) {
        logException("AI_CITATION_VERIFICATION_FAILED", exception, request);
        return buildResponse(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "AI_CITATION_VERIFICATION_FAILED",
                "AI generated a response, but the citations could not be verified safely. Your AI credits were restored.",
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(ReportValidationException.class)
    public ResponseEntity<ReportValidationErrorResponse> handleReportValidation(
            ReportValidationException exception,
            HttpServletRequest request
    ) {
        return ResponseEntity
                .status(HttpStatus.UNPROCESSABLE_ENTITY)
                .body(new ReportValidationErrorResponse(
                        "about:blank",
                        "Unprocessable Entity",
                        OffsetDateTime.now(),
                        MDC.get("requestId"),
                        HttpStatus.UNPROCESSABLE_ENTITY.value(),
                        "REPORT_VALIDATION_FAILED",
                        exception.getMessage(),
                        request.getRequestURI(),
                        exception.getValidation().errors(),
                        exception.getValidation().warnings(),
                        exception.getValidation().information()
                ));
    }

    @ExceptionHandler(MethodologyValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodologyValidation(
            MethodologyValidationException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.CONFLICT,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(ArtifactVersionConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleArtifactVersionConflict(
            ArtifactVersionConflictException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.CONFLICT,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of(
                        "artifactId", exception.artifactId().toString(),
                        "expectedVersion", String.valueOf(exception.expectedVersion()),
                        "currentVersion", String.valueOf(exception.currentVersion())
                )
        );
    }

    @ExceptionHandler(ReportVersionConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleReportVersionConflict(
            ReportVersionConflictException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.CONFLICT,
                exception.getCode(),
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(ReportExportSelectionException.class)
    public ResponseEntity<ApiErrorResponse> handleReportExportSelection(
            ReportExportSelectionException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                exception.getCode(),
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalArgument(
            IllegalArgumentException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler(com.researchassistant.usage.QuotaExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleQuotaExceeded(
            com.researchassistant.usage.QuotaExceededException exception,
            HttpServletRequest request
    ) {
        Map<String, String> details = new java.util.LinkedHashMap<>();
        details.put("feature", exception.feature().name());
        details.put("limit", String.valueOf(exception.limit()));
        details.put("used", String.valueOf(exception.used()));
        details.put("remaining", String.valueOf(exception.remaining()));
        details.put("scope", exception.scope().name());
        details.put("requestedQuantity", String.valueOf(exception.requestedQuantity()));
        if (exception.resetAt() != null) details.put("resetAt", exception.resetAt().toString());
        return buildResponse(HttpStatus.TOO_MANY_REQUESTS, "QUOTA_EXCEEDED", exception.getMessage(),
                request.getRequestURI(), details);
    }

    @ExceptionHandler(com.researchassistant.billing.aicredit.exception.AiCreditsExhaustedException.class)
    public ResponseEntity<ApiErrorResponse> handleAiCreditsExhausted(
            com.researchassistant.billing.aicredit.exception.AiCreditsExhaustedException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.PAYMENT_REQUIRED,
                "AI_CREDITS_INSUFFICIENT",
                "You do not have enough AI credits for this request.",
                request.getRequestURI(),
                Map.of(
                        "workspaceId", exception.getWorkspaceId() != null ? exception.getWorkspaceId().toString() : "",
                        "includedRemaining", exception.getIncludedRemaining().toPlainString(),
                        "promotionalRemaining", exception.getPromotionalRemaining().toPlainString(),
                        "purchasedRemaining", exception.getPurchasedRemaining().toPlainString(),
                        "totalAvailable", exception.getTotalAvailable().toPlainString(),
                        "availableCredits", exception.getTotalAvailable().toPlainString(),
                        "estimatedRequiredCredits", exception.getEstimatedRequiredCredits().toPlainString(),
                        "providerCalled", "false",
                        "canPurchaseCredits", String.valueOf(exception.isCanPurchaseCredits())
                )
        );
    }

    @ExceptionHandler(com.researchassistant.subscription.FeatureNotEntitledException.class)
    public ResponseEntity<ApiErrorResponse> handleFeatureNotEntitled(
            com.researchassistant.subscription.FeatureNotEntitledException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.FORBIDDEN,
                "Feature is not enabled for the current subscription.",
                request.getRequestURI(),
                Map.of("feature", exception.feature().name())
        );
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalState(
            IllegalStateException exception,
            HttpServletRequest request
    ) {
        String msg = exception.getMessage() != null ? exception.getMessage() : "";
        if (msg.toLowerCase().contains("paystack") && (msg.toLowerCase().contains("secret key") || msg.toLowerCase().contains("not configured") || msg.toLowerCase().contains("disabled"))) {
            logException("PAYMENT_PROVIDER_NOT_CONFIGURED", exception, request);
            return buildResponse(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "PAYMENT_PROVIDER_NOT_CONFIGURED",
                    "Paystack payment gateway is not configured for this environment.",
                    request.getRequestURI(),
                    Map.of()
            );
        }
        if (msg.toLowerCase().contains("openai") && (msg.toLowerCase().contains("disabled") || msg.toLowerCase().contains("unavailable"))) {
            logException("AI_PROVIDER_NOT_CONFIGURED", exception, request);
            return buildResponse(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "AI_PROVIDER_NOT_CONFIGURED",
                    "AI service is currently unavailable or disabled.",
                    request.getRequestURI(),
                    Map.of()
            );
        }
        logException("ILLEGAL_STATE", exception, request);
        return buildResponse(
                HttpStatus.CONFLICT,
                "ILLEGAL_STATE",
                exception.getMessage(),
                request.getRequestURI(),
                Map.of()
        );
    }

    @ExceptionHandler({HttpMessageNotWritableException.class, AsyncRequestNotUsableException.class})
    public ResponseEntity<ApiErrorResponse> handleResponseWriteFailure(
            Exception exception,
            HttpServletRequest request
    ) {
        if (isClientDisconnect(exception)) {
            log.debug("Client disconnected while writing response [uri={}]: {}", request.getRequestURI(), exception.getMessage());
            return null;
        }
        logException("RESPONSE_WRITE_FAILED", exception, request);
        return buildResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "RESPONSE_WRITE_FAILED",
                "The response could not be written.",
                request.getRequestURI(),
                Map.of()
        );
    }


    @ExceptionHandler(com.researchassistant.identity.exception.InvalidPhoneNumberException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidPhoneNumber(
            com.researchassistant.identity.exception.InvalidPhoneNumberException exception,
            HttpServletRequest request
    ) {
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Request validation failed.",
                request.getRequestURI(),
                Map.of("phoneNumber", exception.getMessage())
        );
    }

    /**
     * Handles request-body validation failures.
     *
     * <p>Every invalid field is returned using a predictable
     * field-to-message structure so web and Android clients can
     * display validation feedback directly beside form inputs.</p>
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidationErrors(
            MethodArgumentNotValidException exception,
            HttpServletRequest request
    ) {

        Map<String, String> errors = new LinkedHashMap<>();

        exception
                .getBindingResult()
                .getFieldErrors()
                .forEach(error -> errors.put(
                        error.getField(),
                        error.getDefaultMessage()
                ));

        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "Request validation failed.",
                request.getRequestURI(),
                errors
        );
    }


    /**
     * Fallback handler for unhandled runtime exceptions.
     */
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<ApiErrorResponse> handleResponseStatus(org.springframework.web.server.ResponseStatusException exception, HttpServletRequest request) {
        HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
        if (status == null) status = HttpStatus.INTERNAL_SERVER_ERROR;
        log.warn("API request rejected [code={}, correlationId={}, uri={}]", status.name(), MDC.get("requestId"), request.getRequestURI());
        return buildResponse(status, status.name(), exception.getReason() == null ? status.getReasonPhrase() : exception.getReason(), request.getRequestURI(), Map.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleGeneralException(
            Exception exception,
            HttpServletRequest request
    ) {
        if (isClientDisconnect(exception)) {
            log.debug("Client disconnected before the response completed [uri={}]: {}", request.getRequestURI(), exception.getMessage());
            return null;
        }
        logException("INTERNAL_SERVER_ERROR", exception, request);
        return buildResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_SERVER_ERROR",
                "An unexpected internal error occurred.",
                request.getRequestURI(),
                Map.of()
        );
    }

    private void logException(String code, Throwable t, HttpServletRequest request) {
        String correlationId = MDC.get("requestId");
        log.error(
                "API Error [code={}, correlationId={}, uri={}]: {}",
                code, correlationId, request.getRequestURI(), t.getMessage(), t
        );
    }

    private boolean isClientDisconnect(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            String className = current.getClass().getName();
            String message = current.getMessage() == null ? "" : current.getMessage().toLowerCase();
            if (className.endsWith("ClientAbortException")
                    || current instanceof AsyncRequestNotUsableException
                    || (current instanceof IOException && (
                            message.contains("broken pipe")
                                    || message.contains("connection reset")
                                    || message.contains("connection was aborted")
                                    || message.contains("forcibly closed")
                    ))) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private String storageMessage(String code) {
        return switch (code) {
            case "STORAGE_OBJECT_NOT_FOUND" -> "Stored file was not found.";
            case "INVALID_STORAGE_KEY" -> "Invalid storage key.";
            case "GOOGLE_DRIVE_PERMISSION_DENIED" -> "Storage provider permission was denied.";
            case "GOOGLE_DRIVE_AUTHENTICATION_FAILED" -> "Storage provider authentication failed.";
            case "GOOGLE_DRIVE_NOT_CONFIGURED" -> "Storage provider is not configured.";
            case "GOOGLE_DRIVE_RATE_LIMITED" -> "Storage provider is rate limited. Try again shortly.";
            case "GOOGLE_DRIVE_QUOTA_EXCEEDED" -> "Storage provider quota is exhausted.";
            case "GOOGLE_DRIVE_TIMEOUT" -> "Storage provider timed out. Try again.";
            default -> "Storage operation failed.";
        };
    }


    /**
     * Builds the standard API error response with custom error code.
     */
    private ResponseEntity<ApiErrorResponse> buildResponse(
            HttpStatus status,
            String errorCode,
            String message,
            String path,
            Map<String, String> validationErrors
    ) {

        ApiErrorResponse body = new ApiErrorResponse(
                "about:blank",
                status.getReasonPhrase(),
                OffsetDateTime.now(),
                MDC.get("requestId"),
                status.value(),
                status.getReasonPhrase(),
                errorCode != null ? errorCode : status.name(),
                message,
                message,
                path,
                path,
                validationErrors
        );

        return ResponseEntity
                .status(status)
                .body(body);
    }

    /**
     * Builds the standard API error response.
     */
    private ResponseEntity<ApiErrorResponse> buildResponse(
            HttpStatus status,
            String message,
            String path,
            Map<String, String> validationErrors
    ) {
        return buildResponse(status, status.name(), message, path, validationErrors);
    }

    public record ReportValidationErrorResponse(
            String type,
            String title,
            OffsetDateTime timestamp,
            String requestId,
            int status,
            String errorCode,
            String message,
            String path,
            List<ValidationIssue> issues,
            List<ValidationIssue> warnings,
            List<ValidationIssue> information
    ) {}
}
