package com.researchassistant.subscription;

import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.workspace.entity.Workspace;
import com.researchassistant.workspace.repository.WorkspaceRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class EntitlementService {
    @org.springframework.beans.factory.annotation.Autowired @org.springframework.beans.factory.annotation.Qualifier("systemClock") private java.time.Clock clock;
    private static final String FREE_PLAN_CODE = "FREE";

    private final WorkspaceSubscriptionRepository subscriptionRepository;
    private final SubscriptionPlanRepository planRepository;
    private final PlanEntitlementRepository entitlementRepository;
    private final WorkspaceRepository workspaceRepository;
    private final ComplimentaryAccessGrantRepository complimentaryAccessGrantRepository;
    private final EntitlementOverrideRepository entitlementOverrideRepository;
    private final FreeSubscriptionProvisioningService freeSubscriptionProvisioningService;

    public EntitlementService(
            WorkspaceSubscriptionRepository subscriptionRepository,
            SubscriptionPlanRepository planRepository,
            PlanEntitlementRepository entitlementRepository,
            WorkspaceRepository workspaceRepository,
            ComplimentaryAccessGrantRepository complimentaryAccessGrantRepository,
            EntitlementOverrideRepository entitlementOverrideRepository,
            FreeSubscriptionProvisioningService freeSubscriptionProvisioningService
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.entitlementRepository = entitlementRepository;
        this.workspaceRepository = workspaceRepository;
        this.complimentaryAccessGrantRepository = complimentaryAccessGrantRepository;
        this.entitlementOverrideRepository = entitlementOverrideRepository;
        this.freeSubscriptionProvisioningService = freeSubscriptionProvisioningService;
    }

    public boolean isFeatureEnabled(UUID workspaceId, PlanFeature feature) {
        return getEntitlement(workspaceId, feature).enabled();
    }

    public Long getLimit(UUID workspaceId, PlanFeature feature) {
        Entitlement entitlement = getEntitlement(workspaceId, feature);
        if (!entitlement.enabled()) {
            return 0L;
        }
        return entitlement.limitValue();
    }

    public Entitlement requireFeature(UUID workspaceId, PlanFeature feature) {
        Entitlement entitlement = getEntitlement(workspaceId, feature);
        if (!entitlement.enabled()) {
            throw new FeatureNotEntitledException(feature);
        }
        return entitlement;
    }

    public Entitlement getEntitlement(UUID workspaceId, PlanFeature feature) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        var override = entitlementOverrideRepository.findActive(workspaceId, feature, now);
        if (override.isPresent()) {
            EntitlementOverride row = override.get();
            return switch (row.getLimitMode()) {
                case DISABLED -> new Entitlement(feature, false, 0L, row.getLimitUnit());
                case UNLIMITED -> new Entitlement(feature, true, null, row.getLimitUnit());
                case LIMITED -> new Entitlement(feature, true, row.getLimitValue(), row.getLimitUnit());
            };
        }
        SubscriptionPlan plan = effectivePlan(workspaceId);
        return entitlementRepository.findByPlanIdAndFeature(plan.getId(), feature)
                .map(row -> new Entitlement(row.getFeature(), row.isEnabled(), row.getLimitValue(), row.getLimitUnit()))
                .orElse(new Entitlement(feature, false, 0L, LimitUnit.NONE));
    }

    public List<Entitlement> listEntitlements(UUID workspaceId) {
        SubscriptionPlan plan = effectivePlan(workspaceId);
        java.util.Map<PlanFeature,Entitlement> result=new java.util.LinkedHashMap<>();
        for(var row:entitlementRepository.findAllByPlanId(plan.getId()))result.put(row.getFeature(),new Entitlement(row.getFeature(),row.isEnabled(),row.getLimitValue(),row.getLimitUnit()));
        java.util.Set<PlanFeature> seen=new java.util.HashSet<>();
        for(var row:entitlementOverrideRepository.findAllActiveWorkspace(workspaceId,OffsetDateTime.now(clock))){if(!seen.add(row.getFeature()))continue;result.put(row.getFeature(),switch(row.getLimitMode()){case DISABLED->new Entitlement(row.getFeature(),false,0L,row.getLimitUnit());case UNLIMITED->new Entitlement(row.getFeature(),true,null,row.getLimitUnit());case LIMITED->new Entitlement(row.getFeature(),true,row.getLimitValue(),row.getLimitUnit());});}
        return java.util.List.copyOf(result.values());
    }

    public WorkspaceSubscription effectiveSubscription(UUID workspaceId) {
        return subscriptionRepository.findCurrentEffective(workspaceId, OffsetDateTime.now(clock))
                .orElseGet(() -> org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                    ? freeSubscriptionProvisioningService.basicReadProjection(workspaceId)
                    : freeSubscriptionProvisioningService.ensureFreeSubscription(workspaceId));
    }

    public SubscriptionPlan effectivePlan(UUID workspaceId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<ComplimentaryAccessGrant> grants = complimentaryAccessGrantRepository.findActiveWorkspacePlanGrants(workspaceId, now);
        if (!grants.isEmpty()) {
            return grants.getFirst().getPlan();
        }
        return effectiveSubscription(workspaceId).getPlan();
    }

    @Transactional
    public WorkspaceSubscription ensureFreeSubscription(UUID workspaceId) {
        return freeSubscriptionProvisioningService.ensureFreeSubscription(workspaceId);
    }
}
