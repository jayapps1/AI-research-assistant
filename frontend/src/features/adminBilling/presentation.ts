import type { AdminRow } from "./api";

export const text = (value: unknown) =>
  value == null
    ? "—"
    : typeof value === "boolean"
      ? value
        ? "Yes"
        : "No"
      : typeof value === "object"
        ? "View details"
        : String(value);
export const human = (value: unknown) =>
  text(value)
    .replaceAll("_", " ")
    .replace(/([a-z])([A-Z])/g, "$1 $2");
export const object = (value: unknown): AdminRow =>
  value && typeof value === "object" && !Array.isArray(value)
    ? (value as AdminRow)
    : {};
export const rows = (value: unknown): AdminRow[] =>
  Array.isArray(value) ? (value as AdminRow[]) : [];
export const utc = (value: string) =>
  value ? `${value.slice(0, 16)}:00Z` : undefined;
export const inputDate = (value: unknown) =>
  value ? String(value).slice(0, 16) : "";
export const money = (amount: unknown, currency: unknown) =>
  `${text(currency)} ${amount == null ? "Unavailable" : Number(amount).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
export const adminBillingLinks = [
  ["Overview", "/admin/billing"],
  ["Plans", "/admin/plans"],
  ["Subscriptions", "/admin/subscriptions"],
  ["Promotions", "/admin/promotions"],
  ["Payments", "/admin/payments"],
  ["AI Credits", "/admin/ai-credits"],
  ["Complimentary Access", "/admin/complimentary-access"],
  ["Analytics", "/admin/billing/analytics"],
] as const;
