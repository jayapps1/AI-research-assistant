import { Button, Modal } from "../../components/ui";
import { PlanCheckoutQuote } from "./BillingPurchases";
import { PaymentEnvironment } from "./BillingSummaryCards";
import { dateLabel, moneyLabel, numberLabel } from "./billingQueries";
import type { BillingSubscription, PlanAction } from "./billingTypes";

export type Confirmation =
  | { kind: "cancel" }
  | { kind: "plan"; action: PlanAction; name: string }
  | {
      kind: "pack";
      code: string;
      name: string;
      credits: number;
      price: number;
      currency: string;
    };

export function SubscriptionActionDialog({
  confirmation,
  sub,
  pending,
  hasError,
  onClose,
  onConfirm,
}: {
  confirmation?: Confirmation;
  sub?: BillingSubscription;
  pending: boolean;
  hasError: boolean;
  onClose: () => void;
  onConfirm: () => void;
}) {
  return (
    <Modal
      title={
        confirmation?.kind === "cancel"
          ? "Cancel at period end?"
          : confirmation?.kind === "pack"
            ? "Buy AI credits"
            : confirmation?.kind === "plan" &&
                confirmation.action.action === "SCHEDULE"
              ? "Schedule plan change"
              : "Confirm subscription checkout"
      }
      open={Boolean(confirmation)}
      onClose={onClose}
      closeDisabled={pending}
      className="billing-confirmation"
      footer={
        <>
          <Button variant="secondary" disabled={pending} onClick={onClose}>
            {confirmation?.kind === "cancel" ? "Keep Subscription" : "Go back"}
          </Button>
          <Button disabled={pending} onClick={onConfirm}>
            {pending
              ? "Processing…"
              : confirmation?.kind === "cancel"
                ? "Cancel at Period End"
                : confirmation?.kind === "plan" &&
                    confirmation.action.action === "SCHEDULE"
                  ? "Confirm scheduled change"
                  : "Continue to Paystack"}
          </Button>
        </>
      }
    >
      {confirmation?.kind === "cancel" ? (
        <>
          <p>
            Your {sub?.paidPlanName ?? sub?.planName} subscription remains
            active until <strong>{dateLabel(sub?.periodEnd)}</strong>.
          </p>
          <p>
            After that, your workspace will return to Basic unless you renew or
            have another valid access grant.
          </p>
          <p>
            <strong>
              Your projects and research files will NOT be deleted.
            </strong>
          </p>
        </>
      ) : confirmation?.kind === "pack" ? (
        <>
          <h3>{confirmation.name}</h3>
          <p>
            {numberLabel(confirmation.credits)} credits ·{" "}
            {moneyLabel(confirmation.price, confirmation.currency)}
          </p>
          <p>
            Credits are added only after verified payment. A validated eligible
            promotion will be rechecked at checkout.
          </p>
        </>
      ) : confirmation?.kind === "plan" ? (
        <>
          <h3>{confirmation.name}</h3>
          <p>{confirmation.action.billingInterval}</p>
          {confirmation.action.action !== "SCHEDULE" && (
            <PlanCheckoutQuote action={confirmation.action} />
          )}
          {confirmation.action.action === "SCHEDULE" ? (
            <>
              <p>
                This change takes effect after your current period ends on{" "}
                {dateLabel(sub?.periodEnd)}. Current access continues until
                then.
              </p>
              <p>
                {confirmation.action.billingInterval === "NONE"
                  ? "Existing content is preserved. New activity becomes subject to Basic limits."
                  : "Payment is required for the next paid period. Paid access is not guaranteed without verified payment."}
              </p>
            </>
          ) : confirmation.action.action === "RENEW" ? (
            <p>
              Early renewal extends access using backend renewal rules. Your
              current period will not be shortened.
            </p>
          ) : (
            <p>
              Upgrade takes effect after successful payment. A new billing
              period starts immediately on successful upgrade. No proration in
              this release.
            </p>
          )}
        </>
      ) : null}
      {hasError && (
        <p role="alert">
          Unable to complete this action. Please try again. Your research
          remains safe.
        </p>
      )}
      {confirmation?.kind !== "cancel" && (
        <PaymentEnvironment environment={sub?.paymentEnvironment} />
      )}
    </Modal>
  );
}
