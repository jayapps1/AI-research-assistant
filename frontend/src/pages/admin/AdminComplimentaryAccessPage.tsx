import { useState } from "react";
import { useSearchParams } from "react-router-dom";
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
  type FormField,
} from "../../features/adminBilling/components";
import { human, text, utc } from "../../features/adminBilling/presentation";
import { useCommercialMutation } from "../../features/adminBilling/useCommercialMutation";
const grantTypes = [
  "FULL_PLAN",
  "FEATURE_OVERRIDE",
  "QUOTA_OVERRIDE",
  "DEVELOPER_ACCESS",
  "TESTER_ACCESS",
  "PROMOTIONAL",
  "SPONSORED",
  "OTHER",
];
export function AdminComplimentaryAccessPage() {
  const [params] = useSearchParams();
  const workspaceId = params.get("workspaceId") ?? "";
  const [filters, setFilters] = useState<Filters>({
    search: workspaceId,
    status: "",
    type: "",
    page: 0,
  });
  const [selected, setSelected] = useState<AdminRow>();
  const [action, setAction] = useState("");
  const [message, setMessage] = useState("");
  const list = useQuery({
    queryKey: ["admin", "billing", "grants", filters],
    queryFn: () => commercialApi.grants(filters),
  });
  const plans = useQuery({
    queryKey: ["admin", "subscription-plans"],
    queryFn: adminApi.plans,
  });
  const mutate = useCommercialMutation(
    (v: Record<string, string>) => {
      if (action === "revoke")
        return commercialApi.revokeGrant(text(selected?.id), v.reason);
      if (action === "extend")
        return commercialApi.extendGrant(text(selected?.id), {
          reason: v.reason,
          expiresAt: utc(v.expiresAt),
        });
      // Plan access is intentionally independent of financial payment records. Support compensation
      // uses a grant; it must never be implemented by fabricating a successful Paystack transaction.
      const override = ["FEATURE_OVERRIDE", "QUOTA_OVERRIDE"].includes(v.type);
      return commercialApi.grant({
        workspaceId: v.scope === "WORKSPACE" ? v.target : undefined,
        userId: v.scope === "USER" ? v.target : undefined,
        planCode: v.planCode || undefined,
        type: v.type,
        reason: v.reason,
        startsAt: utc(v.startsAt),
        expiresAt: utc(v.expiresAt),
        overrides: override
          ? [
              {
                feature: v.feature,
                limitMode: v.limitMode,
                limitValue:
                  v.limitMode === "LIMITED" ? Number(v.limitValue) : undefined,
                limitUnit: v.limitUnit,
              },
            ]
          : undefined,
      });
    },
    () => {
      setAction("");
      setSelected(undefined);
      setMessage(
        "Complimentary access updated and audited. Payment records are unchanged.",
      );
    },
    workspaceId || undefined,
  );
  const fields: FormField[] =
    action === "revoke"
      ? [
          {
            key: "reason",
            label: "Revocation reason",
            type: "textarea",
            required: true,
          },
        ]
      : action === "extend"
        ? [
            {
              key: "expiresAt",
              label: "New later expiry (UTC)",
              type: "datetime-local",
              required: true,
            },
            {
              key: "reason",
              label: "Extension reason",
              type: "textarea",
              required: true,
            },
          ]
        : [
            {
              key: "scope",
              label: "Grant scope",
              required: true,
              options: [
                ["WORKSPACE", "Workspace"],
                ["USER", "User-owned workspaces"],
              ],
            },
            { key: "target", label: "Workspace or user ID", required: true },
            {
              key: "planCode",
              label: "Plan",
              options: (plans.data ?? []).map((p) => [p.code, p.name] as const),
            },
            {
              key: "type",
              label: "Access type",
              required: true,
              options: grantTypes.map((t) => [t, human(t)] as const),
            },
            {
              key: "reason",
              label: "Audit reason",
              type: "textarea",
              required: true,
            },
            {
              key: "startsAt",
              label: "Starts at (UTC)",
              type: "datetime-local",
              help: "Leave blank to start now.",
            },
            {
              key: "expiresAt",
              label: "Expires at (UTC)",
              type: "datetime-local",
            },
            {
              key: "feature",
              label: "Override feature (feature/quota grants only)",
              options: [
                ["PROJECT_CREATION", "Active Projects"],
                ["DOCUMENT_COUNT", "Research Sources"],
                ["STORAGE", "Storage"],
                [
                  "AI_GENERATION_CREDITS_MONTHLY",
                  "Included AI Credits / Month",
                ],
                ["COLLABORATORS_PER_PROJECT", "Collaborators per Project"],
                ["REPORT_EXPORT_PDF", "PDF Export"],
                ["ADVANCED_STATISTICS", "Advanced Statistics"],
                ["PRIORITY_SUPPORT", "Priority Support"],
              ],
            },
            {
              key: "limitMode",
              label: "Override mode",
              options: [
                ["LIMITED", "Limited"],
                ["UNLIMITED", "Unlimited"],
                ["DISABLED", "Disabled"],
              ],
            },
            { key: "limitValue", label: "Override limit", type: "number" },
            {
              key: "limitUnit",
              label: "Override unit",
              options: [
                "PROJECTS",
                "DOCUMENTS",
                "BYTES",
                "CREDITS",
                "USERS",
                "NONE",
              ].map((u) => [u, human(u)] as const),
            },
          ];
  return (
    <section className="commercial-page">
      <header className="commercial-heading">
        <div>
          <h1>Complimentary Access</h1>
          <p>
            Tester, sponsored, trial and support access. These are not financial
            sales.
          </p>
        </div>
        <Button onClick={() => setAction("create")}>
          Grant Complimentary Access
        </Button>
      </header>
      <ReportFilters
        value={filters}
        onChange={setFilters}
        search
        statuses={["ACTIVE", "SCHEDULED", "EXPIRED", "REVOKED"]}
      />
      <label>
        Access type filter
        <select
          className="select"
          value={filters.type ?? ""}
          onChange={(e) =>
            setFilters({ ...filters, type: e.target.value, page: 0 })
          }
        >
          <option value="">All access types</option>
          {grantTypes.map((t) => (
            <option key={t} value={t}>
              {human(t)}
            </option>
          ))}
        </select>
      </label>
      {message && <p role="status">{message}</p>}
      <LoadState loading={list.isLoading} error={list.isError}>
        <Card>
          <AdminTable
            label="Complimentary grants"
            data={list.data?.content ?? []}
            columns={[
              { key: "scope", label: "Scope" },
              { key: "workspaceName", label: "Workspace" },
              { key: "userEmail", label: "User" },
              { key: "planName", label: "Plan" },
              { key: "type", label: "Type" },
              { key: "status", label: "Effective Status" },
              { key: "reason", label: "Reason" },
              { key: "grantedByEmail", label: "Granted By" },
              { key: "startsAt", label: "Start" },
              { key: "expiresAt", label: "Expiry" },
            ]}
            actions={(r) => (
              <Button variant="secondary" onClick={() => setSelected(r)}>
                View Grant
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
        title="Complimentary grant details"
        open={Boolean(selected) && !action}
        onClose={() => setSelected(undefined)}
        className="commercial-modal"
      >
        <Facts
          data={selected ?? {}}
          fields={[
            "id",
            "scope",
            "workspaceName",
            "workspaceId",
            "userEmail",
            "userId",
            "planName",
            "type",
            "status",
            "reason",
            "grantedBy",
            "grantedByEmail",
            "startsAt",
            "expiresAt",
            "revokedAt",
            "revokedBy",
            "revokedByEmail",
            "revocationReason",
          ]}
        />
        <div className="commercial-actions">
          {selected?.status !== "REVOKED" && (
            <Button variant="secondary" onClick={() => setAction("revoke")}>
              Revoke Access
            </Button>
          )}
          {selected?.status !== "REVOKED" && selected?.expiresAt != null && (
            <Button onClick={() => setAction("extend")}>
              Extend Complimentary Access
            </Button>
          )}
        </div>
        <p>
          For paid subscription compensation, create temporary complimentary
          access instead of editing paid financial history.
        </p>
      </Modal>
      {action && (
        <BusinessFormDialog
          key={action}
          title={
            action === "create"
              ? "Grant Complimentary Access"
              : action === "extend"
                ? "Extend Complimentary Access"
                : "Revoke Complimentary Access"
          }
          fields={fields}
          initial={
            action === "create"
              ? {
                  scope: "WORKSPACE",
                  target: workspaceId,
                  type: "TESTER_ACCESS",
                }
              : undefined
          }
          onClose={() => setAction("")}
          onSubmit={(v) => mutate.mutate(v)}
          pending={mutate.isPending}
          error={mutate.isError}
        >
          <p>
            Choose exactly one scope. Feature/quota overrides require a
            workspace and explicit mode, limit and unit. Included provider AI
            cannot be unlimited. TESTER_ACCESS creates no payment.
          </p>
        </BusinessFormDialog>
      )}
    </section>
  );
}
