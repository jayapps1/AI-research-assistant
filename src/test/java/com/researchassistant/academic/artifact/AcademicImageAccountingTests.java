package com.researchassistant.academic.artifact;

import com.researchassistant.ai.policy.AiResearchContentPolicyService;
import com.researchassistant.ai.rate.AiRateLimiter;
import com.researchassistant.ai.usage.*;
import com.researchassistant.billing.aicredit.service.*;
import com.researchassistant.identity.entity.User;
import com.researchassistant.usage.QuotaService;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AcademicImageAccountingTests {
    @Test
    void providerFailureReleasesReservationAndSuccessfulRetryReconcilesExactlyOnce() {
        var credits = mock(AiCreditService.class);
        var usage = mock(AiUsageRecordingService.class);
        var rate = mock(AiRateLimiter.class);
        var quota = mock(QuotaService.class);
        var budget = mock(AiProviderBudgetService.class);
        var privacy = mock(AiResearchContentPolicyService.class);
        var accounting = new AcademicImageAccounting(rate, quota, budget, credits, usage, privacy);
        UUID project = UUID.randomUUID(), workspace = UUID.randomUUID();
        var user = new User(); user.setId(UUID.randomUUID());
        var failedReservation = new AiCreditReservation(workspace, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.TEN);
        var retryReservation = new AiCreditReservation(workspace, BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.TEN);
        when(credits.reserveCredits(eq(workspace), any())).thenReturn(failedReservation, retryReservation);
        var record = new AiRequest(); record.setId(UUID.randomUUID());
        when(usage.recordRequest(eq(user), any(), any(), any())).thenReturn(record);
        var pricing = new AcademicImageAccounting.Pricing(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE);
        assertThatThrownBy(() -> accounting.execute(project, workspace, user, "test-model", pricing, new BigDecimal("0.01"),
                () -> {throw new IllegalStateException("Simulated provider unavailable");}))
                .isInstanceOf(IllegalStateException.class);
        verify(credits).releaseReservation(failedReservation);
        verify(credits, never()).reconcileReservation(any(), any(), any(), any());
        var response = new AcademicImageAccounting.Response(new byte[]{1}, 100, 200, 300, "test-provider-request");
        assertThat(accounting.execute(project, workspace, user, "test-model", pricing, new BigDecimal("0.01"), () -> response))
                .isSameAs(response);
        verify(credits, times(1)).reconcileReservation(eq(retryReservation), eq(new BigDecimal("0.6000")), eq(record.getId()), eq(user));
        // Equal reservation values are intentional; the total release count must still be one.
        verify(credits, times(1)).releaseReservation(any());
        verify(privacy, times(2)).validateExternalContentTransmission();
        verify(rate, times(2)).checkRateLimit(user.getId(), workspace);
        verify(usage, times(1)).recordRequest(eq(user), any(), any());
        verify(usage, times(1)).recordRequest(eq(user), any(), any(), any());
    }
}
