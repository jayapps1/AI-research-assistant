package com.researchassistant.evidence.service;

import com.researchassistant.ai.orchestration.*;
import com.researchassistant.ai.provider.AiProviderType;
import com.researchassistant.ai.usage.*;
import com.researchassistant.ai.rate.AiRateLimiter;
import com.researchassistant.billing.aicredit.service.*;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.usage.*;
import com.researchassistant.subscription.PlanFeature;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;
import java.util.*;
import java.time.OffsetDateTime;
import java.util.function.Supplier;

/** All vision calls use the established budget, rate, quota, usage and wallet services. */
@Service
public class ImageAnalysisAccounting {
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.ai.policy.AiResearchContentPolicyService privacy;
    private final AiRateLimiter rate;private final QuotaService quota;private final AiProviderBudgetService budget;
    private final AiCreditService credits;private final AiCreditMeter meter;private final AiUsageRecordingService usage;
    public ImageAnalysisAccounting(AiRateLimiter rate,QuotaService quota,AiProviderBudgetService budget,AiCreditService credits,AiCreditMeter meter,AiUsageRecordingService usage){this.rate=rate;this.quota=quota;this.budget=budget;this.credits=credits;this.meter=meter;this.usage=usage;}
    public ChatResponse call(ResearchProject project,User user,String model,Supplier<ChatResponse> operation) {
        privacy.validateExternalContentTransmission();
        UUID workspace=project.getWorkspace().getId();rate.checkRateLimit(user.getId(),workspace);
        quota.requireWithinQuota(workspace,PlanFeature.AI_GENERATION,UsageMetricType.AI_GENERATION_REQUEST,1);
        budget.checkBudgetBeforeCall("OPENAI",model,32000,1000);
        var reservation=credits.reserveCredits(workspace,meter.estimateReservation("OPENAI",model,32000,1000));
        var started=OffsetDateTime.now();boolean reconciled=false;
        try {
            var response=operation.get();var tokens=response.getMetadata().getUsage();
            Integer input=tokens==null?32000:tokens.getPromptTokens(),output=tokens==null?1000:tokens.getCompletionTokens();
            var request=new AiTaskRequest(AiTaskType.REPORT_RESEARCH_ASSISTANCE,user.getId(),workspace,project.getId(),"Image analysis","Visible image observations",null,null,String.class,false);
            var result=AiTaskResult.success(UUID.randomUUID(),request.taskType(),AiProviderType.OPENAI,model,"Image analysis",input,output,input+output,0,java.time.Duration.between(started,OffsetDateTime.now()).toMillis(),null,started,OffsetDateTime.now(),List.of());
            var recorded=usage.recordRequest(user,request,result);
            credits.reconcileReservation(reservation,meter.calculateCredits("OPENAI",model,input,output),recorded.getId(),user);reconciled=true;
            return response;
        } finally {if(!reconciled)credits.releaseReservation(reservation);}
    }
}
