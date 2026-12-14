package com.researchassistant.billing.aicredit.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record AiCreditBalanceResponse(
        IncludedAllowance included,
        PromotionalBalance promotional,
        PurchasedBalance purchased,
        BigDecimal totalAvailable
) {
    public record IncludedAllowance(
            String limitMode,
            Long limit,
            BigDecimal used,
            BigDecimal remaining,
            OffsetDateTime periodStart,
            OffsetDateTime periodEnd
    ) {
        @com.fasterxml.jackson.annotation.JsonProperty("resetAt") public OffsetDateTime resetAt() { return periodEnd; }
        @com.fasterxml.jackson.annotation.JsonProperty("reserved") public BigDecimal reserved(){return limit==null?BigDecimal.ZERO:BigDecimal.valueOf(limit).subtract(used).subtract(remaining).max(BigDecimal.ZERO);}
    }

    public record PromotionalBalance(
            BigDecimal remaining
    ) {}

    public record PurchasedBalance(
            BigDecimal remaining
    ) {}
}
