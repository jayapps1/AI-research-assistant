package com.researchassistant.billing.aicredit.service;

import com.researchassistant.audit.AuditEventService;
import com.researchassistant.audit.AuditEventType;
import com.researchassistant.billing.aicredit.dto.AiCreditBalanceResponse;
import com.researchassistant.billing.aicredit.dto.AiCreditLedgerItemResponse;
import com.researchassistant.billing.aicredit.entity.*;
import com.researchassistant.billing.aicredit.exception.AiCreditsExhaustedException;
import com.researchassistant.billing.aicredit.repository.AiCreditLedgerEntryRepository;
import com.researchassistant.billing.aicredit.repository.AiCreditPackRepository;
import com.researchassistant.billing.aicredit.repository.AiCreditWalletRepository;
import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.identity.entity.User;
import com.researchassistant.subscription.*;
import com.researchassistant.usage.UsageLedgerEntry;
import com.researchassistant.usage.UsageLedgerEntryRepository;
import com.researchassistant.usage.UsageMetricType;
import com.researchassistant.workspace.entity.Workspace;
import com.researchassistant.workspace.repository.WorkspaceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@Transactional
public class AiCreditService {

    @org.springframework.beans.factory.annotation.Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @org.springframework.beans.factory.annotation.Autowired private com.fasterxml.jackson.databind.ObjectMapper json;
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.ai.usage.AiRequestRepository aiRequests;
    @org.springframework.beans.factory.annotation.Autowired private com.researchassistant.notification.NotificationService notifications;
    @org.springframework.beans.factory.annotation.Autowired @org.springframework.beans.factory.annotation.Qualifier("systemClock") private java.time.Clock clock=java.time.Clock.systemUTC();
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager em;
    private static final Logger log = LoggerFactory.getLogger(AiCreditService.class);
    private static final BigDecimal SCALE_FACTOR = new BigDecimal("10000");

    private final AiCreditWalletRepository walletRepository;
    private final AiCreditLedgerEntryRepository ledgerRepository;
    private final AiCreditPackRepository packRepository;
    private final WorkspaceRepository workspaceRepository;
    private final EntitlementService entitlementService;
    private final UsageLedgerEntryRepository usageLedgerRepository;
    private final AuditEventService auditEventService;

    public AiCreditService(
            AiCreditWalletRepository walletRepository,
            AiCreditLedgerEntryRepository ledgerRepository,
            AiCreditPackRepository packRepository,
            WorkspaceRepository workspaceRepository,
            EntitlementService entitlementService,
            UsageLedgerEntryRepository usageLedgerRepository,
            AuditEventService auditEventService
    ) {
        this.walletRepository = walletRepository;
        this.ledgerRepository = ledgerRepository;
        this.packRepository = packRepository;
        this.workspaceRepository = workspaceRepository;
        this.entitlementService = entitlementService;
        this.usageLedgerRepository = usageLedgerRepository;
        this.auditEventService = auditEventService;
    }

    public record Allocation(String kind,UUID lotId,BigDecimal amount,OffsetDateTime expiresAt) {}
    public record Window(OffsetDateTime start,OffsetDateTime end) {}
    private OffsetDateTime now(){return OffsetDateTime.now(clock);}
    private BigDecimal positive(BigDecimal value){return value==null?BigDecimal.ZERO:value.max(BigDecimal.ZERO);}
    private BigDecimal credits(BigDecimal value){return positive(value).setScale(4,RoundingMode.HALF_UP);}
    private BigDecimal scalar(String sql,Object...args){return positive(jdbc.queryForObject(sql,BigDecimal.class,args));}
    private java.util.List<Allocation> parse(String text){try{return json.readValue(text,new com.fasterxml.jackson.core.type.TypeReference<java.util.List<Allocation>>(){});}catch(Exception e){throw new IllegalStateException("Invalid persisted credit allocation",e);}}
    private OffsetDateTime timestamp(Object value){return value instanceof OffsetDateTime t?t:((java.sql.Timestamp)value).toInstant().atOffset(java.time.ZoneOffset.UTC);}
    private String encode(Object value){try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException("Cannot persist credit allocation",e);}}
    public static Window allowanceWindow(WorkspaceSubscription sub,OffsetDateTime time){
        if(sub.getBillingInterval()==BillingInterval.NONE){var start=time.withDayOfMonth(1).toLocalDate().atStartOfDay().atOffset(time.getOffset());return new Window(start,start.plusMonths(1));}
        var anchor=sub.getCurrentPeriodStart();var paidEnd=sub.getCurrentPeriodEnd();
        var effective=time.isBefore(paidEnd)?time:paidEnd.minusNanos(1000);
        long index=Math.max(0,java.time.temporal.ChronoUnit.MONTHS.between(java.time.YearMonth.from(anchor),java.time.YearMonth.from(effective)));
        var start=anchor.plusMonths(index);if(start.isAfter(effective)&&index>0)start=anchor.plusMonths(--index);
        var end=anchor.plusMonths(index+1);if(end.isAfter(paidEnd))end=paidEnd;
        return new Window(start,end);
    }
    private AiCreditBalanceResponse.IncludedAllowance allowance(UUID workspaceId){
        var sub=entitlementService.effectiveSubscription(workspaceId);var window=allowanceWindow(sub,now());
        var entitlement=entitlementService.getEntitlement(workspaceId,PlanFeature.AI_GENERATION_CREDITS_MONTHLY);
        long limit=entitlement.enabled()&&entitlement.limitValue()!=null?Math.max(0,entitlement.limitValue()):0;
        BigDecimal used=BigDecimal.valueOf(usageLedgerRepository.sumQuantity(workspaceId,UsageMetricType.AI_GENERATION_CREDIT,window.start(),window.end())).divide(SCALE_FACTOR,4,RoundingMode.HALF_UP);
        return new AiCreditBalanceResponse.IncludedAllowance(limit>0?"LIMITED":"DISABLED",limit,used,BigDecimal.valueOf(limit).subtract(used).max(BigDecimal.ZERO),window.start(),window.end());
    }
    private java.util.List<Allocation> held(UUID workspaceId){
        return jdbc.query("select allocations_json::text from ai_credit_holds where workspace_id=? and status='RESERVED'",(rs,n)->parse(rs.getString(1)),workspaceId).stream().flatMap(java.util.Collection::stream).toList();
    }
    private BigDecimal heldAmount(UUID ws,String kind,UUID lot,Window window){
        String sql="select coalesce(sum((a->>'amount')::numeric),0) from ai_credit_holds h cross join lateral jsonb_array_elements(h.allocations_json) a where h.workspace_id=? and h.status='RESERVED' and a->>'kind'=?";
        if(kind.equals("INCLUDED"))return scalar(sql+" and h.period_start=? and h.period_end=?",ws,kind,window.start(),window.end());
        if(lot!=null)return scalar(sql+" and a->>'lotId'=?",ws,kind,lot.toString());
        return scalar(sql,ws,kind);
    }
    private BigDecimal livePromo(UUID ws){return scalar("select coalesce(sum(remaining_amount),0) from ai_credit_lots where workspace_id=? and status='ACTIVE' and starts_at<=? and (expires_at is null or expires_at>?)",ws,now(),now());}
    @Transactional(readOnly=true)
    public AiCreditBalanceResponse getBalance(UUID workspaceId){
        var wallet=walletRepository.findByWorkspaceId(workspaceId).orElse(null);var included=allowance(workspaceId);
        var window=new Window(included.periodStart(),included.periodEnd());
        var inc=positive(included.remaining().subtract(heldAmount(workspaceId,"INCLUDED",null,window)));
        BigDecimal promo=livePromo(workspaceId);
        if(wallet!=null)promo=promo.add(positive(wallet.getPromotionalBalance().subtract(scalar("select coalesce(sum(remaining_amount),0) from ai_credit_lots where workspace_id=?",workspaceId))));
        for(var a:held(workspaceId))if(a.kind().equals("PROMOTIONAL")&&(a.expiresAt()==null||a.expiresAt().isAfter(now())))promo=promo.subtract(a.amount());
        BigDecimal purchased=wallet==null?BigDecimal.ZERO:positive(wallet.getPurchasedBalance()).subtract(heldAmount(workspaceId,"PURCHASED",null,window));
        return new AiCreditBalanceResponse(new AiCreditBalanceResponse.IncludedAllowance(included.limitMode(),included.limit(),included.used(),inc,included.periodStart(),included.periodEnd()),new AiCreditBalanceResponse.PromotionalBalance(positive(promo)),new AiCreditBalanceResponse.PurchasedBalance(positive(purchased)),inc.add(positive(promo)).add(positive(purchased)));
    }
    public AiCreditWallet getOrCreateWalletForUpdate(UUID workspaceId){
        if(em.find(Workspace.class,workspaceId,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)==null)throw new ResourceNotFoundException("Workspace not found.");
        var wallet=walletRepository.findByWorkspaceIdForUpdate(workspaceId).orElseGet(()->{var w=new AiCreditWallet();w.setWorkspace(workspaceRepository.findById(workspaceId).orElseThrow());return walletRepository.saveAndFlush(w);});
        em.refresh(wallet);
        BigDecimal accounted=scalar("select coalesce(sum(remaining_amount),0) from ai_credit_lots where workspace_id=?",workspaceId);
        BigDecimal legacy=positive(wallet.getPromotionalBalance()).subtract(accounted);
        if(legacy.signum()>0)jdbc.update("insert into ai_credit_lots(id,workspace_id,source_type,original_amount,remaining_amount,starts_at,status,created_at,idempotency_key) values(?,?,'LEGACY_PROMOTIONAL',?,?,?,'ACTIVE',?,?)",UUID.randomUUID(),workspaceId,legacy,legacy,now(),now(),"LEGACY_ADJUSTMENT:"+UUID.randomUUID());
        return wallet;
    }
    private java.util.List<Allocation> sources(UUID workspaceId,AiCreditWallet wallet){
        var included=allowance(workspaceId);var window=new Window(included.periodStart(),included.periodEnd());
        java.util.List<Allocation> sources=new java.util.ArrayList<>();
        var inc=positive(included.remaining().subtract(heldAmount(workspaceId,"INCLUDED",null,window)));if(inc.signum()>0)sources.add(new Allocation("INCLUDED",null,inc,window.end()));
        sources.addAll(jdbc.query("select id,remaining_amount,expires_at from ai_credit_lots where workspace_id=? and status='ACTIVE' and starts_at<=? and (expires_at is null or expires_at>?) and remaining_amount>0 order by expires_at nulls last,id",(rs,n)->new Allocation("PROMOTIONAL",rs.getObject(1,UUID.class),positive(rs.getBigDecimal(2).subtract(heldAmount(workspaceId,"PROMOTIONAL",rs.getObject(1,UUID.class),window))),rs.getObject(3,OffsetDateTime.class)),workspaceId,now(),now()));
        sources.sort(java.util.Comparator.comparing(Allocation::expiresAt,java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())).thenComparing(Allocation::kind));
        sources.add(new Allocation("PURCHASED",null,positive(wallet.getPurchasedBalance().subtract(heldAmount(workspaceId,"PURCHASED",null,window))),null));return sources;
    }
    private java.util.List<Allocation> allocate(java.util.List<Allocation> sources,BigDecimal amount){
        java.util.List<Allocation> result=new java.util.ArrayList<>();var remaining=amount;
        for(var source:sources){var part=remaining.min(source.amount());if(part.signum()>0){result.add(new Allocation(source.kind(),source.lotId(),part,source.expiresAt()));remaining=remaining.subtract(part);}if(remaining.signum()==0)break;}return result;
    }
    public AiCreditReservation reserveCredits(UUID workspaceId,BigDecimal estimate){
        var amount=credits(estimate);if(amount.signum()==0)return new AiCreditReservation(workspaceId,BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO);
        var wallet=getOrCreateWalletForUpdate(workspaceId);expireLots(wallet);
        var sources=sources(workspaceId,wallet);var total=sources.stream().map(Allocation::amount).reduce(BigDecimal.ZERO,BigDecimal::add);
        if(total.compareTo(amount)<0)throw new AiCreditsExhaustedException(workspaceId,allowance(workspaceId).remaining(),livePromo(workspaceId),wallet.getPurchasedBalance(),total,amount,!packRepository.findAllByActiveTrueOrderByDisplayOrderAscCreatedAtAsc().isEmpty());
        var allocations=allocate(sources,amount);var included=allocations.stream().filter(a->a.kind().equals("INCLUDED")).map(Allocation::amount).reduce(BigDecimal.ZERO,BigDecimal::add);
        var window=allowance(workspaceId);UUID id=UUID.randomUUID();
        jdbc.update("insert into ai_credit_holds(id,workspace_id,estimated_credits,period_start,period_end,allocations_json,status,created_at) values(?,?,?,?,?,cast(? as jsonb),'RESERVED',?)",id,workspaceId,amount,window.periodStart(),window.periodEnd(),encode(allocations),now());
        var reserved=amount.subtract(included);wallet.setReservedBalance(wallet.getReservedBalance().add(reserved));walletRepository.saveAndFlush(wallet);
        return new AiCreditReservation(workspaceId,amount,included,reserved,id);
    }
    public void releaseReservation(AiCreditReservation reservation){
        if(reservation==null||reservation.reservationId()==null)return;
        var wallet=getOrCreateWalletForUpdate(reservation.workspaceId());
        int changed=jdbc.update("update ai_credit_holds set status='RELEASED',completed_at=? where id=? and workspace_id=? and status='RESERVED'",now(),reservation.reservationId(),reservation.workspaceId());
        if(changed>0){wallet.setReservedBalance(positive(wallet.getReservedBalance().subtract(reservation.reservedFromWallet())));expireLots(wallet);walletRepository.saveAndFlush(wallet);}
    }
    public void reconcileReservation(AiCreditReservation reservation,BigDecimal actual,UUID requestId,User user){
        if(reservation==null)return;var ws=reservation.workspaceId();var wallet=getOrCreateWalletForUpdate(ws);var amount=credits(actual);
        if(requestId!=null&&(Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from ai_credit_ledger_entries where workspace_id=? and ai_request_id=? and type='CONSUMPTION')",Boolean.class,ws,requestId))||usageLedgerRepository.existsByIdempotencyKey("INCLUDED_CREDIT:"+requestId)||ledgerRepository.existsByWorkspaceIdAndIdempotencyKey(ws,"CONSUMPTION:PROMO:"+requestId)||ledgerRepository.existsByWorkspaceIdAndIdempotencyKey(ws,"CONSUMPTION:PURCHASED:"+requestId)||Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from ai_credit_holds where workspace_id=? and ai_request_id=? and status='SETTLED')",Boolean.class,ws,requestId)))){releaseReservation(reservation);return;}
        java.util.List<Allocation> allocations;Window window;OffsetDateTime started;
        if(reservation.reservationId()!=null){
            var rows=jdbc.queryForList("select allocations_json::text,period_start,period_end,created_at,status from ai_credit_holds where id=? and workspace_id=?",reservation.reservationId(),ws);if(rows.isEmpty())throw new IllegalArgumentException("Credit reservation not found.");var row=rows.getFirst();if(!"RESERVED".equals(row.get("status")))return;
            allocations=parse((String)row.get("allocations_json"));window=new Window(timestamp(row.get("period_start")),timestamp(row.get("period_end")));started=timestamp(row.get("created_at"));
            jdbc.update("update ai_credit_holds set status='SETTLED',actual_credits=?,ai_request_id=?,completed_at=? where id=?",amount,requestId,now(),reservation.reservationId());
            wallet.setReservedBalance(positive(wallet.getReservedBalance().subtract(reservation.reservedFromWallet())));
        }else{var a=allowance(ws);window=new Window(a.periodStart(),a.periodEnd());started=now();allocations=sources(ws,wallet);}
        BigDecimal remaining=amount;int ordinal=0;UUID operation=requestId!=null?requestId:reservation.reservationId()!=null?reservation.reservationId():UUID.randomUUID();String category=category(requestId);
        for(var allocation:allocations){var debit=remaining.min(allocation.amount());if(debit.signum()>0){consume(wallet,allocation,debit,window,started,requestId,operation,category,user,ordinal++);remaining=remaining.subtract(debit);}if(remaining.signum()==0)break;}
        if(remaining.signum()>0){
            // Additional credit was not held in the original window. Charge it to
            // the window from which it is now allocated, including across a reset.
            var current=allowance(ws);var extraWindow=new Window(current.periodStart(),current.periodEnd());
            var extraStarted=now();
            for(var extra:sources(ws,wallet)){var debit=remaining.min(extra.amount());if(debit.signum()>0){consume(wallet,extra,debit,extraWindow,extraStarted,requestId,operation,category,user,ordinal++);remaining=remaining.subtract(debit);}if(remaining.signum()==0)break;}
        }
        if(remaining.signum()>0)recordLedgerEntry(wallet.getWorkspace(),AiCreditBucket.INCLUDED,AiCreditLedgerType.ADJUSTMENT,remaining,BigDecimal.ZERO,BigDecimal.ZERO,"UNCOVERED_PROVIDER_USAGE",operation,requestId,null,null,null,"UNCOVERED:"+operation,user);
        expireLots(wallet);walletRepository.saveAndFlush(wallet);thresholds(wallet,window);
    }
    private void consume(AiCreditWallet wallet,Allocation source,BigDecimal amount,Window window,OffsetDateTime started,UUID request,UUID operation,String category,User user,int ordinal){
        var bucket=AiCreditBucket.valueOf(source.kind());BigDecimal before,after;
        if(bucket==AiCreditBucket.INCLUDED){
            var used=BigDecimal.valueOf(usageLedgerRepository.sumQuantity(wallet.getWorkspace().getId(),UsageMetricType.AI_GENERATION_CREDIT,window.start(),window.end())).divide(SCALE_FACTOR,4,RoundingMode.HALF_UP);before=used;after=used.add(amount);
            UsageLedgerEntry usage=new UsageLedgerEntry();usage.setWorkspace(wallet.getWorkspace());usage.setUser(user);usage.setMetric(UsageMetricType.AI_GENERATION_CREDIT);usage.setQuantity(amount.multiply(SCALE_FACTOR).longValueExact());usage.setSourceType(category);usage.setSourceId(request!=null?request:operation);usage.setIdempotencyKey("INCLUDED_CREDIT:"+operation+":"+ordinal);usage.setOccurredAt(started.isBefore(window.end())?started:window.end().minusNanos(1000));usageLedgerRepository.saveAndFlush(usage);
        }else if(bucket==AiCreditBucket.PROMOTIONAL){
            before=positive(wallet.getPromotionalBalance());after=positive(before.subtract(amount));wallet.setPromotionalBalance(after);
            int changed=jdbc.update("update ai_credit_lots set remaining_amount=remaining_amount-?,status=case when remaining_amount-?=0 and status='ACTIVE' then 'CONSUMED' else status end where id=? and remaining_amount>=?",amount,amount,source.lotId(),amount);if(changed!=1)throw new IllegalStateException("Reserved promotional credit balance changed.");
        }else{before=wallet.getPurchasedBalance();after=before.subtract(amount);if(after.signum()<0)throw new IllegalStateException("Insufficient purchased credit balance.");wallet.setPurchasedBalance(after);}
        AiCreditLedgerEntry entry=new AiCreditLedgerEntry();entry.setWorkspace(wallet.getWorkspace());entry.setBucket(bucket);entry.setType(AiCreditLedgerType.CONSUMPTION);entry.setCreditAmount(amount);entry.setBalanceBefore(before);entry.setBalanceAfter(after);entry.setSourceType("AI_REQUEST");entry.setSourceId(operation);entry.setAiRequestId(request);entry.setLotId(source.lotId());entry.setUsageCategory(category);entry.setAllowancePeriodStart(window.start());entry.setAllowancePeriodEnd(window.end());entry.setIdempotencyKey("CONSUMPTION:"+operation+":"+ordinal);entry.setCreatedBy(user);entry.setCreatedAt(started);ledgerRepository.save(entry);
    }
    public UUID grantPromotional(UUID workspaceId,BigDecimal amount,OffsetDateTime expiry,String sourceType,UUID sourceId,UUID promotionId,String key,User actor){
        if(amount==null||amount.signum()<=0)throw new IllegalArgumentException("Credit amount must be greater than zero.");if(expiry!=null&&!expiry.isAfter(now())&&!sourceType.equals("PROMOTION"))throw new IllegalArgumentException("Credit expiry must be in the future.");
        var wallet=getOrCreateWalletForUpdate(workspaceId);var existing=jdbc.queryForList("select id,workspace_id from ai_credit_lots where idempotency_key=?",key);if(!existing.isEmpty()){if(!workspaceId.equals(existing.getFirst().get("workspace_id")))throw new IllegalArgumentException("Credit grant belongs to another workspace.");return (UUID)existing.getFirst().get("id");}
        UUID id=UUID.randomUUID();var value=credits(amount);jdbc.update("insert into ai_credit_lots(id,workspace_id,source_type,source_id,promotion_id,original_amount,remaining_amount,starts_at,expires_at,status,created_at,created_by,idempotency_key) values(?,?,?,?,?,?,?,?,?,'ACTIVE',?,?,?)",id,workspaceId,sourceType,sourceId,promotionId,value,value,expiry!=null&&!expiry.isAfter(now())?expiry.minusNanos(1000):now(),expiry,now(),actor==null?null:actor.getId(),key);
        var before=positive(wallet.getPromotionalBalance());wallet.setPromotionalBalance(before.add(value));recordLedgerEntry(wallet.getWorkspace(),AiCreditBucket.PROMOTIONAL,sourceType.equals("ADMIN_GRANT")?AiCreditLedgerType.ADMIN_GRANT:AiCreditLedgerType.PROMOTIONAL_GRANT,value,before,before.add(value),sourceType,id,null,null,null,null,key,actor);expireLots(wallet);walletRepository.saveAndFlush(wallet);return id;
    }
    public void adminGrant(UUID ws,BigDecimal amount,AiCreditBucket bucket,String reason,User actor){adminGrant(ws,amount,bucket,reason,actor,null);}
    public void adminGrant(UUID ws,BigDecimal amount,AiCreditBucket bucket,String reason,User actor,OffsetDateTime expiry){
        if(amount==null||amount.signum()<=0)throw new IllegalArgumentException("Credit amount must be greater than zero.");if(reason==null||reason.isBlank())throw new IllegalArgumentException("A reason is required for administrative credit grants.");
        if(bucket==null||bucket==AiCreditBucket.INCLUDED)throw new IllegalArgumentException("Select PURCHASED or PROMOTIONAL.");
        var wallet=getOrCreateWalletForUpdate(ws);
        if(bucket==AiCreditBucket.PROMOTIONAL)grantPromotional(ws,amount,expiry,"ADMIN_GRANT",actor==null?null:actor.getId(),null,"ADMIN_GRANT:"+UUID.randomUUID(),actor);
        else{if(expiry!=null)throw new IllegalArgumentException("Purchased credits do not expire.");var before=wallet.getPurchasedBalance();wallet.setPurchasedBalance(before.add(credits(amount)));recordLedgerEntry(wallet.getWorkspace(),bucket,AiCreditLedgerType.ADMIN_GRANT,credits(amount),before,wallet.getPurchasedBalance(),"ADMIN_GRANT",actor==null?null:actor.getId(),null,null,null,null,"ADMIN_GRANT:"+UUID.randomUUID(),actor);walletRepository.saveAndFlush(wallet);}
        auditEventService.record(actor==null?null:actor.getId(),"ADMIN",wallet.getWorkspace(),null,AuditEventType.AI_CREDIT_ADMIN_GRANTED,"AiCreditWallet",wallet.getId(),encode(java.util.Map.of("amount",amount,"bucket",bucket,"reason",reason)));
    }
    private void expireLots(AiCreditWallet wallet){
        var ws=wallet.getWorkspace().getId();
        for(var row:jdbc.queryForList("select id,remaining_amount from ai_credit_lots where workspace_id=? and expires_at<=? and remaining_amount>0",ws,now())){
            UUID id=(UUID)row.get("id");var held=heldAmount(ws,"PROMOTIONAL",id,null);var expired=positive(((BigDecimal)row.get("remaining_amount")).subtract(held));
            jdbc.update("update ai_credit_lots set status='EXPIRED',remaining_amount=remaining_amount-? where id=?",expired,id);
            if(expired.signum()>0){var before=positive(wallet.getPromotionalBalance());var after=positive(before.subtract(expired));wallet.setPromotionalBalance(after);recordLedgerEntry(wallet.getWorkspace(),AiCreditBucket.PROMOTIONAL,AiCreditLedgerType.EXPIRY,expired,before,after,"CREDIT_LOT_EXPIRATION",id,null,null,null,null,"EXPIRY:"+id+":"+row.get("remaining_amount"),null);}
        }
    }
    public void expireWorkspace(UUID ws){var wallet=getOrCreateWalletForUpdate(ws);expireLots(wallet);walletRepository.saveAndFlush(wallet);}
    private String category(UUID id){
        if(id==null)return "OTHER";var request=aiRequests.findById(id).orElse(null);if(request==null||request.getTaskType()==null)return "OTHER";String task=request.getTaskType().name();
        if(task.startsWith("LITERATURE"))return "LITERATURE_SYNTHESIS";if(task.startsWith("QUALITATIVE"))return "QUALITATIVE_AI";if(task.equals("GROUNDED_QA"))return "RAG_QUERY";if(task.equals("GENERAL_CONVERSATION")||task.equals("WEB_RESEARCH")||task.equals("CLAIM_VERIFICATION"))return "COPILOT";return "REPORT_GENERATION";
    }
    private void thresholds(AiCreditWallet wallet,Window window){
        var a=allowance(wallet.getWorkspace().getId());if(a.limit()==null||a.limit()<=0||!a.periodStart().equals(window.start()))return;
        for(int threshold:new int[]{50,80,95,100})if(a.used().multiply(BigDecimal.valueOf(100)).compareTo(BigDecimal.valueOf(a.limit()).multiply(BigDecimal.valueOf(threshold)))>=0){
            int inserted=jdbc.update("insert into ai_credit_threshold_notices(workspace_id,period_start,threshold,created_at) values(?,?,?,?) on conflict do nothing",wallet.getWorkspace().getId(),window.start(),threshold,now());
            if(inserted>0)notifications.create(wallet.getWorkspace().getOwner(),wallet.getWorkspace(),null,threshold==100?com.researchassistant.notification.NotificationType.AI_QUOTA_EXCEEDED:com.researchassistant.notification.NotificationType.AI_QUOTA_WARNING,"AI usage allowance",threshold==100?"You have used your included AI allowance. You can continue using non-AI features or purchase additional credits.":"You have used "+threshold+"% of your included AI allowance.","/app/billing",com.researchassistant.notification.NotificationPriority.NORMAL);
        }
    }
    @Transactional(readOnly=true) public java.util.Map<String,Object> usageSummary(UUID ws){
        var a=allowance(ws);var grouped=jdbc.queryForList("select coalesce(usage_category,'OTHER') as category,coalesce(sum(credit_amount),0) as used from ai_credit_ledger_entries where workspace_id=? and type='CONSUMPTION' and created_at>=? and created_at<? group by coalesce(usage_category,'OTHER')",ws,a.periodStart(),a.periodEnd());
        BigDecimal legacy=scalar("select coalesce(sum(u.quantity),0)::numeric/10000 from usage_ledger_entries u where u.workspace_id=? and u.metric='AI_GENERATION_CREDIT' and u.occurred_at>=? and u.occurred_at<? and not exists(select 1 from ai_credit_ledger_entries l where l.workspace_id=u.workspace_id and l.bucket='INCLUDED' and (l.ai_request_id=u.source_id or l.source_id=u.source_id))",ws,a.periodStart(),a.periodEnd());
        java.util.Map<String,BigDecimal> byCategory=new java.util.LinkedHashMap<>();for(var row:grouped)byCategory.put((String)row.get("category"),(BigDecimal)row.get("used"));if(legacy.signum()>0)byCategory.merge("OTHER",legacy,BigDecimal::add);
        return java.util.Map.of("periodStart",a.periodStart(),"periodEnd",a.periodEnd(),"resetAt",a.periodEnd(),"totalUsed",byCategory.values().stream().reduce(BigDecimal.ZERO,BigDecimal::add),"byCategory",byCategory);
    }
    @Transactional(readOnly=true) public Page<AiCreditLedgerItemResponse> listLedger(UUID ws,Pageable pageable){return ledgerRepository.findAllByWorkspaceIdOrderByCreatedAtDesc(ws,pageable).map(this::toLedgerResponse);}
    public void recordLedgerEntry(
            Workspace workspace,
            AiCreditBucket bucket,
            AiCreditLedgerType type,
            BigDecimal creditAmount,
            BigDecimal balanceBefore,
            BigDecimal balanceAfter,
            String sourceType,
            UUID sourceId,
            UUID aiRequestId,
            UUID paymentIntentId,
            UUID paymentAttemptId,
            UUID purchaseId,
            String idempotencyKey,
            User user
    ) {
        if (idempotencyKey != null && ledgerRepository.existsByWorkspaceIdAndIdempotencyKey(workspace.getId(), idempotencyKey)) {
            return;
        }
        AiCreditLedgerEntry entry = new AiCreditLedgerEntry();
        entry.setWorkspace(workspace);
        entry.setBucket(bucket);
        entry.setType(type);
        entry.setCreditAmount(creditAmount);
        entry.setBalanceBefore(balanceBefore);
        entry.setBalanceAfter(balanceAfter);
        entry.setSourceType(sourceType);
        entry.setSourceId(sourceId);
        entry.setAiRequestId(aiRequestId);
        entry.setPaymentIntentId(paymentIntentId);
        entry.setPaymentAttemptId(paymentAttemptId);
        entry.setPurchaseId(purchaseId);
        entry.setIdempotencyKey(idempotencyKey);
        entry.setCreatedBy(user);
        entry.setCreatedAt(now());
        ledgerRepository.save(entry);
    }

    private AiCreditLedgerItemResponse toLedgerResponse(AiCreditLedgerEntry e) {
        return new AiCreditLedgerItemResponse(
                e.getId(),
                e.getBucket().name(),
                e.getType().name(),
                e.getCreditAmount(),
                e.getBalanceBefore(),
                e.getBalanceAfter(),
                e.getSourceType(),
                e.getSourceId(),
                e.getAiRequestId(),
                e.getPaymentIntentId(),
                e.getPaymentAttemptId(),
                e.getPurchaseId(),
                e.getCreatedBy() != null ? (e.getCreatedBy().getFirstName() + " " + e.getCreatedBy().getLastName()).trim() : null,
                e.getCreatedAt()
        );
    }
}
