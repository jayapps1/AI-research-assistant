package com.researchassistant.subscription;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.IntegrationTestSupport;
import com.researchassistant.billing.*;
import com.researchassistant.identity.entity.*;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.workspace.entity.*;
import com.researchassistant.workspace.repository.*;
import com.researchassistant.usage.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=","app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=","app.subscription.lifecycle-delay-ms=3600000","app.billing.promotion-credit-maintenance-ms=3600000","app.document.processing.auto-process-after-upload=false"})
@AutoConfigureMockMvc @Transactional
class SubscriptionPromotionCreditIntegrationTests extends IntegrationTestSupport {
    @Autowired com.researchassistant.billing.aicredit.service.AiCreditService credits;
    @Autowired com.researchassistant.billing.aicredit.service.AiCreditPurchaseService topups;
    @Autowired com.researchassistant.billing.aicredit.repository.AiCreditPackRepository packs;
    @Autowired com.researchassistant.billing.promotion.PromotionService promotions;
    @Autowired com.researchassistant.billing.promotion.PromotionCampaignRepository campaigns;
    @Autowired com.researchassistant.billing.promotion.PromotionCreditMaintenance maintenance;
    @Autowired ComplimentaryAccessService complimentary;
    @Autowired SubscriptionChangeService lifecycle;
    @Autowired SubscriptionLifecycleReconciler reconciler;
    @Autowired FreeSubscriptionProvisioningService free;
    @Autowired EntitlementService effective;
    @Autowired WorkspaceSubscriptionRepository subscriptions;
    @Autowired SubscriptionScheduledChangeRepository changes;
    @Autowired SubscriptionRenewalReminderService reminders;
    @Autowired UserRepository users;
    @Autowired WorkspaceRepository workspaces;
    @Autowired WorkspaceMembershipRepository memberships;
    @Autowired SubscriptionPlanRepository plans;
    @Autowired BillingService billing;
    @Autowired PaymentAttemptRepository attempts;
    @Autowired BillingPaymentIntentRepository intents;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired QuotaService quotas;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoBean(name="systemClock") Clock clock;
    @MockitoBean PaymentProvider provider;
    @MockitoBean PaystackWebhookVerifier webhookVerifier;
    AtomicReference<OffsetDateTime> time;
    Workspace ws; User owner;

    @Test void yearlyOverviewUsesAuthoritativeYearlyPriceInsteadOfMonthlyPlanPrice() {
        paid("STUDENT",BillingInterval.YEARLY);
        var response=lifecycle.lifecycleStatus(ws.getId());
        assertThat(response.get("billingInterval")).isEqualTo(BillingInterval.YEARLY);
        assertThat((java.math.BigDecimal)response.get("price")).isEqualByComparingTo("500.00");
    }

    @Test void userDashboardShowsGrantDatesSeparatelyAndEnforcesPaymentHistoryBoundary() throws Exception {
        var expiry=time.get().plusDays(7);
        complimentary.grant(new ComplimentaryAccessService.GrantRequest(ws.getId(),null,"PRO",ComplimentaryAccessType.SPONSORED,"Dashboard grant",time.get().minusDays(1),expiry),owner);
        mvc.perform(get("/api/v1/workspaces/"+ws.getId()+"/billing/subscription").header("Authorization",bearerToken(owner.getId(),owner.getEmail())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.canManageBilling").value(true))
                .andExpect(jsonPath("$.effectivePlanCode").value("PRO")).andExpect(jsonPath("$.isComplimentary").value(true))
                .andExpect(jsonPath("$.accessSource").value("SPONSORED")).andExpect(jsonPath("$.accessExpiresAt").exists())
                .andExpect(jsonPath("$.paymentEnvironment").value("TEST"));
        var member=new User();member.setEmail(UUID.randomUUID()+"@example.test");member.setFirstName("Read");member.setLastName("Only");member.setStatus(UserStatus.ACTIVE);member=users.saveAndFlush(member);
        var membership=new WorkspaceMembership();membership.setWorkspace(ws);membership.setUser(member);membership.setRole(WorkspaceRole.MEMBER);membership.setStatus(WorkspaceMembershipStatus.ACTIVE);memberships.saveAndFlush(membership);
        mvc.perform(get("/api/v1/workspaces/"+ws.getId()+"/billing/subscription").header("Authorization",bearerToken(member.getId(),member.getEmail())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.canManageBilling").value(false));
        mvc.perform(get("/api/v1/workspaces/"+ws.getId()+"/billing/payments").header("Authorization",bearerToken(member.getId(),member.getEmail())))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/workspaces/"+UUID.randomUUID()+"/billing/payments").header("Authorization",bearerToken(owner.getId(),owner.getEmail())))
                .andExpect(status().isNotFound());
    }

    @Test void userPaymentHistoryAndResultExposeTrustedEnvironmentWithoutGrantingOnInitialization() throws Exception {
        var attempt=checkout("STUDENT",BillingInterval.MONTHLY);
        mvc.perform(get("/api/v1/workspaces/"+ws.getId()+"/billing/payments").header("Authorization",bearerToken(owner.getId(),owner.getEmail())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].environment").value("TEST"))
                .andExpect(jsonPath("$.content[0].purchaseType").value("SUBSCRIPTION"))
                .andExpect(jsonPath("$.content[0].finalAmount").value(50))
                .andExpect(jsonPath("$.content[0].settledAt").isEmpty());
        mvc.perform(get("/api/v1/billing/payment-attempts/"+attempt.getId()).header("Authorization",bearerToken(owner.getId(),owner.getEmail())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.environment").value("TEST"))
                .andExpect(jsonPath("$.purchaseType").value("SUBSCRIPTION"));
        assertThat(lifecycle.lifecycleStatus(ws.getId()).get("effectivePlanCode")).isEqualTo("FREE");
    }

    @Test void userCapacityResponseKeepsQuotaScopeAndGrowthRestrictionsOnServer() throws Exception {
        var summary=quotas.currentSummary(ws.getId());
        assertThat(summary.projects().scope()).isEqualTo(QuotaScope.CAPACITY);
        assertThat(summary.projects().overQuota()).isFalse();
        assertThat(summary.projects().growthAllowed()).isTrue();
        assertThat(summary.sources().scope()).isEqualTo(QuotaScope.CAPACITY);
        assertThat(summary.storage().scope()).isEqualTo(QuotaScope.CAPACITY);
    }

    @BeforeEach void setup() {
        time=new AtomicReference<>(OffsetDateTime.parse("2026-12-13T12:00:00Z"));
        when(clock.instant()).thenAnswer(i->time.get().toInstant()); when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(webhookVerifier.valid(any(byte[].class),eq("fixture-signature"))).thenReturn(true);
        when(provider.environment()).thenReturn(PaymentEnvironment.TEST);
        when(provider.providerType()).thenReturn(PaymentProviderType.PAYSTACK);
        when(provider.initialize(any(PaymentAttempt.class),nullable(SubscriptionPlan.class))).thenAnswer(i->{
            PaymentAttempt a=i.getArgument(0);
            return new PaystackInitializeResponse(true,"TEST",new PaystackInitializeData("https://checkout.paystack.com/disposable-test","test-access",a.getInternalReference()));
        });
        owner=new User(); owner.setEmail("lifecycle-"+UUID.randomUUID()+"@example.test"); owner.setFirstName("Life"); owner.setLastName("Cycle"); owner.setStatus(UserStatus.ACTIVE); owner=users.saveAndFlush(owner);
        ws=new Workspace(); ws.setName("Disposable lifecycle"); ws.setOwner(owner); ws.setType(WorkspaceType.PERSONAL); ws=workspaces.saveAndFlush(ws);
        WorkspaceMembership m=new WorkspaceMembership(); m.setWorkspace(ws); m.setUser(owner); m.setRole(WorkspaceRole.OWNER); m.setStatus(WorkspaceMembershipStatus.ACTIVE); memberships.saveAndFlush(m);
        free.ensureFreeSubscription(ws.getId());
    }
    WorkspaceSubscription paid(String code,BillingInterval interval) {
        return lifecycle.activatePlan(ws.getId(),code,interval,"fixture-"+UUID.randomUUID(),owner.getId(),"TEST_FIXTURE",SubscriptionAccessSource.PAID);
    }
    PaymentAttempt checkout(String code,BillingInterval interval) {
        var response=billing.initializeIntent(ws.getId(),owner,code,interval,UUID.randomUUID().toString());
        return attempts.findById(response.paymentAttemptId()).orElseThrow();
    }
    void providerResponse(PaymentAttempt a,String status) {
        var i=a.getPaymentIntent();
        var metadata=json.createObjectNode().put("purchaseType",i.getPurchaseType().name()).put("internalPaymentIntentId",i.getId().toString()).put("internalPaymentAttemptId",a.getId().toString())
            .put("workspaceId",i.getWorkspace().getId().toString());
        if(i.getPlan()!=null)metadata.put("planCode",i.getPlan().getCode()).put("billingInterval",i.getBillingInterval().name());
        else metadata.put("packCode",i.getAiCreditPurchase().getPackCode());
        when(provider.verify(a.getInternalReference())).thenReturn(new PaystackVerificationResponse(true,"TEST",new PaystackVerificationData(status,a.getInternalReference(),a.getExpectedAmount().movePointRight(2).longValueExact(),a.getCurrency(),metadata)));
    }
    void settle(PaymentAttempt a) { providerResponse(a,"success"); billing.verifyAttempt(a.getId(),owner.getId()); em.flush(); }
    long history(String reason) { if(em.isJoinedToTransaction()) em.flush(); return jdbc.queryForObject("select count(*) from workspace_subscription_history where workspace_id=? and reason=?",Long.class,ws.getId(),reason); }
    WorkspaceSubscription current() { return subscriptions.findCurrentEffective(ws.getId(),time.get()).orElseThrow(); }

    com.researchassistant.billing.promotion.PromotionCampaign campaign(String code,com.researchassistant.billing.promotion.PromotionType type,com.researchassistant.billing.promotion.PromotionPurchaseType purchase) {
        var c=new com.researchassistant.billing.promotion.PromotionCampaign();c.setCode(code);c.setName("Disposable "+code);c.setStatus(com.researchassistant.billing.promotion.PromotionStatus.ACTIVE);c.setPromotionType(type);c.setPurchaseType(purchase);c.setStartsAt(time.get().minusDays(1));c.setEndsAt(time.get().plusDays(100));c.setPercentageValue(new java.math.BigDecimal("20"));c.setFixedAmount(new java.math.BigDecimal("10"));c.setBonusAiCredits(new java.math.BigDecimal("500"));c.setCurrency("GHS");c.setCreditValidityDays(30);
        if(type==com.researchassistant.billing.promotion.PromotionType.PLAN_ACCESS||type==com.researchassistant.billing.promotion.PromotionType.FREE_TRIAL){c.setAccessPlanId(plans.findByCodeIgnoreCase("PRO").orElseThrow().getId());c.setAccessDays(7);}
        return c;
    }
    com.researchassistant.billing.promotion.PromotionCampaign save(com.researchassistant.billing.promotion.PromotionCampaign c){return promotions.save(null,c,owner);}
    com.researchassistant.billing.aicredit.entity.AiCreditPack pack(){var p=new com.researchassistant.billing.aicredit.entity.AiCreditPack();p.setCode("TEST_"+UUID.randomUUID().toString().replace("-",""));p.setName("Disposable pack");p.setCreditAmount(new java.math.BigDecimal("1000"));p.setPriceAmount(new java.math.BigDecimal("20"));p.setCurrency("GHS");p.setActive(true);return packs.saveAndFlush(p);}
    UUID request(){var request=new com.researchassistant.ai.usage.AiRequest();request.setUser(owner);request.setWorkspace(ws);request.setTaskType(com.researchassistant.ai.orchestration.AiTaskType.GENERAL_CONVERSATION);request.setProvider(com.researchassistant.ai.provider.AiProviderType.OPENAI);request.setStatus(com.researchassistant.ai.usage.AiRequestStatus.COMPLETED);request.setStartedAt(time.get());request.setCreatedAt(time.get());em.persist(request);em.flush();return request.getId();}
    void spend(String amount){var hold=credits.reserveCredits(ws.getId(),new java.math.BigDecimal(amount));credits.reconcileReservation(hold,new java.math.BigDecimal(amount),request(),owner);em.flush();}
    void grantPurchased(String amount){credits.adminGrant(ws.getId(),new java.math.BigDecimal(amount),com.researchassistant.billing.aicredit.entity.AiCreditBucket.PURCHASED,"Disposable purchased admin grant",owner);}
    UUID promo(String amount,OffsetDateTime expiry){return credits.grantPromotional(ws.getId(),new java.math.BigDecimal(amount),expiry,"ADMIN_GRANT",null,null,"fixture-"+UUID.randomUUID(),owner);}
    java.math.BigDecimal promoBalance(){return credits.getBalance(ws.getId()).promotional().remaining();}
    @Test void finiteCanonicalAllowances(){for(String code:List.of("FREE","STUDENT","PRO")){if(!code.equals("FREE"))paid(code,BillingInterval.MONTHLY);var a=credits.getBalance(ws.getId()).included();assertThat(a.limit()).isEqualTo(code.equals("FREE")?50L:code.equals("STUDENT")?650L:2500L);assertThat(a.limitMode()).isEqualTo("LIMITED");}}
    @Test void includedResetDoesNotRolloverAndPreservesPurchasedAndPromotional(){var sub=paid("STUDENT",BillingInterval.MONTHLY);grantPurchased("1000");promo("100",null);spend("600");assertThat(credits.getBalance(ws.getId()).included().remaining()).isEqualByComparingTo("50");
        // Early renewal extends validity; it must not suppress monthly AI resets.
        time.set(sub.getCurrentPeriodEnd().minusDays(1));settle(checkout("STUDENT",BillingInterval.MONTHLY));time.set(OffsetDateTime.parse("2027-01-13T12:00:00Z"));var balance=credits.getBalance(ws.getId());assertThat(balance.included().used()).isZero();assertThat(balance.included().remaining()).isEqualByComparingTo("650");assertThat(balance.purchased().remaining()).isEqualByComparingTo("1000");assertThat(balance.promotional().remaining()).isEqualByComparingTo("100");assertThat(balance.included().resetAt()).isEqualTo(time.get().plusMonths(1));}
    @Test void annualAllowanceResetsAtExactMonthlyBoundary(){paid("STUDENT",BillingInterval.YEARLY);spend("600");time.set(time.get().plusMonths(1));var a=credits.getBalance(ws.getId()).included();assertThat(a.limit()).isEqualTo(650L);assertThat(a.used()).isZero();assertThat(a.remaining()).isEqualByComparingTo("650");assertThat(a.periodEnd()).isEqualTo(time.get().plusMonths(1));}
    @Test void purchasedCreditsSurviveCancellationAndFallback(){var sub=paid("STUDENT",BillingInterval.MONTHLY);grantPurchased("1000");lifecycle.cancel(ws.getId(),owner.getId());time.set(sub.getCurrentPeriodEnd());lifecycle.reconcile(ws.getId());assertThat(current().getPlan().getCode()).isEqualTo("FREE");assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isEqualByComparingTo("1000");}
    @Test void earlierExpiringPromoIsConsumedBeforeIncluded(){paid("STUDENT",BillingInterval.MONTHLY);promo("500",time.get().plusDays(2));grantPurchased("1000");spend("300");assertThat(promoBalance()).isEqualByComparingTo("200");assertThat(credits.getBalance(ws.getId()).included().used()).isZero();assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isEqualByComparingTo("1000");}
    @Test void earlierExpiringIncludedIsConsumedBeforePromo(){var sub=paid("STUDENT",BillingInterval.MONTHLY);time.set(sub.getCurrentPeriodEnd().minusDays(1));promo("500",time.get().plusDays(10));grantPurchased("1000");spend("300");assertThat(promoBalance()).isEqualByComparingTo("500");assertThat(credits.getBalance(ws.getId()).included().used()).isEqualByComparingTo("300");assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isEqualByComparingTo("1000");}
    @Test void promoExpiryRecordsOnlyUnusedAmountAndIsIdempotent(){paid("STUDENT",BillingInterval.MONTHLY);UUID lot=promo("500",time.get().plusDays(1));spend("300");time.set(time.get().plusDays(2));assertThat(promoBalance()).isZero();credits.expireWorkspace(ws.getId());credits.expireWorkspace(ws.getId());em.flush();assertThat(jdbc.queryForObject("select sum(credit_amount) from ai_credit_ledger_entries where workspace_id=? and type='EXPIRY'",java.math.BigDecimal.class,ws.getId())).isEqualByComparingTo("200");assertThat(jdbc.queryForObject("select status from ai_credit_lots where id=?",String.class,lot)).isEqualTo("EXPIRED");}
    @Test void exhaustedAiDoesNotBlockOrdinaryProjectAccess() throws Exception {spend("50");assertThatThrownBy(()->credits.reserveCredits(ws.getId(),java.math.BigDecimal.ONE)).isInstanceOf(com.researchassistant.billing.aicredit.exception.AiCreditsExhaustedException.class);mvc.perform(get("/api/v1/workspaces/"+ws.getId()+"/projects").header("Authorization",bearerToken(owner.getId(),owner.getEmail()))).andExpect(status().isOk());}
    @Test void reservationReleaseAndReconciliationAreIdempotent(){promo("100",time.get().plusDays(1));var hold=credits.reserveCredits(ws.getId(),new java.math.BigDecimal("20"));assertThat(promoBalance()).isEqualByComparingTo("80");credits.releaseReservation(hold);credits.releaseReservation(hold);assertThat(promoBalance()).isEqualByComparingTo("100");var settled=credits.reserveCredits(ws.getId(),new java.math.BigDecimal("20"));UUID req=request();credits.reconcileReservation(settled,new java.math.BigDecimal("7"),req,owner);credits.reconcileReservation(settled,new java.math.BigDecimal("7"),req,owner);assertThat(promoBalance()).isEqualByComparingTo("93");}
    @Test void reservationSpanningResetChargesOriginalWindow(){paid("STUDENT",BillingInterval.YEARLY);time.set(time.get().plusMonths(1).minusMinutes(1));var hold=credits.reserveCredits(ws.getId(),new java.math.BigDecimal("20"));time.set(time.get().plusMinutes(2));credits.reconcileReservation(hold,new java.math.BigDecimal("10"),request(),owner);assertThat(credits.getBalance(ws.getId()).included().used()).isZero();assertThat(jdbc.queryForObject("select sum(quantity) from usage_ledger_entries where workspace_id=? and metric='AI_GENERATION_CREDIT'",Long.class,ws.getId())).isEqualTo(100000L);}
    @Test void usageAboveEstimateAfterResetDebitsTheNewAllowanceWindow(){
        paid("STUDENT",BillingInterval.YEARLY);
        time.set(time.get().plusMonths(1).minusMinutes(1));
        var hold=credits.reserveCredits(ws.getId(),new java.math.BigDecimal("20"));
        time.set(time.get().plusMinutes(2));
        UUID request=request();
        credits.reconcileReservation(hold,new java.math.BigDecimal("30"),request,owner);
        credits.reconcileReservation(hold,new java.math.BigDecimal("30"),request,owner);
        var balance=credits.getBalance(ws.getId());
        assertThat(balance.included().used()).isEqualByComparingTo("10");
        assertThat(balance.included().remaining()).isEqualByComparingTo("640");
        assertThat(jdbc.queryForObject("select sum(quantity) from usage_ledger_entries where workspace_id=? and metric='AI_GENERATION_CREDIT'",Long.class,ws.getId())).isEqualTo(300000L);
    }
    @Test void legacyPromotionalBalanceIsPreservedWithoutExpiry(){var w=credits.getOrCreateWalletForUpdate(ws.getId());w.setPromotionalBalance(new java.math.BigDecimal("75"));em.flush();credits.reserveCredits(ws.getId(),java.math.BigDecimal.ONE);assertThat(jdbc.queryForObject("select sum(original_amount) from ai_credit_lots where workspace_id=? and source_type='LEGACY_PROMOTIONAL'",java.math.BigDecimal.class,ws.getId())).isEqualByComparingTo("75");}
    @Test void usageCategoriesReflectRealTaskTypesAndThresholdsAreDeduplicated(){paid("STUDENT",BillingInterval.MONTHLY);var request=new com.researchassistant.ai.usage.AiRequest();request.setUser(owner);request.setWorkspace(ws);request.setTaskType(com.researchassistant.ai.orchestration.AiTaskType.GENERAL_CONVERSATION);request.setProvider(com.researchassistant.ai.provider.AiProviderType.OPENAI);em.persist(request);em.flush();var hold=credits.reserveCredits(ws.getId(),new java.math.BigDecimal("520"));credits.reconcileReservation(hold,new java.math.BigDecimal("520"),request.getId(),owner);credits.reconcileReservation(hold,new java.math.BigDecimal("520"),request.getId(),owner);em.flush();assertThat(credits.usageSummary(ws.getId()).get("totalUsed")).isEqualTo(new java.math.BigDecimal("520.0000"));assertThat(((Map<?,?>)credits.usageSummary(ws.getId()).get("byCategory")).get("COPILOT")).isEqualTo(new java.math.BigDecimal("520.0000"));assertThat(jdbc.queryForObject("select count(*) from ai_credit_threshold_notices where workspace_id=?",Long.class,ws.getId())).isEqualTo(2L);}
    @Test void percentPromotionUsesCurrent50GhsAndImmutableSnapshot(){var c=campaign("BACK2SCHOOL27",com.researchassistant.billing.promotion.PromotionType.PERCENTAGE_DISCOUNT,com.researchassistant.billing.promotion.PromotionPurchaseType.SUBSCRIPTION);c.setBonusAiCredits(null);c=save(c);var r=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"percent"," back2school27 ");var intent=intents.findById(r.paymentIntentId()).orElseThrow();assertThat(intent.getBaseAmountBeforeDiscount()).isEqualByComparingTo("50");assertThat(intent.getDiscountAmount()).isEqualByComparingTo("10");assertThat(intent.getExpectedAmount()).isEqualByComparingTo("40");c.setPercentageValue(new java.math.BigDecimal("10"));promotions.save(c.getId(),c,owner);assertThat(intent.getPromotionValueSnapshot()).isEqualByComparingTo("20");var next=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"percent-new",c.getCode());assertThat(intents.findById(next.paymentIntentId()).orElseThrow().getExpectedAmount()).isEqualByComparingTo("45");}
    @Test void fixedDiscountAndZeroCheckoutSafety(){var c=campaign("SAVE10",com.researchassistant.billing.promotion.PromotionType.FIXED_AMOUNT_DISCOUNT,com.researchassistant.billing.promotion.PromotionPurchaseType.SUBSCRIPTION);c.setBonusAiCredits(null);save(c);var r=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"fixed","SAVE10");assertThat(intents.findById(r.paymentIntentId()).orElseThrow().getExpectedAmount()).isEqualByComparingTo("40");var huge=campaign("NOFAKEREVENUE",com.researchassistant.billing.promotion.PromotionType.FIXED_AMOUNT_DISCOUNT,com.researchassistant.billing.promotion.PromotionPurchaseType.SUBSCRIPTION);huge.setFixedAmount(new java.math.BigDecimal("999"));save(huge);assertThatThrownBy(()->billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"zero",huge.getCode())).isInstanceOf(IllegalArgumentException.class);}
    @Test void datesStatusesPlanAndIntervalAreAuthoritative(){var c=campaign("STUDENTYEAR",com.researchassistant.billing.promotion.PromotionType.PERCENTAGE_DISCOUNT,com.researchassistant.billing.promotion.PromotionPurchaseType.SUBSCRIPTION);c.setApplicablePlanIds(Set.of(plans.findByCodeIgnoreCase("STUDENT").orElseThrow().getId()));c.setApplicableBillingIntervals(Set.of(BillingInterval.YEARLY));c=save(c);
        assertThat(promotions.preview(ws.getId(),new com.researchassistant.billing.promotion.PromotionService.PreviewRequest(c.getCode(),"STUDENT",BillingInterval.YEARLY,null,null)).get("valid")).isEqualTo(true);
        for(var req:List.of(new com.researchassistant.billing.promotion.PromotionService.PreviewRequest(c.getCode(),"PRO",BillingInterval.YEARLY,null,null),new com.researchassistant.billing.promotion.PromotionService.PreviewRequest(c.getCode(),"STUDENT",BillingInterval.MONTHLY,null,null)))assertThat(promotions.preview(ws.getId(),req).get("valid")).isEqualTo(false);
        for(var status:List.of(com.researchassistant.billing.promotion.PromotionStatus.PAUSED,com.researchassistant.billing.promotion.PromotionStatus.DISABLED,com.researchassistant.billing.promotion.PromotionStatus.ENDED,com.researchassistant.billing.promotion.PromotionStatus.DRAFT)){promotions.setStatus(c.getId(),status,owner);assertThat(promotions.preview(ws.getId(),new com.researchassistant.billing.promotion.PromotionService.PreviewRequest(c.getCode(),"STUDENT",BillingInterval.YEARLY,null,null)).get("valid")).isEqualTo(false);}
    }
    @Test void futureAndExpiredPromotionsCannotRedeem(){var c=campaign("FUTUREBONUS",com.researchassistant.billing.promotion.PromotionType.BONUS_AI_CREDITS,com.researchassistant.billing.promotion.PromotionPurchaseType.DIRECT);c.setStartsAt(time.get().plusDays(1));c.setStatus(com.researchassistant.billing.promotion.PromotionStatus.SCHEDULED);save(c);assertThatThrownBy(()->promotions.redeem(ws.getId(),c.getCode(),"future",owner)).isInstanceOf(IllegalArgumentException.class);time.set(time.get().plusDays(2));promotions.redeem(ws.getId(),c.getCode(),"future",owner);assertThat(promoBalance()).isEqualByComparingTo("500");time.set(time.get().plusDays(100));assertThatThrownBy(()->promotions.redeem(ws.getId(),c.getCode(),"expired",owner)).isInstanceOf(IllegalArgumentException.class);}
    @Test void directBonusGrantAndPerWorkspaceCapAreIdempotent(){var c=campaign("THESIS500",com.researchassistant.billing.promotion.PromotionType.BONUS_AI_CREDITS,com.researchassistant.billing.promotion.PromotionPurchaseType.DIRECT);c.setMaxRedemptionsPerWorkspace(1L);save(c);promotions.redeem(ws.getId(),"thesis500","same",owner);promotions.redeem(ws.getId()," THESIS500 ","same",owner);assertThat(promoBalance()).isEqualByComparingTo("500");assertThatThrownBy(()->promotions.redeem(ws.getId(),c.getCode(),"different",owner)).isInstanceOf(IllegalArgumentException.class);}
    @Test void newCustomerPromotionRejectsPreviouslyPaidWorkspace(){paid("STUDENT",BillingInterval.MONTHLY);var c=campaign("FIRSTCUSTOMER",com.researchassistant.billing.promotion.PromotionType.PERCENTAGE_DISCOUNT,com.researchassistant.billing.promotion.PromotionPurchaseType.SUBSCRIPTION);c.setNewCustomersOnly(true);save(c);assertThatThrownBy(()->billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"new-customer",c.getCode())).isInstanceOf(IllegalArgumentException.class);}
    @Test void bonusOnSuccessfulPaymentIsGrantedOnce(){var c=campaign("PAIDBONUS",com.researchassistant.billing.promotion.PromotionType.BONUS_AI_CREDITS,com.researchassistant.billing.promotion.PromotionPurchaseType.SUBSCRIPTION);save(c);var r=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"bonus",c.getCode());assertThat(promoBalance()).isZero();var a=attempts.findById(r.paymentAttemptId()).orElseThrow();settle(a);billing.verifyAttempt(a.getId(),owner.getId());assertThat(promoBalance()).isEqualByComparingTo("500");assertThat(jdbc.queryForObject("select count(*) from promotion_redemptions where workspace_id=? and status='REDEEMED'",Long.class,ws.getId())).isEqualTo(1);}
    @Test void trialUsesComplimentaryGrantWithoutRevenueAndExpiresSafely(){var c=save(campaign("TRIAL7",com.researchassistant.billing.promotion.PromotionType.FREE_TRIAL,com.researchassistant.billing.promotion.PromotionPurchaseType.DIRECT));promotions.redeem(ws.getId(),c.getCode(),"trial",owner);assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("PRO");assertThat(jdbc.queryForObject("select count(*) from billing_payment_intents where workspace_id=?",Long.class,ws.getId())).isZero();time.set(time.get().plusDays(7));assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("FREE");}
    @Test void scheduledComplimentaryGrantStartsWithoutRestartAndRevokeIsIdempotent(){var grant=complimentary.grant(new ComplimentaryAccessService.GrantRequest(ws.getId(),null,"PRO",ComplimentaryAccessType.TESTER_ACCESS,"Disposable tester",time.get().plusDays(1),time.get().plusDays(8)),owner);assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("FREE");time.set(time.get().plusDays(2));assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("PRO");complimentary.revoke(grant.getId(),"Completed test",owner);complimentary.revoke(grant.getId(),"Completed test",owner);assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("FREE");}
    @Test void topupOnlyCreditsAfterTrustedSuccessAndDoesNotExpire(){var p=pack();var r=topups.initializePurchase(ws.getId(),owner,new com.researchassistant.billing.aicredit.dto.BuyAiCreditPackRequest(p.getCode()),"pack-once");assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isZero();var a=attempts.findById(r.paymentAttemptId()).orElseThrow();providerResponse(a,"pending");billing.verifyAttempt(a.getId(),owner.getId());assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isZero();settle(a);billing.verifyAttempt(a.getId(),owner.getId());assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isEqualByComparingTo("1000");time.set(time.get().plusMonths(3));assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isEqualByComparingTo("1000");assertThat(jdbc.queryForObject("select count(*) from ai_credit_ledger_entries where workspace_id=? and type='PURCHASE'",Long.class,ws.getId())).isEqualTo(1);}
    @Test void failedTopupDoesNotGrantAndReleasesPromotionSlot(){var p=pack();var c=save(campaign("PACKBONUS",com.researchassistant.billing.promotion.PromotionType.BONUS_AI_CREDITS,com.researchassistant.billing.promotion.PromotionPurchaseType.AI_CREDIT_PACK));var r=topups.initializePurchase(ws.getId(),owner,new com.researchassistant.billing.aicredit.dto.BuyAiCreditPackRequest(p.getCode(),c.getCode()),"pack-fail");var a=attempts.findById(r.paymentAttemptId()).orElseThrow();providerResponse(a,"failed");billing.verifyAttempt(a.getId(),owner.getId());assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isZero();assertThat(promoBalance()).isZero();assertThat(jdbc.queryForObject("select status from promotion_redemptions where payment_intent_id=?",String.class,r.paymentIntentId())).isEqualTo("RELEASED");}
    @Test void abandonedReservationExpiresAndLateSuccessGoesToReview(){var c=campaign("LIMITED",com.researchassistant.billing.promotion.PromotionType.PERCENTAGE_DISCOUNT,com.researchassistant.billing.promotion.PromotionPurchaseType.SUBSCRIPTION);c.setMaxRedemptions(1L);c.setBonusAiCredits(null);save(c);var r=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"abandoned",c.getCode());time.set(time.get().plusMinutes(31));promotions.maintain();var next=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"replacement",c.getCode());assertThat(next.paymentIntentId()).isNotEqualTo(r.paymentIntentId());settle(attempts.findById(r.paymentAttemptId()).orElseThrow());assertThat(current().getPlan().getCode()).isEqualTo("FREE");assertThat(intents.findById(r.paymentIntentId()).orElseThrow().getStatus()).isEqualTo(PaymentIntentStatus.REQUIRES_REVIEW);}
    @Test void noStackingAndCodeUniquenessAreEnforced(){var c=campaign("NOSTACK",com.researchassistant.billing.promotion.PromotionType.PERCENTAGE_DISCOUNT,com.researchassistant.billing.promotion.PromotionPurchaseType.SUBSCRIPTION);c.setStackable(true);assertThatThrownBy(()->save(c)).isInstanceOf(IllegalArgumentException.class);assertThat(com.researchassistant.billing.promotion.PromotionService.normalize(" noStack ")).isEqualTo("NOSTACK");assertThatThrownBy(()->com.researchassistant.billing.promotion.PromotionService.normalize("bad code!")).isInstanceOf(IllegalArgumentException.class);}
    @Test void securityAndIdorProtectCreditsPromotionsAndAdministration() throws Exception {var other=new User();other.setEmail("other-"+UUID.randomUUID()+"@example.test");other.setFirstName("Other");other.setLastName("User");other.setStatus(UserStatus.ACTIVE);users.saveAndFlush(other);String token=bearerToken(other.getId(),other.getEmail());for(String route:List.of("/ai-credits","/ai-credits/ledger","/ai-credits/usage","/billing/ai-credit-purchases","/billing/promotions/redemptions"))mvc.perform(get("/api/v1/workspaces/"+ws.getId()+route).header("Authorization",token)).andExpect(status().isNotFound());mvc.perform(post("/api/v1/workspaces/"+ws.getId()+"/billing/promotions/redeem").header("Authorization",token).header("Idempotency-Key","idor").contentType("application/json").content("{\"code\":\"UNKNOWN\"}")).andExpect(status().isNotFound());mvc.perform(get("/api/v1/admin/billing/promotions").header("Authorization",bearerToken(owner.getId(),owner.getEmail()))).andExpect(status().isForbidden());}
    @Test void unrelatedWorkspaceMutationsAndGrantAdministrationAreRejected() throws Exception {
        var other=new User();other.setEmail("unrelated-"+UUID.randomUUID()+"@example.test");
        other.setFirstName("Other");other.setLastName("User");other.setStatus(UserStatus.ACTIVE);users.saveAndFlush(other);
        String token=bearerToken(other.getId(),other.getEmail());
        mvc.perform(post("/api/v1/workspaces/"+ws.getId()+"/billing/ai-credits/purchase")
            .header("Authorization",token).contentType("application/json").content("{\"creditPackCode\":\"EXAMPLE\"}"))
            .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/workspaces/"+ws.getId()+"/billing/promotions/validate")
            .header("Authorization",token).contentType("application/json").content("{\"code\":\"EXAMPLE\",\"purchaseType\":\"DIRECT\"}"))
            .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/admin/complimentary-access/"+UUID.randomUUID()+"/revoke")
            .header("Authorization",token).contentType("application/json").content("{\"reason\":\"Unauthorized attempt\"}"))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/complimentary-access").header("Authorization",token))
            .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/billing/promotion-redemptions").header("Authorization",token))
            .andExpect(status().isForbidden());
    }
    @Test void actualOverEstimateNeverMakesWalletNegative(){spend("50");promo("0.5",null);grantPurchased("1");var hold=credits.reserveCredits(ws.getId(),new java.math.BigDecimal("1.5"));credits.reconcileReservation(hold,new java.math.BigDecimal("2.0646"),request(),owner);assertThat(promoBalance()).isZero();assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isZero();assertThat(jdbc.queryForObject("select sum(credit_amount) from ai_credit_ledger_entries where workspace_id=? and source_type='UNCOVERED_PROVIDER_USAGE'",java.math.BigDecimal.class,ws.getId())).isEqualByComparingTo("0.5646");}
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void concurrentIncludedReservationsCannotOverspend() throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(2);CountDownLatch start=new CountDownLatch(1);
        java.util.concurrent.Callable<Boolean> task=()->{start.await();try{credits.reserveCredits(ws.getId(),new java.math.BigDecimal("40"));return true;}catch(com.researchassistant.billing.aicredit.exception.AiCreditsExhaustedException expected){return false;}};
        try{var a=pool.submit(task);var b=pool.submit(task);start.countDown();assertThat(List.of(a.get(30,TimeUnit.SECONDS),b.get(30,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);assertThat(credits.getBalance(ws.getId()).included().remaining()).isEqualByComparingTo("10");}finally{pool.shutdownNow();}
    }
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void campaignGlobalCapIsSafeAcrossConcurrentWorkspaces() throws Exception {
        var c=campaign("CAP_"+UUID.randomUUID().toString().replace("-",""),com.researchassistant.billing.promotion.PromotionType.BONUS_AI_CREDITS,com.researchassistant.billing.promotion.PromotionPurchaseType.DIRECT);c.setMaxRedemptions(2L);var saved=save(c);
        List<UUID> ids=new ArrayList<>();for(int n=0;n<3;n++){var w=new Workspace();w.setOwner(owner);w.setName("Concurrent promo");w.setType(WorkspaceType.PERSONAL);w=workspaces.saveAndFlush(w);free.ensureFreeSubscription(w.getId());ids.add(w.getId());}
        ExecutorService pool=Executors.newFixedThreadPool(3);CountDownLatch start=new CountDownLatch(1);
        try{List<Future<Boolean>> futures=new ArrayList<>();for(UUID id:ids)futures.add(pool.submit(()->{start.await();try{promotions.redeem(id,saved.getCode(),"cap-once",owner);return true;}catch(IllegalArgumentException limit){return false;}}));start.countDown();int wins=0;for(var f:futures)if(f.get(30,TimeUnit.SECONDS))wins++;assertThat(wins).isEqualTo(2);assertThat(jdbc.queryForObject("select count(*) from promotion_redemptions where promotion_id=? and status='REDEEMED'",Long.class,saved.getId())).isEqualTo(2L);}finally{pool.shutdownNow();}
    }
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void topupCallbackRaceGrantsExactlyOnce() throws Exception {
        var p=pack();var r=topups.initializePurchase(ws.getId(),owner,new com.researchassistant.billing.aicredit.dto.BuyAiCreditPackRequest(p.getCode()),"topup-race");
        new TransactionTemplate(transactionManager).executeWithoutResult(tx->providerResponse(attempts.findById(r.paymentAttemptId()).orElseThrow(),"success"));
        ExecutorService pool=Executors.newFixedThreadPool(2);CountDownLatch start=new CountDownLatch(1);
        try{var a=pool.submit(()->{try{start.await();billing.verifyAttempt(r.paymentAttemptId(),owner.getId());}catch(InterruptedException e){throw new RuntimeException(e);}});var b=pool.submit(()->{try{start.await();billing.verifyAttempt(r.paymentAttemptId(),owner.getId());}catch(InterruptedException e){throw new RuntimeException(e);}});start.countDown();a.get(30,TimeUnit.SECONDS);b.get(30,TimeUnit.SECONDS);assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isEqualByComparingTo("1000");assertThat(jdbc.queryForObject("select count(*) from ai_credit_ledger_entries where workspace_id=? and type='PURCHASE'",Long.class,ws.getId())).isEqualTo(1L);}finally{pool.shutdownNow();}
    }
    @Test void heldPromoCanCompleteAfterExpiryAndUnusedReservationExpires(){paid("STUDENT",BillingInterval.MONTHLY);UUID lot=promo("500",time.get().plusMinutes(1));var hold=credits.reserveCredits(ws.getId(),new java.math.BigDecimal("300"));time.set(time.get().plusMinutes(2));credits.expireWorkspace(ws.getId());assertThat(promoBalance()).isZero();credits.reconcileReservation(hold,new java.math.BigDecimal("200"),request(),owner);em.flush();assertThat(jdbc.queryForObject("select remaining_amount from ai_credit_lots where id=?",java.math.BigDecimal.class,lot)).isZero();assertThat(jdbc.queryForObject("select sum(credit_amount) from ai_credit_ledger_entries where workspace_id=? and type='EXPIRY'",java.math.BigDecimal.class,ws.getId())).isEqualByComparingTo("300");}
    @Test void featureAndQuotaGrantsAreVisibleAndRevoked(){var grant=complimentary.grant(new ComplimentaryAccessService.GrantRequest(ws.getId(),null,null,ComplimentaryAccessType.QUOTA_OVERRIDE,"Extra project capacity",time.get(),time.get().plusDays(1),List.of(new ComplimentaryAccessService.OverrideRequest(PlanFeature.PROJECT_CREATION,EntitlementLimitMode.LIMITED,7L,LimitUnit.PROJECTS))),owner);assertThat(effective.getLimit(ws.getId(),PlanFeature.PROJECT_CREATION)).isEqualTo(7L);assertThat(effective.listEntitlements(ws.getId()).stream().filter(e->e.feature()==PlanFeature.PROJECT_CREATION).findFirst().orElseThrow().limitValue()).isEqualTo(7L);complimentary.revoke(grant.getId(),"Test complete",owner);assertThat(effective.getLimit(ws.getId(),PlanFeature.PROJECT_CREATION)).isEqualTo(1L);}
    @Test void userScopedSponsoredPlanAppliesOnlyToOwnedWorkspaces(){complimentary.grant(new ComplimentaryAccessService.GrantRequest(null,owner.getId(),"PRO",ComplimentaryAccessType.SPONSORED,"Owner access",time.get(),time.get().plusDays(1)),owner);assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("PRO");time.set(time.get().plusDays(2));assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("FREE");}
    @Test void systemAdminCanCreateCampaignAndInspectGrantsWithoutOsivProxyFailures() throws Exception {jdbc.update("insert into system_user_roles(id,user_id,role) values(?,?,'SYSTEM_ADMIN')",UUID.randomUUID(),owner.getId());var c=campaign("ADMIN_API",com.researchassistant.billing.promotion.PromotionType.BONUS_AI_CREDITS,com.researchassistant.billing.promotion.PromotionPurchaseType.DIRECT);String token=bearerToken(owner.getId(),owner.getEmail());mvc.perform(post("/api/v1/admin/billing/promotions").header("Authorization",token).contentType("application/json").content(json.writeValueAsString(c))).andExpect(status().isOk()).andExpect(jsonPath("$.code").value("ADMIN_API"));complimentary.grant(new ComplimentaryAccessService.GrantRequest(ws.getId(),null,"PRO",ComplimentaryAccessType.TESTER_ACCESS,"Tester reason",time.get(),time.get().plusDays(7)),owner);mvc.perform(get("/api/v1/admin/complimentary-access").header("Authorization",token)).andExpect(status().isOk());}
    @Test void repeatedTopupWebhookAndCallbackGrantOnePurchase() throws Exception {var p=pack();var r=topups.initializePurchase(ws.getId(),owner,new com.researchassistant.billing.aicredit.dto.BuyAiCreditPackRequest(p.getCode()),"webhook-topup");var a=attempts.findById(r.paymentAttemptId()).orElseThrow();providerResponse(a,"success");String payload="{\"event\":\"charge.success\",\"data\":{\"reference\":\""+a.getInternalReference()+"\"}}";for(int n=0;n<2;n++)mvc.perform(post("/api/v1/billing/webhooks/paystack").header("x-paystack-signature","fixture-signature").contentType("application/json").content(payload)).andExpect(status().isOk());mvc.perform(get("/api/v1/billing/paystack/callback").param("reference",a.getInternalReference())).andExpect(status().is3xxRedirection());assertThat(credits.getBalance(ws.getId()).purchased().remaining()).isEqualByComparingTo("1000");assertThat(jdbc.queryForObject("select count(*) from ai_credit_ledger_entries where workspace_id=? and type='PURCHASE'",Long.class,ws.getId())).isEqualTo(1L);}
}
