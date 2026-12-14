package com.researchassistant.usage;

import com.researchassistant.subscription.PlanFeature;

import java.time.OffsetDateTime;

public class QuotaExceededException extends RuntimeException {
    private final long requestedQuantity;
    private final PlanFeature feature;
    private final long limit;
    private final long used;
    private final long remaining;
    private final OffsetDateTime resetAt;

    public QuotaExceededException(PlanFeature feature, long limit, long used, long remaining, OffsetDateTime resetAt) {
        this(feature, limit, used, remaining, resetAt, 0L);
    }

    public QuotaExceededException(PlanFeature feature, long limit, long used, long remaining, OffsetDateTime resetAt, long requestedQuantity) {
        super(feature.quotaScope() == com.researchassistant.subscription.QuotaScope.CAPACITY
                ? "Your plan capacity has been reached for " + feature + ". Archive/remove eligible items or upgrade to add more. Retained bytes still count toward storage."
                : "Your plan allowance has been reached for " + feature + ".");
        this.requestedQuantity = requestedQuantity;
        this.feature = feature;
        this.limit = limit;
        this.used = used;
        this.remaining = remaining;
        this.resetAt = resetAt;
    }

    public long requestedQuantity() { return requestedQuantity; }
    public com.researchassistant.subscription.QuotaScope scope() { return feature.quotaScope(); }
    public PlanFeature feature() { return feature; }
    public long limit() { return limit; }
    public long used() { return used; }
    public long remaining() { return remaining; }
    public OffsetDateTime resetAt() { return resetAt; }
}
