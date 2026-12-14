import { act, renderHook } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { afterEach, describe, expect, it, vi } from "vitest";
import { billingApi } from "../../api/endpoints";
import {
  countdown,
  useBillingSummary,
  useDisplayClock,
} from "./billingQueries";

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});
describe("Server allowance boundary", () => {
  it("ticks the countdown without persisting decreasing days remaining", () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date("2026-12-13T12:00:00Z"));
    const hook = renderHook(useDisplayClock);
    const reset = "2026-12-14T12:00:00Z";
    expect(countdown(reset, hook.result.current)).toBe("Resets in 24 hours");
    act(() => vi.advanceTimersByTime(3_600_000));
    expect(countdown(reset, hook.result.current)).toBe("Resets in 23 hours");
    hook.unmount();
  });
  it("invalidates at the exact server boundary and displays the returned allowance", async () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date("2026-12-13T12:00:00Z"));
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false, staleTime: Infinity } },
    });
    client.setQueryData(["billing", "workspace", "subscription"], {
      planCode: "STUDENT",
    });
    client.setQueryData(["billing", "workspace", "usage"], {});
    client.setQueryData(["billing", "workspace", "ai-credits"], {
      included: {
        limitMode: "LIMITED",
        limit: 650,
        used: 650,
        remaining: 0,
        resetAt: "2026-12-13T12:00:01Z",
      },
      purchased: { remaining: 900 },
      promotional: { remaining: 0 },
      totalAvailable: 900,
    });
    vi.spyOn(billingApi, "subscription").mockResolvedValue({
      planCode: "STUDENT",
    });
    vi.spyOn(billingApi, "usage").mockResolvedValue({});
    const balance = vi.spyOn(billingApi, "aiCredits").mockResolvedValue({
      included: {
        limitMode: "LIMITED",
        limit: 650,
        used: 0,
        remaining: 600,
        resetAt: "2027-01-13T12:00:01Z",
      },
      purchased: { remaining: 900 },
      promotional: { remaining: 0 },
      totalAvailable: 1500,
    });
    const invalidate = vi.spyOn(client, "invalidateQueries");
    const hook = renderHook(() => useBillingSummary("workspace"), {
      wrapper: ({ children }) => (
        <QueryClientProvider client={client}>{children}</QueryClientProvider>
      ),
    });
    expect(balance).not.toHaveBeenCalled();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(1100);
    });
    expect(invalidate).toHaveBeenCalledWith({
      queryKey: ["billing", "workspace"],
    });
    // 600 intentionally differs from the nominal 650: reservations and limits are server-owned.
    expect(
      client.getQueryData(["billing", "workspace", "ai-credits"]),
    ).toMatchObject({ included: { remaining: 600 }, totalAvailable: 1500 });
    hook.unmount();
    client.clear();
  });
  it("does not invent a reset timestamp when the server omits it", () =>
    expect(countdown(undefined, Date.now())).toBe("Reset date unavailable"));
});
