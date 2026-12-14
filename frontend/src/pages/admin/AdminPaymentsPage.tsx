import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Button, Card, Modal } from "../../components/ui";
import { commercialApi, type Filters } from "../../features/adminBilling/api";
import {
  AdminTable,
  Facts,
  LoadState,
  PageControls,
  ReportFilters,
  SectionRows,
} from "../../features/adminBilling/components";
import { money, text } from "../../features/adminBilling/presentation";

export function AdminPaymentsPage() {
  const [params] = useSearchParams();
  const [filters, setFilters] = useState<Filters>({
    period: "LAST_30_DAYS",
    environment: "",
    status: "",
    purchaseType: "",
    search: "",
    page: 0,
    workspaceId: params.get("workspaceId") ?? "",
  });
  const [selected, setSelected] = useState("");
  const [source, setSource] = useState("intents");
  const ready =
    filters.period !== "CUSTOM" || Boolean(filters.from && filters.to);
  const list = useQuery({
    queryKey: ["admin", "billing", "payments", source, filters],
    queryFn: () =>
      source === "legacy"
        ? commercialApi.legacyPayments(filters)
        : commercialApi.payments(filters),
    enabled: ready,
  });
  const detail = useQuery({
    queryKey: ["admin", "billing", "payment", selected],
    queryFn: () => commercialApi.payment(selected),
    enabled: Boolean(selected),
  });
  return (
    <section className="commercial-page">
      <header>
        <h1>Payments</h1>
        <p>
          Financial transaction inspection. Access support is managed under
          Subscriptions or Complimentary Access.
        </p>
      </header>
      <label>
        Payment records
        <select
          value={source}
          onChange={(event) => {
            setSource(event.target.value);
            setSelected("");
            setFilters({ ...filters, page: 0, purchaseType: "" });
          }}
        >
          <option value="intents">Payment intents and attempts</option>
          <option value="legacy">Legacy transactions</option>
        </select>
      </label>
      {source === "legacy" && (
        <p>
          Legacy records are retained for inspection. Reporting excludes any
          legacy transaction already represented by a payment attempt.
        </p>
      )}
      <ReportFilters
        value={filters}
        onChange={setFilters}
        dates
        search
        environment
        purchaseType={source !== "legacy"}
        statuses={[
          "SUCCESS",
          "FAILED",
          "PENDING",
          "CANCELLED",
          "ABANDONED",
          "EXPIRED",
          "REQUIRES_REVIEW",
        ]}
      />
      {!ready && <p>Select both UTC dates.</p>}
      <LoadState loading={list.isLoading} error={list.isError}>
        <Card>
          <AdminTable
            label="Admin payments"
            data={list.data?.content ?? []}
            columns={[
              { key: "workspaceName", label: "Workspace" },
              { key: "userEmail", label: "Customer" },
              { key: "purchaseType", label: "Purchase Type" },
              { key: "planName", label: "Plan or Credit Pack" },
              { key: "billingInterval", label: "Interval" },
              {
                key: "baseAmount",
                label: "Base",
                render: (r) => money(r.baseAmount, r.currency),
              },
              {
                key: "discountAmount",
                label: "Discount",
                render: (r) => money(r.discountAmount, r.currency),
              },
              {
                key: "amount",
                label: "Final",
                render: (r) => money(r.amount, r.currency),
              },
              { key: "promotionCode", label: "Promotion" },
              { key: "environment", label: "Environment" },
              { key: "intentStatus", label: "Intent Status" },
              { key: "attemptCount", label: "Attempts" },
              { key: "latestAttemptStatus", label: "Latest Attempt" },
              { key: "latestProviderReference", label: "Provider Reference" },
              { key: "createdAt", label: "Created" },
              { key: "latestVerifiedAt", label: "Verified" },
            ]}
            actions={
              source === "legacy"
                ? undefined
                : (r) => (
                    <Button
                      variant="secondary"
                      onClick={() => setSelected(text(r.id))}
                    >
                      View Payment
                    </Button>
                  )
            }
          />
          <PageControls
            data={list.data}
            onPage={(page) => setFilters({ ...filters, page })}
          />
        </Card>
      </LoadState>
      {/* Inspection never exposes a mark-success control. Backend provider verification owns settlement. */}
      <Modal
        title="Payment details"
        open={Boolean(selected)}
        onClose={() => setSelected("")}
        className="commercial-modal commercial-modal-wide"
      >
        <LoadState loading={detail.isLoading} error={detail.isError}>
          {detail.data && (
            <>
              <Facts
                data={detail.data}
                fields={[
                  "id",
                  "workspaceName",
                  "userEmail",
                  "purchaseType",
                  "planName",
                  "billingInterval",
                  "baseAmount",
                  "discountAmount",
                  "amount",
                  "currency",
                  "environment",
                  "intentStatus",
                  "recognizedSettlement",
                  "settledAt",
                  "promotionCode",
                  "promotionName",
                  "promotionType",
                  "promotionValue",
                  "bonusAiCredits",
                  "creditPurchaseStatus",
                  "creditedAt",
                ]}
              />
              <SectionRows
                title="Payment attempts"
                data={detail.data.attempts}
                fields={[
                  "attemptNumber",
                  "internalReference",
                  "providerReference",
                  "environment",
                  "status",
                  "expectedAmount",
                  "currency",
                  "providerStatus",
                  "failureCode",
                  "failureMessageSafe",
                  "providerVerifiedAt",
                ]}
              />
              <SectionRows
                title="Subscription activation result"
                data={detail.data.activationHistory}
                fields={["reason", "planCode", "effectiveFrom"]}
              />
              <SectionRows
                title="AI credit purchase result"
                data={detail.data.creditPurchase}
                fields={[
                  "packName",
                  "creditsPurchased",
                  "status",
                  "creditedAt",
                ]}
              />
              <p>
                Intent ID and attempt numbers provide safe retry context.
                Provider payloads, credentials, checkout access codes and
                arbitrary idempotency keys are not exposed.
              </p>
            </>
          )}
        </LoadState>
      </Modal>
    </section>
  );
}
