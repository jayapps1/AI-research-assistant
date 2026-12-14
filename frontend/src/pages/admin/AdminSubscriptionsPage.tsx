import { useState } from "react";
import { Link } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { Button, Card, Modal } from "../../components/ui";
import { commercialApi, type Filters } from "../../features/adminBilling/api";
import {
  AdminTable,
  BusinessFormDialog,
  Facts,
  LoadState,
  PageControls,
  ReportFilters,
  SectionRows,
} from "../../features/adminBilling/components";
import { human, object, text } from "../../features/adminBilling/presentation";
import { useCommercialMutation } from "../../features/adminBilling/useCommercialMutation";
const filtersList = [
  "FREE",
  "STUDENT",
  "PRO",
  "INSTITUTION",
  "ACTIVE",
  "EXPIRING_SOON",
  "CANCELLATION_SCHEDULED",
  "PAST_DUE",
  "EXPIRED",
  "COMPLIMENTARY",
  "PROMOTIONAL",
  "SPONSORED",
  "TESTER_ACCESS",
  "DEVELOPER_ACCESS",
];
export function AdminSubscriptionsPage() {
  const [filters, setFilters] = useState<Filters>({
    search: "",
    filter: "",
    page: 0,
  });
  const [selected, setSelected] = useState("");
  const [action, setAction] = useState("");
  const [message, setMessage] = useState("");
  const list = useQuery({
    queryKey: ["admin", "billing", "subscriptions", filters],
    queryFn: () => commercialApi.subscriptions(filters),
  });
  const detail = useQuery({
    queryKey: ["admin", "billing", "subscription", selected],
    queryFn: () => commercialApi.subscription(selected),
    enabled: Boolean(selected),
  });
  const mutation = useCommercialMutation(
    (values: Record<string, string>) =>
      commercialApi.support(selected, { action, reason: values.reason }),
    () => {
      setAction("");
      setMessage("Support action recorded. Access state refreshed.");
    },
    selected,
  );
  return (
    <section className="commercial-page">
      <header>
        <h1>Subscriptions & Access</h1>
        <p>Who has access to what? Payment records remain separate.</p>
      </header>
      <ReportFilters
        value={filters}
        onChange={setFilters}
        search
        statuses={filtersList}
      />
      {message && <p role="status">{message}</p>}
      <LoadState loading={list.isLoading} error={list.isError}>
        <Card>
          <AdminTable
            label="Workspace subscriptions"
            data={list.data?.content ?? []}
            columns={[
              { key: "workspaceName", label: "Workspace" },
              { key: "ownerEmail", label: "Customer" },
              { key: "effectivePlanName", label: "Effective Plan" },
              { key: "storedPlanName", label: "Stored Subscription Plan" },
              { key: "billingInterval", label: "Interval" },
              { key: "status", label: "Status" },
              {
                key: "accessSource",
                label: "Access Source",
                render: (r) => human(r.accessSource),
              },
              { key: "periodStart", label: "Period Start" },
              { key: "periodEnd", label: "Period End" },
              { key: "cancelAt", label: "Cancellation Scheduled" },
              { key: "targetPlan", label: "Scheduled Change" },
              { key: "gracePeriodEndsAt", label: "Grace Ends" },
              {
                key: "usage",
                label: "Projects / Sources / Storage",
                render: (r) => {
                  const usage = object(r.usage);
                  return `${text(object(usage.projects).used)} projects · ${text(object(usage.sources).used)} sources · ${text(object(usage.storage).used)} bytes`;
                },
              },
              {
                key: "credits",
                label: "AI Available",
                render: (r) => text(object(r.credits).totalAvailable),
              },
            ]}
            actions={(r) => (
              <Button
                variant="secondary"
                onClick={() => setSelected(text(r.workspaceId))}
              >
                View Details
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
        title="Subscription details"
        open={Boolean(selected) && !action}
        onClose={() => setSelected("")}
        className="commercial-modal commercial-modal-wide"
      >
        <LoadState loading={detail.isLoading} error={detail.isError}>
          {detail.data && (
            <>
              <Facts
                data={detail.data}
                fields={[
                  "workspaceName",
                  "ownerName",
                  "ownerEmail",
                  "subscriptionId",
                  "effectivePlanName",
                  "storedPlanName",
                  "status",
                  "accessSource",
                  "billingInterval",
                  "periodStart",
                  "periodEnd",
                  "cancelAt",
                  "targetPlan",
                  "changeEffectiveAt",
                  "gracePeriodEndsAt",
                ]}
              />
              <div className="commercial-actions">
                {detail.data.canCancel === true && (
                  <Button onClick={() => setAction("CANCEL_AT_PERIOD_END")}>
                    Schedule Cancellation
                  </Button>
                )}
                {detail.data.canUndoCancellation === true && (
                  <Button
                    variant="secondary"
                    onClick={() => setAction("UNDO_CANCELLATION")}
                  >
                    Undo Cancellation
                  </Button>
                )}
                {detail.data.canCancelScheduledChange === true && (
                  <Button
                    variant="secondary"
                    onClick={() => setAction("CANCEL_SCHEDULED_CHANGE")}
                  >
                    Cancel Scheduled Downgrade
                  </Button>
                )}
                <Link
                  className="button secondary"
                  to={`/admin/complimentary-access?workspaceId=${selected}`}
                >
                  Grant Complimentary Access
                </Link>
                <Link
                  className="button secondary"
                  to={`/admin/ai-credits?workspaceId=${selected}`}
                >
                  View AI Credits
                </Link>
                <Link
                  className="button secondary"
                  to={`/admin/payments?workspaceId=${selected}`}
                >
                  View Payments
                </Link>
              </div>
              <h3>Capacity and AI credits</h3>
              {["projects", "sources", "storage"].map((k) => (
                <div key={k}>
                  <h4>{human(k)}</h4>
                  <Facts
                    data={object(object(detail.data!.usage)[k])}
                    fields={[
                      "used",
                      "limit",
                      "remaining",
                      "scope",
                      "overQuota",
                      "growthAllowed",
                    ]}
                  />
                </div>
              ))}
              <Facts
                data={object(detail.data.credits)}
                fields={["totalAvailable"]}
              />
              <SectionRows
                title="Subscription history"
                data={detail.data.history}
                fields={[
                  "plan",
                  "reason",
                  "previousPlanCode",
                  "effectiveFrom",
                  "effectiveTo",
                ]}
              />
              <SectionRows
                title="Recent payments"
                data={detail.data.payments}
                fields={[
                  "planName",
                  "purchaseType",
                  "amount",
                  "currency",
                  "environment",
                  "intentStatus",
                ]}
              />
              <SectionRows
                title="Promotions used"
                data={detail.data.promotions}
                fields={[
                  "promotionId",
                  "status",
                  "discountAmount",
                  "currency",
                  "redeemedAt",
                ]}
              />
              <SectionRows
                title="Complimentary grants"
                data={detail.data.grants}
                fields={[
                  "type",
                  "status",
                  "reason",
                  "startsAt",
                  "expiresAt",
                  "revokedAt",
                ]}
              />
            </>
          )}
        </LoadState>
      </Modal>
      {action && (
        <BusinessFormDialog
          key={action}
          title={human(action)}
          fields={[
            {
              key: "reason",
              label: "Audit reason",
              type: "textarea",
              required: true,
            },
          ]}
          onClose={() => setAction("")}
          onSubmit={(values) => mutation.mutate(values)}
          pending={mutation.isPending}
          error={mutation.isError}
        >
          <p>
            Existing research is preserved. This changes an access instruction
            only; it cannot create a successful payment or extend a paid period
            as if payment occurred.
          </p>
        </BusinessFormDialog>
      )}
    </section>
  );
}
