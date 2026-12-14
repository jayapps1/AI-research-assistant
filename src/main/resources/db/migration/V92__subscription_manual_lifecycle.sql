ALTER TABLE subscription_plans ADD COLUMN tier_rank integer;
UPDATE subscription_plans SET tier_rank = CASE code WHEN 'FREE' THEN 0 WHEN 'STUDENT' THEN 100 WHEN 'PRO' THEN 200 ELSE NULL END;
ALTER TABLE subscription_plans ADD CONSTRAINT ck_plan_tier_rank CHECK (tier_rank IS NULL OR tier_rank >= 0);
ALTER TABLE workspace_subscriptions ADD COLUMN renewal_mode varchar(30) NOT NULL DEFAULT 'MANUAL';
ALTER TABLE workspace_subscriptions ADD COLUMN grace_period_ends_at timestamptz;
UPDATE workspace_subscriptions SET auto_renew = false;
ALTER TABLE workspace_subscriptions ADD CONSTRAINT ck_subscription_manual_mode CHECK (renewal_mode = 'MANUAL' AND auto_renew = false);
ALTER TABLE workspace_subscriptions ADD CONSTRAINT ck_subscription_grace CHECK (grace_period_ends_at IS NULL OR (grace_period_ends_at > current_period_end AND grace_period_ends_at <= current_period_end + interval '48 hours'));
CREATE INDEX idx_subscription_lifecycle_due ON workspace_subscriptions (current_period_end, workspace_id) WHERE billing_interval <> 'NONE' AND status IN ('ACTIVE','PAST_DUE','TRIALING');

CREATE TABLE subscription_scheduled_changes (
 id uuid PRIMARY KEY,
 workspace_id uuid NOT NULL REFERENCES workspaces(id),
 subscription_id uuid NOT NULL REFERENCES workspace_subscriptions(id),
 change_type varchar(30) NOT NULL CHECK (change_type IN ('DOWNGRADE','INTERVAL_CHANGE')),
 target_plan_id uuid NOT NULL REFERENCES subscription_plans(id),
 target_billing_interval varchar(20) NOT NULL CHECK (target_billing_interval IN ('NONE','MONTHLY','YEARLY')),
 requested_at timestamptz NOT NULL,
 effective_at timestamptz NOT NULL CHECK (effective_at >= requested_at),
 status varchar(30) NOT NULL CHECK (status IN ('SCHEDULED','PAYMENT_REQUIRED','APPLIED','CANCELLED','EXPIRED')),
 requested_by uuid NOT NULL REFERENCES users(id),
 applied_at timestamptz,
 cancelled_at timestamptz,
 reason varchar(80) NOT NULL,
 CHECK ((status <> 'APPLIED' OR applied_at IS NOT NULL) AND (status <> 'CANCELLED' OR cancelled_at IS NOT NULL))
);
CREATE UNIQUE INDEX uk_subscription_pending_change ON subscription_scheduled_changes(workspace_id) WHERE status IN ('SCHEDULED','PAYMENT_REQUIRED');
CREATE INDEX idx_subscription_change_due ON subscription_scheduled_changes(effective_at) WHERE status = 'SCHEDULED';
ALTER TABLE billing_payment_intents ADD COLUMN subscription_id uuid REFERENCES workspace_subscriptions(id);
CREATE INDEX idx_subscription_payment_intents ON billing_payment_intents(subscription_id, status);
ALTER TABLE workspace_subscription_history ADD COLUMN payment_reference varchar(255);
ALTER TABLE workspace_subscription_history ADD COLUMN previous_plan_code varchar(60);

ALTER TABLE payment_idempotency_records ALTER COLUMN scope TYPE varchar(220);
