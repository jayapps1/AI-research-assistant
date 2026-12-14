import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { adminApi } from "../../api/endpoints";
import { Button, Card, Modal } from "../../components/ui";
import {
  commercialApi,
  type AdminRow,
  type Filters,
} from "../../features/adminBilling/api";
import {
  AdminTable,
  BusinessFormDialog,
  Facts,
  LoadState,
  PageControls,
  ReportFilters,
  SectionRows,
  type FormField,
} from "../../features/adminBilling/components";
import {
  human,
  inputDate,
  object,
  rows,
  text,
  utc,
} from "../../features/adminBilling/presentation";
import { useCommercialMutation } from "../../features/adminBilling/useCommercialMutation";
const statuses = [
  "DRAFT",
  "SCHEDULED",
  "ACTIVE",
  "PAUSED",
  "ENDED",
  "DISABLED",
];
const yesNo = [
  ["false", "No"],
  ["true", "Yes"],
] as const;
export function AdminPromotionsPage() {
  const [filters, setFilters] = useState<Filters>({
    search: "",
    status: "",
    page: 0,
  });
  const [impactFilters, setImpactFilters] = useState<Filters>({
    period: "LAST_30_DAYS",
    page: 0,
  });
  const [selected, setSelected] = useState("");
  const [editor, setEditor] = useState<AdminRow>();
  const [transition, setTransition] = useState<AdminRow>();
  const [message, setMessage] = useState("");
  const list = useQuery({
    queryKey: ["admin", "billing", "promotions", filters],
    queryFn: () => commercialApi.promotions(filters),
  });
  const plans = useQuery({
    queryKey: ["admin", "subscription-plans"],
    queryFn: adminApi.plans,
  });
  const detail = useQuery({
    queryKey: ["admin", "billing", "promotion", selected],
    queryFn: () => commercialApi.promotion(selected),
    enabled: Boolean(selected),
  });
  const impact = useQuery({
    queryKey: ["admin", "billing", "promotion-impact", selected, impactFilters],
    queryFn: () => commercialApi.promotionImpact(selected, impactFilters),
    enabled:
      Boolean(selected) &&
      (impactFilters.period !== "CUSTOM" ||
        Boolean(impactFilters.from && impactFilters.to)),
  });
  const save = useCommercialMutation(
    (v: Record<string, string>) => {
      const body: AdminRow = {
        ...v,
        startsAt: utc(v.startsAt),
        endsAt: utc(v.endsAt),
        stackable: false,
        newCustomersOnly: v.newCustomersOnly === "true",
        firstPaidSubscriptionOnly: v.firstPaidSubscriptionOnly === "true",
        applicablePlanIds: (v.applicablePlanIds ?? "")
          .split(",")
          .filter(Boolean),
        applicableBillingIntervals: (v.applicableBillingIntervals ?? "")
          .split(",")
          .filter(Boolean),
      };
      for (const key of [
        "percentageValue",
        "fixedAmount",
        "bonusAiCredits",
        "creditValidityDays",
        "accessDays",
        "maxRedemptions",
        "maxRedemptionsPerWorkspace",
      ])
        body[key] = v[key] ? Number(v[key]) : null;
      body.accessPlanId = v.accessPlanId || null;
      body.currency = v.currency || null;
      return commercialApi.savePromotion(
        editor?.id ? text(editor.id) : undefined,
        body,
      );
    },
    () => {
      setEditor(undefined);
      setMessage("Campaign saved. Historical checkout terms are unchanged.");
    },
  );
  const status = useCommercialMutation(
    () =>
      commercialApi.promotionStatus(
        text(transition?.id),
        text(transition?.next),
      ),
    () => {
      setTransition(undefined);
      setMessage("Campaign status updated.");
    },
  );
  const fields: FormField[] = [
    { key: "code", label: "Promotion code", required: true },
    { key: "name", label: "Campaign name", required: true },
    { key: "description", label: "Description", type: "textarea" },
    {
      key: "promotionType",
      label: "Promotion type",
      required: true,
      options: [
        "PERCENTAGE_DISCOUNT",
        "FIXED_AMOUNT_DISCOUNT",
        "BONUS_AI_CREDITS",
        "PLAN_ACCESS",
        "FREE_TRIAL",
      ].map((v) => [v, human(v)] as const),
    },
    {
      key: "purchaseType",
      label: "Purchase type",
      required: true,
      options: [
        ["DIRECT", "Direct access or credits"],
        ["SUBSCRIPTION", "Subscription"],
        ["AI_CREDIT_PACK", "AI credit pack"],
      ],
    },
    {
      key: "status",
      label: "Initial status",
      required: true,
      options: [
        ["DRAFT", "Draft"],
        ["SCHEDULED", "Scheduled"],
        ["ACTIVE", "Active"],
      ],
    },
    {
      key: "startsAt",
      label: "Starts at (UTC)",
      type: "datetime-local",
      required: true,
    },
    {
      key: "endsAt",
      label: "Ends at (UTC)",
      type: "datetime-local",
      required: true,
    },
    { key: "currency", label: "Currency (financial offers)" },
    { key: "percentageValue", label: "Percentage discount", type: "number" },
    { key: "fixedAmount", label: "Fixed discount", type: "number" },
    { key: "bonusAiCredits", label: "Bonus AI credits", type: "number" },
    { key: "creditValidityDays", label: "Bonus validity days", type: "number" },
    {
      key: "accessPlanId",
      label: "Access/trial plan",
      options: (plans.data ?? []).map((p) => [p.id, p.name] as const),
    },
    { key: "accessDays", label: "Access/trial days", type: "number" },
    {
      key: "applicablePlanIds",
      label: "Applicable plans",
      type: "multiselect",
      options: (plans.data ?? []).map((p) => [p.id, p.name] as const),
      help: "Leave empty for all eligible plans.",
    },
    {
      key: "applicableBillingIntervals",
      label: "Applicable intervals",
      type: "multiselect",
      options: [
        ["MONTHLY", "Monthly"],
        ["YEARLY", "Annual"],
      ],
      help: "Leave empty for all eligible intervals.",
    },
    { key: "maxRedemptions", label: "Maximum redemptions", type: "number" },
    {
      key: "maxRedemptionsPerWorkspace",
      label: "Maximum per workspace",
      type: "number",
    },
    { key: "newCustomersOnly", label: "New customers only", options: yesNo },
    {
      key: "firstPaidSubscriptionOnly",
      label: "First paid subscription only",
      options: yesNo,
    },
  ];
  const initial: Record<string, string> = {
    status: "DRAFT",
    purchaseType: "SUBSCRIPTION",
    newCustomersOnly: "false",
    firstPaidSubscriptionOnly: "false",
  };
  if (editor)
    for (const f of fields) {
      const v = editor[f.key];
      if (v != null)
        initial[f.key] =
          f.type === "datetime-local"
            ? inputDate(v)
            : Array.isArray(v)
              ? v.join(",")
              : String(v);
    }
  return (
    <section className="commercial-page">
      <header className="commercial-heading">
        <div>
          <h1>Promotions</h1>
          <p>
            Manage future offers without rewriting historical financial terms.
          </p>
        </div>
        <Button onClick={() => setEditor({})}>Create Promotion</Button>
      </header>
      <ReportFilters
        value={filters}
        onChange={setFilters}
        search
        statuses={statuses}
      />
      {message && <p role="status">{message}</p>}
      <LoadState loading={list.isLoading} error={list.isError}>
        <Card>
          <AdminTable
            label="Promotion campaigns"
            data={list.data?.content ?? []}
            columns={[
              { key: "code", label: "Code" },
              { key: "name", label: "Name" },
              {
                key: "promotionType",
                label: "Type",
                render: (r) => human(r.promotionType),
              },
              { key: "status", label: "Status" },
              { key: "applicablePlans", label: "Applicable Plans" },
              { key: "billingIntervals", label: "Intervals" },
              { key: "startsAt", label: "Start UTC" },
              { key: "endsAt", label: "End UTC" },
              { key: "redemptions", label: "Redemptions" },
              { key: "maxRedemptions", label: "Maximum" },
              { key: "percentageValue", label: "Percent Off" },
              { key: "fixedAmount", label: "Fixed Discount" },
              { key: "bonusAiCredits", label: "Bonus Credits" },
              { key: "createdByEmail", label: "Created By" },
            ]}
            actions={(r) => (
              <Button
                variant="secondary"
                onClick={() => {
                  setSelected(text(r.id));
                  setImpactFilters({ ...impactFilters, page: 0 });
                }}
              >
                View Campaign
              </Button>
            )}
          />
          <PageControls
            data={list.data}
            onPage={(page) => setFilters({ ...filters, page })}
          />
        </Card>
      </LoadState>
      <Modal
        title="Promotion details"
        open={Boolean(selected) && !editor && !transition}
        onClose={() => setSelected("")}
        className="commercial-modal commercial-modal-wide"
      >
        <LoadState loading={detail.isLoading} error={detail.isError}>
          {detail.data && (
            <>
              <Facts
                data={detail.data}
                fields={[
                  "code",
                  "name",
                  "description",
                  "promotionType",
                  "purchaseType",
                  "status",
                  "startsAt",
                  "endsAt",
                  "currency",
                  "percentageValue",
                  "fixedAmount",
                  "bonusAiCredits",
                  "accessDays",
                  "creditValidityDays",
                  "newCustomersOnly",
                  "firstPaidSubscriptionOnly",
                  "maxRedemptions",
                  "maxRedemptionsPerWorkspace",
                  "redemptions",
                ]}
              />
              <p>
                Applicable plans:{" "}
                {rows(plans.data)
                  .filter(
                    (p) =>
                      Array.isArray(detail.data!.applicablePlanIds) &&
                      (detail.data!.applicablePlanIds as string[]).includes(
                        text(p.id),
                      ),
                  )
                  .map((p) => text(p.name))
                  .join(", ") || "All eligible plans"}
              </p>
              <p>
                Applicable intervals:{" "}
                {Array.isArray(detail.data.applicableBillingIntervals)
                  ? detail.data.applicableBillingIntervals.join(", ")
                  : "All eligible intervals"}
              </p>
              <div className="commercial-actions">
                {detail.data.status === "DRAFT" && (
                  <Button
                    onClick={() => {
                      setEditor(detail.data);
                      setSelected("");
                    }}
                  >
                    Edit Draft
                  </Button>
                )}
                {(detail.data.status === "DRAFT"
                  ? ["SCHEDULED", "ACTIVE", "DISABLED"]
                  : detail.data.status === "PAUSED"
                    ? ["ACTIVE", "ENDED", "DISABLED"]
                    : ["ACTIVE", "SCHEDULED"].includes(text(detail.data.status))
                      ? ["PAUSED", "ENDED", "DISABLED"]
                      : []
                ).map((next) => (
                  <Button
                    key={next}
                    variant="secondary"
                    onClick={() => {
                      setTransition({ id: selected, next });
                      setSelected("");
                    }}
                  >
                    {next === "ACTIVE"
                      ? detail.data.status === "PAUSED"
                        ? "Resume"
                        : "Activate"
                      : human(next)}
                  </Button>
                ))}
              </div>
              <ReportFilters
                value={impactFilters}
                onChange={setImpactFilters}
                dates
                environment
              />
              <LoadState loading={impact.isLoading} error={impact.isError}>
                <SectionRows
                  title="Collected payment impact — environments separate"
                  data={impact.data?.collected}
                  fields={[
                    "environment",
                    "currency",
                    "payments",
                    "grossBase",
                    "discountGiven",
                    "collected",
                  ]}
                />
                <SectionRows
                  title="Checkout outcomes"
                  data={impact.data?.checkoutOutcomes}
                  fields={[
                    "environment",
                    "intentStatus",
                    "attemptStatus",
                    "checkouts",
                  ]}
                />
                <SectionRows
                  title="Redemptions, bonus and trial grants"
                  data={object(impact.data?.redemptions).content}
                  fields={[
                    "workspaceId",
                    "status",
                    "discountAmount",
                    "currency",
                    "aiCreditGrantId",
                    "complimentaryGrantId",
                    "redeemedAt",
                  ]}
                />
                <PageControls
                  data={
                    impact.data?.redemptions as Parameters<
                      typeof PageControls
                    >[0]["data"]
                  }
                  onPage={(page) =>
                    setImpactFilters({ ...impactFilters, page })
                  }
                />
                <SectionRows
                  title="Campaign payment intents"
                  data={impact.data?.paymentIntents}
                  fields={[
                    "planName",
                    "purchaseType",
                    "amount",
                    "currency",
                    "environment",
                    "intentStatus",
                  ]}
                />
                <p>{text(impact.data?.conversionNote)}</p>
              </LoadState>
            </>
          )}
        </LoadState>
      </Modal>
      {editor && (
        <BusinessFormDialog
          key={text(editor.id)}
          title={editor.id ? "Edit Draft Promotion" : "Create Promotion"}
          fields={fields}
          initial={initial}
          onClose={() => setEditor(undefined)}
          onSubmit={(v) => save.mutate(v)}
          pending={save.isPending}
          error={save.isError}
        >
          <p>
            Historical payment/redemption snapshots are immutable. Ending or
            disabling preserves campaign history; there is no hard-delete
            action.
          </p>
        </BusinessFormDialog>
      )}
      {transition && (
        <BusinessFormDialog
          title={`${human(transition.next)} promotion`}
          fields={[]}
          onClose={() => setTransition(undefined)}
          onSubmit={() => status.mutate(undefined)}
          pending={status.isPending}
          error={status.isError}
        >
          <p>
            This affects new eligibility only. Historical redemptions and
            settled payment amounts remain unchanged.
          </p>
        </BusinessFormDialog>
      )}
    </section>
  );
}
