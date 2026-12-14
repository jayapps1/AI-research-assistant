package com.researchassistant.billing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.billing.dto.BillingDtos;
import com.researchassistant.billing.dto.BillingDtos.InitializePaymentRequest;
import com.researchassistant.billing.dto.BillingDtos.InitializePaymentResponse;
import com.researchassistant.billing.dto.BillingDtos.PaymentAttemptDetailResponse;
import com.researchassistant.billing.dto.BillingDtos.PaymentAttemptInitializationResponse;
import com.researchassistant.billing.dto.BillingDtos.PaymentIntentResponse;
import com.researchassistant.billing.dto.BillingDtos.PaymentTransactionResponse;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import com.researchassistant.subscription.WorkspaceSubscription;
import com.researchassistant.workspace.service.WorkspaceAuthorizationService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
public class BillingController {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(BillingController.class);
    private final AuthenticatedUserResolver userResolver;
    private final WorkspaceAuthorizationService workspaceAuthorizationService;
    private final BillingService billingService;
    private final com.researchassistant.subscription.SubscriptionChangeService changeService;
    private final PaystackWebhookVerifier webhookVerifier;
    private final ObjectMapper objectMapper;
    private final com.researchassistant.subscription.ComplimentaryAccessGrantRepository complimentaryAccessGrantRepository;
    @org.springframework.beans.factory.annotation.Value("${app.api.frontend-url:}")
    private String frontendUrl;
    @org.springframework.beans.factory.annotation.Autowired private BillingDashboardService dashboardService;

    public BillingController(AuthenticatedUserResolver userResolver, WorkspaceAuthorizationService workspaceAuthorizationService,
                             BillingService billingService,
                             com.researchassistant.subscription.SubscriptionChangeService changeService,
                             PaystackWebhookVerifier webhookVerifier, ObjectMapper objectMapper,
                             com.researchassistant.subscription.ComplimentaryAccessGrantRepository complimentaryAccessGrantRepository) {
        this.userResolver = userResolver;
        this.workspaceAuthorizationService = workspaceAuthorizationService;
        this.billingService = billingService;
        this.changeService = changeService;
        this.webhookVerifier = webhookVerifier;
        this.objectMapper = objectMapper;
        this.complimentaryAccessGrantRepository = complimentaryAccessGrantRepository;
    }

    @PostMapping("/api/v1/workspaces/{workspaceId}/billing/initialize")
    public InitializePaymentResponse initialize(@PathVariable UUID workspaceId,
                                                @Valid @RequestBody InitializePaymentRequest request,
                                                @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
                                                Authentication authentication) {
        User user = userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireAdminOrOwner(workspaceId, user);
        PaymentAttemptInitializationResponse response = billingService.initializeIntent(workspaceId, user, request.planCode(), request.billingInterval(), idempotencyKey,request.promotionCode());
        return new InitializePaymentResponse(response.paymentIntentId(), response.reference(), response.authorizationUrl(), null);
    }

    @PostMapping("/api/v1/billing/payment-intents/{paymentIntentId}/retry")
    public PaymentAttemptInitializationResponse retry(@PathVariable UUID paymentIntentId,
                                                     @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
                                                     Authentication authentication) {
        User user = userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireAdminOrOwner(billingService.intentWorkspace(paymentIntentId), user);
        return billingService.retry(paymentIntentId, user, idempotencyKey);
    }

    @GetMapping("/api/v1/billing/payment-intents/{paymentIntentId}")
    public PaymentIntentResponse paymentIntent(@PathVariable UUID paymentIntentId, Authentication authentication) {
        User user = userResolver.requireActiveUser(authentication);
        // Resolve only the tenant ID before authorization; financial details are read afterwards.
        workspaceAuthorizationService.requireActiveMembership(billingService.intentWorkspace(paymentIntentId), user);
        return billingService.getIntent(paymentIntentId);
    }

    @PostMapping("/api/v1/billing/payment-attempts/{attemptId}/verify")
    public Map<String, Object> verifyAttempt(@PathVariable UUID attemptId, Authentication authentication) {
        User user = userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireAdminOrOwner(billingService.attemptWorkspace(attemptId), user);
        billingService.verifyAttempt(attemptId, user.getId());
        PaymentAttemptDetailResponse detail = billingService.getAttemptDetail(attemptId);
        return Map.of(
                "paymentAttemptId", detail.paymentAttemptId(),
                "paymentIntentId", detail.paymentIntentId(),
                "status", detail.status().name(),
                "planCode", detail.planCode() == null ? "" : detail.planCode()
        );
    }

    @GetMapping("/api/v1/workspaces/{workspaceId}/billing/transactions")
    public Page<PaymentTransactionResponse> transactions(@PathVariable UUID workspaceId, Pageable pageable, Authentication authentication) {
        User user = userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireAdminOrOwner(workspaceId, user);
        return billingService.transactions(workspaceId, pageable).map(this::toResponse);
    }

    @GetMapping("/api/v1/workspaces/{workspaceId}/billing/subscription")
    public Map<String, Object> subscription(@PathVariable UUID workspaceId, Authentication authentication) {
        User user = userResolver.requireActiveUser(authentication);
        var membership = workspaceAuthorizationService.requireActiveMembership(workspaceId, user);
        var response = changeService.lifecycleStatus(workspaceId);
        // A UI permission flag is a convenience only; every mutation still enforces server authorization.
        response.put("canManageBilling",membership.getRole()==com.researchassistant.workspace.entity.WorkspaceRole.OWNER
                || membership.getRole()==com.researchassistant.workspace.entity.WorkspaceRole.ADMIN);
        return response;
    }

    @GetMapping("/api/v1/workspaces/{workspaceId}/billing/payments")
    public Page<Map<String,Object>> payments(@PathVariable UUID workspaceId, Pageable pageable, Authentication authentication) {
        User user=userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireAdminOrOwner(workspaceId,user);
        return dashboardService.payments(workspaceId,pageable);
    }

    @PostMapping("/api/v1/billing/transactions/{transactionId}/verify")
    public PaymentTransactionResponse verify(@PathVariable UUID transactionId, Authentication authentication) {
        User user = userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireAdminOrOwner(billingService.transactionWorkspace(transactionId), user);
        PaymentTransaction transaction = billingService.verify(transactionId, user);
        workspaceAuthorizationService.requireAdminOrOwner(transaction.getWorkspace().getId(), user);
        return toResponse(transaction);
    }

    @GetMapping("/api/v1/billing/payment-attempts/by-reference/{reference}")
    public BillingDtos.PaymentAttemptDetailResponse getAttemptByReference(@PathVariable String reference, Authentication authentication) {
        User user = userResolver.requireActiveUser(authentication);
        if (reference == null || reference.isBlank()) {
            throw new com.researchassistant.billing.exception.InvalidPaymentReferenceException("REFERENCE_MISSING", "Payment reference is required.");
        }
        String trimmed = reference.trim();
        if (trimmed.contains(",")) {
            throw new com.researchassistant.billing.exception.InvalidPaymentReferenceException("INVALID_PAYMENT_REFERENCE", "Invalid payment reference format: multiple or comma-separated references are not allowed.");
        }
        workspaceAuthorizationService.requireAdminOrOwner(billingService.attemptWorkspaceByReference(trimmed), user);
        BillingDtos.PaymentAttemptDetailResponse detail = billingService.getOrVerifyAttemptByReference(trimmed, user.getId());
        workspaceAuthorizationService.requireActiveMembership(detail.workspaceId(), user);
        return detail;
    }

    @GetMapping("/api/v1/billing/payment-attempts/{attemptId}")
    public BillingDtos.PaymentAttemptDetailResponse getAttemptDetail(@PathVariable UUID attemptId, Authentication authentication) {
        User user = userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireActiveMembership(billingService.attemptWorkspace(attemptId), user);
        return billingService.getAttemptDetail(attemptId);
    }

    @GetMapping("/api/v1/billing/plans/{planCode}/breakdown")
    public BillingDtos.PlanPriceBreakdownResponse getPlanPriceBreakdown(
            @PathVariable String planCode,
            @RequestParam(defaultValue = "MONTHLY") com.researchassistant.subscription.BillingInterval interval) {
        return billingService.getPriceBreakdown(planCode, interval);
    }

    @GetMapping("/api/v1/billing/paystack/callback")
    public org.springframework.web.servlet.view.RedirectView callback(
            @RequestParam(name = "reference", required = false) String reference,
            @RequestParam(name = "trxref", required = false) String trxref) {
        String ref = resolveCanonicalReference(reference, trxref);
        if (ref != null && !ref.isBlank()) {
            try {
                billingService.verifyAttemptReference(ref, null);
            } catch (RuntimeException ignored) {
                try {
                    billingService.verifyReference(ref, null);
                } catch (RuntimeException alsoIgnored) {
                }
            }
        }
        String baseUrl = (frontendUrl != null && !frontendUrl.isBlank()) ? frontendUrl : "http://localhost:5173";
        String target = baseUrl + "/app/billing/payment-result";
        if (ref != null && !ref.isBlank()) {
            target += "?reference=" + java.net.URLEncoder.encode(ref, java.nio.charset.StandardCharsets.UTF_8);
        }
        return new org.springframework.web.servlet.view.RedirectView(target);
    }

    private String resolveCanonicalReference(String reference, String trxref) {
        String primary = cleanReferenceToken(reference);
        String secondary = cleanReferenceToken(trxref);

        if (primary != null && secondary != null) {
            if (!primary.equals(secondary)) {
                log.warn("Conflicting payment callback references rejected");
                return null;
            }
            return primary;
        }
        return primary != null ? primary : secondary;
    }

    private String cleanReferenceToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String trimmed = token.trim();
        if (trimmed.contains(",")) {
            String[] parts = trimmed.split(",");
            String first = null;
            for (String part : parts) {
                String p = part.trim();
                if (!p.isEmpty()) {
                    if (first == null) {
                        first = p;
                    } else if (!first.equals(p)) {
                        log.warn("Conflicting reference tokens rejected");
                        return null;
                    }
                }
            }
            return first;
        }
        return trimmed;
    }

    @PostMapping("/api/v1/workspaces/{workspaceId}/billing/cancel")
    public Map<String, Object> cancel(@PathVariable UUID workspaceId, Authentication authentication) {
        User user = userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireAdminOrOwner(workspaceId, user);
        WorkspaceSubscription subscription = changeService.cancel(workspaceId, user.getId());
        return changeService.lifecycleStatus(workspaceId);
    }

    @PostMapping("/api/v1/workspaces/{workspaceId}/billing/undo-cancellation")
    public Map<String,Object> undoCancellation(@PathVariable UUID workspaceId, Authentication authentication) {
        User user=userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireAdminOrOwner(workspaceId,user);
        changeService.undoCancellation(workspaceId,user.getId());
        return changeService.lifecycleStatus(workspaceId);
    }

    @PostMapping("/api/v1/workspaces/{workspaceId}/billing/scheduled-change")
    public Map<String,Object> schedule(@PathVariable UUID workspaceId, @Valid @RequestBody InitializePaymentRequest request, Authentication authentication) {
        User user=userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireAdminOrOwner(workspaceId,user);
        changeService.schedule(workspaceId,request.planCode(),request.billingInterval(),user);
        return changeService.lifecycleStatus(workspaceId);
    }

    @GetMapping("/api/v1/workspaces/{workspaceId}/billing/scheduled-change")
    public Map<String,Object> scheduledChange(@PathVariable UUID workspaceId, Authentication authentication) {
        User user=userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireActiveMembership(workspaceId,user);
        return changeService.lifecycleStatus(workspaceId);
    }

    @PostMapping("/api/v1/workspaces/{workspaceId}/billing/scheduled-change/cancel")
    public Map<String,Object> cancelScheduled(@PathVariable UUID workspaceId, Authentication authentication) {
        User user=userResolver.requireActiveUser(authentication);
        workspaceAuthorizationService.requireAdminOrOwner(workspaceId,user);
        changeService.cancelPending(workspaceId,user.getId());
        return changeService.lifecycleStatus(workspaceId);
    }

    @PostMapping("/api/v1/billing/webhooks/paystack")
    public ResponseEntity<Map<String, Object>> paystackWebhook(@RequestBody byte[] rawBody,
                                                               @RequestHeader(name = "x-paystack-signature", required = false) String signature) throws Exception {
        if (!webhookVerifier.valid(rawBody, signature)) {
            return ResponseEntity.status(401).body(Map.of("accepted", false));
        }
        JsonNode root = objectMapper.readTree(rawBody);
        if ("charge.success".equals(root.path("event").asText())) {
            String reference = root.path("data").path("reference").asText(null);
            if (reference != null) {
                try {
                    billingService.verifyAttemptReference(reference, null);
                } catch (RuntimeException ignored) {
                    billingService.verifyReference(reference, null);
                }
            }
        }
        return ResponseEntity.ok(Map.of("accepted", true));
    }

    private PaymentTransactionResponse toResponse(PaymentTransaction transaction) {
        return new PaymentTransactionResponse(transaction.getId(), transaction.getWorkspace().getId(), transaction.getInternalReference(),
                transaction.getEnvironment(), transaction.getStatus(), transaction.getAmount(), transaction.getCurrency(),
                transaction.getPlanCode(), transaction.getBillingInterval(), transaction.getCreatedAt());
    }
}
