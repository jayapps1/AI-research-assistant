package com.researchassistant.subscription;

import com.researchassistant.identity.entity.User;
import com.researchassistant.workspace.entity.Workspace;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity @Table(name = "subscription_scheduled_changes") @Getter @Setter
public class SubscriptionScheduledChange {
    public enum Type { DOWNGRADE, INTERVAL_CHANGE }
    public enum Status { SCHEDULED, PAYMENT_REQUIRED, APPLIED, CANCELLED, EXPIRED }
    @Id private UUID id = UUID.randomUUID();
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name="workspace_id") private Workspace workspace;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name="subscription_id") private WorkspaceSubscription subscription;
    @Enumerated(EnumType.STRING) @Column(name="change_type", nullable=false, length=30) private Type changeType;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name="target_plan_id") private SubscriptionPlan targetPlan;
    @Enumerated(EnumType.STRING) @Column(name="target_billing_interval", nullable=false, length=20) private BillingInterval targetBillingInterval;
    @Column(name="requested_at", nullable=false) private OffsetDateTime requestedAt;
    @Column(name="effective_at", nullable=false) private OffsetDateTime effectiveAt;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=30) private Status status = Status.SCHEDULED;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name="requested_by") private User requestedBy;
    @Column(name="applied_at") private OffsetDateTime appliedAt;
    @Column(name="cancelled_at") private OffsetDateTime cancelledAt;
    @Column(nullable=false, length=80) private String reason;
}
