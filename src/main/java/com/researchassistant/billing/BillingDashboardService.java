package com.researchassistant.billing;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Read-only user payment history. Authorization is enforced before entering this service. */
@Service
@Transactional(readOnly = true)
public class BillingDashboardService {
    private final BillingPaymentIntentRepository intents;
    private final PaymentAttemptRepository attempts;

    public BillingDashboardService(BillingPaymentIntentRepository intents, PaymentAttemptRepository attempts) {
        this.intents=intents; this.attempts=attempts;
    }

    public Page<Map<String,Object>> payments(UUID workspaceId, Pageable pageable) {
        return intents.findAllByWorkspaceIdOrderByCreatedAtDesc(workspaceId,pageable).map(intent -> {
            Map<String,Object> row=new LinkedHashMap<>();
            row.put("id",intent.getId()); row.put("purchaseType",intent.getPurchaseType());
            row.put("planCode",intent.getPlan()==null?null:intent.getPlan().getCode());
            row.put("name",intent.getAiCreditPurchase()!=null?intent.getAiCreditPurchase().getPackName():
                    intent.getPlan()==null?"Subscription":intent.getPlan().getName());
            row.put("billingInterval",intent.getBillingInterval()); row.put("currency",intent.getCurrency());
            // Historical amounts come from the immutable checkout quote, never today's campaign or pack.
            row.put("baseAmount",intent.getBaseAmountBeforeDiscount()==null?intent.getBaseAmount():intent.getBaseAmountBeforeDiscount());
            row.put("discountAmount",intent.getDiscountAmount()); row.put("finalAmount",intent.getExpectedAmount());
            row.put("promotionCode",intent.getPromotionCodeSnapshot()); row.put("promotionName",intent.getPromotionNameSnapshot());
            row.put("status",intent.getStatus()); row.put("createdAt",intent.getCreatedAt());
            row.put("settledAt",intent.getSettledAt());
            attempts.findFirstByPaymentIntentIdOrderByAttemptNumberDesc(intent.getId()).ifPresent(attempt -> {
                row.put("attemptId",attempt.getId()); row.put("attemptStatus",attempt.getStatus());
                row.put("environment",attempt.getEnvironment()); row.put("reference",attempt.getInternalReference());
            });
            return row;
        });
    }
}
