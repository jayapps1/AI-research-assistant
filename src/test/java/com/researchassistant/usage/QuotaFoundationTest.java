package com.researchassistant.usage;

import com.researchassistant.subscription.*;
import org.junit.jupiter.api.Test;
import java.time.OffsetDateTime;
import java.util.UUID;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class QuotaFoundationTest {
    @Test void overQuotaCapacityIsReportedWithoutResettingOrHidingRetainedUsage() {
        var entitlements=mock(EntitlementService.class); var usage=mock(UsageAggregationService.class); var id=UUID.randomUUID();
        when(entitlements.effectiveSubscription(id)).thenReturn(new WorkspaceSubscription());
        when(entitlements.getEntitlement(eq(id),any())).thenAnswer(call->new Entitlement(call.getArgument(1),true,2L,LimitUnit.NONE));
        when(usage.usage(eq(id),any(),isNull(),isNull(),isNull())).thenReturn(7L);
        var summary=new QuotaService(entitlements,usage).currentSummary(id);
        assertEquals(7,summary.storage().used()); assertEquals(2,summary.storage().limit());
        assertEquals(5,summary.storage().overQuotaAmount()); assertTrue(summary.storage().overQuota());
        assertFalse(summary.storage().growthAllowed()); assertEquals(0,summary.storage().remaining());
        assertEquals(QuotaScope.CAPACITY,summary.storage().scope());
    }
    @Test void capacitiesDoNotResetAndReportNoResetDate() {
        for (var feature : new PlanFeature[]{PlanFeature.DOCUMENT_COUNT, PlanFeature.STORAGE, PlanFeature.PROJECT_CREATION}) {
            var entitlements = mock(EntitlementService.class);
            var usage = mock(UsageAggregationService.class);
            var workspace = UUID.randomUUID();
            var subscription = new WorkspaceSubscription();
            subscription.setCurrentPeriodStart(OffsetDateTime.now());
            subscription.setCurrentPeriodEnd(OffsetDateTime.now().plusMonths(1));
            when(entitlements.requireFeature(workspace,feature)).thenReturn(new Entitlement(feature,true,5L,LimitUnit.NONE));
            when(entitlements.effectiveSubscription(workspace)).thenReturn(subscription);
            when(usage.usage(eq(workspace),eq(UsageMetricType.DOCUMENT_COUNT),isNull(),isNull(),isNull())).thenReturn(5L);
            var quotas = new QuotaService(entitlements,usage);
            for (int month=0;month<2;month++) {
                var error=assertThrows(QuotaExceededException.class,()->quotas.requireWithinQuota(workspace,feature,UsageMetricType.DOCUMENT_COUNT,1));
                assertEquals(QuotaScope.CAPACITY,error.scope()); assertNull(error.resetAt());
                assertEquals(1,error.requestedQuantity()); assertEquals(0,error.remaining());
                subscription.setCurrentPeriodEnd(subscription.getCurrentPeriodEnd().plusMonths(1));
            }
        }
    }
    @Test void storageBoundariesAndUnlimitedSources() {
        var entitlements=mock(EntitlementService.class); var usage=mock(UsageAggregationService.class);
        var id=UUID.randomUUID(); var subscription=new WorkspaceSubscription();
        when(entitlements.effectiveSubscription(id)).thenReturn(subscription);
        long gb=1024L*1024*1024, mb=1024L*1024;
        when(entitlements.requireFeature(id,PlanFeature.STORAGE)).thenReturn(new Entitlement(PlanFeature.STORAGE,true,2*gb,LimitUnit.BYTES));
        var quotas=new QuotaService(entitlements,usage);
        when(usage.usage(eq(id),eq(UsageMetricType.STORAGE_BYTES),isNull(),isNull(),isNull())).thenReturn(18*gb/10);
        assertDoesNotThrow(()->quotas.requireWithinQuota(id,PlanFeature.STORAGE,UsageMetricType.STORAGE_BYTES,100*mb));
        when(usage.usage(eq(id),eq(UsageMetricType.STORAGE_BYTES),isNull(),isNull(),isNull())).thenReturn(19*gb/10);
        assertThrows(QuotaExceededException.class,()->quotas.requireWithinQuota(id,PlanFeature.STORAGE,UsageMetricType.STORAGE_BYTES,200*mb));
        when(usage.usage(eq(id),eq(UsageMetricType.STORAGE_BYTES),isNull(),isNull(),isNull())).thenReturn(gb);
        assertDoesNotThrow(()->quotas.requireWithinQuota(id,PlanFeature.STORAGE,UsageMetricType.STORAGE_BYTES,gb));
        assertThrows(QuotaExceededException.class,()->quotas.requireWithinQuota(id,PlanFeature.STORAGE,UsageMetricType.STORAGE_BYTES,gb+1));
        when(entitlements.requireFeature(id,PlanFeature.DOCUMENT_COUNT)).thenReturn(new Entitlement(PlanFeature.DOCUMENT_COUNT,true,null,LimitUnit.DOCUMENTS));
        assertDoesNotThrow(()->quotas.requireWithinQuota(id,PlanFeature.DOCUMENT_COUNT,UsageMetricType.DOCUMENT_COUNT,100000));
    }
    @Test void unlimitedUsageSummaryKeepsNullLimits() {
        var entitlements=mock(EntitlementService.class);var usage=mock(UsageAggregationService.class);var id=UUID.randomUUID();
        when(entitlements.effectiveSubscription(id)).thenReturn(new WorkspaceSubscription());
        when(entitlements.getEntitlement(eq(id),any())).thenAnswer(call->new Entitlement(call.getArgument(1),true,null,LimitUnit.NONE));
        var summary=new QuotaService(entitlements,usage).currentSummary(id);
        assertNull(summary.sources().limit());assertNull(summary.sources().remaining());assertNull(summary.aiRequests().limit());
    }

}
