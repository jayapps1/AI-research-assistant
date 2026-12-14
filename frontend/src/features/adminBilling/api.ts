import { api } from "../../api/client";
import type { PageResponse } from "../../types/api";

export type AdminRow = Record<string, unknown>;
export type Filters = Record<string, string | number>;
export interface CommercialReport extends AdminRow {
  environment: string;
  current: AdminRow;
  range: { from: string; to: string; period: string };
  paymentVolume: AdminRow[];
  dailyVolume: AdminRow[];
  planDistribution: AdminRow[];
  paidPlanDistribution: AdminRow[];
  lifecycleEvents: AdminRow[];
  aiConsumption: AdminRow[];
  providerCostEstimates: AdminRow[];
  storageDistribution: AdminRow[];
  financialNotes: string[];
}
const get = <T>(path: string, params?: Filters) =>
  api.get<T>(path, { params }).then((r) => r.data);
const post = (path: string, body: AdminRow) =>
  api.post<AdminRow>(path, body).then((r) => r.data);
export const commercialApi = {
  configuration: () =>
    get<{ environment: string; asOf: string }>("/admin/billing/configuration"),
  overview: (filters: Filters) =>
    get<CommercialReport>("/admin/billing/overview", filters),
  analytics: (filters: Filters) =>
    get<CommercialReport>("/admin/billing/analytics", filters),
  subscriptions: (filters: Filters) =>
    get<PageResponse<AdminRow>>("/admin/billing/subscriptions", filters),
  subscription: (id: string) =>
    get<AdminRow>(`/admin/billing/subscriptions/${encodeURIComponent(id)}`),
  support: (id: string, body: AdminRow) =>
    post(
      `/admin/billing/subscriptions/${encodeURIComponent(id)}/actions`,
      body,
    ),
  payments: (filters: Filters) =>
    get<PageResponse<AdminRow>>("/admin/payments", filters),
  legacyPayments: (filters: Filters) =>
    get<PageResponse<AdminRow>>("/admin/payments/legacy", filters),
  payment: (id: string) =>
    get<AdminRow>(`/admin/payments/${encodeURIComponent(id)}`),
  promotions: (filters: Filters) =>
    get<PageResponse<AdminRow>>("/admin/billing/promotions/search", filters),
  promotion: (id: string) =>
    get<AdminRow>(`/admin/billing/promotions/${encodeURIComponent(id)}`),
  promotionImpact: (id: string, filters: Filters) =>
    get<AdminRow>(
      `/admin/billing/promotions/${encodeURIComponent(id)}/impact`,
      filters,
    ),
  savePromotion: (id: string | undefined, body: AdminRow) =>
    id
      ? api.put(`/admin/billing/promotions/${id}`, body).then((r) => r.data)
      : post("/admin/billing/promotions", body),
  promotionStatus: (id: string, status: string) =>
    post(`/admin/billing/promotions/${id}/status`, { status }),
  grants: (filters: Filters) =>
    get<PageResponse<AdminRow>>("/admin/billing/grants", filters),
  grant: (body: AdminRow) => post("/admin/complimentary-access", body),
  revokeGrant: (id: string, reason: string) =>
    post(`/admin/complimentary-access/${id}/revoke`, { reason }),
  extendGrant: (id: string, body: AdminRow) =>
    post(`/admin/complimentary-access/${id}/extend`, body),
  credits: (id: string, page = 0) =>
    get<AdminRow>(
      `/admin/billing/workspaces/${encodeURIComponent(id)}/credits`,
      { page, size: 10 },
    ),
};
