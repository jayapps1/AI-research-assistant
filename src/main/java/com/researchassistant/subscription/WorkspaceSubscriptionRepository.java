package com.researchassistant.subscription;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkspaceSubscriptionRepository extends JpaRepository<WorkspaceSubscription, UUID> {
    @Query("""
            select s from WorkspaceSubscription s
            where s.workspace.id = :workspaceId
              and s.status in (com.researchassistant.subscription.WorkspaceSubscriptionStatus.TRIALING,
                               com.researchassistant.subscription.WorkspaceSubscriptionStatus.ACTIVE,
                               com.researchassistant.subscription.WorkspaceSubscriptionStatus.PAST_DUE)
              and s.currentPeriodStart <= :now
              and (s.currentPeriodEnd > :now or s.billingInterval = com.researchassistant.subscription.BillingInterval.NONE
                   or (s.status = com.researchassistant.subscription.WorkspaceSubscriptionStatus.PAST_DUE and s.gracePeriodEndsAt > :now))
            order by s.createdAt desc
            """)
    List<WorkspaceSubscription> findEffectiveCandidates(@Param("workspaceId") UUID workspaceId, @Param("now") OffsetDateTime now);

    default Optional<WorkspaceSubscription> findCurrentEffective(UUID workspaceId, OffsetDateTime now) {
        return findEffectiveCandidates(workspaceId, now).stream().findFirst();
    }

    @Query("""
            select s from WorkspaceSubscription s
            where s.workspace.id = :workspaceId
              and s.status in (com.researchassistant.subscription.WorkspaceSubscriptionStatus.TRIALING,
                               com.researchassistant.subscription.WorkspaceSubscriptionStatus.ACTIVE,
                               com.researchassistant.subscription.WorkspaceSubscriptionStatus.PAST_DUE,
                               com.researchassistant.subscription.WorkspaceSubscriptionStatus.SUSPENDED)
            order by s.createdAt desc
            """)
    List<WorkspaceSubscription> findActiveSubscriptions(@Param("workspaceId") UUID workspaceId);

    default Optional<WorkspaceSubscription> findActiveSubscription(UUID workspaceId) {
        return findActiveSubscriptions(workspaceId).stream().findFirst();
    }

    long countByPlanIdAndStatus(UUID planId, WorkspaceSubscriptionStatus status);

    @Query("select distinct s.workspace.id from WorkspaceSubscription s where s.billingInterval <> 'NONE' and s.status in ('ACTIVE','PAST_DUE','TRIALING') and s.currentPeriodEnd <= :now and (s.status <> 'PAST_DUE' or s.gracePeriodEndsAt <= :now or s.gracePeriodEndsAt is null) order by s.workspace.id")
    List<UUID> findDueWorkspaceIds(OffsetDateTime now, org.springframework.data.domain.Pageable pageable);

    @Query("select s.id from WorkspaceSubscription s where s.billingInterval <> 'NONE' and s.status='ACTIVE' and s.currentPeriodEnd > :now and s.currentPeriodEnd <= :until order by s.currentPeriodEnd")
    List<UUID> findReminderCandidates(OffsetDateTime now, OffsetDateTime until);
}
