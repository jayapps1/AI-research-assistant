package com.researchassistant.subscription;

import com.researchassistant.audit.*;
import com.researchassistant.billing.*;
import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.identity.entity.User;
import com.researchassistant.workspace.entity.Workspace;
import com.researchassistant.workspace.repository.WorkspaceRepository;
import jakarta.persistence.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

/** All lifecycle mutations serialize on the workspace row, including payment settlement. */
@Service
@Transactional
public class SubscriptionChangeService {
    private final WorkspaceRepository workspaces;
    private final SubscriptionPlanRepository plans;
    private final WorkspaceSubscriptionRepository subscriptions;
    private final WorkspaceSubscriptionHistoryRepository histories;
    private final AuditEventService audit;
    private final SubscriptionPeriodService periods;
    private final SubscriptionScheduledChangeRepository changes;
    private final PaymentAttemptRepository attempts;
    private final ComplimentaryAccessGrantRepository grants;
    private final ObjectProvider<FreeSubscriptionProvisioningService> free;
    private final Clock clock;
    @PersistenceContext private EntityManager em;
    @org.springframework.beans.factory.annotation.Autowired private ObjectProvider<SubscriptionRenewalReminderService> reminders;
    @org.springframework.beans.factory.annotation.Autowired private PaymentProperties paymentProperties;
    @org.springframework.beans.factory.annotation.Autowired private SubscriptionPlanPriceRepository planPrices;
    @org.springframework.beans.factory.annotation.Autowired private BillingPriceCalculator priceCalculator;

    public SubscriptionChangeService(WorkspaceRepository workspaces, SubscriptionPlanRepository plans,
            WorkspaceSubscriptionRepository subscriptions, WorkspaceSubscriptionHistoryRepository histories,
            AuditEventService audit, SubscriptionPeriodService periods, SubscriptionScheduledChangeRepository changes,
            PaymentAttemptRepository attempts, ComplimentaryAccessGrantRepository grants,
            ObjectProvider<FreeSubscriptionProvisioningService> free, @Qualifier("systemClock") Clock clock) {
        this.workspaces=workspaces; this.plans=plans; this.subscriptions=subscriptions; this.histories=histories;
        this.audit=audit; this.periods=periods; this.changes=changes; this.attempts=attempts;
        this.grants=grants; this.free=free; this.clock=clock;
    }

    public OffsetDateTime now() { return OffsetDateTime.now(clock); }

    public Workspace lockWorkspace(UUID id) {
        Workspace ws=em.find(Workspace.class,id,LockModeType.PESSIMISTIC_WRITE);
        if(ws==null) throw new ResourceNotFoundException("Workspace not found.");
        return ws;
    }

    private List<WorkspaceSubscription> currentRows(UUID workspaceId) {
        List<WorkspaceSubscription> rows=subscriptions.findActiveSubscriptions(workspaceId);
        rows.forEach(em::refresh); // A caller may have loaded state before waiting for the workspace lock.
        return rows;
    }

    public WorkspaceSubscription activatePlan(UUID workspaceId,String code,BillingInterval interval,
            String reference,UUID actor,String reason) {
        return activatePlan(workspaceId,code,interval,reference,actor,reason,
                reference==null ? SubscriptionAccessSource.FREE_DEFAULT : SubscriptionAccessSource.PAID);
    }

    @CacheEvict(cacheNames="subscription:workspace-entitlements",allEntries=true)
    public WorkspaceSubscription activatePlan(UUID workspaceId,String code,BillingInterval interval,
            String reference,UUID actor,String reason,SubscriptionAccessSource source) {
        Workspace ws=lockWorkspace(workspaceId);
        SubscriptionPlan plan=plan(code);
        OffsetDateTime time=now();
        List<WorkspaceSubscription> rows=currentRows(workspaceId);
        WorkspaceSubscription previous=rows.stream().filter(s->s.getBillingInterval()!=BillingInterval.NONE).findFirst().orElse(null);
        String previousCode=previous==null ? "FREE" : previous.getPlan().getCode();
        WorkspaceSubscription same=rows.stream().filter(s->s.getStatus()!=WorkspaceSubscriptionStatus.SUSPENDED)
                .filter(s->s.getPlan().getId().equals(plan.getId()) && s.getBillingInterval()==interval)
                .filter(s->s.getCurrentPeriodEnd().isAfter(time) ||
                    (s.getStatus()==WorkspaceSubscriptionStatus.PAST_DUE && s.getGracePeriodEndsAt()!=null && s.getGracePeriodEndsAt().isAfter(time)))
                .findFirst().orElse(null);
        if(same!=null && interval!=BillingInterval.NONE) {
            boolean grace=same.getStatus()==WorkspaceSubscriptionStatus.PAST_DUE;
            OffsetDateTime oldEnd=same.getCurrentPeriodEnd();
            var period=periods.calculateRenewalPeriod(oldEnd,time,interval);
            if(!period.isEarlyRenewal()) same.setCurrentPeriodStart(period.periodStart());
            same.setCurrentPeriodEnd(period.periodEnd());
            same.setStatus(WorkspaceSubscriptionStatus.ACTIVE);
            same.setAutoRenew(false); same.setRenewalMode(RenewalMode.MANUAL);
            same.setCancelAt(null); same.setCancelledAt(null); same.setGracePeriodEndsAt(null);
            same.setExternalSubscriptionReference(reference); same.setAccessSource(source);
            resolvePending(workspaceId,plan,interval,time,actor);
            event(same, grace?SubscriptionLifecycleEvent.GRACE_RECOVERED:SubscriptionLifecycleEvent.PLAN_RENEWED,
                    period.periodStart(),reference,previousCode,actor);
            return subscriptions.saveAndFlush(same);
        }
        for(WorkspaceSubscription old:rows) {
            boolean ended=!old.getCurrentPeriodEnd().isAfter(time) && old.getBillingInterval()!=BillingInterval.NONE;
            old.setStatus(ended && old.getCancelAt()==null ? WorkspaceSubscriptionStatus.EXPIRED:WorkspaceSubscriptionStatus.CANCELLED);
            old.setAutoRenew(false); old.setGracePeriodEndsAt(null);
            if(!ended) { old.setCancelAt(time); old.setCancelledAt(time); }
            if(ended) event(old, old.getCancelAt()!=null?SubscriptionLifecycleEvent.CANCELLED:SubscriptionLifecycleEvent.EXPIRED,time,null,null,actor);
        }
        subscriptions.flush();
        WorkspaceSubscription next=new WorkspaceSubscription();
        next.setWorkspace(ws); next.setPlan(plan); next.setStatus(WorkspaceSubscriptionStatus.ACTIVE);
        next.setBillingInterval(interval); next.setStartsAt(time); next.setCurrentPeriodStart(time);
        next.setCurrentPeriodEnd(periods.calculatePeriodEnd(time,interval));
        next.setAutoRenew(false); next.setRenewalMode(RenewalMode.MANUAL);
        next.setAccessSource(source==null?SubscriptionAccessSource.FREE_DEFAULT:source);
        next.setExternalSubscriptionReference(reference);
        next=subscriptions.saveAndFlush(next);
        resolvePending(workspaceId,plan,interval,time,actor);
        boolean upgrade=previous!=null && previous.getCurrentPeriodEnd().isAfter(time)
                && plan.getTierRank()!=null && previous.getPlan().getTierRank()!=null
                && plan.getTierRank()>previous.getPlan().getTierRank();
        event(next,upgrade?SubscriptionLifecycleEvent.UPGRADE:SubscriptionLifecycleEvent.PLAN_ACTIVATED,time,reference,previousCode,actor);
        return next;
    }

    /** Invoked before checkout creation. Paid next-period changes cannot be purchased early in this release. */
    public WorkspaceSubscription validateCheckout(UUID workspaceId,SubscriptionPlan target,BillingInterval interval,UUID actor) {
        lockWorkspace(workspaceId);
        reconcile(workspaceId);
        if(target.getTierRank()==null || target.getTierRank()==0 || interval==BillingInterval.NONE)
            throw new IllegalArgumentException("Use scheduled changes for Basic; custom plans require administrator configuration.");
        WorkspaceSubscription current=free.getObject().ensureFreeSubscription(workspaceId);
        if(current.getBillingInterval()!=BillingInterval.NONE && current.getCurrentPeriodEnd().isAfter(now())) {
            Integer rank=current.getPlan().getTierRank();
            if(rank==null) throw new IllegalArgumentException("Custom subscriptions require administrator configuration.");
            if(target.getTierRank()<rank || (target.getId().equals(current.getPlan().getId()) && interval!=current.getBillingInterval()))
                throw new IllegalArgumentException("Schedule this change for period end. Payment is required after the current paid period ends.");
            if(target.getTierRank()>rank) event(current,SubscriptionLifecycleEvent.UPGRADE_REQUESTED,now(),null,target.getCode(),actor);
        }
        return current;
    }

    /** Protect against delayed success from an obsolete checkout replacing a newer paid plan. */
    public boolean canSettle(BillingPaymentIntent intent) {
        lockWorkspace(intent.getWorkspace().getId());
        WorkspaceSubscription current=currentRows(intent.getWorkspace().getId()).stream()
                .filter(s->s.getBillingInterval()!=BillingInterval.NONE && s.getCurrentPeriodEnd().isAfter(now())).findFirst().orElse(null);
        if(current==null) return true;
        if(current.getPlan().getTierRank()==null || intent.getPlan().getTierRank()==null) return false;
        return intent.getPlan().getTierRank()>current.getPlan().getTierRank()
                || ((intent.getSubscriptionId()==null || current.getId().equals(intent.getSubscriptionId())) && current.getPlan().getId().equals(intent.getPlan().getId())
                    && current.getBillingInterval()==intent.getBillingInterval());
    }

    @CacheEvict(cacheNames="subscription:workspace-entitlements",allEntries=true)
    public WorkspaceSubscription cancel(UUID workspaceId,UUID actor) {
        lockWorkspace(workspaceId); reconcile(workspaceId);
        WorkspaceSubscription sub=requirePaid(workspaceId);
        if(sub.getCancelAt()!=null) return sub;
        cancelPending(workspaceId,actor);
        sub.setAutoRenew(false); sub.setCancelAt(sub.getCurrentPeriodEnd()); sub.setCancelledAt(now());
        event(sub,SubscriptionLifecycleEvent.CANCELLATION_SCHEDULED,now(),null,null,actor);
        return sub;
    }

    @CacheEvict(cacheNames="subscription:workspace-entitlements",allEntries=true)
    public WorkspaceSubscription undoCancellation(UUID workspaceId,UUID actor) {
        lockWorkspace(workspaceId); reconcile(workspaceId);
        WorkspaceSubscription sub=requirePaid(workspaceId);
        if(sub.getCancelAt()==null) return sub;
        sub.setCancelAt(null); sub.setCancelledAt(null); sub.setAutoRenew(false);
        event(sub,SubscriptionLifecycleEvent.CANCELLATION_REVOKED,now(),null,null,actor);
        return sub;
    }

    public SubscriptionScheduledChange schedule(UUID workspaceId,String code,BillingInterval interval,User actor) {
        lockWorkspace(workspaceId); reconcile(workspaceId);
        WorkspaceSubscription sub=requirePaid(workspaceId);
        SubscriptionPlan target=plan(code);
        if(!target.isPubliclyAvailable() || target.getStatus()!=SubscriptionPlanStatus.ACTIVE || target.getTierRank()==null || sub.getPlan().getTierRank()==null)
            throw new IllegalArgumentException("This plan is not available for self-service changes.");
        if(target.getTierRank()==0) interval=BillingInterval.NONE;
        else if(interval==null || interval==BillingInterval.NONE) throw new IllegalArgumentException("Paid plans require a monthly or annual interval.");
        if(target.getTierRank()>sub.getPlan().getTierRank()) throw new IllegalArgumentException("Upgrades require verified payment and activate immediately.");
        boolean same=target.getId().equals(sub.getPlan().getId());
        if(same && interval==sub.getBillingInterval()) throw new IllegalArgumentException("The subscription already uses this plan and interval.");
        var pending=changes.findPending(workspaceId);
        if(pending.isPresent()) {
            var c=pending.get();
            if(c.getTargetPlan().getId().equals(target.getId()) && c.getTargetBillingInterval()==interval) return c;
            throw new IllegalStateException("Cancel the existing scheduled change before requesting another.");
        }
        if(sub.getCancelAt()!=null) undoCancellation(workspaceId,actor.getId());
        SubscriptionScheduledChange c=new SubscriptionScheduledChange();
        c.setWorkspace(sub.getWorkspace()); c.setSubscription(sub); c.setTargetPlan(target); c.setTargetBillingInterval(interval);
        c.setChangeType(same?SubscriptionScheduledChange.Type.INTERVAL_CHANGE:SubscriptionScheduledChange.Type.DOWNGRADE);
        c.setRequestedAt(now()); c.setEffectiveAt(sub.getCurrentPeriodEnd()); c.setRequestedBy(actor); c.setReason(c.getChangeType().name());
        c=changes.saveAndFlush(c);
        event(sub,same?SubscriptionLifecycleEvent.INTERVAL_CHANGE_SCHEDULED:SubscriptionLifecycleEvent.DOWNGRADE_SCHEDULED,now(),null,target.getCode(),actor.getId());
        return c;
    }

    public void cancelPending(UUID workspaceId,UUID actor) {
        lockWorkspace(workspaceId);
        changes.findPending(workspaceId).ifPresent(c->{
            c.setStatus(SubscriptionScheduledChange.Status.CANCELLED); c.setCancelledAt(now());
            event(c.getSubscription(),SubscriptionLifecycleEvent.DOWNGRADE_CANCELLED,now(),null,c.getTargetPlan().getCode(),actor);
            changes.flush();
        });
    }

    private void resolvePending(UUID workspaceId,SubscriptionPlan plan,BillingInterval interval,OffsetDateTime time,UUID actor) {
        changes.findPending(workspaceId).ifPresent(c->{
            if(!c.getEffectiveAt().isAfter(time) && c.getTargetPlan().getId().equals(plan.getId()) && c.getTargetBillingInterval()==interval) {
                c.setStatus(SubscriptionScheduledChange.Status.APPLIED); c.setAppliedAt(time);
                event(c.getSubscription(),c.getChangeType()==SubscriptionScheduledChange.Type.DOWNGRADE?SubscriptionLifecycleEvent.DOWNGRADE_APPLIED:SubscriptionLifecycleEvent.INTERVAL_CHANGE_APPLIED,time,null,plan.getCode(),actor);
            } else {
                c.setStatus(SubscriptionScheduledChange.Status.CANCELLED); c.setCancelledAt(time);
                event(c.getSubscription(),SubscriptionLifecycleEvent.DOWNGRADE_CANCELLED,time,null,c.getTargetPlan().getCode(),actor);
            }
            changes.flush();
        });
    }

    @CacheEvict(cacheNames="subscription:workspace-entitlements",allEntries=true)
    public void reconcile(UUID workspaceId) {
        lockWorkspace(workspaceId);
        OffsetDateTime time=now();
        boolean ended=false;
        for(WorkspaceSubscription sub:currentRows(workspaceId)) {
            if(sub.getBillingInterval()==BillingInterval.NONE || sub.getStatus()==WorkspaceSubscriptionStatus.SUSPENDED || sub.getCurrentPeriodEnd().isAfter(time)) continue;
            var pending=changes.findPending(workspaceId).filter(c->c.getSubscription().getId().equals(sub.getId()));
            boolean cancelled=sub.getCancelAt()!=null && !sub.getCancelAt().isAfter(time);
            boolean graceEligible=!cancelled && pending.isEmpty() && qualifyingPendingPayment(sub);
            OffsetDateTime deadline=sub.getCurrentPeriodEnd().plusHours(48);
            if(graceEligible && time.isBefore(deadline)) {
                if(sub.getStatus()!=WorkspaceSubscriptionStatus.PAST_DUE) {
                    sub.setStatus(WorkspaceSubscriptionStatus.PAST_DUE); sub.setGracePeriodEndsAt(deadline);
                    event(sub,SubscriptionLifecycleEvent.PAST_DUE_ENTERED,time,null,null,null);
                }
                continue;
            }
            boolean grace=sub.getStatus()==WorkspaceSubscriptionStatus.PAST_DUE;
            sub.setStatus(cancelled?WorkspaceSubscriptionStatus.CANCELLED:WorkspaceSubscriptionStatus.EXPIRED);
            // Retain a stable grace deadline for history; the terminal status removes access.
            sub.setAutoRenew(false);
            event(sub,cancelled?SubscriptionLifecycleEvent.CANCELLED:SubscriptionLifecycleEvent.EXPIRED,time,null,null,null);
            if(grace) event(sub,SubscriptionLifecycleEvent.GRACE_EXPIRED,time,null,null,null);
            pending.ifPresent(c->{
                if(c.getTargetBillingInterval()==BillingInterval.NONE) {
                    c.setStatus(SubscriptionScheduledChange.Status.APPLIED); c.setAppliedAt(time);
                    event(sub,SubscriptionLifecycleEvent.DOWNGRADE_APPLIED,time,null,"FREE",null);
                } else c.setStatus(SubscriptionScheduledChange.Status.PAYMENT_REQUIRED);
            });
            reminders.getObject().sendEnded(sub);
            ended=true;
        }
        subscriptions.flush(); changes.flush();
        if(ended && grants.findActiveWorkspacePlanGrants(workspaceId,time).isEmpty()) {
            WorkspaceSubscription basic=free.getObject().ensureFreeSubscription(workspaceId);
            if(basic.getBillingInterval()==BillingInterval.NONE) event(basic,SubscriptionLifecycleEvent.BASIC_FALLBACK,time,null,null,null);
        }
    }

    private boolean qualifyingPendingPayment(WorkspaceSubscription sub) {
        return attempts.findGraceCandidates(sub.getId(),sub.getCurrentPeriodEnd()).stream().anyMatch(a->{
            var i=a.getPaymentIntent();
            return i.getWorkspace().getId().equals(sub.getWorkspace().getId()) && i.getPlan()!=null
                && i.getPlan().getId().equals(sub.getPlan().getId()) && i.getBillingInterval()==sub.getBillingInterval()
                && i.getExpectedAmount().signum()>0 && a.getExpectedAmount().compareTo(i.getExpectedAmount())==0
                && a.getCurrency().equalsIgnoreCase(i.getCurrency()) && i.getTotalAmount()!=null
                && i.getTotalAmount().compareTo(i.getExpectedAmount())==0;
        });
    }

    public Map<String,Object> lifecycleStatus(UUID workspaceId) {
        lockWorkspace(workspaceId); reconcile(workspaceId);
        WorkspaceSubscription sub=free.getObject().ensureFreeSubscription(workspaceId);
        var validGrants=grants.findActiveWorkspacePlanGrants(workspaceId,now());
        SubscriptionPlan effective=validGrants.isEmpty()?sub.getPlan():validGrants.getFirst().getPlan();
        boolean paid=sub.getAccessSource()==SubscriptionAccessSource.PAID && sub.getBillingInterval()!=BillingInterval.NONE;
        boolean active=paid && sub.getStatus()==WorkspaceSubscriptionStatus.ACTIVE && sub.getCurrentPeriodEnd().isAfter(now());
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("id",sub.getId()); result.put("subscriptionId",sub.getId());
        result.put("planCode",effective.getCode()); result.put("planName",effective.getName());
        result.put("effectivePlanCode",effective.getCode()); result.put("effectivePlanName",effective.getName());
        result.put("paidPlanCode",paid?sub.getPlan().getCode():null);
        // A yearly subscription must use its configured yearly price, never the plan's
        // legacy monthly price. This is a current quote, not a claim about historical payment.
        var configuredPrice=planPrices.findByPlanIdAndBillingIntervalAndActiveTrue(effective.getId(),sub.getBillingInterval());
        java.math.BigDecimal basePrice=configuredPrice.map(SubscriptionPlanPrice::getPrice)
                .orElse(sub.getBillingInterval()==BillingInterval.YEARLY?null:effective.getPrice());
        String currency=configuredPrice.map(SubscriptionPlanPrice::getCurrency).orElse(effective.getCurrency());
        result.put("price",basePrice==null?null:priceCalculator.calculate(effective.getCode(),sub.getBillingInterval(),basePrice,currency).totalAmount());
        result.put("currency",currency);
        result.put("status",sub.getStatus()); result.put("billingInterval",sub.getBillingInterval());
        result.put("renewalMode",RenewalMode.MANUAL); result.put("autoRenew",false);
        result.put("periodStart",sub.getCurrentPeriodStart()); result.put("periodEnd",sub.getCurrentPeriodEnd());
        result.put("currentPeriodStart",sub.getCurrentPeriodStart()); result.put("currentPeriodEnd",sub.getCurrentPeriodEnd());
        result.put("cancelAt",sub.getCancelAt()); result.put("cancellationScheduled",sub.getCancelAt()!=null);
        result.put("gracePeriodEndsAt",sub.getGracePeriodEndsAt());
        result.put("accessSource",validGrants.isEmpty()?sub.getAccessSource().name():validGrants.getFirst().getType().name());
        result.put("accessType",result.get("accessSource")); result.put("isComplimentary",!validGrants.isEmpty() || sub.getAccessSource()==SubscriptionAccessSource.COMPLIMENTARY);
        // Grant dates describe effective access, while period dates still describe the underlying
        // subscription. Keeping both prevents a sponsored plan from being presented as a payment.
        result.put("accessStartsAt",validGrants.isEmpty()?sub.getCurrentPeriodStart():validGrants.getFirst().getStartsAt());
        result.put("accessExpiresAt",validGrants.isEmpty()?sub.getCurrentPeriodEnd():validGrants.getFirst().getExpiresAt());
        result.put("paidPlanName",paid?sub.getPlan().getName():null);
        result.put("renewalReminderDue",paid && !sub.getCurrentPeriodEnd().isAfter(now().plusDays(7)));
        result.put("isPaid",paid); result.put("canRenew",paid);
        result.put("canCancel",active && sub.getCancelAt()==null); result.put("canUndoCancellation",active && sub.getCancelAt()!=null);
        result.put("scheduledChange",pendingResponse(workspaceId));
        List<Map<String,Object>> options=new ArrayList<>();
        Integer rank=sub.getPlan().getTierRank();
        if(rank!=null) for(SubscriptionPlan target:plans.findAll()) {
            if(!target.isPubliclyAvailable() || target.getStatus()!=SubscriptionPlanStatus.ACTIVE || target.getTierRank()==null) continue;
            for(BillingInterval interval:target.getTierRank()==0?List.of(BillingInterval.NONE):List.of(BillingInterval.MONTHLY,BillingInterval.YEARLY)) {
                String action;
                if(target.getTierRank()==0 && !active) continue;
                if(active && (target.getTierRank()<rank || (target.getId().equals(sub.getPlan().getId()) && interval!=sub.getBillingInterval()))) action="SCHEDULE";
                else if(paid && target.getId().equals(sub.getPlan().getId()) && interval==sub.getBillingInterval()) action="RENEW";
                else action="UPGRADE";
                options.add(Map.of("planCode",target.getCode(),"billingInterval",interval,"action",action));
            }
        }
        result.put("planActions",options);
        result.put("canUpgrade",options.stream().anyMatch(o->o.get("action").equals("UPGRADE")));
        result.put("canDowngrade",active && options.stream().anyMatch(o->o.get("action").equals("SCHEDULE")));
        result.put("paymentEnvironment",paymentProperties.mode().name());
        return result;
    }

    public Map<String,Object> pendingResponse(UUID workspaceId) {
        return changes.findPending(workspaceId).map(c->{
            Map<String,Object> result=new LinkedHashMap<>();
            result.put("id",c.getId()); result.put("changeType",c.getChangeType());
            result.put("targetPlanCode",c.getTargetPlan().getCode()); result.put("targetPlanName",c.getTargetPlan().getName());
            result.put("targetBillingInterval",c.getTargetBillingInterval()); result.put("requestedAt",c.getRequestedAt());
            result.put("effectiveAt",c.getEffectiveAt()); result.put("status",c.getStatus());
            result.put("paymentRequired",c.getTargetBillingInterval()!=BillingInterval.NONE); result.put("paymentSatisfied",false);
            return result;
        }).orElse(null);
    }

    private WorkspaceSubscription requirePaid(UUID workspaceId) {
        return subscriptions.findCurrentEffective(workspaceId,now())
            .filter(s->s.getBillingInterval()!=BillingInterval.NONE && s.getStatus()==WorkspaceSubscriptionStatus.ACTIVE && s.getCurrentPeriodEnd().isAfter(now()))
            .orElseThrow(()->new IllegalStateException("No active paid period is available for this operation."));
    }

    private SubscriptionPlan plan(String code) {
        return plans.findByCodeIgnoreCase(code).orElseThrow(()->new ResourceNotFoundException("Subscription plan not found."));
    }

    private void event(WorkspaceSubscription sub,SubscriptionLifecycleEvent type,OffsetDateTime effective,
            String reference,String previousCode,UUID actor) {
        WorkspaceSubscriptionHistory h=new WorkspaceSubscriptionHistory();
        h.setWorkspace(sub.getWorkspace()); h.setSubscription(sub); h.setPlan(sub.getPlan());
        h.setEffectiveFrom(effective); h.setEffectiveTo(sub.getCurrentPeriodEnd()); h.setReason(type.name());
        h.setPaymentReference(reference); h.setPreviousPlanCode(previousCode); histories.save(h);
        audit.record(actor,actor==null?"SYSTEM":"USER",sub.getWorkspace(),null,AuditEventType.SUBSCRIPTION_CHANGED,
            "WorkspaceSubscription",sub.getId(),"{\"action\":\""+type.name()+"\"}");
    }
}
