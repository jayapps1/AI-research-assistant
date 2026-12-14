import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import {
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { Card } from "../../components/ui";
import { commercialApi, type Filters } from "../../features/adminBilling/api";
import {
  AdminTable,
  LoadState,
  ReportFilters,
  SectionRows,
} from "../../features/adminBilling/components";
import { human, money, text } from "../../features/adminBilling/presentation";

const metrics = [
  ["registeredWorkspaces", "Registered Workspaces"],
  ["basicWorkspaces", "Basic Workspaces"],
  ["paidStudent", "Paid Student Subscribers"],
  ["paidPlatinum", "Paid Platinum Subscribers"],
  ["activePaid", "Active Paid Subscriptions"],
  ["monthlyPaid", "Monthly Paid"],
  ["annualPaid", "Annual Paid"],
  ["expiringSoon", "Expiring Within 7 Days"],
  ["cancellationScheduled", "Cancellation Scheduled"],
  ["scheduledDowngrades", "Scheduled Downgrades"],
  ["expiredCurrent", "Expired Current Subscriptions"],
  ["pastDue", "Past Due / Grace"],
  ["complimentary", "Complimentary Access"],
  ["promotional", "Promotional Access"],
  ["sponsored", "Sponsored Access"],
  ["trialing", "Trialing"],
  ["testerAccess", "Tester Access"],
  ["developerAccess", "Developer Access"],
] as const;
export function AdminBillingOverviewPage({
  analytics = false,
}: {
  analytics?: boolean;
}) {
  const [filters, setFilters] = useState<Filters>({
    period: "LAST_30_DAYS",
    environment: "",
  });
  const ready =
    filters.period !== "CUSTOM" || Boolean(filters.from && filters.to);
  const query = useQuery({
    queryKey: [
      "admin",
      "billing",
      analytics ? "analytics" : "overview",
      filters,
    ],
    queryFn: () =>
      analytics
        ? commercialApi.analytics(filters)
        : commercialApi.overview(filters),
    enabled: ready,
  });
  const data = query.data;
  return (
    <section className="commercial-page">
      <header>
        <h1>{analytics ? "Commercial Analytics" : "Billing Overview"}</h1>
        <p>
          Access and recognized financial transactions are reported separately.
        </p>
      </header>
      <ReportFilters value={filters} onChange={setFilters} dates environment />
      {!ready && (
        <p role="status">Select both UTC dates to run the custom report.</p>
      )}
      <LoadState loading={query.isLoading} error={query.isError}>
        {data && (
          <>
            <p className="muted">
              As of {text(data.asOf)} · Selected UTC range: {data.range.from} →{" "}
              {data.range.to} (exclusive)
            </p>
            {!analytics && (
              <div className="commercial-metrics">
                {metrics.map(([key, label]) => (
                  <Card key={key}>
                    <h2>{label}</h2>
                    <strong>{text(data.current[key])}</strong>
                  </Card>
                ))}
                <Card>
                  <h2>Active Promotions</h2>
                  <strong>{text(data.activePromotions)}</strong>
                </Card>
                <Card>
                  <h2>Payment Failures in Range</h2>
                  <strong>{text(data.paymentFailureCount)}</strong>
                </Card>
                <Card>
                  <h2>Expired Subscription Records</h2>
                  <strong>{text(data.expiredSubscriptionRecords)}</strong>
                </Card>
              </div>
            )}
            <Card>
              <h2>Verified Payment Volume</h2>
              <p>
                TEST volume is not real business revenue. Each row keeps its
                environment, currency and purchase type.
              </p>
              {/* Do not sum environments or currencies here. The backend already applied verification,
          settlement, de-duplication and date rules; React only formats the returned groups. */}
              <AdminTable
                label="Verified payment volume"
                data={data.paymentVolume}
                columns={[
                  { key: "environment", label: "Environment" },
                  { key: "currency", label: "Currency" },
                  {
                    key: "purchaseType",
                    label: "Purchase Type",
                    render: (r) => human(r.purchaseType),
                  },
                  { key: "payments", label: "Verified Settled Payments" },
                  {
                    key: "amount",
                    label: "Recognized Volume",
                    render: (r) => money(r.amount, r.currency),
                  },
                  {
                    key: "discountGiven",
                    label: "Discount Given",
                    render: (r) => money(r.discountGiven, r.currency),
                  },
                  { key: "creditsPurchased", label: "Credits Credited" },
                ]}
              />
            </Card>
            <Card>
              <SectionRows
                title="Verified AI Credit Purchases"
                data={data.creditPurchases}
                fields={["environment", "currency", "purchases", "credits"]}
              />
            </Card>
            <Card>
              <h2>Effective Plan Distribution</h2>
              <p>
                Complimentary access is included in effective access, never in
                paid subscriber counts.
              </p>
              <SectionRows
                title="Effective access"
                data={data.planDistribution}
                fields={["code", "name", "workspaces", "complimentary"]}
              />
              <SectionRows
                title="Paid plan subscriptions"
                data={data.paidPlanDistribution}
                fields={["code", "subscriptions"]}
              />
            </Card>
            {analytics && (
              <>
                <Card>
                  <h2>Daily Verified Volume</h2>
                  {[
                    ...new Set(
                      data.dailyVolume.map(
                        (r) => `${r.environment}|${r.currency}`,
                      ),
                    ),
                  ].map((group) => {
                    const [environment, currency] = group.split("|");
                    return (
                      <figure key={group}>
                        <figcaption>
                          {environment === "TEST"
                            ? "TEST Transaction Volume"
                            : "Verified LIVE Payments"}{" "}
                          · {currency}
                        </figcaption>
                        <div className="commercial-chart">
                          <ResponsiveContainer width="100%" height={240}>
                            <BarChart
                              data={data.dailyVolume.filter(
                                (r) =>
                                  r.environment === environment &&
                                  r.currency === currency,
                              )}
                            >
                              <CartesianGrid strokeDasharray="3 3" />
                              <XAxis dataKey="reportDate" />
                              <YAxis />
                              <Tooltip />
                              <Bar
                                dataKey="amount"
                                fill="var(--brand)"
                                name={`Verified ${environment} ${currency}`}
                              />
                            </BarChart>
                          </ResponsiveContainer>
                        </div>
                      </figure>
                    );
                  })}
                  <SectionRows
                    title="Daily volume data"
                    data={data.dailyVolume}
                    fields={[
                      "reportDate",
                      "environment",
                      "currency",
                      "purchaseType",
                      "amount",
                      "payments",
                    ]}
                  />
                </Card>
                <Card>
                  <SectionRows
                    title="Subscription lifecycle events"
                    data={data.lifecycleEvents}
                    fields={["event", "events"]}
                  />
                  <SectionRows
                    title="Recorded paid conversion events"
                    data={data.conversionEvents}
                    fields={["event", "previousPlanCode", "events"]}
                  />
                  <p>
                    No conversion percentage is inferred without a historical
                    eligible-cohort denominator.
                  </p>
                </Card>
                <Card>
                  <h2>AI Credit Consumption</h2>
                  <p>
                    Consumption excludes grants, purchases, reservations and
                    releases. Promotional expiry is reported separately.
                  </p>
                  <SectionRows
                    title="Credit totals by bucket"
                    data={data.aiTotals}
                    fields={["bucket", "type", "credits"]}
                  />
                  <SectionRows
                    title="Top recorded credit categories"
                    data={data.aiConsumption}
                    fields={["bucket", "type", "category", "credits"]}
                  />
                  <SectionRows
                    title="Estimated AI Provider Cost — not provider invoices"
                    data={data.providerCostEstimates}
                    fields={[
                      "currency",
                      "source",
                      "estimatedCost",
                      "recordedRequests",
                    ]}
                  />
                  <p>
                    Margin estimate unavailable: provider-cost and payment
                    currencies are not converted or combined.
                  </p>
                </Card>
                <Card>
                  <SectionRows
                    title="Storage distribution"
                    data={data.storageDistribution}
                    fields={["band", "workspaces", "bytes"]}
                  />
                  <p>
                    Average active projects:{" "}
                    {Number(data.current.averageActiveProjects ?? 0).toFixed(2)}{" "}
                    · Average research sources:{" "}
                    {Number(data.current.averageSources ?? 0).toFixed(2)}
                  </p>
                  <SectionRows
                    title="Promotion activity"
                    data={data.promotionActivity}
                    fields={[
                      "status",
                      "redemptions",
                      "quotedDiscount",
                      "currency",
                    ]}
                  />
                  <SectionRows
                    title="Payment failure attempts"
                    data={data.paymentFailures}
                    fields={["environment", "status", "attempts"]}
                  />
                </Card>
              </>
            )}
            <Card>
              <h2>Reporting rules</h2>
              <ul>
                {data.financialNotes.map((note) => (
                  <li key={note}>{note}</li>
                ))}
              </ul>
            </Card>
          </>
        )}
      </LoadState>
    </section>
  );
}
export function AdminBillingAnalyticsPage() {
  return <AdminBillingOverviewPage analytics />;
}
