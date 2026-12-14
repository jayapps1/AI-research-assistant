import { useState } from "react";
import { Link } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { billingApi } from "../api/endpoints";
import { useWorkspace } from "../features/workspaces/WorkspaceProvider";
import { Button, Card } from "../components/ui";
import {
  AiCreditUsageCard,
  CapacityUsage,
  PaymentEnvironment,
  SubscriptionOverviewCard,
} from "../features/billing/BillingSummaryCards";
import {
  AiCreditLedger,
  CheckoutNotice,
  PaymentHistory,
  PlanComparison,
  PromotionCodeInput,
  type ValidatedOffer,
} from "../features/billing/BillingPurchases";
import {
  moneyLabel,
  numberLabel,
  refreshWorkspaceBilling,
  useBillingSummary,
} from "../features/billing/billingQueries";
import type { PlanAction } from "../features/billing/billingTypes";
import type { PaymentAttemptInitialization } from "../types/api";
import "../features/billing/billing.css";
import {
  SubscriptionActionDialog,
  type Confirmation,
} from "../features/billing/SubscriptionActionDialog";

export function BillingPage() {
  const { selectedWorkspaceId, selectedWorkspace } = useWorkspace();
  // Remount workspace-local forms on selection changes so an old promotion/checkout cannot
  // leak into another workspace. Cached read data is separately keyed by workspace ID.
  return selectedWorkspaceId ? (
    <WorkspaceBilling
      key={selectedWorkspaceId}
      workspaceId={selectedWorkspaceId}
      name={selectedWorkspace?.name ?? "Workspace"}
    />
  ) : (
    <section className="page billing-workspace">
      <h1>Billing & Subscription</h1>
      <Card>
        <h2>Select a workspace to manage billing</h2>
        <p>Plans, usage and payments belong to the selected workspace.</p>
        <Link className="button primary" to="/app/workspaces">
          Select Workspace
        </Link>
      </Card>
    </section>
  );
}

function WorkspaceBilling({
  workspaceId,
  name,
}: {
  workspaceId: string;
  name: string;
}) {
  const client = useQueryClient();
  const { subscription, usage, credits, now } = useBillingSummary(workspaceId);
  const sub = subscription.data;
  const canManage = sub?.canManageBilling === true;
  const [interval, setInterval] = useState("MONTHLY");
  const [offer, setOffer] = useState<ValidatedOffer>();
  const [confirmation, setConfirmation] = useState<Confirmation>();
  const [message, setMessage] = useState("");
  const [checkout, setCheckout] = useState<PaymentAttemptInitialization>();
  const packs = useQuery({
    queryKey: ["billing", workspaceId, "ai-credit-packs"],
    queryFn: () => billingApi.aiCreditPacks(workspaceId),
  });
  const aiUsage = useQuery({
    queryKey: ["billing", workspaceId, "ai-usage"],
    queryFn: () => billingApi.aiUsage(workspaceId),
    refetchInterval: 30_000,
  });
  const refresh = () => refreshWorkspaceBilling(client, workspaceId);
  const lifecycle = useMutation({
    mutationFn: (
      action: "cancel" | "undoCancellation" | "cancelScheduledChange",
    ) => billingApi[action](workspaceId),
    onSuccess: async (_, action) => {
      setConfirmation(undefined);
      setMessage(
        action === "cancel"
          ? "Cancellation scheduled. Access continues until period end."
          : action === "undoCancellation"
            ? "Cancellation removed. Your current subscription remains active until its normal period end."
            : "Scheduled change cancelled.",
      );
      await refresh();
    },
  });
  const purchase = useMutation({
    mutationFn: async (
      selection: Exclude<Confirmation, { kind: "cancel" }>,
    ): Promise<PaymentAttemptInitialization | Record<string, unknown>> => {
      if (selection.kind === "pack")
        return billingApi.buyAiCreditPack(
          workspaceId,
          selection.code,
          offer?.purchaseType === "AI_CREDIT_PACK" &&
            offer.target === selection.code
            ? offer.code
            : undefined,
        );
      const action = selection.action;
      // RENEW and SCHEDULE are backend instructions. Do not extend dates, rank plans or
      // activate the target locally. Early renewal must preserve the current paid period.
      if (action.action === "SCHEDULE")
        return billingApi.scheduleChange(workspaceId, {
          planCode: action.planCode,
          billingInterval: action.billingInterval,
        });
      return billingApi.initialize(workspaceId, {
        planCode: action.planCode,
        billingInterval: action.billingInterval,
        promotionCode:
          offer?.purchaseType === "SUBSCRIPTION" &&
          offer.target === action.planCode &&
          offer.interval === action.billingInterval
            ? offer.code
            : undefined,
      });
    },
    onSuccess: async (data, selection) => {
      setConfirmation(undefined);
      if (selection.kind === "plan" && selection.action.action === "SCHEDULE")
        setMessage(
          "Plan change scheduled. Your current access continues until period end.",
        );
      else {
        // Initializing TEST checkout grants nothing. Only the verified result page or a
        // server refresh may update access and credits; never optimistically activate a plan.
        setCheckout(data as PaymentAttemptInitialization);
        setMessage(
          "Checkout initialized. Complete payment in Paystack, then refresh payment status.",
        );
      }
      await refresh();
    },
  });
  const pending = lifecycle.isPending || purchase.isPending;
  const choose = (action: PlanAction, targetName: string) => {
    setConfirmation({ kind: "plan", action, name: targetName });
    setMessage("");
  };
  const renew = () => {
    const action = sub?.planActions?.find(
      (a) =>
        a.action === "RENEW" &&
        a.planCode === sub.paidPlanCode &&
        a.billingInterval === sub.billingInterval,
    );
    if (action)
      choose(action, sub?.paidPlanName ?? sub?.planName ?? action.planCode);
  };
  return (
    <section className="page billing-workspace">
      <header className="billing-card-heading">
        <div>
          <p className="billing-eyebrow">{name}</p>
          <h1>Billing & Subscription</h1>
          <p className="muted">
            Your plan, research capacity and AI allowance in one place.
          </p>
        </div>
        <Button
          variant="secondary"
          disabled={subscription.isFetching}
          onClick={() => void refresh()}
        >
          Refresh Status
        </Button>
      </header>
      <PaymentEnvironment environment={sub?.paymentEnvironment} />
      <nav className="billing-section-nav" aria-label="Billing sections">
        {["Overview", "Usage", "Credits", "Plans", "Payments", "Settings"].map(
          (section) => (
            <a key={section} href={`#billing-${section.toLowerCase()}`}>
              {section === "Credits"
                ? "AI Credits"
                : section === "Settings"
                  ? "Subscription Settings"
                  : section}
            </a>
          ),
        )}
      </nav>
      {message && (
        <p className="billing-notice" role="status">
          {message}
        </p>
      )}
      {(lifecycle.isError || purchase.isError) && (
        <p role="alert">
          Unable to update billing or initialize checkout. Please refresh and
          try again.
        </p>
      )}
      <CheckoutNotice
        checkout={checkout}
        environment={sub?.paymentEnvironment}
      />
      {subscription.isLoading ? (
        <Card>
          <p role="status">Loading subscription information…</p>
        </Card>
      ) : subscription.isError ? (
        <Card>
          <p role="alert">Unable to load subscription information.</p>
          <Button onClick={() => subscription.refetch()}>
            Retry subscription
          </Button>
        </Card>
      ) : (
        sub && <SubscriptionOverviewCard subscription={sub} now={now} />
      )}
      {sub?.canManageBilling === false && (
        <p className="billing-notice">
          You can view your workspace plan and usage. Ask a workspace owner or
          administrator to manage billing.
        </p>
      )}
      <Card id="billing-usage">
        <h2>Research capacity</h2>
        <p className="muted">
          Current capacity, separate from your period-based AI allowance.
          Projects, sources and storage do not reset each month.
        </p>
        {usage.isLoading ? (
          <p role="status">Loading capacity usage…</p>
        ) : usage.isError ? (
          <p role="alert">Unable to load capacity usage.</p>
        ) : (
          <CapacityUsage usage={usage.data} />
        )}
      </Card>
      <Card>
        <h2>AI Usage</h2>
        {credits.isLoading ? (
          <p role="status">Loading AI credits…</p>
        ) : credits.isError ? (
          <p role="alert">Unable to load AI credit balance.</p>
        ) : (
          <AiCreditUsageCard credits={credits.data} now={now} />
        )}
        <h3>Usage by activity</h3>
        {aiUsage.isLoading ? (
          <p role="status">Loading AI usage…</p>
        ) : aiUsage.isError ? (
          <p role="alert">Unable to load AI usage details.</p>
        ) : Object.keys(aiUsage.data?.byCategory ?? {}).length ? (
          <dl className="billing-facts">
            {Object.entries(aiUsage.data!.byCategory).map(
              ([category, amount]) => (
                <div key={category}>
                  <dt>{category.replaceAll("_", " ")}</dt>
                  <dd>{numberLabel(amount)}</dd>
                </div>
              ),
            )}
          </dl>
        ) : (
          <p className="muted">
            No recorded AI activity in this allowance window.
          </p>
        )}
      </Card>
      <Card id="billing-credits">
        <h2>Buy More AI Credits</h2>
        <p className="muted">
          Top up without changing your subscription. Packs and prices are
          configured by the service.
        </p>
        {packs.isLoading ? (
          <p role="status">Loading credit packs…</p>
        ) : packs.isError ? (
          <p role="alert">Unable to load AI credit packs.</p>
        ) : !packs.data?.some((p) => p.active) ? (
          <p>No credit packs are currently available.</p>
        ) : (
          <div className="billing-plans">
            {packs.data
              .filter((p) => p.active)
              .map((pack) => (
                <article className="billing-plan" key={pack.code}>
                  <h3>{pack.name}</h3>
                  <p>{numberLabel(pack.creditAmount)} credits</p>
                  <p className="muted">{pack.description}</p>
                  <Button
                    disabled={!canManage || pending}
                    onClick={() =>
                      setConfirmation({
                        kind: "pack",
                        code: pack.code,
                        name: pack.name,
                        price: pack.priceAmount,
                        currency: pack.currency,
                        credits: pack.creditAmount,
                      })
                    }
                  >
                    Buy for {moneyLabel(pack.priceAmount, pack.currency)}
                  </Button>
                </article>
              ))}
          </div>
        )}
      </Card>
      <PlanComparison
        subscription={sub}
        interval={interval}
        onInterval={(value) => {
          setInterval(value);
          setOffer(undefined);
        }}
        onChoose={choose}
        disabled={!canManage || pending}
      />
      <PromotionCodeInput
        key={interval}
        workspaceId={workspaceId}
        interval={interval}
        onOffer={setOffer}
        disabled={!canManage || pending}
      />
      <Card id="billing-settings">
        <h2>Subscription Settings</h2>
        <p className="muted">
          Existing projects and research files are preserved when your
          subscription ends or changes.
        </p>
        <div className="billing-actions">
          {sub?.canRenew && (
            <Button disabled={!canManage || pending} onClick={renew}>
              Renew Subscription
            </Button>
          )}
          {sub?.canCancel && (
            <Button
              variant="secondary"
              disabled={!canManage || pending}
              onClick={() => setConfirmation({ kind: "cancel" })}
            >
              Cancel Subscription
            </Button>
          )}
          {sub?.canUndoCancellation && (
            <Button
              variant="secondary"
              disabled={!canManage || pending}
              onClick={() => lifecycle.mutate("undoCancellation")}
            >
              Keep My Subscription
            </Button>
          )}
          {sub?.scheduledChange && (
            <Button
              variant="secondary"
              disabled={!canManage || pending}
              onClick={() => lifecycle.mutate("cancelScheduledChange")}
            >
              Cancel Scheduled Change
            </Button>
          )}
        </div>
        <label>
          Plan or billing interval
          <select
            className="select"
            value=""
            disabled={!canManage || pending}
            onChange={(e) => {
              const action = sub?.planActions?.find(
                (a) => `${a.planCode}:${a.billingInterval}` === e.target.value,
              );
              if (action) choose(action, action.planCode);
            }}
          >
            <option value="">Choose an action</option>
            {sub?.planActions?.map((action) => (
              <option
                key={`${action.planCode}:${action.billingInterval}`}
                value={`${action.planCode}:${action.billingInterval}`}
              >
                {action.action === "SCHEDULE"
                  ? "Schedule"
                  : action.action === "RENEW"
                    ? "Renew"
                    : "Pay for"}{" "}
                {action.planCode} / {action.billingInterval}
              </option>
            ))}
          </select>
        </label>
      </Card>
      <PaymentHistory
        workspaceId={workspaceId}
        canManage={canManage}
        onCheckout={setCheckout}
      />
      <AiCreditLedger workspaceId={workspaceId} />
      <SubscriptionActionDialog
        confirmation={confirmation}
        sub={sub}
        pending={pending}
        hasError={lifecycle.isError || purchase.isError}
        onClose={() => !pending && setConfirmation(undefined)}
        onConfirm={() =>
          confirmation?.kind === "cancel"
            ? lifecycle.mutate("cancel")
            : confirmation && purchase.mutate(confirmation)
        }
      />
    </section>
  );
}
