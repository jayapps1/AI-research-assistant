package com.researchassistant.usage;

import com.researchassistant.subscription.LimitUnit;

public record UsageMetric(long used, Long limit, Long remaining, LimitUnit unit,
                          com.researchassistant.subscription.QuotaScope scope,
                          boolean overQuota, long overQuotaAmount, boolean growthAllowed) {
}
