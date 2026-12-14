package com.researchassistant.billing.promotion;
import jakarta.persistence.*;
import lombok.*;
import java.time.OffsetDateTime;
import java.math.BigDecimal;
import java.util.*;
import com.researchassistant.subscription.BillingInterval;
@Entity @Table(name="promotion_campaigns") @Getter @Setter @NoArgsConstructor
public class PromotionCampaign {
 @Id private UUID id;
 @Column(nullable=false,length=160) private String name;
 @Column(nullable=false,unique=true,length=60) private String code;
 @Column(columnDefinition="text") private String description;
 @Enumerated(EnumType.STRING) @Column(name="promotion_type",nullable=false,length=40) private PromotionType promotionType;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=30) private PromotionStatus status;
 @Enumerated(EnumType.STRING) @Column(name="purchase_type",nullable=false,length=30) private PromotionPurchaseType purchaseType;
 @Column(name="starts_at",nullable=false) private OffsetDateTime startsAt;
 @Column(name="ends_at",nullable=false) private OffsetDateTime endsAt;
 @Column(length=10) private String currency;
 @Column(name="percentage_value",precision=7,scale=4) private BigDecimal percentageValue;
 @Column(name="fixed_amount",precision=12,scale=2) private BigDecimal fixedAmount;
 @Column(name="bonus_ai_credits",precision=14,scale=4) private BigDecimal bonusAiCredits;
 @Column(name="credit_expires_at") private OffsetDateTime creditExpiresAt;
 @Column(name="credit_validity_days") private Integer creditValidityDays;
 @Column(name="access_plan_id") private UUID accessPlanId;
 @Column(name="access_days") private Integer accessDays;
 @Column(name="new_customers_only",nullable=false) private boolean newCustomersOnly;
 @Column(name="first_paid_subscription_only",nullable=false) private boolean firstPaidSubscriptionOnly;
 @Column(name="max_redemptions") private Long maxRedemptions;
 @Column(name="max_redemptions_per_workspace") private Long maxRedemptionsPerWorkspace;
 @Column(nullable=false) private boolean stackable;
 @Column(name="created_by",nullable=false) private UUID createdBy;
 @Column(name="created_at",nullable=false,updatable=false) private OffsetDateTime createdAt;
 @Column(name="updated_at",nullable=false) private OffsetDateTime updatedAt;
 @Column(name="paused_at") private OffsetDateTime pausedAt;
 @ElementCollection @CollectionTable(name="promotion_applicable_plans",joinColumns=@JoinColumn(name="promotion_id")) @Column(name="plan_id",nullable=false) private Set<UUID> applicablePlanIds=new HashSet<>();
 @ElementCollection @CollectionTable(name="promotion_applicable_intervals",joinColumns=@JoinColumn(name="promotion_id")) @Enumerated(EnumType.STRING) @Column(name="billing_interval",nullable=false,length=20) private Set<BillingInterval> applicableBillingIntervals=new HashSet<>();
 @PrePersist void create(){if(id==null)id=UUID.randomUUID();}
}
