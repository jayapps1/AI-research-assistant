package com.researchassistant.subscription;

import com.researchassistant.audit.AuditEventService;
import com.researchassistant.audit.AuditEventType;
import com.researchassistant.common.exception.ResourceNotFoundException;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.repository.UserRepository;
import com.researchassistant.notification.NotificationPriority;
import com.researchassistant.notification.NotificationService;
import com.researchassistant.notification.NotificationType;
import com.researchassistant.workspace.entity.Workspace;
import com.researchassistant.workspace.repository.WorkspaceRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@Transactional
public class ComplimentaryAccessService {
    @org.springframework.beans.factory.annotation.Autowired @org.springframework.beans.factory.annotation.Qualifier("systemClock") private java.time.Clock clock=java.time.Clock.systemUTC();
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager em;
    @org.springframework.beans.factory.annotation.Autowired private com.fasterxml.jackson.databind.ObjectMapper auditJson;
    private final ComplimentaryAccessGrantRepository grantRepository;
    private final WorkspaceRepository workspaceRepository;
    private final UserRepository userRepository;
    private final SubscriptionPlanRepository planRepository;
    private final AuditEventService auditEventService;
    private final NotificationService notificationService;

    public ComplimentaryAccessService(ComplimentaryAccessGrantRepository grantRepository,
                                      WorkspaceRepository workspaceRepository,
                                      UserRepository userRepository,
                                      SubscriptionPlanRepository planRepository,
                                      AuditEventService auditEventService,
                                      NotificationService notificationService) {
        this.grantRepository = grantRepository;
        this.workspaceRepository = workspaceRepository;
        this.userRepository = userRepository;
        this.planRepository = planRepository;
        this.auditEventService = auditEventService;
        this.notificationService = notificationService;
    }

    @CacheEvict(cacheNames = "subscription:workspace-entitlements", allEntries = true)
    public ComplimentaryAccessGrant grant(GrantRequest request, User admin) {
        if ((request.workspaceId() == null) == (request.userId() == null)) {
            throw new IllegalArgumentException("Select exactly one workspace or user scope.");
        }
        Workspace workspace = request.workspaceId() == null ? null : workspaceRepository.findById(request.workspaceId())
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found."));
        User user = request.userId() == null ? null : userRepository.findById(request.userId())
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        SubscriptionPlan plan = request.planCode() == null ? null : planRepository.findByCodeIgnoreCase(request.planCode())
                .orElseThrow(() -> new ResourceNotFoundException("Subscription plan not found."));
        OffsetDateTime start=request.startsAt()==null?OffsetDateTime.now(clock):request.startsAt();
        if(request.expiresAt()!=null&&!request.expiresAt().isAfter(start))throw new IllegalArgumentException("Grant expiry must be after its start.");
        boolean override=request.type()==ComplimentaryAccessType.FEATURE_OVERRIDE||request.type()==ComplimentaryAccessType.QUOTA_OVERRIDE;
        if(override && (workspace==null || request.overrides()==null || request.overrides().isEmpty()))throw new IllegalArgumentException("Feature/quota grants require a workspace and explicit overrides.");
        if(!override && plan==null)throw new IllegalArgumentException("A plan is required for a plan-access grant.");
        if(workspace!=null)em.lock(workspace,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        ComplimentaryAccessGrant grant = new ComplimentaryAccessGrant();
        grant.setScope(workspace == null ? ComplimentaryGrantScope.USER : ComplimentaryGrantScope.WORKSPACE);
        grant.setWorkspace(workspace);
        grant.setUser(user);
        grant.setPlan(plan);
        grant.setType(request.type() == null ? ComplimentaryAccessType.OTHER : request.type());
        grant.setStatus(statusFor(request.startsAt(), request.expiresAt()));
        grant.setReason(bound(request.reason(), 1000));
        grant.setGrantedBy(admin);
        grant.setStartsAt(request.startsAt() == null ? OffsetDateTime.now(clock) : request.startsAt());
        grant.setExpiresAt(request.expiresAt());
        ComplimentaryAccessGrant saved = grantRepository.saveAndFlush(grant);
        if(override)for(OverrideRequest item:request.overrides()){
            if(item.feature()==null||item.limitMode()==null||item.limitUnit()==null)throw new IllegalArgumentException("Override feature, mode and unit are required.");
            if(item.feature()==PlanFeature.AI_GENERATION_CREDITS_MONTHLY&&item.limitMode()==EntitlementLimitMode.UNLIMITED)throw new IllegalArgumentException("Provider AI allowance must be finite.");
            if(item.limitMode()==EntitlementLimitMode.LIMITED&&(item.limitValue()==null||item.limitValue()<0))throw new IllegalArgumentException("A non-negative override limit is required.");
            jdbc.update("insert into entitlement_overrides(id,workspace_id,feature,limit_mode,limit_value,limit_unit,status,reason,granted_by,starts_at,expires_at,complimentary_grant_id) values(?,?,?,?,?,?,?,?,?,?,?,?)",UUID.randomUUID(),workspace.getId(),item.feature().name(),item.limitMode().name(),item.limitMode()==EntitlementLimitMode.LIMITED?item.limitValue():null,item.limitUnit().name(),saved.getStatus().name(),saved.getReason(),admin.getId(),saved.getStartsAt(),saved.getExpiresAt(),saved.getId());
        }
        auditEventService.record(admin.getId(), "ADMIN", workspace, null, AuditEventType.COMPLIMENTARY_ACCESS_GRANTED,
                "ComplimentaryAccessGrant", saved.getId(), safeAudit(java.util.Map.of("reason",saved.getReason(),"type",saved.getType().name(),"scope",saved.getScope().name())));
        User recipient = user != null ? user : workspace == null ? null : workspace.getOwner();
        if (recipient != null) {
            notificationService.create(recipient, workspace, null, NotificationType.COMPLIMENTARY_ACCESS_GRANTED,
                    "Complimentary access granted", "Complimentary access has been granted.", null, NotificationPriority.NORMAL);
        }
        return saved;
    }

    @CacheEvict(cacheNames = "subscription:workspace-entitlements", allEntries = true)
    public ComplimentaryAccessGrant revoke(UUID grantId, String reason, User admin) {
        ComplimentaryAccessGrant grant = grantRepository.findById(grantId)
                .orElseThrow(() -> new ResourceNotFoundException("Complimentary access grant not found."));
        em.lock(grant,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);em.refresh(grant);
        if(grant.getStatus()==ComplimentaryAccessStatus.REVOKED)return grant;
        String revocationReason=bound(reason,1000);
        grant.setStatus(ComplimentaryAccessStatus.REVOKED);
        jdbc.update("update entitlement_overrides set status='REVOKED',revoked_at=? where complimentary_grant_id=?",OffsetDateTime.now(clock),grantId);
        grant.setRevokedAt(OffsetDateTime.now(clock));
        grant.setRevokedBy(admin);
        grant.setRevocationReason(revocationReason);
        auditEventService.record(admin.getId(), "ADMIN", grant.getWorkspace(), null, AuditEventType.COMPLIMENTARY_ACCESS_REVOKED,
                "ComplimentaryAccessGrant", grant.getId(), safeAudit(java.util.Map.of("reason",revocationReason)));
        User recipient = grant.getUser() != null ? grant.getUser() : grant.getWorkspace() == null ? null : grant.getWorkspace().getOwner();
        if (recipient != null) {
            notificationService.create(recipient, grant.getWorkspace(), null, NotificationType.COMPLIMENTARY_ACCESS_REVOKED,
                    "Complimentary access revoked", "Complimentary access has been revoked.", null, NotificationPriority.NORMAL);
        }
        return grant;
    }

    @Transactional(readOnly = true)
    public Page<ComplimentaryAccessGrant> list(Pageable pageable) {
        return grantRepository.findAllByOrderByCreatedAtDesc(pageable);
    }

    @CacheEvict(cacheNames="subscription:workspace-entitlements",allEntries=true)
    public ComplimentaryAccessGrant extend(UUID id,OffsetDateTime expiresAt,String reason,User admin) {
        var grant=grantRepository.findById(id).orElseThrow(()->new ResourceNotFoundException("Complimentary access grant not found."));
        em.lock(grant,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);em.refresh(grant);
        String safeReason=bound(reason,1000);
        if(grant.getRevokedAt()!=null||grant.getStatus()==ComplimentaryAccessStatus.REVOKED)throw new IllegalArgumentException("A revoked grant cannot be extended.");
        if(expiresAt==null||grant.getExpiresAt()==null||!expiresAt.isAfter(grant.getExpiresAt())||!expiresAt.isAfter(OffsetDateTime.now(clock))||!expiresAt.isAfter(grant.getStartsAt()))
            throw new IllegalArgumentException("Select a later future expiry for a finite grant.");
        var previous=grant.getExpiresAt();grant.setExpiresAt(expiresAt);grant.setStatus(statusFor(grant.getStartsAt(),expiresAt));
        // Support compensation extends access only. No payment row, revenue or paid subscription
        // period is altered. Linked overrides must expire with the same parent grant.
        jdbc.update("update entitlement_overrides set expires_at=?,status=? where complimentary_grant_id=? and revoked_at is null",expiresAt,grant.getStatus().name(),id);
        auditEventService.record(admin.getId(),"ADMIN",grant.getWorkspace(),null,AuditEventType.COMPLIMENTARY_ACCESS_EXTENDED,
                "ComplimentaryAccessGrant",id,safeAudit(java.util.Map.of("reason",safeReason,"previousExpiry",previous.toString(),"expiresAt",expiresAt.toString())));
        return grant;
    }

    private String safeAudit(Object values) {
        try{return auditJson.writeValueAsString(values);}catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw new IllegalStateException("Unable to record access audit.",ex);}
    }

    @Transactional(readOnly = true)
    public ComplimentaryAccessGrant get(UUID grantId) {
        return grantRepository.findById(grantId)
                .orElseThrow(() -> new ResourceNotFoundException("Complimentary access grant not found."));
    }

    private ComplimentaryAccessStatus statusFor(OffsetDateTime startsAt, OffsetDateTime expiresAt) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (startsAt != null && startsAt.isAfter(now)) return ComplimentaryAccessStatus.SCHEDULED;
        if (expiresAt != null && !expiresAt.isAfter(now)) return ComplimentaryAccessStatus.EXPIRED;
        return ComplimentaryAccessStatus.ACTIVE;
    }

    private String bound(String value, int max) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isBlank()) throw new IllegalArgumentException("reason is required.");
        return normalized.length() <= max ? normalized : normalized.substring(0, max);
    }

    public Page<ComplimentaryAccessGrant> list(ComplimentaryAccessStatus status,ComplimentaryAccessType type,Pageable pageable){return grantRepository.filter(status,type,pageable);}
    public void reconcileValidity(){var time=OffsetDateTime.now(clock);jdbc.update("update complimentary_access_grants set status='ACTIVE',updated_at=? where status='SCHEDULED' and revoked_at is null and starts_at<=? and (expires_at is null or expires_at>?)",time,time,time);jdbc.update("update complimentary_access_grants set status='EXPIRED',updated_at=? where status in ('SCHEDULED','ACTIVE') and expires_at<=?",time,time);jdbc.update("update entitlement_overrides set status='ACTIVE',updated_at=? where status='SCHEDULED' and starts_at<=? and (expires_at is null or expires_at>?)",time,time,time);jdbc.update("update entitlement_overrides set status='EXPIRED',updated_at=? where status in ('SCHEDULED','ACTIVE') and expires_at<=?",time,time);}
    public record OverrideRequest(PlanFeature feature,EntitlementLimitMode limitMode,Long limitValue,LimitUnit limitUnit){}
    public record GrantRequest(UUID workspaceId,UUID userId,String planCode,ComplimentaryAccessType type,String reason,OffsetDateTime startsAt,OffsetDateTime expiresAt,java.util.List<OverrideRequest> overrides){
        public GrantRequest(UUID ws,UUID user,String plan,ComplimentaryAccessType type,String reason,OffsetDateTime start,OffsetDateTime end){this(ws,user,plan,type,reason,start,end,null);}
    }
}
