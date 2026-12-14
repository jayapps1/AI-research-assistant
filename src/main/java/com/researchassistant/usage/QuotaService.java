package com.researchassistant.usage;

import com.researchassistant.subscription.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class QuotaService {
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private final EntitlementService entitlementService;
    private final UsageAggregationService aggregationService;

    public QuotaService(EntitlementService entitlementService, UsageAggregationService aggregationService) {
        this.entitlementService = entitlementService;
        this.aggregationService = aggregationService;
    }

    public WorkspaceUsageSummary currentSummary(UUID workspaceId) {
        WorkspaceSubscription subscription = entitlementService.effectiveSubscription(workspaceId);
        OffsetDateTime start = subscription.getCurrentPeriodStart();
        OffsetDateTime end = subscription.getCurrentPeriodEnd();
        return new WorkspaceUsageSummary(
                start,
                end,
                metric(workspaceId, PlanFeature.AI_GENERATION, UsageMetricType.AI_GENERATION_REQUEST, start, end, null),
                metric(workspaceId, PlanFeature.AI_TOKENS, UsageMetricType.AI_TOTAL_TOKEN, start, end, null),
                metric(workspaceId, PlanFeature.STORAGE, UsageMetricType.STORAGE_BYTES, start, end, null),
                metric(workspaceId, PlanFeature.PROJECT_CREATION, UsageMetricType.PROJECT_COUNT, start, end, null),
                metric(workspaceId, PlanFeature.REPORT_EXPORT, UsageMetricType.REPORT_EXPORT, start, end, null),
                metric(workspaceId, PlanFeature.DOCUMENT_COUNT, UsageMetricType.DOCUMENT_COUNT, null, null, null)
        );
    }

    @Transactional
    public void requireWithinQuota(UUID workspaceId, PlanFeature feature, UsageMetricType metric, long requestedQuantity) {
        requireWithinQuota(workspaceId, feature, metric, requestedQuantity, null);
    }

    @Transactional
    public void requireWithinQuota(UUID workspaceId, PlanFeature feature, UsageMetricType metric, long requestedQuantity, UUID projectId) {
        // Serialize capacity growth for a workspace until the caller transaction commits.
        if (feature.quotaScope() == QuotaScope.CAPACITY && entityManager != null) {
            entityManager.find(com.researchassistant.workspace.entity.Workspace.class, workspaceId,
                    jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        }
        if (requestedQuantity < 0) throw new IllegalArgumentException("Requested quantity must be non-negative");
        Entitlement entitlement = entitlementService.requireFeature(workspaceId, feature);
        if (entitlement.limitValue() == null) {
            return;
        }
        WorkspaceSubscription subscription = entitlementService.effectiveSubscription(workspaceId);
        boolean capacity = feature.quotaScope() == QuotaScope.CAPACITY;
        long used = aggregationService.usage(workspaceId, metric,
                capacity ? null : subscription.getCurrentPeriodStart(), capacity ? null : subscription.getCurrentPeriodEnd(), projectId);
        long remaining = Math.max(0L, entitlement.limitValue() - used);
        if (requestedQuantity > remaining) {
            throw new QuotaExceededException(feature, entitlement.limitValue(), used, remaining, capacity ? null : subscription.getCurrentPeriodEnd(), requestedQuantity);
        }
    }

    private UsageMetric metric(UUID workspaceId, PlanFeature feature, UsageMetricType type, OffsetDateTime start, OffsetDateTime end, UUID projectId) {
        Entitlement entitlement = entitlementService.getEntitlement(workspaceId, feature);
        long used = aggregationService.usage(workspaceId, type, feature.quotaScope() == QuotaScope.CAPACITY ? null : start, feature.quotaScope() == QuotaScope.CAPACITY ? null : end, projectId);
        Long limit = entitlement.enabled() ? entitlement.limitValue() : Long.valueOf(0L);
        Long remaining = limit == null ? null : Math.max(0L, limit - used);
        // The server owns growth restrictions after fallback. Clients must not infer data loss
        // or a new monthly reset from a capacity metric whose usage exceeds its new limit.
        return new UsageMetric(used, limit, remaining, entitlement.limitUnit(), feature.quotaScope(),
                limit != null && used > limit, limit == null ? 0 : Math.max(0, used - limit),
                entitlement.enabled() && (limit == null || remaining > 0));
    }
}
