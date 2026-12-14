package com.researchassistant.publicsite.service;

import com.researchassistant.cache.AppCacheNames;
import com.researchassistant.publicsite.dto.PublicPricingPlanResponse;
import com.researchassistant.subscription.*;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class PublicPricingService {

    private final SubscriptionPlanRepository planRepository;
    private final PlanEntitlementRepository entitlementRepository;
    private final SubscriptionPlanPriceRepository planPriceRepository;

    public PublicPricingService(SubscriptionPlanRepository planRepository,
                                PlanEntitlementRepository entitlementRepository,
                                SubscriptionPlanPriceRepository planPriceRepository) {
        this.planRepository = planRepository;
        this.entitlementRepository = entitlementRepository;
        this.planPriceRepository = planPriceRepository;
    }

    @Cacheable(AppCacheNames.PUBLIC_PRICING)
    public List<PublicPricingPlanResponse> getPublicPricing() {
        List<SubscriptionPlan> activePublicPlans =
                planRepository.findByStatusAndPubliclyAvailableTrueOrderByDisplayOrderAsc(SubscriptionPlanStatus.ACTIVE);

        return activePublicPlans.stream()
                .map(this::toPublicPricingPlanResponse)
                .toList();
    }

    @CacheEvict(value = AppCacheNames.PUBLIC_PRICING, allEntries = true)
    public void evictPricingCache() {
        // Cache evicted via annotation
    }

    private PublicPricingPlanResponse toPublicPricingPlanResponse(SubscriptionPlan plan) {
        List<PlanEntitlement> entitlements = entitlementRepository.findAllByPlanId(plan.getId());
        List<String> featureSummaries = new ArrayList<>();

        for (PlanEntitlement e : entitlements) {
            if (!e.isEnabled()) continue;
            String featureText = formatEntitlementSummary(e);
            if (featureText != null && !featureSummaries.contains(featureText)) {
                featureSummaries.add(featureText);
            }
        }

        List<SubscriptionPlanPrice> prices = planPriceRepository.findAllByPlanIdAndActiveTrue(plan.getId());
        BigDecimal monthlyPrice = prices.stream()
                .filter(p -> p.getBillingInterval() == BillingInterval.MONTHLY)
                .findFirst()
                .map(SubscriptionPlanPrice::getPrice)
                .orElse(plan.getPrice());

        BigDecimal annualPrice = prices.stream()
                .filter(p -> p.getBillingInterval() == BillingInterval.YEARLY)
                .findFirst()
                .map(SubscriptionPlanPrice::getPrice)
                .orElse(null);

        boolean isFree = monthlyPrice.compareTo(BigDecimal.ZERO) == 0;
        boolean featured = plan.isFeatured();

        String ctaLabel = isFree ? "Get Started Free" : "Choose " + plan.getName();
        String ctaUrl = "/auth/register?selectedPlan=" + plan.getCode();

        return new PublicPricingPlanResponse(
                plan.getId(),
                plan.getCode(),
                plan.getName(),
                plan.getDescription(),
                monthlyPrice,
                monthlyPrice,
                annualPrice,
                plan.getCurrency(),
                plan.getBillingInterval(),
                featured,
                plan.getDisplayOrder(),
                featureSummaries,
                ctaLabel,
                ctaUrl
        );
    }

    private String formatEntitlementSummary(PlanEntitlement entitlement) {
        PlanFeature feature = entitlement.getFeature();
        Long limit = entitlement.getLimitValue();
        LimitUnit unit = entitlement.getLimitUnit();

        return switch (feature) {
            case AI_GENERATION -> limit != null && limit > 0
                    ? String.format("%,d AI Generation Requests / month", limit)
                    : "AI Generation Support";
            case AI_TOKENS -> limit != null && limit > 0
                    ? String.format("%,d AI Analysis Tokens / month", limit)
                    : "Grounded AI Tokens Included";
            case PROJECT_CREATION -> limit != null && limit > 0
                    ? String.format("Up to %d Active Research Projects", limit)
                    : "Research Projects";
            case COLLABORATORS_PER_PROJECT -> limit != null && limit > 0
                    ? String.format("Up to %d Collaborators per Project", limit)
                    : "Team Collaboration";
            case DOCUMENT_COUNT -> limit != null && limit > 0
                    ? String.format("Up to %d active research sources", limit)
                    : "Unlimited research sources within storage capacity";
            case STORAGE -> limit != null && limit > 0
                    ? String.format("%.0f GB Document & Evidence Storage", limit / (1024.0 * 1024.0 * 1024.0))
                    : "Secure Cloud Storage";
            case AI_GENERATION_CREDITS_MONTHLY -> limit == null ? null : String.format("%,d included AI credits/month", limit);
            case ADVANCED_STATISTICS -> "Advanced Statistics";
            case PRIORITY_SUPPORT -> "Priority Support";
            case SEMANTIC_SEARCH -> "Semantic/RAG search";
            case REPORT_EXPORT_DOCX -> "Microsoft Word (.docx) Export";
            case REPORT_EXPORT_PDF -> "Standard PDF Report Export";
            default -> null;
        };
    }

}
