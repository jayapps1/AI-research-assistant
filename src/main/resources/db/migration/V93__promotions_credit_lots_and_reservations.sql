CREATE TABLE promotion_campaigns (
 id uuid PRIMARY KEY, name varchar(160) NOT NULL, code varchar(60) NOT NULL UNIQUE CHECK(code=upper(trim(code)) AND code ~ '^[A-Z0-9][A-Z0-9_-]{1,59}$'), description text,
 promotion_type varchar(40) NOT NULL CHECK(promotion_type IN ('PERCENTAGE_DISCOUNT','FIXED_AMOUNT_DISCOUNT','BONUS_AI_CREDITS','PLAN_ACCESS','FREE_TRIAL')),
 status varchar(30) NOT NULL CHECK(status IN ('DRAFT','SCHEDULED','ACTIVE','PAUSED','ENDED','DISABLED')),
 purchase_type varchar(30) NOT NULL CHECK(purchase_type IN ('DIRECT','SUBSCRIPTION','AI_CREDIT_PACK')),
 starts_at timestamptz NOT NULL, ends_at timestamptz NOT NULL CHECK(ends_at>starts_at), currency varchar(10),
 percentage_value numeric(7,4), fixed_amount numeric(12,2), bonus_ai_credits numeric(14,4), credit_expires_at timestamptz, credit_validity_days integer CHECK(credit_validity_days>0),
 access_plan_id uuid REFERENCES subscription_plans(id), access_days integer CHECK(access_days>0),
 new_customers_only boolean NOT NULL DEFAULT false, first_paid_subscription_only boolean NOT NULL DEFAULT false,
 max_redemptions bigint CHECK(max_redemptions>0), max_redemptions_per_workspace bigint CHECK(max_redemptions_per_workspace>0), stackable boolean NOT NULL DEFAULT false CHECK(stackable=false),
 created_by uuid NOT NULL REFERENCES users(id), created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL, paused_at timestamptz,
 CHECK(promotion_type<>'PERCENTAGE_DISCOUNT' OR (percentage_value>0 AND percentage_value<=100 AND purchase_type<>'DIRECT')),
 CHECK(promotion_type<>'FIXED_AMOUNT_DISCOUNT' OR (fixed_amount>0 AND currency IS NOT NULL AND purchase_type<>'DIRECT')),
 CHECK(promotion_type<>'BONUS_AI_CREDITS' OR bonus_ai_credits>0),
 CHECK(promotion_type NOT IN ('PLAN_ACCESS','FREE_TRIAL') OR (access_plan_id IS NOT NULL AND access_days>0 AND purchase_type='DIRECT')),
 CHECK(NOT first_paid_subscription_only OR purchase_type='SUBSCRIPTION')
);
CREATE UNIQUE INDEX uk_promotion_code_ci ON promotion_campaigns(lower(code));
CREATE TABLE promotion_applicable_plans(promotion_id uuid NOT NULL REFERENCES promotion_campaigns(id),plan_id uuid NOT NULL REFERENCES subscription_plans(id),PRIMARY KEY(promotion_id,plan_id));
CREATE TABLE promotion_applicable_intervals(promotion_id uuid NOT NULL REFERENCES promotion_campaigns(id),billing_interval varchar(20) NOT NULL CHECK(billing_interval IN ('MONTHLY','YEARLY','NONE')),PRIMARY KEY(promotion_id,billing_interval));
CREATE TABLE ai_credit_lots (
 id uuid PRIMARY KEY, workspace_id uuid NOT NULL REFERENCES workspaces(id), source_type varchar(60) NOT NULL, source_id uuid, promotion_id uuid REFERENCES promotion_campaigns(id),
 original_amount numeric(14,4) NOT NULL CHECK(original_amount>0),remaining_amount numeric(14,4) NOT NULL CHECK(remaining_amount>=0 AND remaining_amount<=original_amount),
 starts_at timestamptz NOT NULL, expires_at timestamptz CHECK(expires_at IS NULL OR expires_at>starts_at),status varchar(30) NOT NULL CHECK(status IN ('ACTIVE','EXPIRED','CONSUMED')),
 created_at timestamptz NOT NULL,created_by uuid REFERENCES users(id),idempotency_key varchar(180) NOT NULL UNIQUE
);
CREATE INDEX idx_credit_lots_eligible ON ai_credit_lots(workspace_id,status,expires_at);
-- Preserve all historical promotional balances without assigning an invented expiry.
INSERT INTO ai_credit_lots(id,workspace_id,source_type,source_id,original_amount,remaining_amount,starts_at,status,created_at,idempotency_key)
 SELECT gen_random_uuid(),workspace_id,'LEGACY_PROMOTIONAL',id,promotional_balance,promotional_balance,created_at,'ACTIVE',created_at,'LEGACY_PROMOTIONAL:'||id FROM ai_credit_wallets WHERE promotional_balance>0;
CREATE TABLE ai_credit_holds (
 id uuid PRIMARY KEY,workspace_id uuid NOT NULL REFERENCES workspaces(id),estimated_credits numeric(14,4) NOT NULL CHECK(estimated_credits>0),actual_credits numeric(14,4) CHECK(actual_credits>=0),
 period_start timestamptz NOT NULL,period_end timestamptz NOT NULL CHECK(period_end>period_start),allocations_json jsonb NOT NULL CHECK(jsonb_typeof(allocations_json)='array'),
 status varchar(20) NOT NULL CHECK(status IN ('RESERVED','SETTLED','RELEASED')),ai_request_id uuid,created_at timestamptz NOT NULL,completed_at timestamptz
);
CREATE UNIQUE INDEX uk_credit_hold_request ON ai_credit_holds(workspace_id,ai_request_id) WHERE ai_request_id IS NOT NULL;
CREATE INDEX idx_credit_holds_active ON ai_credit_holds(workspace_id,period_start,period_end) WHERE status='RESERVED';
CREATE TABLE promotion_redemptions (
 id uuid PRIMARY KEY,promotion_id uuid NOT NULL REFERENCES promotion_campaigns(id),workspace_id uuid NOT NULL REFERENCES workspaces(id),user_id uuid NOT NULL REFERENCES users(id),
 payment_intent_id uuid UNIQUE REFERENCES billing_payment_intents(id),subscription_id uuid REFERENCES workspace_subscriptions(id),ai_credit_grant_id uuid REFERENCES ai_credit_lots(id),complimentary_grant_id uuid REFERENCES complimentary_access_grants(id),
 status varchar(30) NOT NULL CHECK(status IN ('RESERVED','REDEEMED','RELEASED','EXPIRED','REQUIRES_REVIEW')),
 reserved_at timestamptz NOT NULL,expires_at timestamptz,redeemed_at timestamptz,released_at timestamptz,
 discount_amount numeric(12,2) NOT NULL DEFAULT 0 CHECK(discount_amount>=0),currency varchar(10),snapshot_json jsonb NOT NULL,
 idempotency_key varchar(180) NOT NULL,UNIQUE(workspace_id,idempotency_key)
);
CREATE INDEX idx_promotion_redemption_capacity ON promotion_redemptions(promotion_id,status,expires_at,workspace_id);
ALTER TABLE billing_payment_intents ADD COLUMN promotion_id uuid REFERENCES promotion_campaigns(id);
ALTER TABLE billing_payment_intents ADD COLUMN promotion_code_snapshot varchar(60);
ALTER TABLE billing_payment_intents ADD COLUMN promotion_name_snapshot varchar(160);
ALTER TABLE billing_payment_intents ADD COLUMN promotion_type_snapshot varchar(40);
ALTER TABLE billing_payment_intents ADD COLUMN promotion_value_snapshot numeric(14,4);
ALTER TABLE billing_payment_intents ADD COLUMN base_amount_before_discount numeric(12,2);
ALTER TABLE billing_payment_intents ADD COLUMN discount_amount numeric(12,2);
ALTER TABLE billing_payment_intents ADD COLUMN amount_after_discount numeric(12,2);
ALTER TABLE billing_payment_intents ADD COLUMN bonus_ai_credits_snapshot numeric(14,4);
ALTER TABLE ai_credit_ledger_entries ADD COLUMN lot_id uuid REFERENCES ai_credit_lots(id);
ALTER TABLE ai_credit_ledger_entries ADD COLUMN usage_category varchar(60);
ALTER TABLE ai_credit_ledger_entries ADD COLUMN allowance_period_start timestamptz;
ALTER TABLE ai_credit_ledger_entries ADD COLUMN allowance_period_end timestamptz;
-- The existing ledger now represents included consumption as well as wallet consumption.
DO $$ DECLARE c record; BEGIN FOR c IN SELECT conname FROM pg_constraint WHERE conrelid='ai_credit_ledger_entries'::regclass AND contype='c' AND pg_get_constraintdef(oid) LIKE '%bucket%' LOOP EXECUTE format('ALTER TABLE ai_credit_ledger_entries DROP CONSTRAINT %I',c.conname); END LOOP; END $$;
ALTER TABLE ai_credit_ledger_entries ADD CONSTRAINT ck_ai_credit_ledger_bucket CHECK(bucket IN ('INCLUDED','PROMOTIONAL','PURCHASED'));
CREATE TABLE ai_credit_threshold_notices(workspace_id uuid NOT NULL REFERENCES workspaces(id),period_start timestamptz NOT NULL,threshold integer NOT NULL CHECK(threshold IN (50,80,95,100)),created_at timestamptz NOT NULL,PRIMARY KEY(workspace_id,period_start,threshold));
ALTER TABLE entitlement_overrides ADD COLUMN complimentary_grant_id uuid REFERENCES complimentary_access_grants(id);
CREATE INDEX idx_entitlement_override_grant ON entitlement_overrides(complimentary_grant_id);
