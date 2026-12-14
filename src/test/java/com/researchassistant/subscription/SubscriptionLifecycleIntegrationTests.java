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

@SpringBootTest(properties={"app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=","app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=","app.subscription.lifecycle-delay-ms=3600000","app.document.processing.auto-process-after-upload=false"})
@AutoConfigureMockMvc @Transactional
class SubscriptionLifecycleIntegrationTests extends IntegrationTestSupport {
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

    @BeforeEach void setup() {
        time=new AtomicReference<>(OffsetDateTime.parse("2026-12-13T12:00:00Z"));
        when(clock.instant()).thenAnswer(i->time.get().toInstant()); when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(webhookVerifier.valid(any(byte[].class),eq("fixture-signature"))).thenReturn(true);
        when(provider.environment()).thenReturn(PaymentEnvironment.TEST);
        when(provider.providerType()).thenReturn(PaymentProviderType.PAYSTACK);
        when(provider.initialize(any(PaymentAttempt.class),any(SubscriptionPlan.class))).thenAnswer(i->{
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
            .put("workspaceId",ws.getId().toString()).put("planCode",i.getPlan().getCode()).put("billingInterval",i.getBillingInterval().name());
        when(provider.verify(a.getInternalReference())).thenReturn(new PaystackVerificationResponse(true,"TEST",new PaystackVerificationData(status,a.getInternalReference(),a.getExpectedAmount().movePointRight(2).longValueExact(),a.getCurrency(),metadata)));
    }
    void settle(PaymentAttempt a) { providerResponse(a,"success"); billing.verifyAttempt(a.getId(),owner.getId()); em.flush(); }
    long history(String reason) { if(em.isJoinedToTransaction()) em.flush(); return jdbc.queryForObject("select count(*) from workspace_subscription_history where workspace_id=? and reason=?",Long.class,ws.getId(),reason); }
    WorkspaceSubscription current() { return subscriptions.findCurrentEffective(ws.getId(),time.get()).orElseThrow(); }

    @ParameterizedTest @EnumSource(value=BillingInterval.class,names={"MONTHLY","YEARLY"})
    void verifiedActivationAndEarlyRenewalAreCalendarAwareAndIdempotent(BillingInterval interval) {
        var a=checkout("STUDENT",interval); assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("FREE"); settle(a);
        var sub=current(); var start=sub.getCurrentPeriodStart(); var end=sub.getCurrentPeriodEnd();
        assertThat(end).isEqualTo(interval==BillingInterval.MONTHLY?start.plusMonths(1):start.plusYears(1));
        assertThat(sub.isAutoRenew()).isFalse(); assertThat(sub.getRenewalMode()).isEqualTo(RenewalMode.MANUAL);
        time.set(end.minusDays(8)); var renewal=checkout("STUDENT",interval); settle(renewal);
        var renewed=current(); assertThat(renewed.getId()).isEqualTo(sub.getId()); assertThat(renewed.getCurrentPeriodStart()).isEqualTo(start);
        assertThat(renewed.getCurrentPeriodEnd()).isEqualTo(interval==BillingInterval.MONTHLY?end.plusMonths(1):end.plusYears(1));
        billing.verifyAttempt(renewal.getId(),owner.getId()); assertThat(current().getCurrentPeriodEnd()).isEqualTo(renewed.getCurrentPeriodEnd());
        assertThat(history("PLAN_RENEWED")).isEqualTo(1);
    }
    @Test void expiredRenewalStartsAtSuccessfulPaymentTime() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); time.set(sub.getCurrentPeriodEnd().plusDays(7));
        lifecycle.reconcile(ws.getId()); assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("FREE");
        var a=checkout("STUDENT",BillingInterval.MONTHLY); settle(a);
        assertThat(current().getCurrentPeriodStart()).isEqualTo(time.get()); assertThat(current().getCurrentPeriodEnd()).isEqualTo(time.get().plusMonths(1));
        assertThat(current().getId()).isNotEqualTo(sub.getId());
    }
    @Test void cancellationIsDeferredIdempotentAndReversible() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); var end=sub.getCurrentPeriodEnd();
        lifecycle.cancel(ws.getId(),owner.getId()); lifecycle.cancel(ws.getId(),owner.getId());
        assertThat(current().getStatus()).isEqualTo(WorkspaceSubscriptionStatus.ACTIVE); assertThat(current().getCancelAt()).isEqualTo(end);
        assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("STUDENT"); assertThat(history("CANCELLATION_SCHEDULED")).isEqualTo(1);
        lifecycle.undoCancellation(ws.getId(),owner.getId()); lifecycle.undoCancellation(ws.getId(),owner.getId());
        assertThat(current().getCancelAt()).isNull(); assertThat(current().getCurrentPeriodEnd()).isEqualTo(end); assertThat(history("CANCELLATION_REVOKED")).isEqualTo(1);
        lifecycle.cancel(ws.getId(),owner.getId()); time.set(end); lifecycle.reconcile(ws.getId()); lifecycle.reconcile(ws.getId());
        assertThat(sub.getStatus()).isEqualTo(WorkspaceSubscriptionStatus.CANCELLED); assertThat(current().getPlan().getCode()).isEqualTo("FREE");
        assertThat(history("BASIC_FALLBACK")).isEqualTo(1);
    }
    @Test void failedOrPendingUpgradePreservesStudentAndSuccessfulUpgradeClearsOldCancellation() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); var end=sub.getCurrentPeriodEnd(); lifecycle.cancel(ws.getId(),owner.getId());
        var a=checkout("PRO",BillingInterval.MONTHLY); providerResponse(a,"failed"); billing.verifyAttempt(a.getId(),owner.getId());
        assertThat(current().getId()).isEqualTo(sub.getId()); assertThat(current().getCurrentPeriodEnd()).isEqualTo(end);
        providerResponse(a,"pending"); billing.verifyAttempt(a.getId(),owner.getId()); assertThat(current().getId()).isEqualTo(sub.getId());
        // Keep this successful upgrade inside the 24-hour quote lifetime. Expired
        // quotes are separately required to enter review without changing access.
        time.set(time.get().plusHours(2)); settle(a);
        assertThat(current().getPlan().getCode()).isEqualTo("PRO"); assertThat(current().getCurrentPeriodStart()).isEqualTo(time.get());
        assertThat(current().getCurrentPeriodEnd()).isEqualTo(time.get().plusMonths(1)); assertThat(current().getCancelAt()).isNull();
        assertThat(sub.getStatus()).isEqualTo(WorkspaceSubscriptionStatus.CANCELLED); assertThat(history("UPGRADE")).isEqualTo(1);
    }
    @Test void downgradePersistsButNeverGrantsUnpaidStudent() {
        var sub=paid("PRO",BillingInterval.MONTHLY); var change=lifecycle.schedule(ws.getId(),"STUDENT",BillingInterval.MONTHLY,owner);
        var id=change.getId(); em.flush(); em.clear(); assertThat(changes.findById(id)).isPresent();
        assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("PRO");
        assertThatThrownBy(()->checkout("STUDENT",BillingInterval.MONTHLY)).isInstanceOf(IllegalArgumentException.class);
        time.set(sub.getCurrentPeriodEnd()); lifecycle.reconcile(ws.getId());
        assertThat(current().getPlan().getCode()).isEqualTo("FREE"); assertThat(changes.findById(id).orElseThrow().getStatus()).isEqualTo(SubscriptionScheduledChange.Status.PAYMENT_REQUIRED);
        settle(checkout("STUDENT",BillingInterval.MONTHLY)); assertThat(current().getPlan().getCode()).isEqualTo("STUDENT");
        assertThat(changes.findById(id).orElseThrow().getStatus()).isEqualTo(SubscriptionScheduledChange.Status.APPLIED);
    }
    @Test void paidToBasicPreservesAccessUntilBoundary() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); var c=lifecycle.schedule(ws.getId(),"FREE",BillingInterval.NONE,owner);
        assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("STUDENT");
        time.set(sub.getCurrentPeriodEnd()); lifecycle.reconcile(ws.getId());
        assertThat(current().getPlan().getCode()).isEqualTo("FREE"); assertThat(c.getStatus()).isEqualTo(SubscriptionScheduledChange.Status.APPLIED);
    }
    @Test void intervalChangeRequiresPaymentAtBoundaryAndDoesNotTruncatePeriod() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); var end=sub.getCurrentPeriodEnd();
        var c=lifecycle.schedule(ws.getId(),"STUDENT",BillingInterval.YEARLY,owner);
        assertThat(c.getChangeType()).isEqualTo(SubscriptionScheduledChange.Type.INTERVAL_CHANGE); assertThat(sub.getCurrentPeriodEnd()).isEqualTo(end);
        assertThatThrownBy(()->checkout("STUDENT",BillingInterval.YEARLY)).isInstanceOf(IllegalArgumentException.class);
        time.set(end); lifecycle.reconcile(ws.getId()); assertThat(current().getPlan().getCode()).isEqualTo("FREE");
        settle(checkout("STUDENT",BillingInterval.YEARLY)); assertThat(current().getCurrentPeriodEnd()).isEqualTo(end.plusYears(1));
    }
    @Test void successfulUpgradeCancelsScheduledDowngrade() {
        paid("STUDENT",BillingInterval.MONTHLY); var c=lifecycle.schedule(ws.getId(),"FREE",BillingInterval.NONE,owner);
        settle(checkout("PRO",BillingInterval.MONTHLY)); assertThat(c.getStatus()).isEqualTo(SubscriptionScheduledChange.Status.CANCELLED);
        assertThat(current().getPlan().getCode()).isEqualTo("PRO");
    }
    @Test void cancelScheduledChangeIsIdempotentAndPreservesPeriod() {
        var sub=paid("PRO",BillingInterval.MONTHLY); var end=sub.getCurrentPeriodEnd();
        var c=lifecycle.schedule(ws.getId(),"STUDENT",BillingInterval.MONTHLY,owner);
        lifecycle.cancelPending(ws.getId(),owner.getId()); lifecycle.cancelPending(ws.getId(),owner.getId());
        assertThat(c.getStatus()).isEqualTo(SubscriptionScheduledChange.Status.CANCELLED); assertThat(current().getCurrentPeriodEnd()).isEqualTo(end);
        assertThat(history("DOWNGRADE_CANCELLED")).isEqualTo(1);
    }
    PaymentAttempt pendingRenewal(WorkspaceSubscription sub) {
        time.set(sub.getCurrentPeriodEnd().minusMinutes(2)); var a=checkout(sub.getPlan().getCode(),sub.getBillingInterval());
        providerResponse(a,"pending"); billing.verifyAttempt(a.getId(),owner.getId()); em.flush(); return a;
    }
    @Test void qualifyingPendingPaymentEntersStableBoundedGraceAndRecoversOnSuccess() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); var a=pendingRenewal(sub); var end=sub.getCurrentPeriodEnd(); time.set(end);
        lifecycle.reconcile(ws.getId()); assertThat(sub.getStatus()).isEqualTo(WorkspaceSubscriptionStatus.PAST_DUE);
        assertThat(sub.getGracePeriodEndsAt()).isEqualTo(end.plusHours(48)); assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("STUDENT");
        time.set(end.plusHours(1)); lifecycle.reconcile(ws.getId()); assertThat(sub.getGracePeriodEndsAt()).isEqualTo(end.plusHours(48));
        settle(a); assertThat(current().getStatus()).isEqualTo(WorkspaceSubscriptionStatus.ACTIVE);
        assertThat(current().getCurrentPeriodStart()).isEqualTo(time.get()); assertThat(history("PAST_DUE_ENTERED")).isEqualTo(1); assertThat(history("GRACE_RECOVERED")).isEqualTo(1);
    }
    @Test void graceDeadlineExpiresWithoutExtension() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); pendingRenewal(sub); var end=sub.getCurrentPeriodEnd(); time.set(end); lifecycle.reconcile(ws.getId());
        time.set(end.plusHours(48)); lifecycle.reconcile(ws.getId()); lifecycle.reconcile(ws.getId());
        assertThat(sub.getStatus()).isEqualTo(WorkspaceSubscriptionStatus.EXPIRED); assertThat(current().getPlan().getCode()).isEqualTo("FREE"); assertThat(history("GRACE_EXPIRED")).isEqualTo(1);
    }
    @Test void failedUnverifiedAndWrongPlanPaymentsCannotCreateGrace() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); var a=pendingRenewal(sub); providerResponse(a,"failed"); billing.verifyAttempt(a.getId(),owner.getId());
        assertThat(current().getStatus()).isEqualTo(WorkspaceSubscriptionStatus.ACTIVE);
        time.set(sub.getCurrentPeriodEnd()); lifecycle.reconcile(ws.getId()); assertThat(sub.getStatus()).isEqualTo(WorkspaceSubscriptionStatus.EXPIRED); assertThat(history("PAST_DUE_ENTERED")).isZero();
    }
    @Test void initializationAloneDoesNotCreateGrace() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); time.set(sub.getCurrentPeriodEnd().minusMinutes(2)); checkout("STUDENT",BillingInterval.MONTHLY);
        time.set(sub.getCurrentPeriodEnd()); lifecycle.reconcile(ws.getId()); assertThat(current().getPlan().getCode()).isEqualTo("FREE");
    }
    @Test void amountMismatchCannotActivatePaidAccess() {
        var a=checkout("STUDENT",BillingInterval.MONTHLY); providerResponse(a,"success");
        when(provider.verify(a.getInternalReference())).thenReturn(new PaystackVerificationResponse(true,"TEST",new PaystackVerificationData("success",a.getInternalReference(),1L,"GHS",json.createObjectNode())));
        billing.verifyAttempt(a.getId(),owner.getId()); assertThat(current().getPlan().getCode()).isEqualTo("FREE"); assertThat(a.getStatus()).isEqualTo(PaymentAttemptStatus.VERIFICATION_FAILED);
    }
    @Test void staleSuccessfulCheckoutCannotDowngradeNewerPaidAccess() {
        var a=checkout("STUDENT",BillingInterval.MONTHLY); settle(checkout("PRO",BillingInterval.MONTHLY)); settle(a);
        assertThat(current().getPlan().getCode()).isEqualTo("PRO"); assertThat(a.isRequiresReview()).isTrue();
        billing.verifyAttempt(a.getId(),owner.getId()); assertThat(current().getPlan().getCode()).isEqualTo("PRO");
    }
    @Test void validComplimentaryPlatinumSurvivesPaidExpiryWithoutBasicOverride() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); var grant=new ComplimentaryAccessGrant(); grant.setWorkspace(ws); grant.setPlan(plans.findByCodeIgnoreCase("PRO").orElseThrow());
        grant.setScope(ComplimentaryGrantScope.WORKSPACE); grant.setType(ComplimentaryAccessType.SPONSORED); grant.setReason("Lifecycle precedence fixture"); grant.setGrantedBy(owner); grant.setStartsAt(time.get()); grant.setExpiresAt(sub.getCurrentPeriodEnd().plusMonths(1)); em.persist(grant); em.flush();
        time.set(sub.getCurrentPeriodEnd()); lifecycle.reconcile(ws.getId()); assertThat(effective.effectivePlan(ws.getId()).getCode()).isEqualTo("PRO"); assertThat(history("BASIC_FALLBACK")).isZero();
    }
    @Test void expiryPreservesOverQuotaResearchAndBlocksOnlyGrowth() throws Exception {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); List<UUID> projectIds=new ArrayList<>();
        for(int i=0;i<4;i++) { UUID id=UUID.randomUUID(); projectIds.add(id); jdbc.update("insert into research_projects(id,workspace_id,title,status,created_by,version) values(?,?,?,'ACTIVE',?,0)",id,ws.getId(),"Retained research",owner.getId()); }
        UUID first=projectIds.getFirst(); jdbc.update("insert into project_memberships(id,project_id,user_id,role,status) values(?,?,?,'LEAD','ACTIVE')",UUID.randomUUID(),first,owner.getId());
        List<UUID> sourceIds=new ArrayList<>();
        for(int i=1;i<=17;i++) {UUID id=UUID.randomUUID();sourceIds.add(id); jdbc.update("insert into documents(id,project_id,document_number,document_code,title,type,status,created_by,academic_role) values(?,?,?,?,?,'TEXT','READY',?,'RESEARCH_SOURCE')",id,first,i,"DOC-"+i,"Preserved",owner.getId());}
        UUID storage=UUID.randomUUID(); jdbc.update("insert into storage_objects(id,owner_user_id,workspace_id,provider,category,storage_key,stored_filename,size_bytes,status) values(?,?,?,'LOCAL','IMAGE',?,'asset.png',?,'AVAILABLE')",storage,owner.getId(),ws.getId(),"fixture/"+storage,7L*1024*1024*1024);
        UUID report=UUID.randomUUID(), dataset=UUID.randomUUID(), reference=UUID.randomUUID(), projectReference=UUID.randomUUID();
        jdbc.update("insert into research_reports(id,project_id,title,type,status,citation_style,origin,created_by,revision_number) values(?,?,'Preserved report','RESEARCH_REPORT','DRAFT','APA_7','USER',?,1)",report,first,owner.getId());
        jdbc.update("insert into research_datasets(id,project_id,name,source_type,status,origin,created_by) values(?,?,'Preserved dataset','MANUAL','DRAFT','USER',?)",dataset,first,owner.getId());
        jdbc.update("insert into reference_entries(id,type,title,metadata_status,origin,created_by) values(?,'REPORT','Preserved reference','PARTIAL','USER',?)",reference,owner.getId());
        jdbc.update("insert into project_references(id,project_id,reference_id,citation_key,status,added_by) values(?,?,?,'retained','ACTIVE',?)",projectReference,first,reference,owner.getId());
        jdbc.update("insert into ai_credit_wallets(id,workspace_id,purchased_balance,promotional_balance,reserved_balance,version) values(?,?,123,0,0,0)",UUID.randomUUID(),ws.getId());
        time.set(sub.getCurrentPeriodEnd()); lifecycle.reconcile(ws.getId()); assertThat(current().getPlan().getCode()).isEqualTo("FREE");
        assertThat(jdbc.queryForObject("select count(*) from research_reports where id=?",Long.class,report)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from research_datasets where id=?",Long.class,dataset)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from reference_entries where id=?",Long.class,reference)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from project_references where id=?",Long.class,projectReference)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select purchased_balance from ai_credit_wallets where workspace_id=?",java.math.BigDecimal.class,ws.getId())).isEqualByComparingTo("123");
        for(UUID id:projectIds) assertThat(jdbc.queryForObject("select status from research_projects where id=?",String.class,id)).isEqualTo("ACTIVE");
        for(UUID id:sourceIds) assertThat(jdbc.queryForObject("select status from documents where id=?",String.class,id)).isEqualTo("READY");
        assertThat(jdbc.queryForObject("select size_bytes from storage_objects where id=?",Long.class,storage)).isEqualTo(7L*1024*1024*1024);
        assertThatThrownBy(()->quotas.requireWithinQuota(ws.getId(),PlanFeature.PROJECT_CREATION,UsageMetricType.PROJECT_COUNT,1)).isInstanceOf(QuotaExceededException.class);
        assertThatThrownBy(()->quotas.requireWithinQuota(ws.getId(),PlanFeature.DOCUMENT_COUNT,UsageMetricType.DOCUMENT_COUNT,1)).isInstanceOf(QuotaExceededException.class);
        assertThatThrownBy(()->quotas.requireWithinQuota(ws.getId(),PlanFeature.STORAGE,UsageMetricType.STORAGE_BYTES,1)).isInstanceOf(QuotaExceededException.class);
        mvc.perform(get("/api/v1/projects/"+first).header("Authorization",bearerToken(owner.getId(),owner.getEmail()))).andExpect(status().isOk());
    }
    @Test void idorBlocksLifecycleMutationsAndReadAndCheckout() throws Exception {
        paid("PRO",BillingInterval.MONTHLY);
        User stranger=new User(); stranger.setEmail("stranger-"+UUID.randomUUID()+"@example.test"); stranger.setFirstName("Other"); stranger.setLastName("User"); stranger.setStatus(UserStatus.ACTIVE); users.saveAndFlush(stranger);
        String token=bearerToken(stranger.getId(),stranger.getEmail()); String base="/api/v1/workspaces/"+ws.getId()+"/billing";
        for(String route:List.of("/cancel","/undo-cancellation","/scheduled-change/cancel")) mvc.perform(post(base+route).header("Authorization",token)).andExpect(status().isNotFound());
        for(String route:List.of("/initialize","/scheduled-change")) mvc.perform(post(base+route).header("Authorization",token).contentType("application/json").content("{\"planCode\":\"STUDENT\",\"billingInterval\":\"MONTHLY\"}")).andExpect(status().isNotFound());
        mvc.perform(get(base+"/scheduled-change").header("Authorization",token)).andExpect(status().isNotFound());
        mvc.perform(get(base+"/subscription").header("Authorization",token)).andExpect(status().isNotFound()); assertThat(current().getPlan().getCode()).isEqualTo("PRO");
    }
    @Test void remindersArePersistedOnceAndExplainManualPaymentAndCancellation() {
        var sub=paid("PRO",BillingInterval.MONTHLY); lifecycle.schedule(ws.getId(),"STUDENT",BillingInterval.MONTHLY,owner);
        time.set(sub.getCurrentPeriodEnd().minusDays(7)); reminders.sendUpcoming(sub.getId()); reminders.sendUpcoming(sub.getId()); em.flush();
        assertThat(jdbc.queryForObject("select count(*) from subscription_renewal_reminders where subscription_id=?",Long.class,sub.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select message from notifications where workspace_id=? order by created_at desc limit 1",String.class,ws.getId())).contains("Payment is required at period end");
        lifecycle.cancel(ws.getId(),owner.getId()); time.set(sub.getCurrentPeriodEnd().minusDays(3)); reminders.sendUpcoming(sub.getId()); em.flush();
        assertThat(jdbc.queryForObject("select message from notifications where workspace_id=? and message like '%Cancellation is scheduled%' limit 1",String.class,ws.getId())).contains("will not be charged automatically");
    }
    void race(Runnable first,Runnable second) throws Exception {
        ExecutorService pool=Executors.newFixedThreadPool(2); CountDownLatch ready=new CountDownLatch(2); CountDownLatch go=new CountDownLatch(1);
        try {
            var futures=List.of(pool.submit(()->{ready.countDown();try{go.await();}catch(InterruptedException e){throw new RuntimeException(e);} first.run();}),
                pool.submit(()->{ready.countDown();try{go.await();}catch(InterruptedException e){throw new RuntimeException(e);} second.run();}));
            assertThat(ready.await(5,TimeUnit.SECONDS)).isTrue(); go.countDown(); for(var f:futures)f.get(30,TimeUnit.SECONDS);
        } finally {pool.shutdownNow();}
    }
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void concurrentCancellationWritesOneTransition() throws Exception {
        paid("STUDENT",BillingInterval.MONTHLY);
        race(()->lifecycle.cancel(ws.getId(),owner.getId()),()->lifecycle.cancel(ws.getId(),owner.getId()));
        assertThat(history("CANCELLATION_SCHEDULED")).isEqualTo(1);
        assertThat(lifecycle.lifecycleStatus(ws.getId()).get("cancellationScheduled")).isEqualTo(true);
    }
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void concurrentVerifiedCallbacksSettleExactlyOnce() throws Exception {
        var response=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"race-"+UUID.randomUUID());
        new TransactionTemplate(transactionManager).executeWithoutResult(tx->{var a=attempts.findById(response.paymentAttemptId()).orElseThrow();providerResponse(a,"success");});
        race(()->billing.verifyAttempt(response.paymentAttemptId(),owner.getId()),()->billing.verifyAttempt(response.paymentAttemptId(),owner.getId()));
        var status=lifecycle.lifecycleStatus(ws.getId()); assertThat(status.get("planCode")).isEqualTo("STUDENT");
        assertThat(status.get("periodEnd")).isEqualTo(time.get().plusMonths(1)); assertThat(history("PLAN_RENEWED")).isZero();
        assertThat(jdbc.queryForObject("select count(*) from workspace_subscriptions where workspace_id=? and status='ACTIVE'",Long.class,ws.getId())).isEqualTo(1);
    }
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void concurrentReconcilersDoNotDuplicateFallback() throws Exception {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); time.set(sub.getCurrentPeriodEnd());
        race(()->reconciler.reconcileWorkspace(ws.getId()),()->reconciler.reconcileWorkspace(ws.getId()));
        assertThat(lifecycle.lifecycleStatus(ws.getId()).get("planCode")).isEqualTo("FREE"); assertThat(history("BASIC_FALLBACK")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from workspace_subscriptions where workspace_id=? and status='ACTIVE'",Long.class,ws.getId())).isEqualTo(1);
    }
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void settlementRacingExpiryCannotRemoveNewlyPaidAccess() throws Exception {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); time.set(sub.getCurrentPeriodEnd().minusMinutes(2));
        var response=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"boundary-"+UUID.randomUUID());
        new TransactionTemplate(transactionManager).executeWithoutResult(tx->{var a=attempts.findById(response.paymentAttemptId()).orElseThrow();providerResponse(a,"success");});
        time.set(sub.getCurrentPeriodEnd());
        race(()->billing.verifyAttempt(response.paymentAttemptId(),owner.getId()),()->reconciler.reconcileWorkspace(ws.getId()));
        var status=lifecycle.lifecycleStatus(ws.getId()); assertThat(status.get("planCode")).isEqualTo("STUDENT"); assertThat(status.get("periodEnd")).isEqualTo(time.get().plusMonths(1));
        assertThat(jdbc.queryForObject("select count(*) from workspace_subscriptions where workspace_id=? and status='ACTIVE'",Long.class,ws.getId())).isEqualTo(1);
    }

    String webhookBody(String reference) { return "{\"event\":\"charge.success\",\"data\":{\"reference\":\""+reference+"\"}}"; }
    @Test void repeatedWebhookAndCallbackCannotExtendAnotherPeriod() throws Exception {
        var a=checkout("STUDENT",BillingInterval.MONTHLY); providerResponse(a,"success");
        for(int i=0;i<2;i++) mvc.perform(post("/api/v1/billing/webhooks/paystack").header("x-paystack-signature","fixture-signature").contentType("application/json").content(webhookBody(a.getInternalReference()))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/billing/paystack/callback").param("reference",a.getInternalReference())).andExpect(status().is3xxRedirection());
        assertThat(current().getCurrentPeriodEnd()).isEqualTo(time.get().plusMonths(1)); assertThat(history("PLAN_ACTIVATED")).isEqualTo(1); assertThat(history("PLAN_RENEWED")).isZero();
    }
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void webhookRacingCallbackSettlesOneCycle() throws Exception {
        var response=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"webhook-race");
        new TransactionTemplate(transactionManager).executeWithoutResult(tx->providerResponse(attempts.findById(response.paymentAttemptId()).orElseThrow(),"success"));
        race(()->{try{mvc.perform(get("/api/v1/billing/paystack/callback").param("reference",response.reference())).andExpect(status().is3xxRedirection());}catch(Exception e){throw new RuntimeException(e);}},
             ()->{try{mvc.perform(post("/api/v1/billing/webhooks/paystack").header("x-paystack-signature","fixture-signature").contentType("application/json").content(webhookBody(response.reference()))).andExpect(status().isOk());}catch(Exception e){throw new RuntimeException(e);}});
        assertThat(lifecycle.lifecycleStatus(ws.getId()).get("periodEnd")).isEqualTo(time.get().plusMonths(1)); assertThat(history("PLAN_RENEWED")).isZero();
    }
    @Test void verificationAuthorizationPrecedesProviderSideEffects() throws Exception {
        var a=checkout("STUDENT",BillingInterval.MONTHLY);
        var stranger=new User(); stranger.setEmail("verify-idor-"+UUID.randomUUID()+"@example.test"); stranger.setFirstName("Other"); stranger.setLastName("User"); stranger.setStatus(UserStatus.ACTIVE); users.saveAndFlush(stranger);
        String token=bearerToken(stranger.getId(),stranger.getEmail());
        mvc.perform(get("/api/v1/billing/payment-attempts/by-reference/"+a.getInternalReference()).header("Authorization",token)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/billing/payment-attempts/"+a.getId()+"/verify").header("Authorization",token)).andExpect(status().isNotFound());
        verify(provider,never()).verify(anyString()); assertThat(current().getPlan().getCode()).isEqualTo("FREE");
    }
    @Test void twoSuccessfulAttemptsOnSameIntentCannotReplayFulfillmentThroughReviewStatus() {
        var first=checkout("STUDENT",BillingInterval.MONTHLY); providerResponse(first,"failed"); billing.verifyAttempt(first.getId(),owner.getId());
        time.set(time.get().plusSeconds(16));
        var response=billing.retry(first.getPaymentIntent().getId(),owner,UUID.randomUUID().toString());
        var second=attempts.findById(response.paymentAttemptId()).orElseThrow(); settle(second);
        var end=current().getCurrentPeriodEnd(); settle(first); billing.verifyAttempt(first.getId(),owner.getId());
        assertThat(intents.findById(first.getPaymentIntent().getId()).orElseThrow().getStatus()).isEqualTo(PaymentIntentStatus.REQUIRES_REVIEW);
        assertThat(current().getCurrentPeriodEnd()).isEqualTo(end); assertThat(history("PLAN_RENEWED")).isZero();
    }
    @Test void pendingUpgradeCannotCreateRenewalGrace() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); time.set(sub.getCurrentPeriodEnd().minusMinutes(2));
        var a=checkout("PRO",BillingInterval.MONTHLY); providerResponse(a,"pending"); billing.verifyAttempt(a.getId(),owner.getId());
        time.set(sub.getCurrentPeriodEnd()); lifecycle.reconcile(ws.getId()); assertThat(current().getPlan().getCode()).isEqualTo("FREE"); assertThat(history("PAST_DUE_ENTERED")).isZero();
    }
    @Test void reusedCheckoutKeyIsScopedToWorkspaceAndPlan() {
        var first=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"same-client-key");
        var repeat=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"same-client-key");
        assertThat(repeat.paymentAttemptId()).isEqualTo(first.paymentAttemptId());
        var other=billing.initializeIntent(ws.getId(),owner,"PRO",BillingInterval.MONTHLY,"same-client-key");
        assertThat(other.paymentAttemptId()).isNotEqualTo(first.paymentAttemptId());
    }

    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void manualVerifyHttpDoesNotDependOnAnAmbientPersistenceContext() throws Exception {
        var response=billing.initializeIntent(ws.getId(),owner,"STUDENT",BillingInterval.MONTHLY,"manual-http");
        new TransactionTemplate(transactionManager).executeWithoutResult(tx->providerResponse(attempts.findById(response.paymentAttemptId()).orElseThrow(),"success"));
        for(int n=0;n<2;n++) mvc.perform(post("/api/v1/billing/payment-attempts/"+response.paymentAttemptId()+"/verify").header("Authorization",bearerToken(owner.getId(),owner.getEmail())))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCESS")).andExpect(jsonPath("$.planCode").value("STUDENT"));
        assertThat(lifecycle.lifecycleStatus(ws.getId()).get("periodEnd")).isEqualTo(time.get().plusMonths(1)); assertThat(history("PLAN_RENEWED")).isZero();
    }

    @Test void failureDuringGraceRemovesEligibilityWithoutWaitingForTheDeadline() {
        var sub=paid("STUDENT",BillingInterval.MONTHLY); var a=pendingRenewal(sub); var end=sub.getCurrentPeriodEnd();
        time.set(end); lifecycle.reconcile(ws.getId()); assertThat(current().getStatus()).isEqualTo(WorkspaceSubscriptionStatus.PAST_DUE);
        time.set(end.plusMinutes(5)); providerResponse(a,"failed"); billing.verifyAttempt(a.getId(),owner.getId());
        assertThat(sub.getStatus()).isEqualTo(WorkspaceSubscriptionStatus.EXPIRED); assertThat(current().getPlan().getCode()).isEqualTo("FREE");
        assertThat(history("GRACE_EXPIRED")).isEqualTo(1);
    }

}
