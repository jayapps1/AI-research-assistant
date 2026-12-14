import { afterEach, describe, expect, it, vi } from "vitest";
import { api } from "./client";
import { billingApi } from "./endpoints";

afterEach(() => vi.restoreAllMocks());
describe("Billing DTO adapters", () => {
  it("maps real pack DTO credits and price without inventing values", async () => {
    const get = vi
      .spyOn(api, "get")
      .mockResolvedValue({
        data: [
          {
            id: "pack",
            code: "P500",
            name: "Top-Up",
            credits: 500,
            price: 20,
            currency: "GHS",
            active: true,
          },
        ],
      });
    expect(await billingApi.aiCreditPacks("workspace")).toEqual([
      expect.objectContaining({
        credits: 500,
        price: 20,
        creditAmount: 500,
        priceAmount: 20,
      }),
    ]);
    expect(get).toHaveBeenCalledWith(
      "/workspaces/workspace/billing/ai-credit-packs",
    );
  });
  it("retains legacy server field names without applying a new pricing rule", async () => {
    vi.spyOn(api, "get").mockResolvedValue({
      data: [{ creditAmount: 123, priceAmount: 7 }],
    });
    expect(await billingApi.aiCreditPacks("workspace")).toEqual([
      expect.objectContaining({ creditAmount: 123, priceAmount: 7 }),
    ]);
  });
  it("fails safely when server pack pricing is missing", async () => {
    vi.spyOn(api, "get").mockResolvedValue({
      data: [{ code: "P500", credits: 500 }],
    });
    await expect(billingApi.aiCreditPacks("workspace")).rejects.toThrow(
      "Unable to load AI credit packs.",
    );
  });
  it("uses the scoped history endpoint and paging parameters", async () => {
    const get = vi
      .spyOn(api, "get")
      .mockResolvedValue({ data: { content: [], totalPages: 0 } });
    await billingApi.payments("workspace", 2);
    expect(get).toHaveBeenCalledWith("/workspaces/workspace/billing/payments", {
      params: { page: 2, size: 10 },
    });
  });
});
