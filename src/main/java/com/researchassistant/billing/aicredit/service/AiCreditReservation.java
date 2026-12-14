package com.researchassistant.billing.aicredit.service;
import java.math.BigDecimal;
import java.util.UUID;
public record AiCreditReservation(UUID workspaceId,BigDecimal estimatedCredits,BigDecimal reservedFromIncluded,BigDecimal reservedFromWallet,UUID reservationId) {
 public AiCreditReservation(UUID workspaceId,BigDecimal estimate,BigDecimal included,BigDecimal wallet){this(workspaceId,estimate,included,wallet,null);}
}
