package com.researchassistant.academic.artifact;

import com.researchassistant.ai.orchestration.*;
import com.researchassistant.ai.provider.AiProviderType;
import com.researchassistant.ai.usage.*;
import com.researchassistant.ai.rate.AiRateLimiter;
import com.researchassistant.ai.policy.AiResearchContentPolicyService;
import com.researchassistant.billing.aicredit.service.*;
import com.researchassistant.identity.entity.User;
import com.researchassistant.usage.*;
import com.researchassistant.subscription.PlanFeature;
import org.springframework.stereotype.Service;
import java.math.*;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Supplier;

/** Uses the established quota, budget, usage and credit services for one illustration request. */
@Service
public class AcademicImageAccounting {
    private final AiRateLimiter rate;
    private final QuotaService quota;
    private final AiProviderBudgetService budget;
    private final AiCreditService credits;
    private final AiUsageRecordingService usage;
    private final AiResearchContentPolicyService privacy;
    public record Response(byte[] png,int textInputTokens,int imageInputTokens,int outputTokens,String providerRequestId) {}
    public record Pricing(BigDecimal textInputPerMillion,BigDecimal imageInputPerMillion,BigDecimal outputPerMillion) {
        public Pricing {if(textInputPerMillion.signum()<0||imageInputPerMillion.signum()<0||outputPerMillion.signum()<0)throw new IllegalArgumentException("Negative image pricing");}
        public AiProviderCostCalculator.CostBreakdown calculate(Response response) {
            BigDecimal input=BigDecimal.valueOf(response.textInputTokens()).multiply(textInputPerMillion)
                    .add(BigDecimal.valueOf(response.imageInputTokens()).multiply(imageInputPerMillion)).divide(BigDecimal.valueOf(1000000),6,RoundingMode.HALF_UP);
            BigDecimal output=BigDecimal.valueOf(response.outputTokens()).multiply(outputPerMillion).divide(BigDecimal.valueOf(1000000),6,RoundingMode.HALF_UP);
            BigDecimal total=input.add(output);
            return new AiProviderCostCalculator.CostBreakdown(input,BigDecimal.ZERO,output,total,total.multiply(BigDecimal.valueOf(1000)).setScale(4,RoundingMode.HALF_UP),"USD",AiCostSource.CONFIGURED_PRICING,"image-modality-v1");
        }
    }
    public AcademicImageAccounting(AiRateLimiter rate,QuotaService quota,AiProviderBudgetService budget,AiCreditService credits,AiUsageRecordingService usage,AiResearchContentPolicyService privacy) {
        this.rate=rate;this.quota=quota;this.budget=budget;this.credits=credits;this.usage=usage;this.privacy=privacy;
    }
    @org.springframework.transaction.annotation.Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public Response execute(UUID project,UUID workspace,User user,String model,Pricing pricing,BigDecimal estimate,Supplier<Response> operation) {
        privacy.validateExternalContentTransmission();rate.checkRateLimit(user.getId(),workspace);
        quota.requireWithinQuota(workspace,PlanFeature.AI_GENERATION,UsageMetricType.AI_GENERATION_REQUEST,1);
        budget.checkBudgetBeforeCall(estimate);
        var reservation=credits.reserveCredits(workspace,estimate.multiply(BigDecimal.valueOf(1000)));
        var started=OffsetDateTime.now();boolean reconciled=false;boolean recorded=false;
        var task=new AiTaskRequest(AiTaskType.REPORT_RESEARCH_ASSISTANCE,user.getId(),workspace,project,"AI-generated academic illustration","Academic illustration; no empirical claims",null,null,String.class,false);
        try {
            Response response=operation.get();var cost=pricing.calculate(response);
            var result=AiTaskResult.success(UUID.randomUUID(),task.taskType(),AiProviderType.OPENAI,model,"AI-generated illustration",response.textInputTokens()+response.imageInputTokens(),response.outputTokens(),response.textInputTokens()+response.imageInputTokens()+response.outputTokens(),0,java.time.Duration.between(started,OffsetDateTime.now()).toMillis(),response.providerRequestId(),started,OffsetDateTime.now(),List.of());
            var record=usage.recordRequest(user,task,result,cost);recorded=true;
            credits.reconcileReservation(reservation,cost.credits(),record.getId(),user);reconciled=true;
            return response;
        } catch(RuntimeException failure) {
            // Failed provider requests remain visible; the reservation is released below.
            var result=AiTaskResult.failure(UUID.randomUUID(),task.taskType(),AiProviderType.OPENAI,model,"IMAGE_GENERATION","IMAGE_GENERATION_FAILED",java.time.Duration.between(started,OffsetDateTime.now()).toMillis(),started,OffsetDateTime.now(),List.of());
            if(!recorded)usage.recordRequest(user,task,result);
            throw failure;
        } finally {if(!reconciled)credits.releaseReservation(reservation);}
    }
}
