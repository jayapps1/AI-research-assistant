import { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { adminApi } from "../../api/endpoints";
import { Button, Card } from "../../components/ui";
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
  type FormField,
} from "../../features/adminBilling/components";
import {
  money,
  object,
  text,
  utc,
} from "../../features/adminBilling/presentation";
import { useCommercialMutation } from "../../features/adminBilling/useCommercialMutation";
import type { PageResponse } from "../../types/api";

export function AdminAiCreditsPage() {
  const [params] = useSearchParams();
  const [selected, setSelected] = useState(params.get("workspaceId") ?? "");
  const [filters, setFilters] = useState<Filters>({
    search: "",
    filter: "",
    page: 0,
  });
  const [ledgerPage, setLedgerPage] = useState(0);
  const [editor, setEditor] = useState<AdminRow>();
  const [grant, setGrant] = useState(false);
  const [message, setMessage] = useState("");
  const packs = useQuery({
    queryKey: ["admin", "billing", "packs"],
    queryFn: adminApi.aiCreditPacks,
  });
  const workspaces = useQuery({
    queryKey: ["admin", "billing", "credit-workspaces", filters],
    queryFn: () => commercialApi.subscriptions(filters),
  });
  const detail = useQuery({
    queryKey: ["admin", "billing", "credit-inspection", selected, ledgerPage],
    queryFn: () => commercialApi.credits(selected, ledgerPage),
    enabled: Boolean(selected),
  });
  const save = useCommercialMutation(
    (v: Record<string, string>) => {
      const body = {
        name: v.name,
        description: v.description,
        creditAmount: Number(v.creditAmount),
        priceAmount: Number(v.priceAmount),
        currency: v.currency,
        active: v.active === "true",
        displayOrder: Number(v.displayOrder ?? 0),
      };
      return editor?.id
        ? adminApi.updateAiCreditPack(text(editor.id), body)
        : adminApi.createAiCreditPack({ ...body, code: v.code });
    },
    () => {
      setEditor(undefined);
      setMessage(
        "Credit pack saved. Historical purchases retain their original quantity and price.",
      );
    },
  );
  const creditGrant = useCommercialMutation(
    (v: Record<string, string>) =>
      adminApi.grantAiCredits(selected, {
        creditAmount: Number(v.creditAmount),
        bucket: v.bucket as "PROMOTIONAL" | "PURCHASED",
        reason: v.reason,
        expiresAt: v.bucket === "PROMOTIONAL" ? utc(v.expiresAt) : undefined,
      }),
    () => {
      setGrant(false);
      setMessage(
        "Administrative grant recorded. No customer purchase or revenue was created.",
      );
    },
    selected,
  );
  const packFields: FormField[] = [
    ...(!editor?.id
      ? [{ key: "code", label: "Stable pack code", required: true }]
      : []),
    { key: "name", label: "Pack name", required: true },
    { key: "description", label: "Description", type: "textarea" },
    {
      key: "creditAmount",
      label: "Credit amount",
      type: "number",
      required: true,
    },
    { key: "priceAmount", label: "Pack price", type: "number", required: true },
    { key: "currency", label: "Currency", required: true },
    {
      key: "active",
      label: "Active",
      options: [
        ["true", "Active"],
        ["false", "Inactive"],
      ],
      required: true,
    },
    { key: "displayOrder", label: "Display order", type: "number" },
  ];
  const initial = editor
    ? {
        code: text(editor.code),
        name: editor.name ? text(editor.name) : "",
        description: editor.description ? text(editor.description) : "",
        creditAmount: editor.id
          ? text(editor.credits ?? editor.creditAmount)
          : "",
        priceAmount: editor.id ? text(editor.price ?? editor.priceAmount) : "",
        currency: text(editor.currency ?? "GHS"),
        active: String(editor.active ?? true),
        displayOrder: text(editor.displayOrder ?? 0),
      }
    : undefined;
  const balance = object(detail.data?.balance),
    included = object(balance.included);
  return (
    <section className="commercial-page">
      <header className="commercial-heading">
        <div>
          <h1>AI Credits</h1>
          <p>
            Packs, balances, usage and audited support grants use the existing
            credit ledger.
          </p>
        </div>
        <Button onClick={() => setEditor({})}>Create Credit Pack</Button>
      </header>
      {message && <p role="status">{message}</p>}
      <LoadState loading={packs.isLoading} error={packs.isError}>
        <Card>
          <h2>Credit Packs</h2>
          <AdminTable
            label="AI credit packs"
            data={(packs.data ?? []) as unknown as AdminRow[]}
            columns={[
              { key: "code", label: "Code" },
              { key: "name", label: "Name" },
              {
                key: "credits",
                label: "Credits",
                render: (r) => text(r.credits ?? r.creditAmount),
              },
              {
                key: "price",
                label: "Price",
                render: (r) => money(r.price ?? r.priceAmount, r.currency),
              },
              { key: "active", label: "Active" },
              { key: "displayOrder", label: "Display Order" },
            ]}
            actions={(r) => (
              <Button variant="secondary" onClick={() => setEditor(r)}>
                Edit Credit Pack
              </Button>
            )}
          />
        </Card>
      </LoadState>
      <Card>
        <h2>Inspect Workspace Credits</h2>
        <ReportFilters value={filters} onChange={setFilters} search />
        <LoadState loading={workspaces.isLoading} error={workspaces.isError}>
          <AdminTable
            label="Credit workspace search"
            data={workspaces.data?.content ?? []}
            columns={[
              { key: "workspaceName", label: "Workspace" },
              { key: "ownerEmail", label: "Owner" },
              { key: "effectivePlanName", label: "Effective Plan" },
            ]}
            actions={(r) => (
              <Button
                variant="secondary"
                onClick={() => {
                  setSelected(text(r.workspaceId));
                  setLedgerPage(0);
                }}
              >
                Inspect Credits
              </Button>
            )}
          />
          <PageControls
            data={workspaces.data}
            onPage={(page) => setFilters({ ...filters, page })}
          />
        </LoadState>
      </Card>
      {selected && (
        <LoadState loading={detail.isLoading} error={detail.isError}>
          {detail.data && (
            <Card>
              <div className="commercial-heading">
                <h2>{text(detail.data.workspaceName)}</h2>
                <Button onClick={() => setGrant(true)}>Grant AI Credits</Button>
              </div>
              <p>
                Current plan:{" "}
                {text(object(detail.data.subscription).effectivePlanName)}
              </p>
              <h3>Included allowance</h3>
              <Facts
                data={included}
                fields={["limit", "used", "remaining", "reserved", "resetAt"]}
              />
              <h3>Other balances</h3>
              <Facts
                data={{
                  purchased: object(balance.purchased).remaining,
                  promotional: object(balance.promotional).remaining,
                  totalAvailable: balance.totalAvailable,
                }}
                fields={["purchased", "promotional", "totalAvailable"]}
              />
              <p>
                Included credits reset; purchased balances and promotional lot
                terms are independent.
              </p>
              <h3>AI Usage</h3>
              <Facts
                data={object(object(detail.data.usage).byCategory)}
                fields={Object.keys(
                  object(object(detail.data.usage).byCategory),
                )}
              />
              <AdminTable
                label="Workspace AI credit ledger"
                data={(object(detail.data.ledger).content as AdminRow[]) ?? []}
                columns={[
                  { key: "createdAt", label: "Date" },
                  { key: "type", label: "Type" },
                  { key: "bucket", label: "Bucket" },
                  { key: "lotId", label: "Lot" },
                  { key: "creditAmount", label: "Amount" },
                  { key: "balanceBefore", label: "Before" },
                  { key: "balanceAfter", label: "After" },
                  { key: "sourceType", label: "Source" },
                  { key: "aiRequestId", label: "AI Request" },
                  { key: "paymentIntentId", label: "Payment" },
                  { key: "promotionId", label: "Promotion" },
                  { key: "createdBy", label: "Actor" },
                ]}
              />
              <PageControls
                data={detail.data.ledger as PageResponse<AdminRow>}
                onPage={setLedgerPage}
              />
            </Card>
          )}
        </LoadState>
      )}
      {editor && (
        <BusinessFormDialog
          key={text(editor.id)}
          title={editor.id ? "Edit Credit Pack" : "Create Credit Pack"}
          fields={packFields}
          initial={initial}
          onClose={() => setEditor(undefined)}
          onSubmit={(v) => save.mutate(v)}
          pending={save.isPending}
          error={save.isError}
        >
          {Boolean(editor.id) && (
            <p>Immutable pack identifier: {text(editor.code)}</p>
          )}
          <p>Pack edits change future purchases only.</p>
        </BusinessFormDialog>
      )}
      {grant && (
        <BusinessFormDialog
          title="Grant AI Credits"
          fields={[
            {
              key: "creditAmount",
              label: "Credit amount",
              type: "number",
              required: true,
            },
            {
              key: "bucket",
              label: "Grant bucket",
              required: true,
              options: [
                ["PROMOTIONAL", "Promotional grant"],
                ["PURCHASED", "Purchased-bucket administrative grant"],
              ],
            },
            {
              key: "reason",
              label: "Audit reason",
              type: "textarea",
              required: true,
            },
            {
              key: "expiresAt",
              label: "Promotional expiry (UTC)",
              type: "datetime-local",
              help: "Optional; applies only to promotional grants.",
            },
          ]}
          onClose={() => setGrant(false)}
          onSubmit={(v) => creditGrant.mutate(v)}
          pending={creditGrant.isPending}
          error={creditGrant.isError}
        >
          <p>
            This creates an ADMIN_GRANT ledger entry, not a customer purchase or
            revenue. Expiry does not apply to purchased credits.
          </p>
        </BusinessFormDialog>
      )}
    </section>
  );
}
