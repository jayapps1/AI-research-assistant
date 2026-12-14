package com.researchassistant.billing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentAttemptRepository extends JpaRepository<PaymentAttempt, UUID> {
    List<PaymentAttempt> findAllByPaymentIntentIdOrderByAttemptNumberAsc(UUID paymentIntentId);
    Optional<PaymentAttempt> findFirstByPaymentIntentIdOrderByAttemptNumberDesc(UUID paymentIntentId);
    Optional<PaymentAttempt> findByInternalReference(String internalReference);
    Optional<PaymentAttempt> findByProviderAndEnvironmentAndProviderReference(PaymentProviderType provider, PaymentEnvironment environment, String providerReference);
    long countByPaymentIntentId(UUID paymentIntentId);
    long countByPaymentIntentIdAndStatus(UUID paymentIntentId, PaymentAttemptStatus status);
    long countByStatus(PaymentAttemptStatus status);

    @org.springframework.data.jpa.repository.Query("""
        select a from PaymentAttempt a join fetch a.paymentIntent i
        where i.subscriptionId=:subscriptionId and i.purchaseType='SUBSCRIPTION'
        and i.status='PAYMENT_PENDING' and a.status='PENDING'
        and a.providerVerifiedAt is not null and lower(a.providerStatus) in ('pending','processing','ongoing')
        and a.createdAt <= :periodEnd and a.expiresAt > :periodEnd and i.expiresAt > :periodEnd
        """)
    List<PaymentAttempt> findGraceCandidates(UUID subscriptionId, java.time.OffsetDateTime periodEnd);
}
