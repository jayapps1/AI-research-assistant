import { useEffect, useRef, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { billingApi } from "../../api/endpoints";
import { publicApi } from "../../api/public";
import { Badge, Button, Card, Modal, Pagination } from "../../components/ui";
import type { PaymentAttemptInitialization } from "../../types/api";
import type { BillingSubscription, PlanAction } from "./billingTypes";
import {
  dateLabel,
  moneyLabel,
  numberLabel,
  refreshWorkspaceBilling,
  safeBillingError,
  trustedCheckoutUrl,
  words,
} from "./billingQueries";
import { PaymentEnvironment } from "./BillingSummaryCards";

export interface ValidatedOffer {
  code: string;
  purchaseType: string;
  target: string;
  interval: string;
}

export function PlanCheckoutQuote({ action }: { action: PlanAction }) {
  const quote = useQuery({
    queryKey: ["billing", "breakdown", action.planCode, action.billingInterval],
    queryFn: () =>
      billingApi.priceBreakdown(action.planCode, action.billingInterval),
  });
  return quote.isLoading ? (
    <p role="status">Loading checkout price…</p>
  ) : quote.isError ? (
    <p role="status">
      Price preview unavailable. The backend will confirm the final amount at
      checkout.
    </p>
  ) : (
    <div className="billing-notice">
      <strong>
        Current price:{" "}
        {moneyLabel(quote.data?.totalAmount, quote.data?.currency)}
      </strong>
      <p className="muted">
        Before any validated promotion. The final checkout quote is
        authoritative.
      </p>
    </div>
  );
}
export function PromotionCodeInput({
  workspaceId,
  interval,
  onOffer,
  disabled,
}: {
  workspaceId: string;
  interval: string;
  onOffer: (offer?: ValidatedOffer) => void;
  disabled: boolean;
}) {
  const client = useQueryClient();
  const [code, setCode] = useState("");
  const [purchaseType, setPurchaseType] = useState("SUBSCRIPTION");
  const [target, setTarget] = useState("");
  const [key, setKey] = useState(() => crypto.randomUUID());
  const [confirmRedemption, setConfirmRedemption] = useState(false);
  const plans = useQuery({
    queryKey: ["public", "pricing"],
    queryFn: publicApi.getPricing,
  });
  const packs = useQuery({
    queryKey: ["billing", workspaceId, "ai-credit-packs"],
    queryFn: () => billingApi.aiCreditPacks(workspaceId),
  });
  const signature = JSON.stringify([code, purchaseType, target, interval]);
  const current = useRef(signature);
  useEffect(() => {
    current.current = signature;
  }, [signature]);
  const preview = useMutation({
    mutationFn: (quoteKey: string) =>
      billingApi
        .validatePromotion(workspaceId, {
          code: code.trim(),
          purchaseType,
          planCode: purchaseType === "SUBSCRIPTION" ? target : undefined,
          creditPackCode:
            purchaseType === "AI_CREDIT_PACK" ? target : undefined,
          billingInterval:
            purchaseType === "SUBSCRIPTION" ? interval : undefined,
        })
        .then((data) => ({ ...data, quoteKey })),
    onSuccess: (data) => {
      // A late response for an old target must not apply to a new checkout. This preview is
      // server-calculated; the backend revalidates final terms when payment is initialized.
      if (data.quoteKey === current.current)
        onOffer(
          data.valid
            ? { code: code.trim(), purchaseType, target, interval }
            : undefined,
        );
    },
  });
  const redeem = useMutation({
    mutationFn: () => billingApi.redeemPromotion(workspaceId, code.trim(), key),
    onSuccess: () => {
      setConfirmRedemption(false);
      return refreshWorkspaceBilling(client, workspaceId);
    },
  });
  const reset = () => {
    preview.reset();
    redeem.reset();
    onOffer(undefined);
    setKey(crypto.randomUUID());
    setConfirmRedemption(false);
  };
  const quote = preview.data?.quoteKey === signature ? preview.data : undefined;
  const currency =
    purchaseType === "SUBSCRIPTION"
      ? plans.data?.find((p) => p.code === target)?.currency
      : packs.data?.find((p) => p.code === target)?.currency;
  return (
    <Card className="billing-promotion">
      <h3>Promotion code</h3>
      <p className="muted">
        Validate a code for a specific plan or credit pack. One promotion per
        checkout.
      </p>
      <div className="billing-form-grid">
        <label>
          Code
          <input
            className="input"
            value={code}
            onChange={(e) => {
              setCode(e.target.value);
              reset();
            }}
            autoComplete="off"
            maxLength={60}
          />
        </label>
        <label>
          Use promotion for
          <select
            className="select"
            value={purchaseType}
            onChange={(e) => {
              setPurchaseType(e.target.value);
              setTarget("");
              reset();
            }}
          >
            <option value="SUBSCRIPTION">Subscription checkout</option>
            <option value="AI_CREDIT_PACK">Credit-pack checkout</option>
            <option value="DIRECT">Access or credit grant</option>
          </select>
        </label>
        {purchaseType !== "DIRECT" && (
          <label>
            Promotion target
            <select
              aria-label="Promotion target"
              className="select"
              value={target}
              onChange={(e) => {
                setTarget(e.target.value);
                reset();
              }}
            >
              <option value="">Choose a target</option>
              {(purchaseType === "SUBSCRIPTION"
                ? plans.data?.filter((p) => p.monthlyPrice > 0)
                : packs.data
              )?.map((p) => (
                <option key={p.code} value={p.code}>
                  Apply to {p.name}
                </option>
              ))}
            </select>
          </label>
        )}
      </div>
      <div className="billing-actions">
        <Button
          variant="secondary"
          disabled={
            disabled ||
            !code.trim() ||
            (purchaseType !== "DIRECT" && !target) ||
            preview.isPending
          }
          onClick={() => preview.mutate(signature)}
        >
          {preview.isPending ? "Validating…" : "Validate promotion"}
        </Button>
        {purchaseType === "DIRECT" && (
          <Button
            disabled={disabled || !code.trim() || redeem.isPending}
            onClick={() => setConfirmRedemption(true)}
          >
            Redeem access or credits
          </Button>
        )}
      </div>
      {quote && (
        <div role="status" className="billing-notice">
          <strong>
            {quote.valid
              ? (quote.promotionName ?? "Eligible promotion")
              : "Promotion unavailable"}
          </strong>
          <p>{quote.userSafeMessage}</p>
          {quote.valid && purchaseType !== "DIRECT" && (
            <>
              <dl className="billing-facts">
                <div>
                  <dt>Base</dt>
                  <dd>{moneyLabel(quote.baseAmount, currency)}</dd>
                </div>
                <div>
                  <dt>Discount</dt>
                  <dd>{moneyLabel(quote.discountAmount, currency)}</dd>
                </div>
                <div>
                  <dt>Amount payable</dt>
                  <dd>{moneyLabel(quote.finalAmount, currency)}</dd>
                </div>
                <div>
                  <dt>Bonus credits</dt>
                  <dd>{numberLabel(quote.bonusCredits)}</dd>
                </div>
              </dl>
              <p>Validated code will apply to this target at checkout.</p>
            </>
          )}
        </div>
      )}
      {redeem.isSuccess && (
        <p role="status">
          Promotion redeemed. Access and credits have been refreshed.
        </p>
      )}
      {(preview.isError || redeem.isError) && (
        <p role="alert">
          {safeBillingError(
            preview.error ?? redeem.error,
            "Unable to validate or redeem promotion code. Please try again.",
          )}
        </p>
      )}
      <Modal
        title="Redeem promotion"
        open={confirmRedemption}
        onClose={() => !redeem.isPending && setConfirmRedemption(false)}
        closeDisabled={redeem.isPending}
        className="billing-confirmation"
        footer={
          <>
            <Button
              variant="secondary"
              disabled={redeem.isPending}
              onClick={() => setConfirmRedemption(false)}
            >
              Go back
            </Button>
            <Button
              disabled={redeem.isPending || disabled}
              onClick={() => redeem.mutate()}
            >
              Confirm promotion
            </Button>
          </>
        }
      >
        <p>
          Redeem <strong>{code.trim()}</strong> for this workspace?
        </p>
        <p>
          The server will validate eligibility and grant only the access or
          credits defined by this offer. This does not create a paid
          subscription.
        </p>
        {redeem.isError && (
          <p role="alert">
            Unable to redeem promotion. Please check the code and try again.
          </p>
        )}
      </Modal>
    </Card>
  );
}

export function PlanComparison({
  subscription,
  interval,
  onInterval,
  onChoose,
  disabled,
}: {
  subscription?: BillingSubscription;
  interval: string;
  onInterval: (value: string) => void;
  onChoose: (action: PlanAction, name: string) => void;
  disabled: boolean;
}) {
  const plans = useQuery({
    queryKey: ["public", "pricing"],
    queryFn: publicApi.getPricing,
  });
  return (
    <Card id="billing-plans">
      <div className="billing-card-heading">
        <div>
          <h2>Plans</h2>
          <p className="muted">Choose the capacity that fits your research.</p>
        </div>
        <label>
          Billing interval
          <select
            className="select"
            value={interval}
            onChange={(e) => onInterval(e.target.value)}
          >
            <option value="MONTHLY">Monthly</option>
            <option value="YEARLY">Yearly</option>
          </select>
        </label>
      </div>
      {plans.isLoading ? (
        <p role="status">Loading plans…</p>
      ) : plans.isError ? (
        <p role="alert">Unable to load subscription plans.</p>
      ) : (
        <div className="billing-plans">
          {plans.data?.map((plan) => {
            // The server chooses UPGRADE, RENEW or SCHEDULE. Do not rank plan names/codes here.
            const action = subscription?.planActions?.find(
              (a) =>
                a.planCode === plan.code &&
                (a.billingInterval === interval ||
                  a.billingInterval === "NONE"),
            );
            const current =
              plan.code ===
              (subscription?.effectivePlanCode ?? subscription?.planCode);
            return (
              <article
                key={plan.id}
                className={`billing-plan ${current ? "billing-plan-current" : ""}`}
              >
                <div>
                  {current && <Badge tone="info">Current effective plan</Badge>}
                  <h3>{plan.name}</h3>
                  <p className="muted">{plan.description}</p>
                </div>
                <p className="billing-price">
                  {moneyLabel(
                    interval === "YEARLY"
                      ? plan.annualPrice
                      : plan.monthlyPrice,
                    plan.currency,
                  )}{" "}
                  <small>/ {interval === "YEARLY" ? "year" : "month"}</small>
                </p>
                <ul>
                  {plan.features.map((f) => (
                    <li key={f}>{f}</li>
                  ))}
                </ul>
                <Button
                  variant={current ? "secondary" : "primary"}
                  disabled={disabled || !action}
                  onClick={() => action && onChoose(action, plan.name)}
                >
                  {action?.action === "SCHEDULE"
                    ? action.billingInterval === "NONE"
                      ? "Switch to Basic at period end"
                      : `Schedule change to ${plan.name}`
                    : action?.action === "RENEW"
                      ? `Renew ${plan.name}`
                      : action
                        ? `Upgrade to ${plan.name}`
                        : current
                          ? "Current plan"
                          : "Unavailable"}
                </Button>
              </article>
            );
          })}
        </div>
      )}
      <p className="muted">
        Upgrades take effect only after verified payment. A new billing period
        starts on successful upgrade. No proration in this release.
      </p>
    </Card>
  );
}

export function CheckoutNotice({
  checkout,
  environment,
}: {
  checkout?: PaymentAttemptInitialization;
  environment?: string;
}) {
  if (!checkout) return null;
  const url = trustedCheckoutUrl(checkout.authorizationUrl);
  return (
    <div className="billing-notice" role="status">
      <h3>Paystack {environment} Checkout</h3>
      <PaymentEnvironment environment={environment} />
      <p>
        Checkout is ready. Access and credits change only after the backend
        verifies payment.
      </p>
      {url ? (
        <a
          className="button primary"
          href={url}
          target="_blank"
          rel="noopener noreferrer"
        >
          Open Paystack Checkout
        </a>
      ) : (
        <p role="alert">
          Unable to open checkout: untrusted or missing payment URL.
        </p>
      )}
    </div>
  );
}

export function PaymentHistory({
  workspaceId,
  canManage,
  onCheckout,
}: {
  workspaceId: string;
  canManage: boolean;
  onCheckout: (data: PaymentAttemptInitialization) => void;
}) {
  const client = useQueryClient();
  const [page, setPage] = useState(0);
  const [legacyPage, setLegacyPage] = useState(0);
  const payments = useQuery({
    queryKey: ["billing", workspaceId, "payments", page],
    queryFn: () => billingApi.payments(workspaceId, page),
    enabled: canManage,
  });
  const legacy = useQuery({
    queryKey: ["billing", workspaceId, "transactions", legacyPage],
    queryFn: () => billingApi.transactions(workspaceId, legacyPage, 10),
    enabled: canManage,
  });
  const verify = useMutation({
    mutationFn: (reference: string) =>
      billingApi.verifyAttemptByReference(reference),
    onSuccess: () => refreshWorkspaceBilling(client, workspaceId),
  });
  const retry = useMutation({
    mutationFn: (intentId: string) => billingApi.retry(intentId),
    onSuccess: onCheckout,
  });
  const rows = Array.isArray(payments.data?.content)
    ? payments.data.content
    : [];
  const old = Array.isArray(legacy.data?.content) ? legacy.data.content : [];
  return (
    <Card id="billing-payments">
      <h2>Payments</h2>
      <p className="muted">
        Your subscription and credit-pack purchases. TEST transactions are not
        real charges.
      </p>
      {!canManage ? (
        <p>Only workspace owners and administrators can view payments.</p>
      ) : (
        <>
          {payments.isLoading ? (
            <p role="status">Loading payments…</p>
          ) : payments.isError ? (
            <p role="alert">Unable to load payment history.</p>
          ) : !rows.length ? (
            <p>No payments yet.</p>
          ) : (
            <div className="billing-payment-list">
              {rows.map((payment) => (
                <article className="billing-payment" key={payment.id}>
                  <div className="billing-card-heading">
                    <h3>{payment.name}</h3>
                    <Badge
                      tone={payment.status === "PAID" ? "success" : "info"}
                    >
                      {words(payment.status)}
                      {payment.attemptStatus
                        ? ` · ${words(payment.attemptStatus)}`
                        : ""}
                    </Badge>
                  </div>
                  <PaymentEnvironment environment={payment.environment} />
                  <dl className="billing-facts">
                    <div>
                      <dt>Date</dt>
                      <dd>{dateLabel(payment.createdAt)}</dd>
                    </div>
                    <div>
                      <dt>Purchase type</dt>
                      <dd>{words(payment.purchaseType)}</dd>
                    </div>
                    <div>
                      <dt>Billing interval</dt>
                      <dd>{words(payment.billingInterval)}</dd>
                    </div>
                    <div>
                      <dt>Base amount</dt>
                      <dd>
                        {moneyLabel(payment.baseAmount, payment.currency)}
                      </dd>
                    </div>
                    <div>
                      <dt>Discount</dt>
                      <dd>
                        {moneyLabel(payment.discountAmount, payment.currency)}
                      </dd>
                    </div>
                    <div>
                      <dt>Final amount</dt>
                      <dd>
                        {moneyLabel(payment.finalAmount, payment.currency)}
                      </dd>
                    </div>
                  </dl>
                  {payment.promotionCode && (
                    <p>
                      Promotion:{" "}
                      {payment.promotionName ?? payment.promotionCode}
                    </p>
                  )}
                  <p className="billing-reference">{payment.reference}</p>
                  {payment.reference && payment.status !== "PAID" && (
                    <Button
                      variant="secondary"
                      disabled={verify.isPending}
                      onClick={() => verify.mutate(payment.reference!)}
                    >
                      Refresh payment status
                    </Button>
                  )}
                  {payment.attemptStatus === "FAILED" && (
                    <Button
                      variant="secondary"
                      disabled={retry.isPending}
                      onClick={() => retry.mutate(payment.id)}
                    >
                      Pay Again
                    </Button>
                  )}
                </article>
              ))}
            </div>
          )}
          {(payments.data?.totalPages ?? 0) > 1 && (
            <Pagination
              page={page}
              totalPages={payments.data!.totalPages}
              onPageChange={setPage}
            />
          )}
          {verify.isSuccess && (
            <p role="status">Payment status refreshed from the backend.</p>
          )}
          {(verify.isError || retry.isError) && (
            <p role="alert">
              Payment status could not be refreshed or checkout could not be
              initialized. Please try again.
            </p>
          )}
          {legacy.isLoading ? (
            <p role="status">Loading earlier transactions…</p>
          ) : legacy.isError ? (
            <p role="alert">
              Unable to load transaction history. Please refresh or try again
              later.
            </p>
          ) : old.length > 0 ? (
            <>
              <h3>Earlier transactions</h3>
              <div
                className="billing-table-scroll"
                tabIndex={0}
                role="region"
                aria-label="Earlier payment transactions"
              >
                <table>
                  <thead>
                    <tr>
                      <th>Date</th>
                      <th>Reference</th>
                      <th>Plan</th>
                      <th>Interval</th>
                      <th>Amount</th>
                      <th>Status</th>
                      <th>Environment</th>
                    </tr>
                  </thead>
                  <tbody>
                    {old.map((tx) => (
                      <tr key={tx.id}>
                        <td>{dateLabel(tx.createdAt)}</td>
                        <td>{tx.reference}</td>
                        <td>{tx.planCode}</td>
                        <td>{words(tx.billingInterval)}</td>
                        <td>{moneyLabel(tx.amount, tx.currency)}</td>
                        <td>{tx.status}</td>
                        <td>{tx.environment}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              {legacy.data!.totalPages > 1 && (
                <Pagination
                  page={legacyPage}
                  totalPages={legacy.data!.totalPages}
                  onPageChange={setLegacyPage}
                />
              )}
            </>
          ) : (
            <p>No payment transactions yet.</p>
          )}
        </>
      )}
    </Card>
  );
}

export function AiCreditLedger({ workspaceId }: { workspaceId: string }) {
  const [page, setPage] = useState(0);
  const ledger = useQuery({
    queryKey: ["billing", workspaceId, "ai-credit-ledger", page],
    queryFn: () => billingApi.aiCreditLedger(workspaceId, page, 10),
  });
  return (
    <Card>
      <h3>AI Credit Activity</h3>
      {ledger.isLoading ? (
        <p role="status">Loading AI credit activity…</p>
      ) : ledger.isError ? (
        <p role="alert">Unable to load AI credit activity.</p>
      ) : !ledger.data?.content?.length ? (
        <p>No AI credit activity yet.</p>
      ) : (
        <>
          <div
            className="billing-table-scroll"
            tabIndex={0}
            role="region"
            aria-label="AI credit ledger"
          >
            <table>
              <thead>
                <tr>
                  <th>Date</th>
                  <th>Activity</th>
                  <th>Bucket</th>
                  <th>Credits</th>
                  <th>Balance after</th>
                </tr>
              </thead>
              <tbody>
                {ledger.data.content.map((entry) => (
                  <tr key={entry.id}>
                    <td>{dateLabel(entry.createdAt)}</td>
                    <td>{words(entry.type)}</td>
                    <td>{words(entry.bucket)}</td>
                    <td>
                      {["CONSUMPTION", "EXPIRY"].includes(entry.type)
                        ? "−"
                        : "+"}
                      {numberLabel(entry.creditAmount)}
                    </td>
                    <td>{numberLabel(entry.balanceAfter)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {ledger.data.totalPages > 1 && (
            <Pagination
              page={page}
              totalPages={ledger.data.totalPages}
              onPageChange={setPage}
            />
          )}
        </>
      )}
    </Card>
  );
}
