package com.researchassistant.billing;

import com.researchassistant.IntegrationTestSupport;
import com.researchassistant.admin.*;
import com.researchassistant.billing.admin.AdminBillingReportService;
import com.researchassistant.billing.aicredit.entity.*;
import com.researchassistant.billing.aicredit.repository.*;
import com.researchassistant.billing.aicredit.service.AiCreditService;
import com.researchassistant.billing.promotion.*;
import com.researchassistant.identity.entity.*;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.subscription.*;
import com.researchassistant.workspace.entity.*;
import com.researchassistant.workspace.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"app.security.jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=","app.security.credentials.encryption-key=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=","app.subscription.lifecycle-delay-ms=3600000","app.billing.promotion-credit-maintenance-ms=3600000"})
@AutoConfigureMockMvc @Transactional
class AdminCommercialIntegrationTests extends IntegrationTestSupport {
    static final OffsetDateTime NOW=OffsetDateTime.parse("2035-01-15T12:00:00Z");
    @Autowired UserRepository users; @Autowired WorkspaceRepository workspaces; @Autowired WorkspaceMembershipRepository members;
    @Autowired SystemUserRoleRepository roles; @Autowired SubscriptionPlanRepository plans;
    @Autowired FreeSubscriptionProvisioningService free; @Autowired SubscriptionChangeService lifecycle;
    @Autowired ComplimentaryAccessService grants; @Autowired EntitlementService entitlements;
    @Autowired BillingPaymentIntentRepository intents; @Autowired PaymentAttemptRepository attempts;
    @Autowired AiCreditPackRepository packs; @Autowired AiCreditPurchaseRepository purchases; @Autowired AiCreditService credits;
    @Autowired PromotionService promotions; @Autowired AdminBillingReportService reports;
    @Autowired JdbcTemplate jdbc; @Autowired MockMvc mvc; @Autowired ObjectMapper json;
    @Autowired jakarta.persistence.EntityManager em;
    @MockitoBean(name="systemClock") Clock clock;
    User admin,customer,workspaceAdmin; Workspace workspace;
    @BeforeEach void setup(){
        when(clock.instant()).thenReturn(NOW.toInstant());when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        admin=user();customer=user();workspaceAdmin=user();
        var role=new SystemUserRole();role.setUser(admin);role.setRole(SystemRole.SYSTEM_ADMIN);roles.saveAndFlush(role);
        workspace=workspace(customer);var membership=new WorkspaceMembership();membership.setWorkspace(workspace);membership.setUser(workspaceAdmin);membership.setRole(WorkspaceRole.ADMIN);membership.setStatus(WorkspaceMembershipStatus.ACTIVE);members.saveAndFlush(membership);
    }
    User user(){var u=new User();u.setEmail("commercial-"+UUID.randomUUID()+"@example.test");u.setFirstName("Commercial");u.setLastName("Fixture");u.setStatus(UserStatus.ACTIVE);return users.saveAndFlush(u);}
    Workspace workspace(User owner){var w=new Workspace();w.setName("Commercial "+UUID.randomUUID());w.setOwner(owner);w.setType(WorkspaceType.PERSONAL);w=workspaces.saveAndFlush(w);free.ensureFreeSubscription(w.getId());return w;}
    String token(User u){return bearerToken(u.getId(),u.getEmail());}
    String token(User u,String claimedRole) throws Exception {
        var now=java.time.Instant.now();
        var claims=new com.nimbusds.jwt.JWTClaimsSet.Builder().issuer(JWT_ISSUER).subject(u.getId().toString())
                .issueTime(java.util.Date.from(now)).expirationTime(java.util.Date.from(now.plusSeconds(900)))
                .claim("email",u.getEmail()).claim("roles",java.util.List.of(claimedRole)).build();
        var signed=new com.nimbusds.jwt.SignedJWT(new com.nimbusds.jose.JWSHeader(com.nimbusds.jose.JWSAlgorithm.HS256),claims);
        signed.sign(new com.nimbusds.jose.crypto.MACSigner(java.util.Base64.getDecoder().decode(TEST_JWT_SECRET_BASE64)));
        return "Bearer "+signed.serialize();
    }
    PromotionCampaign campaign(){var c=new PromotionCampaign();c.setName("Original offer");c.setCode("TEST_"+UUID.randomUUID().toString().replace("-","").toUpperCase());c.setPromotionType(PromotionType.PERCENTAGE_DISCOUNT);c.setPurchaseType(PromotionPurchaseType.SUBSCRIPTION);c.setStatus(PromotionStatus.ACTIVE);c.setStartsAt(NOW.minusDays(1));c.setEndsAt(NOW.plusDays(30));c.setCurrency("GHS");c.setPercentageValue(new BigDecimal("20"));return promotions.save(null,c,admin);}
    BillingPaymentIntent payment(PaymentEnvironment env,PaymentAttemptStatus status,boolean verified,boolean settled,String amount,BillingPurchaseType type){
        var i=new BillingPaymentIntent();i.setWorkspace(workspace);i.setInitiatedBy(customer);i.setPurchaseType(type);i.setBillingInterval(BillingInterval.MONTHLY);i.setExpectedAmount(new BigDecimal(amount));i.setBaseAmountBeforeDiscount(new BigDecimal(amount));i.setCurrency("GHS");i.setStatus(settled?PaymentIntentStatus.PAID:PaymentIntentStatus.PAYMENT_PENDING);i.setSettledAt(settled?NOW:null);i.setCreatedAt(NOW);i.setExpiresAt(NOW.plusDays(1));
        if(type==BillingPurchaseType.SUBSCRIPTION)i.setPlan(plans.findByCodeIgnoreCase("STUDENT").orElseThrow());
        else{var pack=new AiCreditPack();pack.setCode("PACK"+UUID.randomUUID().toString().replace("-",""));pack.setName("Credit fixture");pack.setCreditAmount(new BigDecimal("500"));pack.setPriceAmount(new BigDecimal(amount));pack.setCurrency("GHS");pack.setActive(true);pack=packs.saveAndFlush(pack);var purchase=new AiCreditPurchase();purchase.setWorkspace(workspace);purchase.setCreditPack(pack);purchase.setPackCode(pack.getCode());purchase.setPackName(pack.getName());purchase.setCreditsPurchased(new BigDecimal("500"));purchase.setPriceAmount(new BigDecimal(amount));purchase.setCurrency("GHS");purchase.setStatus(AiCreditPurchaseStatus.CREDITED);purchase.setCreditedAt(NOW);purchase=purchases.saveAndFlush(purchase);i.setAiCreditPurchase(purchase);}
        i=intents.saveAndFlush(i);attempt(i,env,status,verified,1);return i;
    }
    PaymentAttempt attempt(BillingPaymentIntent i,PaymentEnvironment env,PaymentAttemptStatus status,boolean verified,int number){var a=new PaymentAttempt();a.setPaymentIntent(i);a.setEnvironment(env);a.setStatus(status);a.setExpectedAmount(i.getExpectedAmount());a.setCurrency(i.getCurrency());a.setAttemptNumber(number);a.setInternalReference("RA-ADMIN-FIXTURE-"+UUID.randomUUID());a.setProviderStatus(status==PaymentAttemptStatus.SUCCESS?"success":status.name().toLowerCase());a.setProviderVerifiedAt(verified?NOW:null);a.setCompletedAt(status==PaymentAttemptStatus.SUCCESS?NOW:null);a.setCreatedAt(NOW);return attempts.saveAndFlush(a);}
    Map<String,Object> overview(){return reports.overview(Map.of("period","TODAY"));}
    @SuppressWarnings("unchecked") List<Map<String,Object>> rows(Object value){return (List<Map<String,Object>>)value;}
    BigDecimal volume(Map<String,Object> report,String environment){return rows(report.get("paymentVolume")).stream().filter(r->environment.equals(r.get("environment"))).map(r->(BigDecimal)r.get("amount")).reduce(BigDecimal.ZERO,BigDecimal::add);}

    @Test void verifiedSettlementExcludesPendingFailureUnverifiedAndComplimentaryAndSeparatesLive(){
        var success=payment(PaymentEnvironment.TEST,PaymentAttemptStatus.SUCCESS,true,true,"50",BillingPurchaseType.SUBSCRIPTION);
        attempt(success,PaymentEnvironment.TEST,PaymentAttemptStatus.SUCCESS,true,2);
        payment(PaymentEnvironment.TEST,PaymentAttemptStatus.FAILED,true,false,"999",BillingPurchaseType.SUBSCRIPTION);
        payment(PaymentEnvironment.TEST,PaymentAttemptStatus.PENDING,false,false,"999",BillingPurchaseType.SUBSCRIPTION);
        payment(PaymentEnvironment.TEST,PaymentAttemptStatus.SUCCESS,false,true,"999",BillingPurchaseType.SUBSCRIPTION);
        payment(PaymentEnvironment.LIVE,PaymentAttemptStatus.SUCCESS,true,true,"100",BillingPurchaseType.SUBSCRIPTION);
        grants.grant(new ComplimentaryAccessService.GrantRequest(workspace.getId(),null,"PRO",ComplimentaryAccessType.TESTER_ACCESS,"Acceptance access",NOW.minusHours(1),NOW.plusDays(7)),admin);
        var data=overview();assertThat(volume(data,"TEST")).isEqualByComparingTo("50");assertThat(volume(data,"LIVE")).isEqualByComparingTo("100");
        assertThat(rows(data.get("paymentVolume"))).hasSize(2);assertThat(data.get("marginEstimate")).isNull();
        assertThat(reports.overview(Map.of("period","TODAY","environment","TEST")).get("paymentVolume")).asList().hasSize(1);
    }
    @Test void providerStatusAndReviewIntentCannotInflateRevenue(){
        var i=payment(PaymentEnvironment.TEST,PaymentAttemptStatus.SUCCESS,true,true,"50",BillingPurchaseType.SUBSCRIPTION);i.setStatus(PaymentIntentStatus.REQUIRES_REVIEW);intents.saveAndFlush(i);
        var second=payment(PaymentEnvironment.TEST,PaymentAttemptStatus.SUCCESS,true,true,"100",BillingPurchaseType.SUBSCRIPTION);var a=attempts.findFirstByPaymentIntentIdOrderByAttemptNumberDesc(second.getId()).orElseThrow();a.setProviderStatus("pending");attempts.saveAndFlush(a);
        assertThat(volume(overview(),"TEST")).isZero();
    }
    @Test void basicPaidAndComplimentaryPlanCountsAreDistinct(){
        lifecycle.activatePlan(workspace.getId(),"STUDENT",BillingInterval.MONTHLY,"FIXTURE",admin.getId(),"FIXTURE",SubscriptionAccessSource.PAID);
        var paidPro=workspace(user());lifecycle.activatePlan(paidPro.getId(),"PRO",BillingInterval.MONTHLY,"FIXTURE2",admin.getId(),"FIXTURE",SubscriptionAccessSource.PAID);
        var sponsored=workspace(user());grants.grant(new ComplimentaryAccessService.GrantRequest(sponsored.getId(),null,"PRO",ComplimentaryAccessType.SPONSORED,"Sponsor",NOW.minusDays(1),NOW.plusDays(7)),admin);
        var data=overview();var paid=rows(data.get("paidPlanDistribution"));assertThat(paid.stream().filter(r->"PRO".equals(r.get("code"))).findFirst().orElseThrow().get("subscriptions")).isEqualTo(1L);
        var pro=rows(data.get("planDistribution")).stream().filter(r->"PRO".equals(r.get("code"))).findFirst().orElseThrow();assertThat(pro.get("workspaces")).isEqualTo(2L);assertThat(pro.get("complimentary")).isEqualTo(1L);
        assertThat(reports.subscription(sponsored.getId()).get("effectivePlan")).isEqualTo(entitlements.effectivePlan(sponsored.getId()).getCode());
    }
    @Test void promotionImpactUsesImmutablePaymentAndRedemptionSnapshots(){
        var campaign=campaign();var i=payment(PaymentEnvironment.TEST,PaymentAttemptStatus.SUCCESS,true,true,"40",BillingPurchaseType.SUBSCRIPTION);
        i.setPromotionId(campaign.getId());i.setPromotionCodeSnapshot(campaign.getCode());i.setPromotionNameSnapshot("Original offer");i.setBaseAmountBeforeDiscount(new BigDecimal("50"));i.setDiscountAmount(new BigDecimal("10"));intents.saveAndFlush(i);
        jdbc.update("insert into promotion_redemptions(id,promotion_id,workspace_id,user_id,payment_intent_id,status,reserved_at,redeemed_at,discount_amount,currency,snapshot_json,idempotency_key) values(?,?,?,?,?,'REDEEMED',?,?,10,'GHS',?::jsonb,?)",UUID.randomUUID(),campaign.getId(),workspace.getId(),customer.getId(),i.getId(),NOW,NOW,"{\"percentageValue\":20}","fixture-"+UUID.randomUUID());
        campaign.setPercentageValue(new BigDecimal("80"));campaign.setName("Changed future offer");promotions.save(campaign.getId(),campaign,admin);
        var impact=reports.promotionImpact(campaign.getId(),Map.of("period","TODAY"));var row=rows(impact.get("collected")).getFirst();assertThat((BigDecimal)row.get("grossBase")).isEqualByComparingTo("50");assertThat((BigDecimal)row.get("discountGiven")).isEqualByComparingTo("10");assertThat((BigDecimal)row.get("collected")).isEqualByComparingTo("40");
        assertThat(((org.springframework.data.domain.Page<?>)impact.get("redemptions")).getTotalElements()).isEqualTo(1);
    }
    @Test void aiConsumptionDoesNotCountGrantsPurchasesReleasesOrHolds(){
        credits.adminGrant(workspace.getId(),new BigDecimal("900"),AiCreditBucket.PURCHASED,"Admin fixture",admin);
        for(String type:List.of("CONSUMPTION","RESERVATION_RELEASE","ADMIN_GRANT"))jdbc.update("insert into ai_credit_ledger_entries(id,workspace_id,bucket,type,credit_amount,balance_before,balance_after,source_type,created_at) values(?,?,'PURCHASED',?,7,100,93,'FIXTURE',?)",UUID.randomUUID(),workspace.getId(),type,NOW);
        payment(PaymentEnvironment.TEST,PaymentAttemptStatus.SUCCESS,true,true,"20",BillingPurchaseType.AI_CREDIT_PACK);
        var data=overview();assertThat(rows(data.get("aiConsumption"))).hasSize(1);assertThat((BigDecimal)rows(data.get("aiConsumption")).getFirst().get("credits")).isEqualByComparingTo("7");
        assertThat((BigDecimal)rows(data.get("paymentVolume")).getFirst().get("creditsPurchased")).isEqualByComparingTo("500");
    }
    @Test void testerGrantExtendRevokeChangesAccessNotPaymentsAndIsAudited(){
        long before=intents.count();var grant=grants.grant(new ComplimentaryAccessService.GrantRequest(workspace.getId(),null,"PRO",ComplimentaryAccessType.TESTER_ACCESS,"Sprint tester",NOW.minusDays(1),NOW.plusDays(7)),admin);
        assertThat(entitlements.effectivePlan(workspace.getId()).getCode()).isEqualTo("PRO");grants.extend(grant.getId(),NOW.plusDays(14),"Extended acceptance",admin);assertThat(intents.count()).isEqualTo(before);
        em.flush();
        assertThat(jdbc.queryForObject("select count(*) from audit_events where target_id=? and type='COMPLIMENTARY_ACCESS_EXTENDED' and metadata_json like '%Extended acceptance%'",Long.class,grant.getId())).isEqualTo(1L);
        grants.revoke(grant.getId(),"Acceptance finished",admin);assertThat(entitlements.effectivePlan(workspace.getId()).getCode()).isEqualTo("FREE");assertThat(intents.count()).isEqualTo(before);
    }
    @Test void serverSearchPaginationAndDatesAreNotBrowserAggregations(){
        payment(PaymentEnvironment.TEST,PaymentAttemptStatus.SUCCESS,true,true,"50",BillingPurchaseType.SUBSCRIPTION);
        assertThat(reports.payments(Map.of("period","TODAY","search",customer.getEmail(),"size","1")).getTotalElements()).isEqualTo(1);
        assertThat(reports.payments(Map.of("period","PREVIOUS_MONTH")).getTotalElements()).isZero();
        assertThat(reports.legacyPayments(Map.of("period","TODAY")).getTotalElements()).isZero();
        assertThat(reports.subscriptions(Map.of("search",workspace.getName())).getTotalElements()).isEqualTo(1);
        assertThatThrownBy(()->reports.overview(Map.of("period","CUSTOM","from",NOW.toString(),"to",NOW.minusDays(1).toString()))).isInstanceOf(IllegalArgumentException.class);
    }
    @ParameterizedTest @ValueSource(strings={"USER","WORKSPACE_ADMIN","ICT_ADMIN","ADMIN","SYSTEM_ADMIN"})
    void allCommercialReadRoutesEnforceCanonicalSystemAdmin(String role) throws Exception {
        var intent=payment(PaymentEnvironment.TEST,PaymentAttemptStatus.PENDING,false,false,"50",BillingPurchaseType.SUBSCRIPTION);var campaign=campaign();
        User actor=role.equals("SYSTEM_ADMIN")?admin:role.equals("WORKSPACE_ADMIN")?workspaceAdmin:customer;
        String auth=token(actor,role);
        // SYSTEM_ADMIN is the sole persisted canonical system role. A workspace-admin membership
        // or a non-system role label cannot grant commercial access through navigation or claims.
        for(String path:List.of("/admin/billing/configuration","/admin/billing/promotions","/admin/billing/promotion-redemptions","/admin/billing/overview","/admin/billing/analytics","/admin/billing/subscriptions","/admin/billing/subscriptions/"+workspace.getId(),"/admin/billing/promotions/search","/admin/billing/promotions/"+campaign.getId()+"/impact","/admin/billing/grants","/admin/billing/workspaces/"+workspace.getId()+"/credits","/admin/payments","/admin/payments/legacy","/admin/payments/"+intent.getId(),"/admin/billing/ai-credit-packs","/admin/complimentary-access","/admin/subscription-plans"))
            mvc.perform(get("/api/v1"+path).header("Authorization",auth)).andExpect(role.equals("SYSTEM_ADMIN")?status().isOk():status().isForbidden());
    }
    @ParameterizedTest @ValueSource(strings={"USER","WORKSPACE_ADMIN","ICT_ADMIN","ADMIN","SYSTEM_ADMIN"})
    void supportAndExtensionRejectNonSystemRolesAndCannotForgeSettlement(String role) throws Exception {
        lifecycle.activatePlan(workspace.getId(),"STUDENT",BillingInterval.MONTHLY,"FIXTURE",admin.getId(),"FIXTURE",SubscriptionAccessSource.PAID);
        var grant=grants.grant(new ComplimentaryAccessService.GrantRequest(workspace.getId(),null,"PRO",ComplimentaryAccessType.TESTER_ACCESS,"Fixture",NOW.minusDays(1),NOW.plusDays(7)),admin);
        User actor=role.equals("SYSTEM_ADMIN")?admin:role.equals("WORKSPACE_ADMIN")?workspaceAdmin:customer;
        mvc.perform(post("/api/v1/admin/billing/subscriptions/"+workspace.getId()+"/actions").header("Authorization",token(actor,role)).contentType("application/json").content("{\"action\":\"CANCEL_AT_PERIOD_END\",\"reason\":\"Support request\"}"))
                .andExpect(role.equals("SYSTEM_ADMIN")?status().isOk():status().isForbidden());
        mvc.perform(post("/api/v1/admin/complimentary-access/"+grant.getId()+"/extend").header("Authorization",token(actor,role)).contentType("application/json").content(json.writeValueAsString(Map.of("expiresAt",NOW.plusDays(14).toString(),"reason","Support extension"))))
                .andExpect(role.equals("SYSTEM_ADMIN")?status().isOk():status().isForbidden());
        mvc.perform(post("/api/v1/admin/billing/subscriptions/"+workspace.getId()+"/actions").header("Authorization",token(admin)).contentType("application/json").content("{\"action\":\"MARK_PAYMENT_SUCCESSFUL\",\"reason\":\"Forbidden shortcut\"}"))
                .andExpect(status().isBadRequest());
        assertThat(volume(overview(),"TEST")).isZero();
    }
}
