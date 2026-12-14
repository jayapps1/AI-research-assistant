package com.researchassistant.billing.admin;

/** Read projections over the existing billing tables; no parallel billing state is stored. */
final class AdminBillingSql {
    private AdminBillingSql() {}

    // Match EntitlementService/findCurrentEffective: time-valid grants take precedence;
    // expired paid rows without valid grace fall back to Basic, even before maintenance runs.
    static final String ACCESS = """
        with access_state as (
          select w.id workspace_id,w.name workspace_name,u.id owner_id,u.email owner_email,
            concat_ws(' ',u.first_name,u.last_name) owner_name,
            s.id subscription_id,sp.code stored_plan,sp.name stored_plan_name,
            s.billing_interval,s.status stored_status,s.access_source stored_source,
            s.current_period_start period_start,s.current_period_end period_end,s.cancel_at,s.grace_period_ends_at,
            coalesce(gp.code,ep.code,'FREE') effective_plan,coalesce(gp.name,ep.name,'Basic') effective_plan_name,
            coalesce(g.type,e.access_source,'FREE_DEFAULT') access_source,g.id grant_id,g.expires_at access_expires_at,
            case when s.billing_interval<>'NONE' and ((s.status in ('ACTIVE','TRIALING') and s.current_period_end<=:now)
                 or (s.status='PAST_DUE' and (s.grace_period_ends_at is null or s.grace_period_ends_at<=:now))) then 'EXPIRED'
                 else coalesce(s.status,'ACTIVE') end status,
            case when e.access_source='PAID' then ep.code end paid_plan,
            c.id scheduled_change_id,c.change_type,c.effective_at change_effective_at,tp.name target_plan,c.target_billing_interval,
            (s.access_source='PAID' and s.status='ACTIVE' and s.current_period_end>:now and s.cancel_at is null) can_cancel,
            (s.access_source='PAID' and s.status='ACTIVE' and s.current_period_end>:now and s.cancel_at is not null) can_undo_cancellation,
            (c.id is not null) can_cancel_scheduled_change,
            exists(select 1 from promotion_redemptions r join promotion_campaigns campaign on campaign.id=r.promotion_id
              where r.complimentary_grant_id=g.id and r.status='REDEEMED' and campaign.promotion_type='FREE_TRIAL') is_trial,
            (select count(*) from research_projects p where p.workspace_id=w.id and p.status not in ('ARCHIVED','TRASHED')) project_usage,
            (select count(*) from documents d join research_projects p on p.id=d.project_id where p.workspace_id=w.id and d.academic_role='RESEARCH_SOURCE' and d.status<>'ARCHIVED') source_usage
          from workspaces w join users u on u.id=w.owner_id
          left join lateral (select * from workspace_subscriptions x where x.workspace_id=w.id order by x.created_at desc,x.id desc limit 1) s on true
          left join subscription_plans sp on sp.id=s.plan_id
          left join lateral (select * from workspace_subscriptions x where x.workspace_id=w.id and x.status in ('ACTIVE','TRIALING','PAST_DUE') and x.current_period_start<=:now
             and (x.billing_interval='NONE' or x.current_period_end>:now or (x.status='PAST_DUE' and x.grace_period_ends_at>:now)) order by x.created_at desc,x.id desc limit 1) e on true
          left join subscription_plans ep on ep.id=e.plan_id
          left join lateral (select x.* from complimentary_access_grants x join subscription_plans p on p.id=x.plan_id
             where (x.workspace_id=w.id or (x.scope='USER' and x.user_id=w.owner_id)) and x.status in ('ACTIVE','SCHEDULED')
             and x.revoked_at is null and x.starts_at<=:now and (x.expires_at is null or x.expires_at>:now)
             order by coalesce(p.tier_rank,2147483647) desc,x.created_at desc limit 1) g on true
          left join subscription_plans gp on gp.id=g.plan_id
          left join lateral (select * from subscription_scheduled_changes x where x.workspace_id=w.id and x.status in ('SCHEDULED','PAYMENT_REQUIRED') order by x.requested_at desc limit 1) c on true
          left join subscription_plans tp on tp.id=c.target_plan_id
        )
        """;

    // Recognize each settled intent once, never each retry/callback. TEST and LIVE and
    // currencies stay separate. Access grants, ledger grants and unverified success are not money.
    // Legacy verified/completed records are included only when no modern attempt represents them.
    static final String FINANCIAL = """
        with financial as (
          select i.id,i.workspace_id,i.purchase_type,i.currency,i.expected_amount amount,
            coalesce(i.base_amount_before_discount,i.expected_amount) base_amount,coalesce(i.discount_amount,0) discount_amount,
            a.environment,i.settled_at recognized_at,i.promotion_id,i.ai_credit_purchase_id,
            case when p.status='CREDITED' then p.credits_purchased else 0 end credits_purchased
          from billing_payment_intents i join lateral (
            select x.environment from payment_attempts x where x.payment_intent_id=i.id and x.status='SUCCESS'
              and x.provider_verified_at is not null and lower(x.provider_status)='success'
              and x.expected_amount=i.expected_amount and x.currency=i.currency
            order by x.provider_verified_at,x.attempt_number limit 1
          ) a on true left join ai_credit_purchases p on p.id=i.ai_credit_purchase_id
          where i.status='PAID' and i.settled_at is not null and i.expected_amount>0
          union all
          select t.id,t.workspace_id,'SUBSCRIPTION',t.currency,t.amount,t.amount,0,t.environment,t.completed_at,null::uuid,null::uuid,0
          from payment_transactions t where t.status='SUCCESS' and t.verified_at is not null and t.completed_at is not null and t.amount>0
            and t.type in ('SUBSCRIPTION_PURCHASE','SUBSCRIPTION_RENEWAL','PLAN_UPGRADE')
            and not exists(select 1 from payment_attempts a where a.internal_reference=t.internal_reference
              or (a.provider_reference=t.provider_reference and a.environment=t.environment and a.provider=t.provider))
        )
        """;

    static final String PAYMENTS = """
        with payment_rows as (
          select i.id,i.workspace_id,w.name workspace_name,u.id user_id,u.email user_email,
            concat_ws(' ',u.first_name,u.last_name) user_name,i.purchase_type,p.code plan_code,
            coalesce(cp.pack_name,p.name,'Subscription') plan_name,i.billing_interval,
            coalesce(i.base_amount_before_discount,i.base_amount,i.expected_amount) base_amount,
            coalesce(i.discount_amount,0) discount_amount,i.expected_amount amount,i.currency,
            i.promotion_id,i.promotion_code_snapshot promotion_code,i.promotion_name_snapshot promotion_name,
            i.promotion_type_snapshot promotion_type,i.promotion_value_snapshot promotion_value,
            i.bonus_ai_credits_snapshot bonus_ai_credits,i.status intent_status,i.created_at,i.settled_at,
            a.environment,a.status latest_attempt_status,a.internal_reference latest_reference,a.provider_reference latest_provider_reference,
            a.provider_status latest_provider_status,a.failure_code latest_failure_code,a.failure_message_safe latest_failure_message,
            a.provider_verified_at latest_verified_at,
            (select count(*) from payment_attempts x where x.payment_intent_id=i.id) attempt_count,
            cp.status credit_purchase_status,cp.credited_at,
            (i.status='PAID' and i.settled_at is not null and exists(select 1 from payment_attempts x where x.payment_intent_id=i.id
               and x.status='SUCCESS' and x.provider_verified_at is not null and lower(x.provider_status)='success'
               and x.expected_amount=i.expected_amount and x.currency=i.currency)) recognized_settlement
          from billing_payment_intents i join workspaces w on w.id=i.workspace_id join users u on u.id=i.initiated_by
          left join subscription_plans p on p.id=i.plan_id left join ai_credit_purchases cp on cp.id=i.ai_credit_purchase_id
          left join lateral (select * from payment_attempts x where x.payment_intent_id=i.id order by x.attempt_number desc limit 1) a on true
        )
        """;
}
