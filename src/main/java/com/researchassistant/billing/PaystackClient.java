package com.researchassistant.billing;

import com.researchassistant.subscription.SubscriptionPlan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import com.researchassistant.common.error.CodedApiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClientException;
import java.util.Map;

@Component
@EnableConfigurationProperties(PaymentProperties.class)
public class PaystackClient {
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;
    private final PaymentProperties properties;
    private final RestClient restClient;
    private final MoneyMinorUnitConverter moneyMinorUnitConverter;

    public PaystackClient(PaymentProperties properties,RestClient.Builder builder,MoneyMinorUnitConverter converter){this(properties,builder,converter,new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules());}

    @org.springframework.beans.factory.annotation.Autowired
    public PaystackClient(PaymentProperties properties, RestClient.Builder builder, MoneyMinorUnitConverter moneyMinorUnitConverter,com.fasterxml.jackson.databind.ObjectMapper objectMapper) {
        this.objectMapper=objectMapper;
        this.properties = properties;
        this.moneyMinorUnitConverter = moneyMinorUnitConverter;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(properties.connectTimeout());
        requestFactory.setReadTimeout(properties.readTimeout());
        this.restClient = builder
                .baseUrl("https://api.paystack.co")
                .requestFactory(requestFactory)
                .build();
    }

    public PaystackInitializeResponse initialize(PaymentTransaction transaction, SubscriptionPlan plan) {
        requireConfigured();
        Map<String, Object> body = Map.of(
                "email", transaction.getInitiatedBy().getEmail(),
                "amount", toSmallestUnit(transaction.getAmount()),
                "currency", transaction.getCurrency(),
                "reference", transaction.getInternalReference(),
                "callback_url", callbackUrl(transaction.getInternalReference()),
                "metadata", Map.of(
                        "internalPaymentId", transaction.getId().toString(),
                        "workspaceId", transaction.getWorkspace().getId().toString(),
                        "planCode", plan.getCode(),
                        "billingInterval", transaction.getBillingInterval().name()
                )
        );
        return initializeRequest(body,transaction.getInternalReference());
    }

    public PaystackInitializeResponse initialize(PaymentAttempt attempt, SubscriptionPlan plan) {
        requireConfigured();
        BillingPaymentIntent intent = attempt.getPaymentIntent();
        java.util.Map<String, Object> metadata = new java.util.HashMap<>();
        metadata.put("internalPaymentIntentId", intent.getId().toString());
        metadata.put("internalPaymentAttemptId", attempt.getId().toString());
        metadata.put("workspaceId", intent.getWorkspace().getId().toString());
        metadata.put("purchaseType", intent.getPurchaseType() != null ? intent.getPurchaseType().name() : "SUBSCRIPTION");
        metadata.put("attemptNumber", attempt.getAttemptNumber());
        if (plan != null) {
            metadata.put("planCode", plan.getCode());
        }
        if (intent.getBillingInterval() != null) {
            metadata.put("billingInterval", intent.getBillingInterval().name());
        }
        if (intent.getAiCreditPurchase() != null) {
            metadata.put("packCode", intent.getAiCreditPurchase().getPackCode());
        }

        Map<String, Object> body = Map.of(
                "email", intent.getInitiatedBy().getEmail(),
                "amount", toSmallestUnit(attempt.getExpectedAmount()),
                "currency", attempt.getCurrency(),
                "reference", attempt.getInternalReference(),
                "callback_url", callbackUrl(attempt.getInternalReference()),
                "metadata", metadata
        );
        return initializeRequest(body,attempt.getInternalReference());
    }

    private PaystackInitializeResponse initializeRequest(Map<String,Object> body,String reference) {
        try {
            String raw=restClient.post().uri("/transaction/initialize").contentType(MediaType.APPLICATION_JSON)
                    .headers(h->h.setBearerAuth(properties.secretKey())).body(body).retrieve().body(String.class);
            var response=objectMapper.readerFor(PaystackInitializeResponse.class)
                    .without(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .<PaystackInitializeResponse>readValue(raw==null?"":raw);
            if(response==null||!response.status()||response.data()==null
                    ||!reference.equals(response.data().reference())||!trustedCheckout(response.data().authorizationUrl()))
                throw unavailable("PAYSTACK_INITIALIZATION_INVALID_RESPONSE","Payment checkout could not be initialized. Please try again.");
            return response;
        } catch(RestClientException ex) {
            throw unavailable("PAYSTACK_UNAVAILABLE","Payment provider is temporarily unavailable. Please try again.");
        } catch(com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw unavailable("PAYSTACK_INITIALIZATION_INVALID_RESPONSE","Payment checkout returned an unreadable response. Please try again.");
        }
    }

    private boolean trustedCheckout(String value) {
        try {
            var uri=java.net.URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme())&&uri.getUserInfo()==null&&(uri.getPort()==-1||uri.getPort()==443)
                    &&java.util.Set.of("checkout.paystack.com","checkout.paystack.co").contains(uri.getHost());
        } catch(RuntimeException ex){return false;}
    }

    private CodedApiException unavailable(String code,String message) {
        // Provider exceptions may embed HTTP bodies and credentials. Do not attach their cause
        // to API/log exceptions; only these fixed codes and messages may cross this boundary.
        return new CodedApiException(HttpStatus.BAD_GATEWAY,code,message);
    }

    public PaystackVerificationResponse verify(String reference) {
        requireConfigured();
        try {
            String response=restClient.get().uri("/transaction/verify/{reference}", reference)
                    .headers(h -> h.setBearerAuth(properties.secretKey())).retrieve().body(String.class);
            if(response==null)throw new com.fasterxml.jackson.core.JsonParseException(null,"Empty response");
            // Boot's HTTP converter is Jackson 3; this existing DTO intentionally uses the application's Jackson 2 JsonNode.
            var verified=objectMapper.readerFor(PaystackVerificationResponse.class)
                    .without(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .<PaystackVerificationResponse>readValue(response);
            // The actual provider response must identify the configured environment. A TEST
            // deployment must never interpret a LIVE transaction as a verified TEST payment.
            if(verified!=null&&verified.status()&&verified.data()!=null
                    &&!properties.mode().name().equalsIgnoreCase(verified.data().domain()))
                throw unavailable("PAYSTACK_ENVIRONMENT_MISMATCH","Payment environment could not be verified.");
            return verified;
        } catch(RestClientException failure) {
            throw unavailable("PAYSTACK_UNAVAILABLE","Payment provider is temporarily unavailable. Please try again.");
        } catch(com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw unavailable("PAYSTACK_VERIFICATION_INVALID_RESPONSE","Payment verification returned an unreadable response. Please try again.");
        }
    }

    public long toSmallestUnit(BigDecimal amount) {
        return moneyMinorUnitConverter.toMinorUnits(amount, "GHS");
    }

    public PaymentEnvironment environment() {
        return properties.mode();
    }

    String secretKey() {
        return properties.secretKey();
    }

    private String callbackUrl(String reference) {
        String base = properties.callbackBaseUrl() == null ? "" : properties.callbackBaseUrl();
        return base.endsWith("/") ? base + "api/v1/billing/paystack/callback"
                : base + "/api/v1/billing/paystack/callback";
    }

    private void requireConfigured() {
        if (!properties.enabled()) {
            throw new IllegalStateException("Paystack payments are disabled.");
        }
        if (properties.mode() == PaymentEnvironment.LIVE && !properties.liveEnabled()) {
            throw new IllegalStateException("Paystack LIVE mode is disabled for this development stage.");
        }
        if (properties.secretKey() == null || properties.secretKey().isBlank()) {
            throw new IllegalStateException("Paystack TEST secret key is not configured.");
        }
        if(!properties.secretKey().startsWith(properties.mode()==PaymentEnvironment.TEST?"sk_test_":"sk_live_"))
            throw new IllegalStateException("Paystack key does not match the configured payment environment.");
    }
}
