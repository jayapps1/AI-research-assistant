import { Link } from "react-router-dom";
import { Badge, Card } from "../../components/ui";
import type { AiCreditBalance } from "../../types/api";
import type {
  BillingSubscription,
  BillingUsage,
  CapacityMetric,
} from "./billingTypes";
import {
  countdown,
  dateLabel,
  moneyLabel,
  numberLabel,
  useBillingSummary,
  words,
} from "./billingQueries";
import "./billing.css";

export function PaymentEnvironment({ environment }: { environment?: string }) {
  return environment ? (
    <span className="billing-environment">
      <Badge tone={environment === "TEST" ? "warning" : "info"}>
        PAYSTACK {environment}
      </Badge>
      {environment === "TEST" && <span>No real charge.</span>}
    </span>
  ) : null;
}

export function SubscriptionOverviewCard({
  subscription: sub,
  now,
}: {
  subscription: BillingSubscription;
  now: number;
}) {
  // Effective access can come from a grant even when the paid subscription is Basic or expired.
  // Never replace this name/status with the selected pricing card or a checkout result.
  const name =
    sub.effectivePlanName ??
    sub.planName ??
    sub.effectivePlanCode ??
    sub.planCode ??
    "Plan unavailable";
  const expiry = sub.accessExpiresAt;
  const source = sub.accessSource ?? sub.accessType;
  return (
    <Card className="billing-overview" id="billing-overview">
      <div className="billing-card-heading">
        <div>
          <p className="billing-eyebrow">Current Plan</p>
          <h2>{name}</h2>
        </div>
        <Badge tone={sub.status === "PAST_DUE" ? "warning" : "info"}>
          {sub.status ?? "Status unavailable"}
        </Badge>
      </div>
      <p className="billing-price">
        {sub.isComplimentary ? (
          `${words(source)} access`
        ) : sub.billingInterval === "NONE" ? (
          "Free"
        ) : (
          <>
            {moneyLabel(sub.price, sub.currency)}{" "}
            <span className="muted">
              / {sub.billingInterval === "YEARLY" ? "year" : "month"}
            </span>
          </>
        )}
      </p>
      <dl className="billing-facts">
        <div>
          <dt>Billing interval</dt>
          <dd>{words(sub.billingInterval)}</dd>
        </div>
        <div>
          <dt>Access source</dt>
          <dd>{words(source)}</dd>
        </div>
        <div>
          <dt>Period start</dt>
          <dd>{dateLabel(sub.periodStart)}</dd>
        </div>
        <div>
          <dt>Period end</dt>
          <dd>{dateLabel(sub.periodEnd)}</dd>
        </div>
        <div>
          <dt>Renewal</dt>
          <dd>{words(sub.renewalMode)}</dd>
        </div>
        <div>
          <dt>Payment provider</dt>
          <dd>Paystack {sub.paymentEnvironment}</dd>
        </div>
      </dl>
      {sub.isComplimentary && (
        <p className="billing-notice">
          {words(source)}
          {source === "PROMOTIONAL" ? " / trial" : ""}.{" "}
          {expiry ? (
            <>
              Access expires <time dateTime={expiry}>{dateLabel(expiry)}</time>
              {Date.parse(expiry) > now
                ? ` (${Math.ceil((Date.parse(expiry) - now) / 86_400_000)} days remaining)`
                : ". Refreshing access…"}
            </>
          ) : (
            "No access expiry specified."
          )}{" "}
          This access is not a paid purchase.
        </p>
      )}
      {sub.renewalMode === "MANUAL" && (
        <p className="muted">
          Renewal is manual. Your payment method will not be charged
          automatically.
        </p>
      )}
      {sub.renewalReminderDue && (
        <p className="billing-notice" role="status">
          Renewal reminder: your paid period ends {dateLabel(sub.periodEnd)}.
          Renew to continue paid access.
        </p>
      )}
      {sub.status === "PAST_DUE" && (
        <p className="billing-notice" role="status">
          Payment pending. Grace ends {dateLabel(sub.gracePeriodEndsAt)}. Your
          research remains safe.
        </p>
      )}
      {/* Cancellation is a future instruction, not a cancelled current subscription. Keep ACTIVE visible. */}
      {sub.cancellationScheduled && (
        <p className="billing-notice" role="status">
          <strong>Cancellation Scheduled.</strong> Access remains active until{" "}
          {dateLabel(sub.cancelAt)}. Your existing research will not be deleted.
        </p>
      )}
      {sub.scheduledChange && (
        <div className="billing-notice" role="status">
          <strong>Scheduled Change</strong>
          <p>
            {name} →{" "}
            {sub.scheduledChange.targetPlanName ??
              sub.scheduledChange.targetPlanCode}{" "}
            · {words(sub.scheduledChange.targetBillingInterval)}
          </p>
          <p>Effective: {dateLabel(sub.scheduledChange.effectiveAt)}</p>
          <p>
            {sub.scheduledChange.paymentRequired
              ? "Payment required at period end. Without verified payment, Basic applies."
              : "Existing content is preserved. New activity will be subject to Basic limits."}
          </p>
        </div>
      )}
    </Card>
  );
}

function capacityLabel(value: number | null | undefined, unit?: string) {
  if (value === undefined) return "Unavailable";
  if (value === null) return "Unlimited";
  // Unit conversion is display formatting only. Quota decisions and remaining capacity come
  // from the server; even an over-limit workspace keeps its existing files and projects.
  return unit === "BYTES"
    ? `${numberLabel(value / 1024 ** 3)} GB`
    : numberLabel(value);
}
export function CapacityUsage({
  usage,
  compact = false,
}: {
  usage?: BillingUsage;
  compact?: boolean;
}) {
  return (
    <div className={compact ? "billing-capacity compact" : "billing-capacity"}>
      <CapacityMeter
        label="Active Projects"
        metric={usage?.projects}
        restriction="Creating a new active project is disabled."
        preserved="Your existing projects remain available."
        compact={compact}
      />
      <CapacityMeter
        label="Research Sources"
        metric={usage?.sources}
        restriction="Uploading another research source is disabled."
        preserved="Existing sources remain available."
        compact={compact}
      />
      <CapacityMeter
        label="Storage"
        metric={usage?.storage}
        restriction="New storage uploads are disabled until you reduce usage or upgrade."
        preserved="Existing files remain available."
        compact={compact}
      />
    </div>
  );
}
function CapacityMeter({
  label,
  metric,
  restriction,
  preserved,
  compact,
}: {
  label: string;
  metric?: CapacityMetric;
  restriction: string;
  preserved: string;
  compact: boolean;
}) {
  const percent =
    metric?.limit != null && metric.limit > 0
      ? Math.min(100, (metric.used / metric.limit) * 100)
      : 0;
  return (
    <div className="billing-meter">
      <div className="billing-card-heading">
        <strong>{label}</strong>
        <span>
          {metric
            ? `${capacityLabel(metric.used, metric.unit)} / ${capacityLabel(metric.limit, metric.unit)}`
            : "Usage unavailable"}
        </span>
      </div>
      {metric?.limit != null && (
        <progress aria-label={`${label} capacity`} value={percent} max={100} />
      )}
      {!compact && metric && (
        <p className="muted">
          {metric.limit == null
            ? "Unlimited within storage capacity"
            : `${capacityLabel(metric.remaining, metric.unit)} ${metric.unit === "BYTES" ? "remaining" : "slots remaining"}`}{" "}
          · Current capacity
        </p>
      )}
      {metric?.overQuota && (
        <div className="billing-notice" role="status">
          <strong>Your research is safe.</strong>
          {!compact && (
            <>
              <p>
                You are {capacityLabel(metric.overQuotaAmount, metric.unit)}{" "}
                above your allowance.
              </p>
              <p>
                {preserved} {metric.growthAllowed === false && restriction}
              </p>
            </>
          )}
        </div>
      )}
      {!compact && metric?.growthAllowed === false && !metric.overQuota && (
        <p className="muted">
          Capacity reached. {restriction} {preserved}
        </p>
      )}
    </div>
  );
}

export function AiCreditUsageCard({
  credits,
  now,
  compact = false,
}: {
  credits?: AiCreditBalance;
  now: number;
  compact?: boolean;
}) {
  if (!credits?.included)
    return <p className="muted">AI credit balance unavailable.</p>;
  const included = credits.included;
  const percent =
    included.limit != null && included.limit > 0
      ? Math.min(100, ((included.used ?? 0) / included.limit) * 100)
      : 0;
  const state =
    included.limitMode === "DISABLED" || percent >= 100
      ? "Exhausted"
      : percent >= 90
        ? "High"
        : percent >= 70
          ? "Warning"
          : "Normal";
  const resetAt = included.resetAt ?? included.periodEnd;
  return (
    <div className={`billing-ai billing-ai-${state.toLowerCase()}`}>
      <div className="billing-card-heading">
        <strong>Included AI allowance</strong>
        <Badge
          tone={
            state === "Exhausted"
              ? "warning"
              : state === "High" || state === "Warning"
                ? "warning"
                : "info"
          }
        >
          {state}
        </Badge>
      </div>
      <p>
        <strong>{numberLabel(included.used)}</strong> /{" "}
        {numberLabel(included.limit)} used{" "}
        <span className="muted">({Math.round(percent)}%)</span>
      </p>
      <progress aria-label="Included AI usage" value={percent} max={100} />
      <p>{numberLabel(included.remaining)} included credits remaining</p>
      <p className="billing-reset">
        {countdown(resetAt, now)}
        {!compact && resetAt && (
          <>
            {" "}
            · <time dateTime={resetAt}>{dateLabel(resetAt)}</time>
          </>
        )}
      </p>
      {!compact && (
        <>
          {/* Included allowance resets; purchased and promotional buckets have independent lifecycles.
          Never subtract usage again or recompute totalAvailable: reservations are already accounted for. */}
          <dl className="billing-credit-buckets">
            <div>
              <dt>Included</dt>
              <dd>{numberLabel(included.remaining)}</dd>
            </div>
            <div>
              <dt>Purchased Credits</dt>
              <dd>{numberLabel(credits.purchased?.remaining)}</dd>
            </div>
            <div>
              <dt>Promotional Credits</dt>
              <dd>{numberLabel(credits.promotional?.remaining)}</dd>
            </div>
            <div>
              <dt>Total Available</dt>
              <dd>{numberLabel(credits.totalAvailable)}</dd>
            </div>
          </dl>
          {(included.reserved ?? 0) > 0 && (
            <p className="muted">
              {numberLabel(included.reserved)} included credits reserved for
              work in progress.
            </p>
          )}
          {/* A hold reduces spendable credits without consuming the allowance. Do not call
              reserved credits 'used up'; the server releases or reconciles each hold. */}
          {percent < 100 &&
            included.remaining === 0 &&
            (included.reserved ?? 0) > 0 && (
              <p role="status">
                Included credits are reserved for work in progress. Balances
                refresh after those operations finish.
              </p>
            )}
          <p className="muted">
            Unused included credits do not roll over. Purchased credits do not
            expire. Promotional credits follow their grant terms.
          </p>
          {state === "Exhausted" && (
            <div className="billing-notice" role="status">
              <strong>
                You've used your included AI allowance for this period.
              </strong>
              <p>
                {credits.totalAvailable > 0
                  ? "AI will continue from your available promotional or purchased credits."
                  : "AI operations are unavailable until reset or top-up. Your projects and files remain available."}
              </p>
              <a href="#billing-credits">Buy More Credits</a>
            </div>
          )}
        </>
      )}
    </div>
  );
}

export function WorkspaceBillingCard({ workspaceId }: { workspaceId: string }) {
  const { subscription, usage, credits, now } = useBillingSummary(workspaceId);
  return (
    <Card className="workspace-billing-card">
      <div className="billing-card-heading">
        <div>
          <p className="billing-eyebrow">Your workspace plan</p>
          <h2>
            {subscription.data?.effectivePlanName ??
              subscription.data?.planName ??
              subscription.data?.planCode ??
              (subscription.isLoading ? "Loading plan…" : "Plan unavailable")}
          </h2>
        </div>
        <Link className="button secondary" to="/app/billing">
          Manage Plan
        </Link>
      </div>
      {subscription.isError || usage.isError || credits.isError ? (
        <p role="status">
          Some billing information could not be loaded. Open Manage Plan to
          refresh.
        </p>
      ) : null}
      <div className="billing-dashboard-grid">
        <CapacityUsage usage={usage.data} compact />
        <AiCreditUsageCard credits={credits.data} now={now} compact />
      </div>
      {subscription.data?.periodEnd && (
        <p className="muted">
          {subscription.data.cancellationScheduled
            ? "Cancellation scheduled"
            : subscription.data.isComplimentary
              ? "Underlying subscription period ends"
              : "Period ends"}
          : {dateLabel(subscription.data.periodEnd)}
        </p>
      )}
      {subscription.data?.renewalReminderDue && (
        <p role="status">
          Renewal reminder: payment is manual.{" "}
          <Link to="/app/billing">Renew Now</Link>
        </p>
      )}
    </Card>
  );
}
