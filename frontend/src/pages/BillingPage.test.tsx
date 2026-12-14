import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import {
  render,
  screen,
  fireEvent,
  waitFor,
  act,
  within,
} from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { billingApi, workspaceApi } from "../api/endpoints";
import { publicApi } from "../api/public";
import { clearTokens, setTokens } from "../api/tokens";
import { WorkspaceProvider } from "../features/workspaces/WorkspaceProvider";
import { BillingPage } from "./BillingPage";
import { trustedCheckoutUrl } from "../features/billing/billingQueries";
import type { BillingSubscription } from "../features/billing/billingTypes";

const clients: QueryClient[] = [];
afterEach(() => {
  clients.splice(0).forEach((client) => client.clear());
});
const emptyPage = { content: [], size: 10, totalElements: 0, totalPages: 0 };
const basic: BillingSubscription = {
  planCode: "FREE",
  planName: "Basic",
  effectivePlanName: "Basic",
  status: "ACTIVE",
  billingInterval: "NONE",
  renewalMode: "MANUAL",
  accessSource: "FREE_DEFAULT",
  canManageBilling: true,
  paymentEnvironment: "TEST",
  planActions: [
    { planCode: "STUDENT", billingInterval: "MONTHLY", action: "UPGRADE" },
  ],
};
const student: BillingSubscription = {
  ...basic,
  planCode: "STUDENT",
  planName: "Student Companion",
  effectivePlanName: "Student Companion",
  paidPlanCode: "STUDENT",
  paidPlanName: "Student Companion",
  price: 50,
  currency: "GHS",
  isPaid: true,
  canRenew: true,
  canCancel: true,
  billingInterval: "MONTHLY",
  periodStart: "2026-12-13T12:00:00Z",
  periodEnd: "2027-01-13T12:00:00Z",
  accessSource: "PAID",
  planActions: [
    { planCode: "STUDENT", billingInterval: "MONTHLY", action: "RENEW" },
    { planCode: "PRO", billingInterval: "MONTHLY", action: "UPGRADE" },
    { planCode: "FREE", billingInterval: "NONE", action: "SCHEDULE" },
  ],
};
const creditBalance = {
  included: {
    limitMode: "LIMITED" as const,
    limit: 650,
    used: 418,
    remaining: 232,
    resetAt: "2027-01-01T00:00:00Z",
  },
  promotional: { remaining: 100 },
  purchased: { remaining: 900 },
  totalAvailable: 1232,
};

function mount(workspace = true) {
  clearTokens();
  sessionStorage.clear();
  setTokens({ accessToken: "test-token", refreshToken: "test-refresh" });
  if (workspace) sessionStorage.setItem("raa.workspaceId", "ws-test");
  vi.spyOn(workspaceApi, "list").mockResolvedValue(
    workspace ? [{ id: "ws-test", name: "Research Lab" } as never] : [],
  );
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  clients.push(client);
  return {
    client,
    ...render(
      <QueryClientProvider client={client}>
        <MemoryRouter>
          <WorkspaceProvider>
            <BillingPage />
          </WorkspaceProvider>
        </MemoryRouter>
      </QueryClientProvider>,
    ),
  };
}
async function confirmCheckout() {
  fireEvent.click(
    await screen.findByRole("button", { name: "Continue to Paystack" }),
  );
}

describe("Billing & Subscription", () => {
  it("does not call reserved included credits consumed or exhausted", async () => {
    vi.mocked(billingApi.aiCredits).mockResolvedValue({
      ...creditBalance,
      included: {
        ...creditBalance.included,
        used: 418,
        remaining: 0,
        reserved: 232,
      },
    });
    mount();
    expect(
      await screen.findByText(
        /Included credits are reserved for work in progress/,
      ),
    ).toBeInTheDocument();
    expect(
      screen.queryByText(
        "You've used your included AI allowance for this period.",
      ),
    ).not.toBeInTheDocument();
  });
  it("rejects a late promotion preview after the user edits the code", async () => {
    let resolve!: (
      value: Awaited<ReturnType<typeof billingApi.validatePromotion>>,
    ) => void;
    const preview = vi
      .spyOn(billingApi, "validatePromotion")
      .mockImplementation(
        () =>
          new Promise((done) => {
            resolve = done;
          }),
      );
    const initialize = vi.spyOn(billingApi, "initialize").mockResolvedValue({});
    mount();
    fireEvent.change(await screen.findByLabelText("Code"), {
      target: { value: "OLD" },
    });
    fireEvent.change(screen.getByLabelText("Promotion target"), {
      target: { value: "STUDENT" },
    });
    await waitFor(() =>
      expect(
        screen.getByRole("button", { name: "Validate promotion" }),
      ).toBeEnabled(),
    );
    fireEvent.click(screen.getByRole("button", { name: "Validate promotion" }));
    await waitFor(() => expect(preview).toHaveBeenCalled());
    fireEvent.change(screen.getByLabelText("Code"), {
      target: { value: "NEW" },
    });
    await act(async () =>
      resolve({
        valid: true,
        baseAmount: 50,
        discountAmount: 49,
        finalAmount: 1,
        userSafeMessage: "Old preview",
      }),
    );
    expect(screen.queryByText("Old preview")).not.toBeInTheDocument();
    fireEvent.click(
      screen.getByRole("button", { name: "Upgrade to Student Companion" }),
    );
    await confirmCheckout();
    await waitFor(() =>
      expect(initialize).toHaveBeenCalledWith(
        "ws-test",
        expect.objectContaining({ promotionCode: undefined }),
      ),
    );
  });
  it("confirms direct promotion redemption with a stable idempotency key", async () => {
    const redeem = vi
      .spyOn(billingApi, "redeemPromotion")
      .mockResolvedValue({ status: "REDEEMED" });
    mount();
    fireEvent.change(await screen.findByLabelText("Code"), {
      target: { value: "TRIAL7" },
    });
    fireEvent.change(screen.getByLabelText("Use promotion for"), {
      target: { value: "DIRECT" },
    });
    await waitFor(() =>
      expect(
        screen.getByRole("button", { name: "Redeem access or credits" }),
      ).toBeEnabled(),
    );
    fireEvent.click(
      screen.getByRole("button", { name: "Redeem access or credits" }),
    );
    expect(redeem).not.toHaveBeenCalled();
    expect(screen.getByRole("dialog")).toHaveTextContent(
      "does not create a paid subscription",
    );
    fireEvent.click(screen.getByRole("button", { name: "Confirm promotion" }));
    await waitFor(() =>
      expect(redeem).toHaveBeenCalledWith(
        "ws-test",
        "TRIAL7",
        expect.any(String),
      ),
    );
    expect(await screen.findByText(/Promotion redeemed/)).toBeInTheDocument();
  });
  beforeEach(() => {
    vi.restoreAllMocks();
    vi.spyOn(workspaceApi, "ensurePersonal").mockImplementation(
      () => new Promise(() => {}),
    );
    vi.spyOn(billingApi, "subscription").mockResolvedValue(basic);
    vi.spyOn(billingApi, "usage").mockResolvedValue({
      projects: {
        used: 1,
        limit: 1,
        remaining: 0,
        growthAllowed: false,
        scope: "CAPACITY",
      },
      sources: { used: 4, limit: 5, remaining: 1 },
      storage: {
        used: 1024 ** 3,
        limit: 2 * 1024 ** 3,
        remaining: 1024 ** 3,
        unit: "BYTES",
      },
    });
    vi.spyOn(billingApi, "aiCredits").mockResolvedValue(creditBalance);
    vi.spyOn(billingApi, "aiUsage").mockResolvedValue({
      totalUsed: 418,
      byCategory: { COPILOT: 84, REPORT_DRAFTING: 334 },
      resetAt: "2027-01-01T00:00:00Z",
    });
    vi.spyOn(billingApi, "aiCreditPacks").mockResolvedValue([
      {
        id: "pack1",
        code: "PACK500",
        name: "Quick Top-Up",
        creditAmount: 500,
        priceAmount: 20,
        currency: "GHS",
        active: true,
      } as never,
    ]);
    vi.spyOn(billingApi, "aiCreditLedger").mockResolvedValue(emptyPage);
    vi.spyOn(billingApi, "transactions").mockResolvedValue(emptyPage);
    vi.spyOn(billingApi, "payments").mockResolvedValue(emptyPage);
    vi.spyOn(billingApi, "priceBreakdown").mockResolvedValue({
      planCode: "STUDENT",
      billingInterval: "MONTHLY",
      currency: "GHS",
      baseAmount: 50,
      totalAmount: 50,
      processingRate: 0,
      processingAmount: 0,
      aiGenerationRate: 0,
      aiGenerationAmount: 0,
    });
    vi.spyOn(publicApi, "getPricing").mockResolvedValue([
      {
        id: "basic",
        code: "FREE",
        name: "Basic",
        monthlyPrice: 0,
        annualPrice: 0,
        currency: "GHS",
        features: ["1 active project"],
      },
      {
        id: "student",
        code: "STUDENT",
        name: "Student Companion",
        monthlyPrice: 50,
        annualPrice: 500,
        currency: "GHS",
        features: ["650 monthly AI credits"],
      },
      {
        id: "pro",
        code: "PRO",
        name: "Platinum Researcher",
        monthlyPrice: 150,
        annualPrice: 1500,
        currency: "GHS",
        features: ["Priority support"],
      },
    ] as never);
  });

  it("requires workspace selection", async () => {
    mount(false);
    expect(
      await screen.findByRole("heading", {
        name: "Select a workspace to manage billing",
      }),
    ).toBeInTheDocument();
  });
  it.each([
    basic,
    student,
    {
      ...student,
      planCode: "PRO",
      planName: "Platinum Researcher",
      effectivePlanName: "Platinum Researcher",
    },
  ])("renders one overview for $planCode", async (sub) => {
    vi.mocked(billingApi.subscription).mockResolvedValue(sub);
    const view = mount();
    await waitFor(() =>
      expect(
        view.container.querySelector("#billing-overview"),
      ).toHaveTextContent(sub.effectivePlanName!),
    );
    expect(
      screen.getByRole("navigation", { name: "Billing sections" }),
    ).toBeInTheDocument();
    expect(screen.getByText("PAYSTACK TEST")).toBeInTheDocument();
  });
  it("shows authoritative buckets, category usage and reset timestamp", async () => {
    const view = mount();
    expect(await screen.findByText("1,232")).toBeInTheDocument();
    expect(
      screen.getByText("232 included credits remaining"),
    ).toBeInTheDocument();
    expect(
      view.container.querySelector('time[datetime="2027-01-01T00:00:00Z"]'),
    ).toBeInTheDocument();
    expect(screen.getByText("COPILOT")).toBeInTheDocument();
    expect(screen.queryByText("LITERATURE_SYNTHESIS")).not.toBeInTheDocument();
  });
  it.each([
    [100, "Normal"],
    [455, "Warning"],
    [600, "High"],
    [650, "Exhausted"],
  ])("communicates AI warning state at %s used", async (used, label) => {
    vi.mocked(billingApi.aiCredits).mockResolvedValue({
      ...creditBalance,
      included: {
        ...creditBalance.included,
        used: Number(used),
        remaining: 650 - Number(used),
      },
    });
    mount();
    expect(await screen.findByText(label)).toBeInTheDocument();
  });
  it("explains exhausted included allowance can continue from other buckets", async () => {
    vi.mocked(billingApi.aiCredits).mockResolvedValue({
      ...creditBalance,
      included: { ...creditBalance.included, used: 650, remaining: 0 },
    });
    mount();
    expect(
      await screen.findByText(
        "AI will continue from your available promotional or purchased credits.",
      ),
    ).toBeInTheDocument();
  });
  it("limits exhaustion messaging to AI when all credits are gone", async () => {
    vi.mocked(billingApi.aiCredits).mockResolvedValue({
      ...creditBalance,
      included: { ...creditBalance.included, used: 650, remaining: 0 },
      totalAvailable: 0,
    });
    mount();
    expect(
      await screen.findByText(/AI operations are unavailable until reset/),
    ).toBeInTheDocument();
  });
  it("uses backend over-quota and remaining values without inferring restrictions", async () => {
    vi.mocked(billingApi.usage).mockResolvedValue({
      storage: {
        used: 7 * 1024 ** 3,
        limit: 2 * 1024 ** 3,
        remaining: 0,
        overQuota: true,
        overQuotaAmount: 5 * 1024 ** 3,
        growthAllowed: false,
        unit: "BYTES",
      },
      projects: {
        used: 4,
        limit: 1,
        remaining: 0,
        overQuota: true,
        overQuotaAmount: 3,
        growthAllowed: false,
      },
    });
    mount();
    expect((await screen.findAllByText("Your research is safe.")).length).toBe(
      2,
    );
    expect(
      screen.getByText(/Existing files remain available/),
    ).toBeInTheDocument();
    expect(screen.getByText(/5 GB above/)).toBeInTheDocument();
  });
  it("confirms cancellation, keeps ACTIVE status and supports undo", async () => {
    vi.mocked(billingApi.subscription).mockResolvedValue(student);
    const cancel = vi
      .spyOn(billingApi, "cancel")
      .mockImplementation(async () => {
        vi.mocked(billingApi.subscription).mockResolvedValue({
          ...student,
          canCancel: false,
          canUndoCancellation: true,
          cancellationScheduled: true,
          cancelAt: student.periodEnd,
        });
        return {};
      });
    const undo = vi
      .spyOn(billingApi, "undoCancellation")
      .mockImplementation(async () => {
        vi.mocked(billingApi.subscription).mockResolvedValue(student);
        return {};
      });
    mount();
    fireEvent.click(
      await screen.findByRole("button", { name: "Cancel Subscription" }),
    );
    expect(cancel).not.toHaveBeenCalled();
    expect(screen.getByRole("dialog")).toHaveTextContent("will NOT be deleted");
    fireEvent.click(
      screen.getByRole("button", { name: "Cancel at Period End" }),
    );
    fireEvent.click(
      await screen.findByRole("button", { name: "Keep My Subscription" }),
    );
    await waitFor(() => expect(undo).toHaveBeenCalledWith("ws-test"));
    expect(screen.getByText("ACTIVE")).toBeInTheDocument();
  });
  it("offers a safe way to keep the subscription before confirming", async () => {
    vi.mocked(billingApi.subscription).mockResolvedValue(student);
    const cancel = vi.spyOn(billingApi, "cancel");
    mount();
    fireEvent.click(
      await screen.findByRole("button", { name: "Cancel Subscription" }),
    );
    fireEvent.click(screen.getByRole("button", { name: "Keep Subscription" }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(cancel).not.toHaveBeenCalled();
  });
  it("schedules Basic at period end instead of initializing payment", async () => {
    vi.mocked(billingApi.subscription).mockResolvedValue(student);
    const schedule = vi
      .spyOn(billingApi, "scheduleChange")
      .mockResolvedValue({});
    const initialize = vi.spyOn(billingApi, "initialize");
    mount();
    fireEvent.click(
      await screen.findByRole("button", {
        name: "Switch to Basic at period end",
      }),
    );
    expect(screen.getByRole("dialog")).toHaveTextContent(
      "Existing content is preserved",
    );
    fireEvent.click(
      screen.getByRole("button", { name: "Confirm scheduled change" }),
    );
    await waitFor(() =>
      expect(schedule).toHaveBeenCalledWith("ws-test", {
        planCode: "FREE",
        billingInterval: "NONE",
      }),
    );
    expect(initialize).not.toHaveBeenCalled();
  });
  it("shows payment-required scheduled downgrade and can cancel it", async () => {
    vi.mocked(billingApi.subscription).mockResolvedValue({
      ...student,
      scheduledChange: {
        targetPlanName: "Student Companion",
        targetBillingInterval: "MONTHLY",
        effectiveAt: student.periodEnd,
        paymentRequired: true,
      },
    });
    const cancel = vi
      .spyOn(billingApi, "cancelScheduledChange")
      .mockResolvedValue({});
    mount();
    expect(
      await screen.findByText(/Without verified payment, Basic applies/),
    ).toBeInTheDocument();
    fireEvent.click(
      screen.getByRole("button", { name: "Cancel Scheduled Change" }),
    );
    await waitFor(() => expect(cancel).toHaveBeenCalledWith("ws-test"));
  });
  it("renews the server-paid plan without changing period locally", async () => {
    vi.mocked(billingApi.subscription).mockResolvedValue(student);
    const initialize = vi.spyOn(billingApi, "initialize").mockResolvedValue({
      authorizationUrl: "https://checkout.paystack.com/test",
    });
    const view = mount();
    fireEvent.click(
      await screen.findByRole("button", { name: "Renew Subscription" }),
    );
    await confirmCheckout();
    await waitFor(() =>
      expect(initialize).toHaveBeenCalledWith(
        "ws-test",
        expect.objectContaining({
          planCode: "STUDENT",
          billingInterval: "MONTHLY",
        }),
      ),
    );
    expect(view.container.querySelector("#billing-overview")).toHaveTextContent(
      "Student Companion",
    );
  });
  it("does not activate an upgrade before verified payment", async () => {
    vi.mocked(billingApi.subscription).mockResolvedValue(student);
    vi.spyOn(billingApi, "initialize").mockResolvedValue({
      authorizationUrl: "https://checkout.paystack.com/test",
    });
    const view = mount();
    fireEvent.click(
      await screen.findByRole("button", {
        name: "Upgrade to Platinum Researcher",
      }),
    );
    await confirmCheckout();
    expect(
      await screen.findByRole("link", { name: "Open Paystack Checkout" }),
    ).toHaveAttribute("href", "https://checkout.paystack.com/test");
    expect(view.container.querySelector("#billing-overview")).toHaveTextContent(
      "Student Companion",
    );
  });
  it("previews authoritative discount and applies it only to the validated checkout", async () => {
    vi.spyOn(billingApi, "validatePromotion").mockResolvedValue({
      valid: true,
      baseAmount: 50,
      discountAmount: 10,
      finalAmount: 40,
      userSafeMessage: "Eligible.",
    });
    const initialize = vi.spyOn(billingApi, "initialize").mockResolvedValue({});
    mount();
    fireEvent.change(await screen.findByLabelText("Code"), {
      target: { value: "SAVE20" },
    });
    fireEvent.change(screen.getByLabelText("Promotion target"), {
      target: { value: "STUDENT" },
    });
    await waitFor(() =>
      expect(
        screen.getByRole("button", { name: "Validate promotion" }),
      ).toBeEnabled(),
    );
    fireEvent.click(screen.getByRole("button", { name: "Validate promotion" }));
    expect(await screen.findByText("GHS 40.00")).toBeInTheDocument();
    fireEvent.click(
      screen.getByRole("button", { name: "Upgrade to Student Companion" }),
    );
    await confirmCheckout();
    await waitFor(() =>
      expect(initialize).toHaveBeenCalledWith("ws-test", {
        planCode: "STUDENT",
        billingInterval: "MONTHLY",
        promotionCode: "SAVE20",
      }),
    );
  });
  it("renders precise backend invalid-promotion reasons", async () => {
    vi.spyOn(billingApi, "validatePromotion").mockResolvedValue({
      valid: false,
      userSafeMessage: "Not valid for annual billing.",
    });
    mount();
    fireEvent.change(await screen.findByLabelText("Code"), {
      target: { value: "OLD" },
    });
    fireEvent.change(screen.getByLabelText("Promotion target"), {
      target: { value: "STUDENT" },
    });
    await waitFor(() =>
      expect(
        screen.getByRole("button", { name: "Validate promotion" }),
      ).toBeEnabled(),
    );
    fireEvent.click(screen.getByRole("button", { name: "Validate promotion" }));
    expect(
      await screen.findByText("Not valid for annual billing."),
    ).toBeInTheDocument();
  });
  it("uses configured pack code and requires checkout confirmation", async () => {
    const buy = vi.spyOn(billingApi, "buyAiCreditPack").mockResolvedValue({
      authorizationUrl: "https://evil.example/checkout.paystack.com",
    });
    mount();
    fireEvent.click(
      await screen.findByRole("button", { name: "Buy for GHS 20.00" }),
    );
    expect(buy).not.toHaveBeenCalled();
    await confirmCheckout();
    await waitFor(() =>
      expect(buy).toHaveBeenCalledWith("ws-test", "PACK500", undefined),
    );
    expect(
      await screen.findByText(/untrusted or missing payment URL/),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("link", { name: "Open Paystack Checkout" }),
    ).not.toBeInTheDocument();
  });
  it("labels complimentary access without claiming a paid price", async () => {
    vi.mocked(billingApi.subscription).mockResolvedValue({
      ...student,
      effectivePlanName: "Platinum Researcher",
      isComplimentary: true,
      accessSource: "SPONSORED",
      accessExpiresAt: "2027-01-31T00:00:00Z",
    });
    const view = mount();
    await waitFor(() =>
      expect(
        view.container.querySelector("#billing-overview"),
      ).toHaveTextContent("Sponsored access"),
    );
    expect(
      view.container.querySelector("#billing-overview"),
    ).not.toHaveTextContent("GHS 50");
  });
  it("uses backend permission flags to disable changes and suppress payment queries", async () => {
    vi.mocked(billingApi.subscription).mockResolvedValue({
      ...basic,
      canManageBilling: false,
    });
    mount();
    await screen.findByText(/Ask a workspace owner/);
    expect(
      screen.getByRole("button", { name: "Upgrade to Student Companion" }),
    ).toBeDisabled();
    expect(billingApi.payments).not.toHaveBeenCalled();
  });
  it("refreshes balances and payment history only for the affected workspace after verification", async () => {
    vi.mocked(billingApi.payments).mockResolvedValue({
      ...emptyPage,
      content: [
        {
          id: "intent",
          name: "Quick Top-Up",
          purchaseType: "AI_CREDIT_PACK",
          finalAmount: 20,
          currency: "GHS",
          status: "PAYMENT_PENDING",
          reference: "RA-REF",
          environment: "TEST",
          createdAt: "2026-12-13",
        },
      ],
    });
    vi.spyOn(billingApi, "verifyAttemptByReference").mockImplementation(
      async () => {
        vi.mocked(billingApi.aiCredits).mockResolvedValue({
          ...creditBalance,
          totalAvailable: 1732,
        });
        return { status: "SUCCESS", workspaceId: "ws-test" } as never;
      },
    );
    const view = mount();
    const invalidate = vi.spyOn(view.client, "invalidateQueries");
    fireEvent.click(
      await screen.findByRole("button", { name: "Refresh payment status" }),
    );
    expect(await screen.findByText("1,732")).toBeInTheDocument();
    expect(invalidate).toHaveBeenCalledWith({
      queryKey: ["billing", "ws-test"],
    });
  });
  it("preserves legacy payment records and environments", async () => {
    vi.mocked(billingApi.transactions).mockResolvedValue({
      ...emptyPage,
      content: [
        {
          id: "legacy",
          workspaceId: "ws-test",
          reference: "OLD-REF",
          environment: "TEST",
          status: "FAILED",
          amount: 50,
          currency: "GHS",
          planCode: "STUDENT",
          billingInterval: "MONTHLY",
          createdAt: "2026-12-13",
        },
      ],
    });
    mount();
    const region = await screen.findByRole("region", {
      name: "Earlier payment transactions",
    });
    expect(within(region).getByText("OLD-REF")).toBeInTheDocument();
    expect(within(region).getByText("FAILED")).toBeInTheDocument();
  });
  it("does not expose raw backend errors", async () => {
    vi.mocked(billingApi.subscription).mockRejectedValue(
      new Error("java.sql.SecretException"),
    );
    mount();
    expect(
      await screen.findByText("Unable to load subscription information."),
    ).toBeInTheDocument();
    expect(screen.queryByText(/java.sql/)).not.toBeInTheDocument();
  });
  it.each([
    "https://checkout.paystack.com.evil.example/x",
    "https://user@checkout.paystack.com/x",
    "https://checkout.paystack.com:444/x",
    "http://checkout.paystack.com/x",
    "javascript:alert(1)",
  ])("rejects unsafe checkout URL %s", (url) =>
    expect(trustedCheckoutUrl(url)).toBeNull(),
  );
});
