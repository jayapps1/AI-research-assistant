import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { commercialApi, type CommercialReport } from "./api";
import { adminApi } from "../../api/endpoints";
import {
  AdminBillingOverviewPage,
  AdminBillingAnalyticsPage,
} from "../../pages/admin/AdminBillingOverviewPage";
import { AdminSubscriptionsPage } from "../../pages/admin/AdminSubscriptionsPage";
import { AdminPromotionsPage } from "../../pages/admin/AdminPromotionsPage";
import { AdminPaymentsPage } from "../../pages/admin/AdminPaymentsPage";
import { AdminAiCreditsPage } from "../../pages/admin/AdminAiCreditsPage";
import { AdminComplimentaryAccessPage } from "../../pages/admin/AdminComplimentaryAccessPage";
import type { ReactNode } from "react";
vi.mock("recharts", () => {
  const Container = ({ children }: { children?: ReactNode }) => (
    <div>{children}</div>
  );
  return {
    ResponsiveContainer: Container,
    BarChart: Container,
    Bar: () => null,
    CartesianGrid: () => null,
    Tooltip: () => null,
    XAxis: () => null,
    YAxis: () => null,
  };
});
const clients: QueryClient[] = [];
afterEach(() => {
  clients.splice(0).forEach((c) => c.clear());
});
const page = { content: [], size: 15, totalElements: 0, totalPages: 0 };
const subscription = {
  workspaceId: "workspace",
  workspaceName: "Research Lab",
  ownerEmail: "scholar@example.test",
  effectivePlanName: "Platinum Researcher",
  storedPlanName: "Student Companion",
  status: "ACTIVE",
  accessSource: "SPONSORED",
  canCancel: true,
  canUndoCancellation: false,
  canCancelScheduledChange: true,
  usage: {
    projects: { used: 3, limit: 5 },
    sources: { used: 13, limit: 20 },
    storage: { used: 4000, limit: 10000 },
  },
  credits: {
    included: { limit: 650, used: 418, remaining: 232 },
    purchased: { remaining: 900 },
    promotional: { remaining: 100 },
    totalAvailable: 1232,
  },
  history: [],
  payments: [],
  promotions: [],
  grants: [],
};
const campaign = {
  id: "campaign",
  code: "SAVE20",
  name: "Student Campaign",
  promotionType: "PERCENTAGE_DISCOUNT",
  purchaseType: "SUBSCRIPTION",
  status: "DRAFT",
  percentageValue: 20,
  startsAt: "2026-12-13T00:00:00Z",
  endsAt: "2027-01-13T00:00:00Z",
  applicablePlanIds: [],
  applicableBillingIntervals: [],
  redemptions: 0,
};
const grant = {
  id: "grant",
  scope: "WORKSPACE",
  workspaceId: "workspace",
  workspaceName: "Research Lab",
  planName: "Platinum Researcher",
  type: "TESTER_ACCESS",
  status: "ACTIVE",
  reason: "Acceptance",
  expiresAt: "2027-01-13T00:00:00Z",
  grantedByEmail: "admin@example.test",
};
const report = {
  environment: "TEST",
  asOf: "2026-12-13T12:00:00Z",
  range: {
    from: "2026-12-01T00:00:00Z",
    to: "2027-01-01T00:00:00Z",
    period: "THIS_MONTH",
  },
  current: {
    registeredWorkspaces: 4,
    basicWorkspaces: 1,
    paidStudent: 1,
    paidPlatinum: 1,
    complimentary: 1,
    activePaid: 2,
  },
  activePromotions: 1,
  paymentVolume: [
    {
      environment: "TEST",
      currency: "GHS",
      purchaseType: "SUBSCRIPTION",
      payments: 1,
      amount: 50,
      discountGiven: 0,
    },
    {
      environment: "LIVE",
      currency: "GHS",
      purchaseType: "SUBSCRIPTION",
      payments: 1,
      amount: 100,
      discountGiven: 0,
    },
  ],
  dailyVolume: [],
  planDistribution: [
    {
      code: "PRO",
      name: "Platinum Researcher",
      workspaces: 2,
      complimentary: 1,
    },
  ],
  paidPlanDistribution: [{ code: "PRO", subscriptions: 1 }],
  lifecycleEvents: [],
  aiConsumption: [],
  providerCostEstimates: [],
  storageDistribution: [],
  financialNotes: ["TEST transaction volume is not real business revenue."],
} as CommercialReport;
function mount(element: ReactNode, route = "/admin/billing") {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  clients.push(client);
  return {
    client,
    ...render(
      <QueryClientProvider client={client}>
        <MemoryRouter initialEntries={[route]}>{element}</MemoryRouter>
      </QueryClientProvider>,
    ),
  };
}
beforeEach(() => {
  vi.restoreAllMocks();
  vi.spyOn(commercialApi, "overview").mockResolvedValue(report);
  vi.spyOn(commercialApi, "analytics").mockResolvedValue(report);
  vi.spyOn(commercialApi, "subscriptions").mockResolvedValue({
    ...page,
    content: [subscription],
  });
  vi.spyOn(commercialApi, "subscription").mockResolvedValue(subscription);
  vi.spyOn(commercialApi, "payments").mockResolvedValue({
    ...page,
    content: [
      {
        id: "payment",
        workspaceName: "Research Lab",
        userEmail: "scholar@example.test",
        purchaseType: "AI_CREDIT_PACK",
        planName: "Quick Top-Up",
        amount: 20,
        baseAmount: 20,
        discountAmount: 0,
        currency: "GHS",
        environment: "TEST",
        intentStatus: "PAYMENT_PENDING",
        attemptCount: 1,
        latestAttemptStatus: "FAILED",
      },
    ],
  });
  vi.spyOn(commercialApi, "payment").mockResolvedValue({
    id: "payment",
    planName: "Quick Top-Up",
    purchaseType: "AI_CREDIT_PACK",
    environment: "TEST",
    intentStatus: "PAYMENT_PENDING",
    recognizedSettlement: false,
    attempts: [],
    activationHistory: [],
    creditPurchase: [],
  });
  vi.spyOn(commercialApi, "promotions").mockResolvedValue({
    ...page,
    content: [campaign],
  });
  vi.spyOn(commercialApi, "promotion").mockResolvedValue(campaign);
  vi.spyOn(commercialApi, "promotionImpact").mockResolvedValue({
    collected: [],
    redemptions: page,
    checkoutOutcomes: [],
    paymentIntents: [],
    conversionNote: "No supported denominator.",
  });
  vi.spyOn(commercialApi, "grants").mockResolvedValue({
    ...page,
    content: [grant],
  });
  vi.spyOn(commercialApi, "credits").mockResolvedValue({
    workspaceName: "Research Lab",
    subscription,
    balance: subscription.credits,
    usage: { byCategory: { COPILOT: 84 } },
    ledger: page,
  });
  vi.spyOn(adminApi, "plans").mockResolvedValue([
    { id: "student", code: "STUDENT", name: "Student Companion" },
    { id: "pro", code: "PRO", name: "Platinum Researcher" },
  ] as never);
  vi.spyOn(adminApi, "aiCreditPacks").mockResolvedValue([
    {
      id: "pack",
      code: "QUICK",
      name: "Quick Top-Up",
      credits: 500,
      price: 20,
      currency: "GHS",
      active: true,
      displayOrder: 1,
    },
  ] as never);
});
describe("Admin commercial overview and analytics", () => {
  it("renders backend counts without equating effective access with paid subscribers", async () => {
    mount(<AdminBillingOverviewPage />);
    expect(
      await screen.findByText("Registered Workspaces"),
    ).toBeInTheDocument();
    expect(screen.getByText("Paid Platinum Subscribers")).toBeInTheDocument();
    expect(
      screen.getByText(/Complimentary access is included/),
    ).toBeInTheDocument();
  });
  it("keeps TEST and LIVE volume separate and never presents a combined 150", async () => {
    mount(<AdminBillingOverviewPage />);
    const table = await screen.findByRole("region", {
      name: "Verified payment volume",
    });
    expect(within(table).getByText("GHS 50.00")).toBeInTheDocument();
    expect(within(table).getByText("GHS 100.00")).toBeInTheDocument();
    expect(screen.queryByText("GHS 150.00")).not.toBeInTheDocument();
    expect(
      screen.getAllByText(/TEST volume is not real business revenue/).length,
    ).toBeGreaterThan(0);
  });
  it("sends selected periods to the server rather than filtering downloaded rows", async () => {
    mount(<AdminBillingOverviewPage />);
    fireEvent.change(screen.getByLabelText("Reporting period"), {
      target: { value: "PREVIOUS_MONTH" },
    });
    await waitFor(() =>
      expect(commercialApi.overview).toHaveBeenLastCalledWith(
        expect.objectContaining({ period: "PREVIOUS_MONTH" }),
      ),
    );
  });
  it("shows unavailable margin and estimated cost rather than fabricated precision", async () => {
    mount(<AdminBillingAnalyticsPage />);
    expect(
      await screen.findByText(
        "Margin estimate unavailable: provider-cost and payment currencies are not converted or combined.",
      ),
    ).toBeInTheDocument();
    expect(
      screen.getByText("Estimated AI Provider Cost — not provider invoices"),
    ).toBeInTheDocument();
  });
  it("renders safe errors without Java/SQL details", async () => {
    vi.mocked(commercialApi.overview).mockRejectedValue(
      new Error("SQL credentials stack"),
    );
    mount(<AdminBillingOverviewPage />);
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Unable to load billing information",
    );
    expect(screen.queryByText("SQL credentials stack")).not.toBeInTheDocument();
  });
});
describe("Admin subscriptions", () => {
  it("shows both effective access and stored subscription with server search", async () => {
    mount(<AdminSubscriptionsPage />);
    expect(await screen.findByText("Platinum Researcher")).toBeInTheDocument();
    expect(screen.getByText("Student Companion")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Search"), {
      target: { value: "scholar@example.test" },
    });
    await waitFor(() =>
      expect(commercialApi.subscriptions).toHaveBeenLastCalledWith(
        expect.objectContaining({ search: "scholar@example.test" }),
      ),
    );
  });
  it("requires an audited support confirmation and exposes no mark-success action", async () => {
    const support = vi.spyOn(commercialApi, "support").mockResolvedValue({});
    const view = mount(<AdminSubscriptionsPage />);
    const invalidate = vi.spyOn(view.client, "invalidateQueries");
    fireEvent.click(
      await screen.findByRole("button", { name: "View Details" }),
    );
    fireEvent.click(
      await screen.findByRole("button", { name: "Schedule Cancellation" }),
    );
    const reason = screen.getByLabelText("Audit reason *");
    expect(reason).toBeRequired();
    fireEvent.change(reason, {
      target: { value: "Customer requested period-end cancellation" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Confirm" }));
    await waitFor(() =>
      expect(support).toHaveBeenCalledWith(
        "workspace",
        expect.objectContaining({
          reason: "Customer requested period-end cancellation",
          action: "CANCEL_AT_PERIOD_END",
        }),
      ),
    );
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ["admin", "billing"] });
    expect(
      screen.queryByRole("button", { name: /mark.*success/i }),
    ).not.toBeInTheDocument();
  });
});
describe("Admin promotions", () => {
  it("creates a configured draft campaign with server-side terms", async () => {
    const save = vi.spyOn(commercialApi, "savePromotion").mockResolvedValue({});
    mount(<AdminPromotionsPage />);
    fireEvent.click(screen.getByRole("button", { name: "Create Promotion" }));
    fireEvent.change(screen.getByLabelText("Promotion code *"), {
      target: { value: "NEW20" },
    });
    fireEvent.change(screen.getByLabelText("Campaign name *"), {
      target: { value: "New Campaign" },
    });
    fireEvent.change(screen.getByLabelText("Promotion type *"), {
      target: { value: "PERCENTAGE_DISCOUNT" },
    });
    fireEvent.change(screen.getByLabelText("Starts at (UTC) *"), {
      target: { value: "2027-01-01T00:00" },
    });
    fireEvent.change(screen.getByLabelText("Ends at (UTC) *"), {
      target: { value: "2027-02-01T00:00" },
    });
    fireEvent.change(screen.getByLabelText("Percentage discount"), {
      target: { value: "20" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Confirm" }));
    await waitFor(() =>
      expect(save).toHaveBeenCalledWith(
        undefined,
        expect.objectContaining({
          code: "NEW20",
          status: "DRAFT",
          percentageValue: 20,
          stackable: false,
          startsAt: "2027-01-01T00:00:00Z",
        }),
      ),
    );
  });
  it("offers draft edit and archived-like actions without hard deletion", async () => {
    mount(<AdminPromotionsPage />);
    fireEvent.click(
      await screen.findByRole("button", { name: "View Campaign" }),
    );
    expect(
      await screen.findByRole("button", { name: "Edit Draft" }),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: /delete/i }),
    ).not.toBeInTheDocument();
  });
  it("pauses a live campaign only after confirmation", async () => {
    vi.mocked(commercialApi.promotion).mockResolvedValue({
      ...campaign,
      status: "ACTIVE",
    });
    const status = vi
      .spyOn(commercialApi, "promotionStatus")
      .mockResolvedValue({});
    mount(<AdminPromotionsPage />);
    fireEvent.click(
      await screen.findByRole("button", { name: "View Campaign" }),
    );
    fireEvent.click(await screen.findByRole("button", { name: "PAUSED" }));
    expect(status).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Confirm" }));
    await waitFor(() =>
      expect(status).toHaveBeenCalledWith("campaign", "PAUSED"),
    );
  });
});
describe("Admin payments", () => {
  it("inspects legacy records through their paginated endpoint without a settlement override", async () => {
    const legacy = vi
      .spyOn(commercialApi, "legacyPayments")
      .mockResolvedValue({
        ...page,
        content: [
          {
            id: "legacy",
            planName: "Legacy Student",
            environment: "TEST",
            intentStatus: "SUCCESS",
          },
        ],
      });
    mount(<AdminPaymentsPage />);
    await screen.findByText("Quick Top-Up");
    fireEvent.change(screen.getByLabelText("Payment records"), {
      target: { value: "legacy" },
    });
    expect(await screen.findByText("Legacy Student")).toBeInTheDocument();
    expect(legacy).toHaveBeenCalled();
    expect(
      screen.queryByRole("button", { name: "View Payment" }),
    ).not.toBeInTheDocument();
  });
  it("supports null-plan credit-pack payments and immutable quote fields", async () => {
    mount(<AdminPaymentsPage />);
    expect(await screen.findByText("Quick Top-Up")).toBeInTheDocument();
    expect(screen.getByText("AI_CREDIT_PACK")).toBeInTheDocument();
    expect(
      within(screen.getByRole("region", { name: "Admin payments" })).getByText(
        "FAILED",
      ),
    ).toBeInTheDocument();
  });
  it("provides safe inspection, no provider-success override or raw payload", async () => {
    mount(<AdminPaymentsPage />);
    fireEvent.click(
      await screen.findByRole("button", { name: "View Payment" }),
    );
    expect(
      await screen.findByText(/Provider payloads, credentials/),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: /mark|verify.*success/i }),
    ).not.toBeInTheDocument();
  });
});
describe("Admin AI credits", () => {
  it("renders real pack DTO names and permits editing configured amounts", async () => {
    const update = vi
      .spyOn(adminApi, "updateAiCreditPack")
      .mockResolvedValue({} as never);
    mount(<AdminAiCreditsPage />);
    expect(await screen.findByText("GHS 20.00")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Edit Credit Pack" }));
    fireEvent.change(screen.getByLabelText("Credit amount *"), {
      target: { value: "750" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Confirm" }));
    await waitFor(() =>
      expect(update).toHaveBeenCalledWith(
        "pack",
        expect.objectContaining({ creditAmount: 750, priceAmount: 20 }),
      ),
    );
  });
  it("shows distinct balances and requires reason for a non-revenue admin grant", async () => {
    const grantCredit = vi
      .spyOn(adminApi, "grantAiCredits")
      .mockResolvedValue({} as never);
    mount(<AdminAiCreditsPage />);
    fireEvent.click(
      await screen.findByRole("button", { name: "Inspect Credits" }),
    );
    expect(await screen.findByText("1232")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Grant AI Credits" }));
    expect(screen.getByLabelText("Audit reason *")).toBeRequired();
    expect(
      screen.getByText(/not a customer purchase or revenue/),
    ).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Credit amount *"), {
      target: { value: "100" },
    });
    fireEvent.change(screen.getByLabelText("Grant bucket *"), {
      target: { value: "PROMOTIONAL" },
    });
    fireEvent.change(screen.getByLabelText("Audit reason *"), {
      target: { value: "Support compensation" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Confirm" }));
    await waitFor(() =>
      expect(grantCredit).toHaveBeenCalledWith(
        "workspace",
        expect.objectContaining({
          creditAmount: 100,
          bucket: "PROMOTIONAL",
          reason: "Support compensation",
        }),
      ),
    );
  });
});
describe("Admin complimentary access", () => {
  it("creates tester access without manufacturing a payment", async () => {
    const create = vi.spyOn(commercialApi, "grant").mockResolvedValue({});
    mount(<AdminComplimentaryAccessPage />);
    fireEvent.click(
      screen.getByRole("button", { name: "Grant Complimentary Access" }),
    );
    fireEvent.change(screen.getByLabelText("Workspace or user ID *"), {
      target: { value: "workspace" },
    });
    await screen.findByRole("option", { name: "Platinum Researcher" });
    fireEvent.change(screen.getByLabelText("Plan"), {
      target: { value: "PRO" },
    });
    fireEvent.change(screen.getByLabelText("Audit reason *"), {
      target: { value: "Sprint acceptance" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Confirm" }));
    await waitFor(() =>
      expect(create).toHaveBeenCalledWith(
        expect.objectContaining({
          workspaceId: "workspace",
          planCode: "PRO",
          type: "TESTER_ACCESS",
          reason: "Sprint acceptance",
        }),
      ),
    );
  });
  it("revokes a grant only with a reason and explicit confirmation", async () => {
    const revoke = vi.spyOn(commercialApi, "revokeGrant").mockResolvedValue({});
    mount(<AdminComplimentaryAccessPage />);
    fireEvent.click(await screen.findByRole("button", { name: "View Grant" }));
    fireEvent.click(screen.getByRole("button", { name: "Revoke Access" }));
    expect(revoke).not.toHaveBeenCalled();
    fireEvent.change(screen.getByLabelText("Revocation reason *"), {
      target: { value: "Acceptance finished" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Confirm" }));
    await waitFor(() =>
      expect(revoke).toHaveBeenCalledWith("grant", "Acceptance finished"),
    );
  });
});
