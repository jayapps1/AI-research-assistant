package com.researchassistant.billing;

import com.researchassistant.identity.entity.User;
import com.researchassistant.subscription.BillingInterval;
import com.researchassistant.subscription.SubscriptionPlan;
import com.researchassistant.workspace.entity.Workspace;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "billing_payment_intents",
        indexes = {
                @Index(name = "idx_billing_payment_intents_workspace_created", columnList = "workspace_id,created_at"),
                @Index(name = "idx_billing_payment_intents_status", columnList = "status")
        })
@Getter
@Setter
@NoArgsConstructor
public class BillingPaymentIntent {
    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workspace_id", nullable = false)
    private Workspace workspace;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "initiated_by", nullable = false)
    private User initiatedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "purchase_type", nullable = false, length = 40)
    private BillingPurchaseType purchaseType = BillingPurchaseType.SUBSCRIPTION;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id")
    private SubscriptionPlan plan;

    @Column(name="promotion_id") private UUID promotionId;
    @Column(name="promotion_code_snapshot",length=60) private String promotionCodeSnapshot;
    @Column(name="promotion_name_snapshot",length=160) private String promotionNameSnapshot;
    @Column(name="promotion_type_snapshot",length=40) private String promotionTypeSnapshot;
    @Column(name="promotion_value_snapshot",precision=14,scale=4) private BigDecimal promotionValueSnapshot;
    @Column(name="base_amount_before_discount",precision=12,scale=2) private BigDecimal baseAmountBeforeDiscount;
    @Column(name="discount_amount",precision=12,scale=2) private BigDecimal discountAmount;
    @Column(name="amount_after_discount",precision=12,scale=2) private BigDecimal amountAfterDiscount;
    @Column(name="bonus_ai_credits_snapshot",precision=14,scale=4) private BigDecimal bonusAiCreditsSnapshot;

    @Column(name = "subscription_id")
    private UUID subscriptionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "billing_interval", length = 20)
    private BillingInterval billingInterval;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ai_credit_purchase_id")
    private com.researchassistant.billing.aicredit.entity.AiCreditPurchase aiCreditPurchase;

    @Column(name = "expected_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal expectedAmount;

    @Column(name = "base_amount", precision = 12, scale = 2)
    private BigDecimal baseAmount;

    @Column(name = "processing_fee_amount", precision = 12, scale = 2)
    private BigDecimal processingFeeAmount;

    @Column(name = "ai_generation_fee_amount", precision = 12, scale = 2)
    private BigDecimal aiGenerationFeeAmount;

    @Column(name = "total_amount", precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(nullable = false, length = 10)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private PaymentIntentStatus status = PaymentIntentStatus.OPEN;

    @Column(name = "next_attempt_number", nullable = false)
    private int nextAttemptNumber = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "expires_at")
    private OffsetDateTime expiresAt;

    @Column(name = "settled_at")
    private OffsetDateTime settledAt;

    @Column(name = "cancelled_at")
    private OffsetDateTime cancelledAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @PrePersist
    void onCreate() {
        if (id == null) id = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
        if (nextAttemptNumber < 1) nextAttemptNumber = 1;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }
}
