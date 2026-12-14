package com.researchassistant.subscription;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.researchassistant.IntegrationTestSupport;
import com.researchassistant.billing.*;
import com.researchassistant.billing.aicredit.dto.BuyAiCreditPackRequest;
import com.researchassistant.billing.aicredit.entity.AiCreditPack;
import com.researchassistant.billing.aicredit.repository.AiCreditPackRepository;
import com.researchassistant.billing.aicredit.service.*;
import com.researchassistant.billing.promotion.*;
import com.researchassistant.identity.entity.*;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.notification.*;
import com.researchassistant.workspace.entity.*;
import com.researchassistant.workspace.repository.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=","app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=","app.subscription.lifecycle-delay-ms=3600000","app.billing.promotion-credit-maintenance-ms=3600000","app.payment.paystack.secret-key=sk_test_release_fixture_only"})
@AutoConfigureMockMvc @Transactional
class SubscriptionReleaseSecurityTests extends IntegrationTestSupport {
    @Autowired BillingService billing; @Autowired SubscriptionChangeService lifecycle;
    @Autowired AiCreditPurchaseService topups; @Autowired AiCreditService credits; @Autowired AiCreditPackRepository packs;
    @Autowired WorkspaceRepository workspaces; @Autowired WorkspaceMembershipRepository memberships; @Autowired UserRepository users;
    @Autowired FreeSubscriptionProvisioningService free; @Autowired PaymentAttemptRepository attempts;
    @Autowired BillingPaymentIntentRepository intents; @Autowired ComplimentaryAccessService grants;
    @Autowired PromotionService promotions; @Autowired SubscriptionPlanRepository plans;
    @Autowired JdbcTemplate jdbc; @Autowired MockMvc mvc; @Autowired ObjectMapper json;
    @Autowired PlatformTransactionManager transactions; @Autowired jakarta.persistence.EntityManager em;
    @MockitoBean PaymentProvider provider;
    // Expiry reminders persist the returned notification ID; keep real persistence while
    // allowing the rollback test to inject a failure at the notification boundary.
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean NotificationService notifications;
    @MockitoBean(name="systemClock") Clock clock;
    User owner,outsider; Workspace ws; AtomicReference<OffsetDateTime> time;
    @BeforeEach void setup(){
        time=new AtomicReference<>(OffsetDateTime.parse("2036-01-15T12:00:00Z"));when(clock.instant()).thenAnswer(i->time.get().toInstant());when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(provider.environment()).thenReturn(PaymentEnvironment.TEST);when(provider.providerType()).thenReturn(PaymentProviderType.PAYSTACK);
        when(provider.initialize(any(PaymentAttempt.class),nullable(SubscriptionPlan.class))).thenAnswer(i->{var a=(PaymentAttempt)i.getArgument(0);return new PaystackInitializeResponse(true,"TEST",new PaystackInitializeData("https://checkout.paystack.com/fixture","opaque",a.getInternalReference()));});
        owner=user();outsider=user();ws=workspace(owner);
    }
    User user(){var u=new User();u.setEmail("release-"+UUID.randomUUID()+"@example.test");u.setFirstName("Release");u.setLastName("Acceptance");u.setStatus(UserStatus.ACTIVE);return users.saveAndFlush(u);}
    Workspace workspace(User owner){var w=new Workspace();w.setOwner(owner);w.setName("Sprint 6 disposable");w.setType(WorkspaceType.PERSONAL);w=workspaces.saveAndFlush(w);var m=new WorkspaceMembership();m.setWorkspace(w);m.setUser(owner);m.setRole(WorkspaceRole.OWNER);m.setStatus(WorkspaceMembershipStatus.ACTIVE);memberships.saveAndFlush(m);free.ensureFreeSubscription(w.getId());return w;}
    PaymentAttempt checkout(){var response=billing.initializeIntent(ws.getId(),owner,"PRO",BillingInterval.MONTHLY,UUID.randomUUID().toString());return attempts.findById(response.paymentAttemptId()).orElseThrow();}
    PaymentAttempt packCheckout(){var p=new AiCreditPack();p.setCode("RELEASE_"+UUID.randomUUID().toString().replace("-",""));p.setName("Release pack");p.setCreditAmount(new BigDecimal("500"));p.setPriceAmount(new BigDecimal("20"));p.setCurrency("GHS");p.setActive(true);p=packs.saveAndFlush(p);var response=topups.initializePurchase(ws.getId(),owner,new BuyAiCreditPackRequest(p.getCode()),UUID.randomUUID().toString());return attempts.findById(response.paymentAttemptId()).orElseThrow();}
    ObjectNode metadata(PaymentAttempt a){var i=a.getPaymentIntent();var n=json.createObjectNode().put("internalPaymentIntentId",i.getId().toString()).put("internalPaymentAttemptId",a.getId().toString()).put("workspaceId",ws.getId().toString()).put("purchaseType",i.getPurchaseType().name());if(i.getPlan()!=null)n.put("planCode",i.getPlan().getCode()).put("billingInterval",i.getBillingInterval().name());else n.put("packCode",i.getAiCreditPurchase().getPackCode());return n;}
    void response(PaymentAttempt a,long amount,String currency,ObjectNode metadata){when(provider.verify(a.getInternalReference())).thenReturn(new PaystackVerificationResponse(true,"TEST",new PaystackVerificationData("success",a.getInternalReference(),amount,currency,metadata,"test")));}
    long count(String sql,Object...args){return jdbc.queryForObject(sql,Long.class,args);}
    @ParameterizedTest @ValueSource(longs={10000,15001})
    void underpaymentAndOverpaymentCannotActivateOrSettle(long amount){var a=checkout();response(a,amount,"GHS",metadata(a));billing.verifyAttempt(a.getId(),owner.getId());assertThat(a.getStatus()).isEqualTo(PaymentAttemptStatus.VERIFICATION_FAILED);assertThat(a.getPaymentIntent().getSettledAt()).isNull();assertThat(lifecycle.lifecycleStatus(ws.getId()).get("effectivePlanCode")).isEqualTo("FREE");}
    @Test void currencyMismatchCannotSettle(){var a=checkout();response(a,15000,"USD",metadata(a));billing.verifyAttempt(a.getId(),owner.getId());assertThat(a.getStatus()).isEqualTo(PaymentAttemptStatus.VERIFICATION_FAILED);assertThat(a.getPaymentIntent().getSettledAt()).isNull();}
    @ParameterizedTest @ValueSource(strings={"workspaceId","internalPaymentIntentId","internalPaymentAttemptId","planCode","billingInterval","purchaseType"})
    void everySubscriptionIdentityFieldIsMandatory(String field){var a=checkout();var n=metadata(a);n.remove(field);response(a,15000,"GHS",n);billing.verifyAttempt(a.getId(),owner.getId());assertThat(a.getStatus()).isEqualTo(PaymentAttemptStatus.VERIFICATION_FAILED);assertThat(a.getPaymentIntent().getSettledAt()).isNull();}
    @ParameterizedTest @ValueSource(strings={"workspaceId","packCode","purchaseType"})
    void packIdentityCannotBeOmitted(String field){var a=packCheckout();var n=metadata(a);n.remove(field);response(a,2000,"GHS",n);billing.verifyAttempt(a.getId(),owner.getId());assertThat(a.getStatus()).isEqualTo(PaymentAttemptStatus.VERIFICATION_FAILED);assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isZero();}
    @Test void wrongWorkspaceIdentityCannotActivate(){var a=checkout();var n=metadata(a).put("workspaceId",UUID.randomUUID().toString());response(a,15000,"GHS",n);billing.verifyAttempt(a.getId(),owner.getId());assertThat(a.getPaymentIntent().getSettledAt()).isNull();}
    @Test void expiredUndiscountedQuoteRequiresReviewAndGrantsNothing(){var a=packCheckout();response(a,2000,"GHS",metadata(a));time.set(a.getPaymentIntent().getExpiresAt());billing.verifyAttempt(a.getId(),owner.getId());assertThat(a.getPaymentIntent().getStatus()).isEqualTo(PaymentIntentStatus.REQUIRES_REVIEW);assertThat(a.isRequiresReview()).isTrue();assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isZero();}
    @Test void expiredSubscriptionQuoteDoesNotActivate(){var a=checkout();response(a,15000,"GHS",metadata(a));time.set(a.getPaymentIntent().getExpiresAt().plusSeconds(1));billing.verifyAttempt(a.getId(),owner.getId());assertThat(a.getPaymentIntent().getStatus()).isEqualTo(PaymentIntentStatus.REQUIRES_REVIEW);assertThat(lifecycle.lifecycleStatus(ws.getId()).get("effectivePlanCode")).isEqualTo("FREE");}
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void settlementFailureRollsBackPaymentWalletLedgerAndCanRetry(){
        var a=new TransactionTemplate(transactions).execute(tx->{var attempt=packCheckout();response(attempt,2000,"GHS",metadata(attempt));return attempt;});
        doAnswer(inv->{if("AI Credits Added".equals(inv.getArgument(4)))throw new IllegalStateException("Injected settlement failure");return inv.callRealMethod();}).when(notifications).create(any(),any(),nullable(com.researchassistant.project.entity.ResearchProject.class),any(),anyString(),anyString(),nullable(String.class),any());
        assertThatThrownBy(()->billing.getOrVerifyAttemptByReference(a.getInternalReference(),owner.getId())).isInstanceOf(IllegalStateException.class);
        assertThat(count("select count(*) from billing_payment_intents where id=? and settled_at is not null",a.getPaymentIntent().getId())).isZero();
        assertThat(count("select count(*) from ai_credit_ledger_entries where workspace_id=? and type='PURCHASE'",ws.getId())).isZero();assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isZero();
        reset(notifications);billing.getOrVerifyAttemptByReference(a.getInternalReference(),owner.getId());billing.verifyAttempt(a.getId(),owner.getId());
        assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isEqualByComparingTo("500");assertThat(count("select count(*) from ai_credit_ledger_entries where workspace_id=? and type='PURCHASE'",ws.getId())).isEqualTo(1);
    }
    @Test void allPaymentAndWorkspaceIdorChecksPrecedeProviderCalls() throws Exception {
        var a=checkout();String token=bearerToken(outsider.getId(),outsider.getEmail());clearInvocations(provider);
        for(String path:List.of("/billing/payment-intents/"+a.getPaymentIntent().getId(),"/billing/payment-attempts/"+a.getId(),"/billing/payment-attempts/by-reference/"+a.getInternalReference(),"/workspaces/"+ws.getId()+"/billing/payments","/workspaces/"+ws.getId()+"/billing/transactions","/workspaces/"+ws.getId()+"/billing/subscription","/workspaces/"+ws.getId()+"/ai-credits","/workspaces/"+ws.getId()+"/ai-credits/ledger","/workspaces/"+ws.getId()+"/ai-credits/usage"))mvc.perform(get("/api/v1"+path).header("Authorization",token)).andExpect(status().isNotFound());
        for(String path:List.of("/billing/payment-intents/"+a.getPaymentIntent().getId()+"/retry","/billing/payment-attempts/"+a.getId()+"/verify","/workspaces/"+ws.getId()+"/billing/cancel","/workspaces/"+ws.getId()+"/billing/undo-cancellation","/workspaces/"+ws.getId()+"/billing/scheduled-change/cancel"))mvc.perform(post("/api/v1"+path).header("Authorization",token)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/workspaces/"+ws.getId()+"/billing/initialize").header("Authorization",token).contentType("application/json").content("{\"planCode\":\"PRO\",\"billingInterval\":\"MONTHLY\"}")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/workspaces/"+ws.getId()+"/billing/scheduled-change").header("Authorization",token).contentType("application/json").content("{\"planCode\":\"STUDENT\",\"billingInterval\":\"MONTHLY\"}")).andExpect(status().isNotFound());
        verify(provider,never()).verify(anyString());verify(provider,never()).initialize(any(PaymentAttempt.class),nullable(SubscriptionPlan.class));
    }
    @Test void invalidSignedEventIsRejectedWithoutVerification() throws Exception {
        mvc.perform(post("/api/v1/billing/webhooks/paystack").header("x-paystack-signature","invalid").contentType("application/json").content("{\"event\":\"charge.success\"}")).andExpect(status().isUnauthorized());verify(provider,never()).verify(anyString());
    }
    @Test void realSignedWebhookReplayAndCallbackCreditTheWalletOnce() throws Exception {
        var attempt = packCheckout();
        response(attempt, 2000, "GHS", metadata(attempt));
        byte[] body = json.writeValueAsBytes(json.createObjectNode()
                .put("event", "charge.success")
                .set("data", json.createObjectNode().put("reference", attempt.getInternalReference())));
        var mac = javax.crypto.Mac.getInstance("HmacSHA512");
        mac.init(new javax.crypto.spec.SecretKeySpec(
                "sk_test_release_fixture_only".getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA512"));
        String signature = HexFormat.of().formatHex(mac.doFinal(body));

        // Exercise the actual signature verifier and controller, rather than stubbing HMAC validity.
        for (int replay = 0; replay < 2; replay++) {
            mvc.perform(post("/api/v1/billing/webhooks/paystack")
                    .header("x-paystack-signature", signature)
                    .contentType("application/json").content(body))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/billing/paystack/callback")
                .param("reference", attempt.getInternalReference()).param("status", "success"))
                .andExpect(status().is3xxRedirection());
        assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isEqualByComparingTo("500");
        assertThat(count("select count(*) from ai_credit_ledger_entries where workspace_id=? and type='PURCHASE'", ws.getId()))
                .isEqualTo(1);
        verify(provider, times(1)).verify(attempt.getInternalReference());
    }
    @Test void callbacksDoNotTrustQuerySuccessOrUnknownReference() throws Exception {
        mvc.perform(get("/api/v1/billing/paystack/callback").param("reference","unknown-reference").param("status","success")).andExpect(status().is3xxRedirection());
        verify(provider,never()).verify(anyString());assertThat(count("select count(*) from billing_payment_intents where workspace_id=? and settled_at is not null",ws.getId())).isZero();
    }
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void expiryRacingComplimentaryGrantPreservesSponsoredAccess() throws Exception {
        var sub=lifecycle.activatePlan(ws.getId(),"STUDENT",BillingInterval.MONTHLY,"fixture",owner.getId(),"FIXTURE",SubscriptionAccessSource.PAID);time.set(sub.getCurrentPeriodEnd());
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        try{var x=pool.submit(()->{await(start);lifecycle.reconcile(ws.getId());});var y=pool.submit(()->{await(start);grants.grant(new ComplimentaryAccessService.GrantRequest(ws.getId(),null,"PRO",ComplimentaryAccessType.SPONSORED,"Race acceptance",time.get(),time.get().plusDays(7)),owner);});start.countDown();x.get(30,TimeUnit.SECONDS);y.get(30,TimeUnit.SECONDS);assertThat(lifecycle.lifecycleStatus(ws.getId()).get("effectivePlanCode")).isEqualTo("PRO");}finally{pool.shutdownNow();}
    }
    private void await(CountDownLatch start){try{start.await();}catch(InterruptedException e){Thread.currentThread().interrupt();throw new RuntimeException(e);}}
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void twoCustomersCannotBothRedeemTheFinalCampaignSlot() throws Exception {
        var campaign=new PromotionCampaign();campaign.setCode("LAST_"+UUID.randomUUID().toString().replace("-",""));campaign.setName("Last slot fixture");campaign.setPromotionType(PromotionType.BONUS_AI_CREDITS);campaign.setPurchaseType(PromotionPurchaseType.DIRECT);campaign.setStatus(PromotionStatus.ACTIVE);campaign.setStartsAt(time.get().minusHours(1));campaign.setEndsAt(time.get().plusDays(1));campaign.setBonusAiCredits(new BigDecimal("100"));campaign.setMaxRedemptions(1L);var saved=promotions.save(null,campaign,owner);var other=workspace(outsider);
        var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
        java.util.function.BiFunction<Workspace,User,Boolean> redeem=(workspace,user)->{await(start);try{promotions.redeem(workspace.getId(),saved.getCode(),"final-slot",user);return true;}catch(IllegalArgumentException exhausted){return false;}};
        try{var a=pool.submit(()->redeem.apply(ws,owner));var b=pool.submit(()->redeem.apply(other,outsider));start.countDown();assertThat(List.of(a.get(30,TimeUnit.SECONDS),b.get(30,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);assertThat(count("select count(*) from promotion_redemptions where promotion_id=? and status='REDEEMED'",saved.getId())).isEqualTo(1);}finally{pool.shutdownNow();}
    }
    @Test void historiesArePaginatedAndNonAdminsCannotUseLegacyAdminLists() throws Exception {
        String token=bearerToken(owner.getId(),owner.getEmail());for(String path:List.of("/admin/billing/promotions","/admin/billing/promotion-redemptions"))mvc.perform(get("/api/v1"+path).header("Authorization",token)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/workspaces/"+ws.getId()+"/billing/promotions/redemptions").header("Authorization",token).param("size","1")).andExpect(status().isOk()).andExpect(jsonPath("$.content").isArray()).andExpect(jsonPath("$.size").value(1));
    }
}
