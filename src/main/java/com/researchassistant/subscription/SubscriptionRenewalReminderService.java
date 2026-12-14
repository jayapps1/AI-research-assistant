package com.researchassistant.subscription;

import com.researchassistant.notification.*;
import com.researchassistant.workspace.entity.*;
import com.researchassistant.workspace.repository.WorkspaceMembershipRepository;
import jakarta.persistence.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class SubscriptionRenewalReminderService {
    private final WorkspaceSubscriptionRepository subscriptions;
    private final SubscriptionRenewalReminderRepository reminders;
    private final NotificationService notifications;
    private final SubscriptionProperties properties;
    private final WorkspaceMembershipRepository members;
    private final SubscriptionChangeService lifecycle;
    private final SubscriptionScheduledChangeRepository changes;
    private final SubscriptionLifecycleReconciler reconciler;
    private final ObjectProvider<SubscriptionRenewalReminderService> self;
    @PersistenceContext private EntityManager em;
    public SubscriptionRenewalReminderService(WorkspaceSubscriptionRepository subscriptions,
            SubscriptionRenewalReminderRepository reminders,NotificationService notifications,SubscriptionProperties properties,
            WorkspaceMembershipRepository members,SubscriptionChangeService lifecycle,SubscriptionScheduledChangeRepository changes,
            SubscriptionLifecycleReconciler reconciler,ObjectProvider<SubscriptionRenewalReminderService> self) {
        this.subscriptions=subscriptions; this.reminders=reminders; this.notifications=notifications;
        this.properties=properties; this.members=members; this.lifecycle=lifecycle; this.changes=changes;
        this.reconciler=reconciler; this.self=self;
    }
    public void processRenewalRemindersAndExpirations() {
        reconciler.reconcileDue();
        if(properties.enabled()) for(UUID id:subscriptions.findReminderCandidates(lifecycle.now(),lifecycle.now().plusDays(8)))
            self.getObject().sendUpcoming(id);
    }
    @Transactional
    public void sendUpcoming(UUID id) {
        WorkspaceSubscription sub=subscriptions.findById(id).orElseThrow();
        lifecycle.lockWorkspace(sub.getWorkspace().getId());
        em.flush();
        em.refresh(sub);
        if(sub.getStatus()!=WorkspaceSubscriptionStatus.ACTIVE || sub.getBillingInterval()==BillingInterval.NONE || !sub.getCurrentPeriodEnd().isAfter(lifecycle.now())) return;
        int days=(int)ChronoUnit.DAYS.between(lifecycle.now().toLocalDate(),sub.getCurrentPeriodEnd().toLocalDate());
        if(!properties.daysBefore().contains(days)) return;
        String type=switch(days) { case 7 -> "EXPIRING_7_DAYS"; case 3 -> "EXPIRING_3_DAYS"; case 1 -> "EXPIRING_1_DAY"; case 0 -> "EXPIRES_TODAY"; default -> null; };
        if(type==null) return;
        String date=sub.getCurrentPeriodEnd().format(DateTimeFormatter.ofPattern("d MMMM yyyy",Locale.ENGLISH));
        String message;
        var pending=changes.findPending(sub.getWorkspace().getId());
        if(pending.isPresent()) {
            var c=pending.get();
            message="Your "+sub.getPlan().getName()+" access ends on "+date+". Next plan: "+c.getTargetPlan().getName()+". "
                +(c.getTargetBillingInterval()==BillingInterval.NONE?"Basic requires no payment.":"Payment is required at period end to activate this plan. No payment has been collected for it.");
        } else if(sub.getCancelAt()!=null) message="Your "+sub.getPlan().getName()+" access ends on "+date+". Cancellation is scheduled. You will not be charged automatically.";
        else message="Your "+sub.getPlan().getName()+" plan expires "+(days==0?"today":days==1?"tomorrow":"in "+days+" days")+" ("+date+"). Renewal is manual. You will not be charged automatically.";
        send(sub,type,"Subscription renewal reminder",message,days<=1?NotificationPriority.HIGH:NotificationPriority.NORMAL);
    }
    @Transactional
    public void sendEnded(WorkspaceSubscription sub) {
        lifecycle.lockWorkspace(sub.getWorkspace().getId());
        send(sub,"PERIOD_ENDED","Subscription access ended","Your "+sub.getPlan().getName()+" paid period has ended. Existing research is preserved. Other valid access grants continue to apply; otherwise Basic limits apply. Renew manually to restore paid access.",NotificationPriority.HIGH);
    }
    private void send(WorkspaceSubscription sub,String type,String title,String message,NotificationPriority priority) {
        if(reminders.existsBySubscriptionIdAndReminderTypeAndCurrentPeriodEnd(sub.getId(),type,sub.getCurrentPeriodEnd())) return;
        var owner=members.findByWorkspaceIdAndRole(sub.getWorkspace().getId(),WorkspaceRole.OWNER).map(WorkspaceMembership::getUser).orElse(null);
        if(owner==null) return;
        Notification n=notifications.create(owner,sub.getWorkspace(),null,NotificationType.SUBSCRIPTION_EXPIRING,title,message,"/app/billing",priority);
        SubscriptionRenewalReminder record=new SubscriptionRenewalReminder();
        record.setSubscription(sub); record.setReminderType(type); record.setCurrentPeriodEnd(sub.getCurrentPeriodEnd());
        record.setScheduledFor(lifecycle.now()); record.setSentAt(lifecycle.now()); record.setNotificationId(n.getId());
        reminders.save(record);
    }
}
