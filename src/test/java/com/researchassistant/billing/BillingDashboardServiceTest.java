package com.researchassistant.billing;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BillingDashboardServiceTest {
    @Test void historyUsesOriginalQuoteAndDoesNotExposeProviderCredentialsOrPayloads() {
        var intents=mock(BillingPaymentIntentRepository.class);
        var attempts=mock(PaymentAttemptRepository.class);
        var workspace=UUID.randomUUID(); var page=PageRequest.of(0,10);
        var intent=new BillingPaymentIntent(); intent.setId(UUID.randomUUID());
        intent.setBaseAmountBeforeDiscount(new BigDecimal("50.00"));
        intent.setDiscountAmount(new BigDecimal("10.00")); intent.setExpectedAmount(new BigDecimal("40.00"));
        intent.setCurrency("GHS"); intent.setPromotionCodeSnapshot("ORIGINAL");
        var attempt=new PaymentAttempt(); attempt.setId(UUID.randomUUID()); attempt.setEnvironment(PaymentEnvironment.TEST);
        attempt.setStatus(PaymentAttemptStatus.FAILED); attempt.setInternalReference("RA-DISPOSABLE");
        when(intents.findAllByWorkspaceIdOrderByCreatedAtDesc(workspace,page)).thenReturn(new PageImpl<>(List.of(intent)));
        when(attempts.findFirstByPaymentIntentIdOrderByAttemptNumberDesc(intent.getId())).thenReturn(Optional.of(attempt));
        var row=new BillingDashboardService(intents,attempts).payments(workspace,page).getContent().getFirst();
        assertThat(row).containsEntry("baseAmount",new BigDecimal("50.00")).containsEntry("discountAmount",new BigDecimal("10.00"))
                .containsEntry("finalAmount",new BigDecimal("40.00")).containsEntry("promotionCode","ORIGINAL")
                .containsEntry("environment",PaymentEnvironment.TEST).containsEntry("attemptStatus",PaymentAttemptStatus.FAILED);
        assertThat(row).doesNotContainKeys("secretKey","publicKey","authorizationUrl","providerPayload","accessCode");
        verify(intents).findAllByWorkspaceIdOrderByCreatedAtDesc(workspace,page);
    }

    @Test void uninitializedIntentDoesNotInventPaymentEnvironmentOrSuccess() {
        var intents=mock(BillingPaymentIntentRepository.class); var attempts=mock(PaymentAttemptRepository.class);
        var workspace=UUID.randomUUID(); var page=PageRequest.of(0,10); var intent=new BillingPaymentIntent(); intent.setId(UUID.randomUUID());
        when(intents.findAllByWorkspaceIdOrderByCreatedAtDesc(workspace,page)).thenReturn(new PageImpl<>(List.of(intent)));
        when(attempts.findFirstByPaymentIntentIdOrderByAttemptNumberDesc(intent.getId())).thenReturn(Optional.empty());
        var row=new BillingDashboardService(intents,attempts).payments(workspace,page).getContent().getFirst();
        assertThat(row).containsEntry("status",PaymentIntentStatus.OPEN).doesNotContainKeys("environment","attemptStatus");
    }
}
