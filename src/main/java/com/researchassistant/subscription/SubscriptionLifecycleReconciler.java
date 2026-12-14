package com.researchassistant.subscription;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Component
public class SubscriptionLifecycleReconciler {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(SubscriptionLifecycleReconciler.class);
    private final WorkspaceSubscriptionRepository subscriptions;
    private final SubscriptionChangeService changes;
    private final ObjectProvider<SubscriptionLifecycleReconciler> self;
    public SubscriptionLifecycleReconciler(WorkspaceSubscriptionRepository subscriptions, SubscriptionChangeService changes,
            ObjectProvider<SubscriptionLifecycleReconciler> self) {
        this.subscriptions=subscriptions; this.changes=changes; this.self=self;
    }
    @Scheduled(fixedDelayString="${app.subscription.lifecycle-delay-ms:60000}")
    public void reconcileDue() {
        for(UUID workspace:subscriptions.findDueWorkspaceIds(changes.now(),PageRequest.of(0,200))) {
            try { self.getObject().reconcileWorkspace(workspace); }
            catch(RuntimeException ex) { log.error("Subscription reconciliation failed for workspace {} ({})",workspace,ex.getClass().getSimpleName()); }
        }
    }
    @Transactional(propagation=Propagation.REQUIRES_NEW)
    public void reconcileWorkspace(UUID workspaceId) { changes.reconcile(workspaceId); }
}
