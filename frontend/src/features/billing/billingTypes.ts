export interface CapacityMetric {
  used: number;
  limit: number | null;
  remaining?: number | null;
  unit?: string;
  scope?: "CAPACITY" | "PERIOD";
  overQuota?: boolean;
  overQuotaAmount?: number;
  growthAllowed?: boolean;
}
export interface BillingUsage {
  aiRequests?: CapacityMetric;
  aiTokens?: CapacityMetric;
  exports?: CapacityMetric;
  projects?: CapacityMetric;
  sources?: CapacityMetric;
  storage?: CapacityMetric;
}
export interface PlanAction {
  planCode: string;
  billingInterval: string;
  action: string;
}
export interface BillingSubscription {
  id?: string;
  autoRenew?: boolean;
  planCode?: string;
  planName?: string;
  effectivePlanName?: string;
  effectivePlanCode?: string;
  paidPlanCode?: string;
  paidPlanName?: string;
  price?: number;
  currency?: string;
  status?: string;
  billingInterval?: string;
  renewalMode?: string;
  periodStart?: string;
  periodEnd?: string;
  accessSource?: string;
  accessType?: string;
  accessStartsAt?: string;
  accessExpiresAt?: string;
  isComplimentary?: boolean;
  isPaid?: boolean;
  canManageBilling?: boolean;
  canRenew?: boolean;
  canCancel?: boolean;
  canUndoCancellation?: boolean;
  cancellationScheduled?: boolean;
  cancelAt?: string;
  renewalReminderDue?: boolean;
  gracePeriodEndsAt?: string;
  paymentEnvironment?: string;
  planActions?: PlanAction[];
  scheduledChange?: {
    targetPlanCode?: string;
    targetPlanName?: string;
    targetBillingInterval?: string;
    effectiveAt?: string;
    paymentRequired?: boolean;
  } | null;
}
export interface BillingPayment {
  id: string;
  name: string;
  purchaseType: string;
  billingInterval?: string;
  baseAmount?: number;
  discountAmount?: number;
  finalAmount: number;
  currency: string;
  promotionCode?: string;
  promotionName?: string;
  status: string;
  attemptStatus?: string;
  attemptId?: string;
  environment?: string;
  reference?: string;
  createdAt: string;
}
