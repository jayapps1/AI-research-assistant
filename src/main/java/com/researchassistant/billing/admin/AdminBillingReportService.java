package com.researchassistant.billing.admin;

import com.researchassistant.billing.PaymentProperties;
import com.researchassistant.billing.aicredit.service.AiCreditService;
import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.usage.QuotaService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class AdminBillingReportService {
    private final NamedParameterJdbcTemplate db;
    private final Clock clock;
    private final PaymentProperties payment;
    private final QuotaService quotas;
    private final AiCreditService credits;

    public AdminBillingReportService(NamedParameterJdbcTemplate db,@Qualifier("systemClock") Clock clock,
            PaymentProperties payment,QuotaService quotas,AiCreditService credits) {
        this.db=db; this.clock=clock; this.payment=payment; this.quotas=quotas; this.credits=credits;
    }

    public Map<String,Object> configuration() {
        return Map.of("environment",payment.mode().name(),"asOf",OffsetDateTime.now(clock),"timezone","UTC");
    }

    private Map<String,Object> parameters(Map<String,String> query) {
        var range=AdminBillingPeriod.resolve(query,clock);
        Map<String,Object> p=new HashMap<>();p.put("now",OffsetDateTime.now(clock));p.put("until",OffsetDateTime.now(clock).plusDays(7));
        p.put("from",range.from());p.put("to",range.to());p.put("search","%"+query.getOrDefault("search","").trim().toLowerCase(Locale.ROOT)+"%");
        p.put("environment",allowed(query.getOrDefault("environment",""),Set.of("","TEST","LIVE")));
        p.put("purchaseType",allowed(query.getOrDefault("purchaseType",""),Set.of("","SUBSCRIPTION","AI_CREDIT_PACK")));
        p.put("status",query.getOrDefault("status",""));
        return p;
    }
    private static String allowed(String value,Set<String> options) {
        if(!options.contains(value))throw new IllegalArgumentException("Unsupported report filter.");return value;
    }
    private Map<String,Object> convert(Map<String,Object> row) {
        Map<String,Object> result=new LinkedHashMap<>();
        row.forEach((key,value)->{
            StringBuilder camel=new StringBuilder();boolean upper=false;
            for(char c:key.toCharArray()){if(c=='_'){upper=true;}else{camel.append(upper?Character.toUpperCase(c):c);upper=false;}}
            result.put(camel.toString(),value instanceof java.sql.Timestamp t?t.toInstant().atOffset(ZoneOffset.UTC):value);
        });return result;
    }
    private List<Map<String,Object>> rows(String sql,Map<String,Object> p) {
        return db.queryForList(sql,p).stream().map(this::convert).toList();
    }
    private Map<String,Object> one(String sql,Map<String,Object> p) {
        var result=rows(sql,p);if(result.isEmpty())throw new ResourceNotFoundException("Billing record not found.");return result.getFirst();
    }
    private Page<Map<String,Object>> page(String cte,String select,String count,String order,Map<String,Object> p,Map<String,String> query) {
        int index=Integer.parseInt(query.getOrDefault("page","0")),size=Integer.parseInt(query.getOrDefault("size","15"));
        if(index<0||size<1||size>50)throw new IllegalArgumentException("Select a page size between 1 and 50.");
        p.put("limit",size);p.put("offset",Math.multiplyExact((long)index,size));
        long total=Objects.requireNonNull(db.queryForObject(cte+count,p,Long.class));
        return new PageImpl<>(rows(cte+select+order+" limit :limit offset :offset",p),PageRequest.of(index,size),total);
    }

    public Map<String,Object> overview(Map<String,String> query) {
        var p=parameters(query);Map<String,Object> result=new LinkedHashMap<>(configuration());
        result.put("range",AdminBillingPeriod.resolve(query,clock));
        result.put("current",one(AdminBillingSql.ACCESS+"""
            select count(*) registered_workspaces,
              count(*) filter(where effective_plan='FREE') basic_workspaces,
              count(*) filter(where paid_plan='STUDENT' and status='ACTIVE') paid_student,
              count(*) filter(where paid_plan='PRO' and status='ACTIVE') paid_platinum,
              count(*) filter(where paid_plan is not null and status='ACTIVE') active_paid,
              count(*) filter(where paid_plan is not null and billing_interval='MONTHLY' and status='ACTIVE') monthly_paid,
              count(*) filter(where paid_plan is not null and billing_interval='YEARLY' and status='ACTIVE') annual_paid,
              count(*) filter(where paid_plan is not null and period_end>:now and period_end<=:until) expiring_soon,
              count(*) filter(where cancel_at is not null) cancellation_scheduled,
              count(*) filter(where change_type='DOWNGRADE') scheduled_downgrades,
              count(*) filter(where status='EXPIRED') expired_current,
              count(*) filter(where status='PAST_DUE') past_due,
              count(*) filter(where grant_id is not null) complimentary,
              count(*) filter(where access_source='PROMOTIONAL') promotional,
              count(*) filter(where access_source='SPONSORED') sponsored,
              count(*) filter(where status='TRIALING' or is_trial) trialing,
              count(*) filter(where access_source='TESTER_ACCESS') tester_access,
              count(*) filter(where access_source='DEVELOPER_ACCESS') developer_access,
              coalesce(avg(source_usage),0) average_sources,coalesce(avg(project_usage),0) average_active_projects
            from access_state
            """,p));
        result.put("planDistribution",rows(AdminBillingSql.ACCESS+"select effective_plan code,effective_plan_name name,count(*) workspaces,count(*) filter(where grant_id is not null) complimentary from access_state group by effective_plan,effective_plan_name order by code",p));
        result.put("paidPlanDistribution",rows(AdminBillingSql.ACCESS+"select paid_plan code,count(*) subscriptions from access_state where paid_plan is not null and status='ACTIVE' group by paid_plan order by paid_plan",p));
        // Revenue is recognized settlement, not access. Never add TEST to LIVE or GHS to USD.
        result.put("paymentVolume",rows(AdminBillingSql.FINANCIAL+"select environment,currency,purchase_type,count(*) payments,sum(amount) amount,sum(discount_amount) discount_given,sum(credits_purchased) credits_purchased from financial where recognized_at>=:from and recognized_at<:to and (:environment='' or environment=:environment) group by environment,currency,purchase_type order by environment,currency,purchase_type",p));
        result.put("dailyVolume",rows(AdminBillingSql.FINANCIAL+"select (recognized_at at time zone 'UTC')::date report_date,environment,currency,purchase_type,sum(amount) amount,count(*) payments from financial where recognized_at>=:from and recognized_at<:to and (:environment='' or environment=:environment) group by report_date,environment,currency,purchase_type order by report_date,environment,currency,purchase_type",p));
        result.put("lifecycleEvents",rows("select reason event,count(*) events from workspace_subscription_history where created_at>=:from and created_at<:to group by reason order by reason",p));
        result.put("activePromotions",one("select count(*) active from promotion_campaigns where status in ('ACTIVE','SCHEDULED') and starts_at<=:now and ends_at>:now",p).get("active"));
        result.put("expiredSubscriptionRecords",one("select count(*) records from workspace_subscriptions where status='EXPIRED'",p).get("records"));
        result.put("creditPurchases",rows(AdminBillingSql.FINANCIAL+"select environment,currency,count(*) purchases,sum(credits_purchased) credits from financial where purchase_type='AI_CREDIT_PACK' and recognized_at>=:from and recognized_at<:to and (:environment='' or environment=:environment) group by environment,currency order by environment,currency",p));
        result.put("paymentFailures",rows("select environment,status,count(*) attempts from payment_attempts where created_at>=:from and created_at<:to and status in ('FAILED','ABANDONED','CANCELLED','EXPIRED','VERIFICATION_FAILED') and (:environment='' or environment=:environment) group by environment,status order by environment,status",p));
        result.put("paymentFailureCount",one("select count(*) attempts from payment_attempts where created_at>=:from and created_at<:to and status in ('FAILED','ABANDONED','CANCELLED','EXPIRED','VERIFICATION_FAILED') and (:environment='' or environment=:environment)",p).get("attempts"));
        // Only CONSUMPTION represents spend. Reservations, releases, purchases and grants
        // must not be added to consumption, even when they share a request or purchased bucket.
        result.put("aiConsumption",rows("select bucket,type,coalesce(usage_category,'UNCATEGORIZED') category,sum(credit_amount) credits from ai_credit_ledger_entries where created_at>=:from and created_at<:to and type in ('CONSUMPTION','EXPIRY') group by bucket,type,usage_category order by credits desc limit 50",p));
        result.put("aiTotals",rows("select bucket,type,sum(credit_amount) credits from ai_credit_ledger_entries where created_at>=:from and created_at<:to and type in ('CONSUMPTION','EXPIRY') group by bucket,type order by bucket,type",p));
        result.put("providerCostEstimates",rows("select c.currency,c.source,sum(c.total_cost) estimated_cost,count(*) recorded_requests from ai_usage_costs c join ai_requests r on r.id=c.request_id where r.created_at>=:from and r.created_at<:to and r.status='COMPLETED' and c.total_cost is not null and c.source<>'UNAVAILABLE' group by c.currency,c.source order by c.currency,c.source",p));
        result.put("marginEstimate",null);
        result.put("financialNotes",List.of("TEST transaction volume is not real business revenue.","Current access counts are an as-of snapshot; financial and event totals use the returned UTC range.","Provider costs are recorded estimates, not invoices. No cross-currency margin is calculated.","Conversion percentages are unavailable without a historical eligible-cohort denominator."));
        result.put("promotionActivity",rows("select status,currency,count(*) redemptions,coalesce(sum(discount_amount),0) quoted_discount from promotion_redemptions where reserved_at>=:from and reserved_at<:to group by status,currency order by status,currency",p));
        result.put("conversionEvents",rows("select reason event,previous_plan_code,count(*) events from workspace_subscription_history where created_at>=:from and created_at<:to and payment_reference is not null and reason in ('PLAN_ACTIVATED','PLAN_RENEWED','UPGRADE') group by reason,previous_plan_code order by reason,previous_plan_code",p));
        result.put("storageDistribution",rows("""
            with storage_capacity as (select w.id,
              coalesce((select sum(size_bytes) from storage_objects s where s.workspace_id=w.id and s.status in ('PENDING','AVAILABLE','TRASHED') and s.storage_key not like '%/temporary-visuals/%'),0)
              +coalesce((select sum(v.file_size_bytes) from document_versions v join documents d on d.id=v.document_id join research_projects p on p.id=d.project_id where p.workspace_id=w.id and v.storage_object_id is null and not exists(select 1 from storage_objects s where s.workspace_id=w.id and s.storage_key=v.storage_key)),0)
              +coalesce((select sum(j.file_size_bytes) from report_export_jobs j join research_reports r on r.id=j.report_id join research_projects p on p.id=r.project_id where p.workspace_id=w.id and j.storage_object_id is null and not exists(select 1 from storage_objects s where s.workspace_id=w.id and s.storage_key=j.storage_key)),0) bytes
              from workspaces w)
            select case when bytes=0 then 'Empty' when bytes<2147483648 then 'Under 2 GB' when bytes<10737418240 then '2–10 GB' else '10 GB or more' end band,count(*) workspaces,sum(bytes) bytes from storage_capacity group by band order by band
            """,p));
        return result;
    }

    public Page<Map<String,Object>> subscriptions(Map<String,String> query) {
        var p=parameters(query);String filter=query.getOrDefault("filter","");
        String condition=switch(filter) {
            case "" -> "true";
            case "FREE","STUDENT","PRO","INSTITUTION" -> "effective_plan=:filter";
            case "ACTIVE","EXPIRED","PAST_DUE","TRIALING" -> "status=:filter";
            case "EXPIRING_SOON" -> "paid_plan is not null and period_end>:now and period_end<=:until";
            case "CANCELLATION_SCHEDULED" -> "cancel_at is not null";
            case "COMPLIMENTARY" -> "grant_id is not null";
            case "PROMOTIONAL","SPONSORED","TESTER_ACCESS","DEVELOPER_ACCESS" -> "access_source=:filter";
            default -> throw new IllegalArgumentException("Select a supported subscription filter.");
        };
        p.put("filter",filter);
        String where=" where "+condition+" and (lower(workspace_name) like :search or lower(owner_email) like :search or lower(owner_name) like :search or cast(subscription_id as text) like :search)";
        var result=page(AdminBillingSql.ACCESS,"select * from access_state"+where,"select count(*) from access_state"+where," order by workspace_name,workspace_id",p,query);
        // Only enrich the requested page. Do not download every workspace to the browser or
        // recompute credit windows/over-quota decisions in this reporting layer.
        result.forEach(row->{UUID id=(UUID)row.get("workspaceId");row.put("usage",quotas.currentSummary(id));row.put("credits",credits.getBalance(id));});
        return result;
    }

    public Map<String,Object> subscription(UUID workspaceId) {
        var p=parameters(Map.of());p.put("workspace",workspaceId);
        var result=one(AdminBillingSql.ACCESS+"select * from access_state where workspace_id=:workspace",p);
        result.put("usage",quotas.currentSummary(workspaceId));result.put("credits",credits.getBalance(workspaceId));
        result.put("history",rows("select h.id,p.name plan,h.reason,h.previous_plan_code,h.effective_from,h.effective_to,h.created_at from workspace_subscription_history h join subscription_plans p on p.id=h.plan_id where workspace_id=:workspace order by h.created_at desc limit 50",p));
        result.put("payments",rows(AdminBillingSql.PAYMENTS+"select * from payment_rows where workspace_id=:workspace order by created_at desc limit 20",p));
        result.put("promotions",rows("select id,promotion_id,status,redeemed_at,discount_amount,currency,snapshot_json::text terms from promotion_redemptions where workspace_id=:workspace order by reserved_at desc limit 20",p));
        result.put("grants",rows("select g.id,g.type,g.status,g.reason,g.starts_at,g.expires_at,g.revoked_at from complimentary_access_grants g where g.workspace_id=:workspace or (g.scope='USER' and g.user_id=:owner) order by g.created_at desc limit 20",new HashMap<>(p){{put("owner",result.get("ownerId"));}}));
        return result;
    }

    public Page<Map<String,Object>> payments(Map<String,String> query) {
        var p=parameters(query);p.put("workspace",query.getOrDefault("workspaceId",""));
        String status=allowed(query.getOrDefault("status",""),Set.of("","SUCCESS","FAILED","PENDING","CANCELLED","ABANDONED","EXPIRED","PAID","REQUIRES_REVIEW"));p.put("status",status);
        String where="""
            where created_at>=:from and created_at<:to and (:environment='' or environment=:environment)
              and (:purchaseType='' or purchase_type=:purchaseType) and (:workspace='' or cast(workspace_id as text)=:workspace)
              and (:status='' or (:status='SUCCESS' and recognized_settlement) or (:status<>'SUCCESS' and (intent_status=:status or latest_attempt_status=:status)))
              and (lower(workspace_name) like :search or lower(user_email) like :search or lower(user_name) like :search or lower(coalesce(latest_reference,'')) like :search)
            """;
        return page(AdminBillingSql.PAYMENTS,"select * from payment_rows "+where,"select count(*) from payment_rows "+where," order by created_at desc,id",p,query);
    }

    public Map<String,Object> payment(UUID id) {
        var p=parameters(Map.of());p.put("id",id);
        var result=one(AdminBillingSql.PAYMENTS+"select * from payment_rows where id=:id",p);
        // Never return raw provider payloads, authorization/access codes or arbitrary idempotency keys.
        result.put("attempts",rows("select id,attempt_number,internal_reference,provider_reference,environment,status,expected_amount,currency,provider_status,failure_code,failure_message_safe,created_at,completed_at,provider_verified_at from payment_attempts where payment_intent_id=:id order by attempt_number",p));
        result.put("activationHistory",rows("select h.id,h.reason,p.code plan_code,h.effective_from from workspace_subscription_history h join subscription_plans p on p.id=h.plan_id where h.payment_reference in(select internal_reference from payment_attempts where payment_intent_id=:id) order by h.created_at",p));
        result.put("creditPurchase",rows("select p.id,p.pack_code,p.pack_name,p.credits_purchased,p.status,p.credited_at from ai_credit_purchases p join billing_payment_intents i on i.ai_credit_purchase_id=p.id where i.id=:id",p));
        return result;
    }

    public Page<Map<String,Object>> legacyPayments(Map<String,String> query) {
        var p=parameters(query);p.put("workspace",query.getOrDefault("workspaceId",""));
        String cte="""
            with legacy_rows as (select t.id,t.workspace_id,w.name workspace_name,u.email user_email,
              'SUBSCRIPTION' purchase_type,t.plan_code plan_name,t.billing_interval,t.amount base_amount,0 discount_amount,t.amount,t.currency,
              t.environment,t.status intent_status,t.internal_reference latest_reference,t.provider_reference latest_provider_reference,
              t.created_at,t.verified_at latest_verified_at,t.completed_at settled_at,
              (t.status='SUCCESS' and t.verified_at is not null and t.completed_at is not null) recognized_settlement
              from payment_transactions t join workspaces w on w.id=t.workspace_id join users u on u.id=t.initiated_by)
            """;
        String where=" where created_at>=:from and created_at<:to and (:environment='' or environment=:environment) and (:workspace='' or cast(workspace_id as text)=:workspace) and (:status='' or intent_status=:status) and (lower(workspace_name) like :search or lower(user_email) like :search or lower(latest_reference) like :search)";
        return page(cte,"select * from legacy_rows"+where,"select count(*) from legacy_rows"+where," order by created_at desc,id",p,query);
    }

    public Page<Map<String,Object>> promotions(Map<String,String> query) {
        var p=parameters(query);
        String where=" where (:status='' or c.status=:status) and (lower(c.name) like :search or lower(c.code) like :search)";
        return page("","select c.*,u.email created_by_email,(select count(*) from promotion_redemptions r where r.promotion_id=c.id and r.status='REDEEMED') redemptions,(select string_agg(p.name,', ' order by p.name) from promotion_applicable_plans a join subscription_plans p on p.id=a.plan_id where a.promotion_id=c.id) applicable_plans,(select string_agg(a.billing_interval,', ' order by a.billing_interval) from promotion_applicable_intervals a where a.promotion_id=c.id) billing_intervals from promotion_campaigns c join users u on u.id=c.created_by"+where,"select count(*) from promotion_campaigns c"+where," order by c.created_at desc,c.id",p,query);
    }

    public Map<String,Object> promotionImpact(UUID id,Map<String,String> query) {
        var p=parameters(query);p.put("id",id);Map<String,Object> result=new LinkedHashMap<>();
        one("select id from promotion_campaigns where id=:id",p);
        // Read immutable payment/redemption snapshots. Editing today's campaign must not
        // rewrite yesterday's discount or imply that abandoned checkouts collected money.
        result.put("collected",rows(AdminBillingSql.FINANCIAL+"select environment,currency,count(*) payments,sum(base_amount) gross_base,sum(discount_amount) discount_given,sum(amount) collected from financial where promotion_id=:id and recognized_at>=:from and recognized_at<:to and (:environment='' or environment=:environment) group by environment,currency order by environment,currency",p));
        result.put("redemptions",page("","select id,workspace_id,payment_intent_id,status,redeemed_at,discount_amount,currency,ai_credit_grant_id,complimentary_grant_id,snapshot_json::text terms from promotion_redemptions where promotion_id=:id","select count(*) from promotion_redemptions where promotion_id=:id"," order by reserved_at desc,id",p,query));
        result.put("checkoutOutcomes",rows("select i.status intent_status,a.environment,a.status attempt_status,count(*) checkouts from billing_payment_intents i left join lateral(select environment,status from payment_attempts x where x.payment_intent_id=i.id order by attempt_number desc limit 1)a on true where i.promotion_id=:id and i.created_at>=:from and i.created_at<:to group by i.status,a.environment,a.status",p));
        result.put("paymentIntents",rows(AdminBillingSql.PAYMENTS+"select * from payment_rows where promotion_id=:id order by created_at desc limit 20",p));
        result.put("conversionRate",null);result.put("conversionNote","No conversion percentage is inferred without an eligible visitor cohort.");
        return result;
    }

    public Map<String,Object> workspaceCredits(UUID id,Map<String,String> query) {
        var p=parameters(query);p.put("id",id);
        var result=one("select id,name workspace_name from workspaces where id=:id",p);
        result.put("subscription",one(AdminBillingSql.ACCESS+"select * from access_state where workspace_id=:id",p));
        result.put("balance",credits.getBalance(id));result.put("usage",credits.usageSummary(id));
        result.put("ledger",page("","select id,type,bucket,lot_id,credit_amount,balance_before,balance_after,source_type,source_id,ai_request_id,payment_intent_id,promotion_id,created_by,created_at from (select l.*,lot.promotion_id from ai_credit_ledger_entries l left join ai_credit_lots lot on lot.id=l.lot_id) entries where workspace_id=:id","select count(*) from ai_credit_ledger_entries where workspace_id=:id"," order by created_at desc,id",p,query));
        return result;
    }

    public Page<Map<String,Object>> grants(Map<String,String> query) {
        var p=parameters(query);p.put("type",query.getOrDefault("type",""));
        String cte="""
            with grant_rows as (select g.id,g.scope,g.workspace_id,w.name workspace_name,g.user_id,u.email user_email,
              p.code plan_code,p.name plan_name,g.type,g.reason,g.starts_at,g.expires_at,g.revoked_at,g.revocation_reason,
              g.granted_by,actor.email granted_by_email,g.revoked_by,revoker.email revoked_by_email,g.created_at,
              case when g.revoked_at is not null or g.status='REVOKED' then 'REVOKED' when g.starts_at>:now then 'SCHEDULED'
                when g.expires_at<=:now then 'EXPIRED' else 'ACTIVE' end status
              from complimentary_access_grants g left join workspaces w on w.id=g.workspace_id left join users u on u.id=g.user_id
              left join subscription_plans p on p.id=g.plan_id join users actor on actor.id=g.granted_by left join users revoker on revoker.id=g.revoked_by)
            """;
        String where=" where (:status='' or status=:status) and (:type='' or type=:type) and (lower(coalesce(workspace_name,'')) like :search or lower(coalesce(user_email,'')) like :search or cast(workspace_id as text) like :search)";
        return page(cte,"select * from grant_rows"+where,"select count(*) from grant_rows"+where," order by created_at desc,id",p,query);
    }
}
