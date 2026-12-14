package com.researchassistant.billing.aicredit.service;
import com.researchassistant.subscription.*;
import org.junit.jupiter.api.Test;
import java.time.OffsetDateTime;
import java.math.BigDecimal;
import static org.assertj.core.api.Assertions.*;
/** Wallet/debit assertions are exercised against PostgreSQL in SubscriptionPromotionCreditIntegrationTests. */
class AiCreditServiceTest {
 private WorkspaceSubscription sub(String start,BillingInterval interval){var s=new WorkspaceSubscription();s.setBillingInterval(interval);s.setCurrentPeriodStart(OffsetDateTime.parse(start));s.setCurrentPeriodEnd(interval==BillingInterval.YEARLY?s.getCurrentPeriodStart().plusYears(1):s.getCurrentPeriodStart().plusMonths(3));return s;}
 @Test void annualWindowResetsExactlyOnBoundary(){var s=sub("2026-12-13T10:30:00Z",BillingInterval.YEARLY);var time=OffsetDateTime.parse("2027-01-13T10:30:00Z");assertThat(AiCreditService.allowanceWindow(s,time).start()).isEqualTo(time);assertThat(AiCreditService.allowanceWindow(s,time).end()).isEqualTo(time.plusMonths(1));}
 @Test void earlyRenewedMonthlyPeriodStillHasMonthlyWindows(){var s=sub("2026-12-13T10:30:00Z",BillingInterval.MONTHLY);var time=OffsetDateTime.parse("2027-01-14T10:30:00Z");assertThat(AiCreditService.allowanceWindow(s,time).start()).isEqualTo(OffsetDateTime.parse("2027-01-13T10:30:00Z"));}
 @Test void monthEndAnchorDoesNotDriftAfterFebruary(){var s=sub("2027-01-31T10:30:00Z",BillingInterval.YEARLY);assertThat(AiCreditService.allowanceWindow(s,OffsetDateTime.parse("2027-03-31T10:30:00Z")).start()).isEqualTo(OffsetDateTime.parse("2027-03-31T10:30:00Z"));}
 @Test void basicUsesCalendarMonth(){var s=sub("2026-12-13T10:30:00Z",BillingInterval.NONE);assertThat(AiCreditService.allowanceWindow(s,OffsetDateTime.parse("2027-02-03T08:00:00Z")).start()).isEqualTo(OffsetDateTime.parse("2027-02-01T00:00:00Z"));}
 @Test void negativeAdministrativeGrantIsRejectedBeforeMutation(){var service=new AiCreditService(null,null,null,null,null,null,null);assertThatThrownBy(()->service.adminGrant(java.util.UUID.randomUUID(),BigDecimal.ZERO,com.researchassistant.billing.aicredit.entity.AiCreditBucket.PURCHASED,"reason",null)).isInstanceOf(IllegalArgumentException.class);}
 @Test void administrativeGrantRequiresReason(){var service=new AiCreditService(null,null,null,null,null,null,null);assertThatThrownBy(()->service.adminGrant(java.util.UUID.randomUUID(),BigDecimal.ONE,com.researchassistant.billing.aicredit.entity.AiCreditBucket.PURCHASED,"",null)).isInstanceOf(IllegalArgumentException.class);}
}
