package com.researchassistant.subscription;

import com.researchassistant.notification.*;
import com.researchassistant.workspace.repository.WorkspaceMembershipRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.OffsetDateTime;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class SubscriptionRenewalReminderServiceTest {
    @Test void remindersDelegateExpiryToSharedReconcilerAndUseBoundedCandidates() {
        var subscriptions=mock(WorkspaceSubscriptionRepository.class);
        var reminders=mock(SubscriptionRenewalReminderRepository.class);
        var notifications=mock(NotificationService.class);
        var lifecycle=mock(SubscriptionChangeService.class);
        var reconciler=mock(SubscriptionLifecycleReconciler.class);
        @SuppressWarnings("unchecked") ObjectProvider<SubscriptionRenewalReminderService> self=mock(ObjectProvider.class);
        var proxied=mock(SubscriptionRenewalReminderService.class);
        var now=OffsetDateTime.parse("2026-12-13T12:00:00Z");
        when(lifecycle.now()).thenReturn(now); when(self.getObject()).thenReturn(proxied);
        UUID id=UUID.randomUUID(); when(subscriptions.findReminderCandidates(now,now.plusDays(8))).thenReturn(List.of(id));
        var service=new SubscriptionRenewalReminderService(subscriptions,reminders,notifications,new SubscriptionProperties(true,List.of(7,3,1,0),null),mock(WorkspaceMembershipRepository.class),lifecycle,mock(SubscriptionScheduledChangeRepository.class),reconciler,self);
        service.processRenewalRemindersAndExpirations();
        verify(reconciler).reconcileDue(); verify(proxied).sendUpcoming(id); verify(subscriptions,never()).findAll();
    }
    @Test void disablingRemindersDoesNotDisableExpiryReconciliation() {
        var subscriptions=mock(WorkspaceSubscriptionRepository.class); var reconciler=mock(SubscriptionLifecycleReconciler.class);
        var service=new SubscriptionRenewalReminderService(subscriptions,mock(SubscriptionRenewalReminderRepository.class),mock(NotificationService.class),new SubscriptionProperties(false,null,null),mock(WorkspaceMembershipRepository.class),mock(SubscriptionChangeService.class),mock(SubscriptionScheduledChangeRepository.class),reconciler,null);
        service.processRenewalRemindersAndExpirations(); verify(reconciler).reconcileDue(); verifyNoInteractions(subscriptions);
    }
    @Test void basicNeverReceivesRenewalReminder() {
        var subscriptions=mock(WorkspaceSubscriptionRepository.class); var notifications=mock(NotificationService.class); var lifecycle=mock(SubscriptionChangeService.class);
        var service=new SubscriptionRenewalReminderService(subscriptions,mock(SubscriptionRenewalReminderRepository.class),notifications,new SubscriptionProperties(true,null,null),mock(WorkspaceMembershipRepository.class),lifecycle,mock(SubscriptionScheduledChangeRepository.class),mock(SubscriptionLifecycleReconciler.class),null);
        ReflectionTestUtils.setField(service,"em",mock(EntityManager.class));
        var sub=new WorkspaceSubscription(); sub.setId(UUID.randomUUID()); var workspace=new com.researchassistant.workspace.entity.Workspace(); workspace.setId(UUID.randomUUID()); sub.setWorkspace(workspace);
        when(subscriptions.findById(sub.getId())).thenReturn(Optional.of(sub));
        service.sendUpcoming(sub.getId()); verifyNoInteractions(notifications);
    }
}
