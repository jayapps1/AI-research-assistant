import { useEffect, useRef, useState } from "react";
import {
  useQuery,
  useQueryClient,
  type QueryClient,
} from "@tanstack/react-query";
import { billingApi } from "../../api/endpoints";

export function refreshWorkspaceBilling(
  client: QueryClient,
  workspaceId: string,
) {
  // A settled payment or grant can change effective access, capacity limits and every credit
  // bucket together. Scope the invalidation to this workspace; never optimistically grant access.
  return client.invalidateQueries({ queryKey: ["billing", workspaceId] });
}

export function useBillingSummary(workspaceId: string) {
  const client = useQueryClient();
  const options = {
    enabled: Boolean(workspaceId),
    refetchInterval: 30_000,
    refetchOnWindowFocus: true,
  };
  const subscription = useQuery({
    queryKey: ["billing", workspaceId, "subscription"],
    queryFn: () => billingApi.subscription(workspaceId),
    ...options,
  });
  const usage = useQuery({
    queryKey: ["billing", workspaceId, "usage"],
    queryFn: () => billingApi.usage(workspaceId),
    ...options,
  });
  const credits = useQuery({
    queryKey: ["billing", workspaceId, "ai-credits"],
    queryFn: () => billingApi.aiCredits(workspaceId),
    ...options,
  });
  const now = useDisplayClock();
  const reset =
    credits.data?.included?.resetAt ?? credits.data?.included?.periodEnd;
  const accessEnd = subscription.data?.accessExpiresAt;
  const refreshed = useRef(new Set<string>());
  useEffect(() => {
    // The countdown is presentation only. At the server boundary re-fetch the allowance and
    // entitlements instead of manufacturing new credits or deciding the fallback plan in React.
    for (const deadline of [reset, accessEnd]) {
      const key = `${workspaceId}:${deadline}`;
      if (
        deadline &&
        Date.parse(deadline) <= now &&
        !refreshed.current.has(key)
      ) {
        refreshed.current.add(key);
        void refreshWorkspaceBilling(client, workspaceId);
      }
    }
  }, [now, reset, accessEnd, workspaceId, client]);
  return { subscription, usage, credits, now };
}

export function useDisplayClock() {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, []);
  return now;
}

export function countdown(timestamp: string | undefined, now: number) {
  if (!timestamp || !Number.isFinite(Date.parse(timestamp)))
    return "Reset date unavailable";
  const remaining = Date.parse(timestamp) - now;
  if (remaining <= 0) return "Refreshing allowance…";
  const days = Math.ceil(remaining / 86_400_000);
  return days > 1
    ? `Resets in ${days} days`
    : remaining > 3_600_000
      ? `Resets in ${Math.ceil(remaining / 3_600_000)} hours`
      : `Resets in ${Math.max(1, Math.ceil(remaining / 60_000))} minutes`;
}

export const dateLabel = (value?: string) =>
  value && Number.isFinite(Date.parse(value))
    ? new Date(value).toLocaleDateString(undefined, {
        day: "numeric",
        month: "short",
        year: "numeric",
      })
    : "Not specified";
export const numberLabel = (value?: number | null) =>
  value == null
    ? "—"
    : Number(value).toLocaleString(undefined, { maximumFractionDigits: 2 });
export const moneyLabel = (value?: number, currency?: string) =>
  value == null
    ? "Price unavailable"
    : `${currency ?? ""} ${Number(value).toFixed(2)}`.trim();
export const words = (value?: string) =>
  value
    ? value
        .replaceAll("_", " ")
        .toLowerCase()
        .replace(/^./, (c) => c.toUpperCase())
    : "Not specified";

export function trustedCheckoutUrl(value?: string) {
  // Validate the parsed origin, including port and credentials, before any redirect or link.
  // A valid-looking substring is not enough: authorization URLs are an external navigation boundary.
  try {
    const url = new URL(value ?? "");
    return url.protocol === "https:" &&
      !url.port &&
      !url.username &&
      !url.password &&
      [
        "checkout.paystack.com",
        "checkout.paystack.co",
        "standard.paystack.com",
        "standard.paystack.co",
      ].includes(url.hostname)
      ? url.href
      : null;
  } catch {
    return null;
  }
}

export function safeBillingError(error: unknown, fallback: string) {
  const data = (
    error as { response?: { data?: { code?: string; errorCode?: string } } }
  )?.response?.data;
  const messages: Record<string, string> = {
    PROMOTION_EXPIRED: "Promotion expired.",
    PROMOTION_NOT_ELIGIBLE: "Not eligible for this campaign.",
    PROMOTION_LIMIT_REACHED: "Redemption limit reached.",
    PROMOTION_ALREADY_REDEEMED: "Promotion already used.",
    PROMOTION_INVALID: "Promotion code is not valid.",
    PROMOTION_NOT_FOUND: "Promotion code is not valid.",
  };
  return messages[data?.code ?? data?.errorCode ?? ""] ?? fallback;
}
