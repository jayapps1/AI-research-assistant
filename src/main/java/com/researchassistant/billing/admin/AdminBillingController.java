package com.researchassistant.billing.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.researchassistant.admin.SystemAdminAuthorizationService;
import com.researchassistant.audit.*;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import com.researchassistant.subscription.SubscriptionChangeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.data.domain.Page;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/admin/billing")
public class AdminBillingController {
    private final AdminBillingReportService reports;
    private final AuthenticatedUserResolver users;
    private final SystemAdminAuthorizationService admins;
    private final SubscriptionChangeService lifecycle;
    private final AuditEventService audit;
    private final ObjectMapper json;
    public AdminBillingController(AdminBillingReportService reports,AuthenticatedUserResolver users,
            SystemAdminAuthorizationService admins,SubscriptionChangeService lifecycle,AuditEventService audit,ObjectMapper json) {
        this.reports=reports;this.users=users;this.admins=admins;this.lifecycle=lifecycle;this.audit=audit;this.json=json;
    }
    private User admin(Authentication authentication) {
        // Navigation visibility is not authorization. Every read and support action requires
        // the canonical SYSTEM_ADMIN role, regardless of workspace ownership or ICT privileges.
        User user=users.requireActiveUser(authentication);admins.requireSystemAdmin(user.getId());return user;
    }
    @GetMapping("/configuration") public Map<String,Object> configuration(Authentication auth){admin(auth);return reports.configuration();}
    @GetMapping({"/overview","/analytics"}) public Map<String,Object> overview(@RequestParam Map<String,String> query,Authentication auth){admin(auth);return reports.overview(query);}
    @GetMapping("/subscriptions") public Page<Map<String,Object>> subscriptions(@RequestParam Map<String,String> query,Authentication auth){admin(auth);return reports.subscriptions(query);}
    @GetMapping("/subscriptions/{workspaceId}") public Map<String,Object> subscription(@PathVariable UUID workspaceId,Authentication auth){admin(auth);return reports.subscription(workspaceId);}
    @GetMapping("/promotions/search") public Page<Map<String,Object>> promotions(@RequestParam Map<String,String> query,Authentication auth){admin(auth);return reports.promotions(query);}
    @GetMapping("/promotions/{id}/impact") public Map<String,Object> promotion(@PathVariable UUID id,@RequestParam Map<String,String> query,Authentication auth){admin(auth);return reports.promotionImpact(id,query);}
    @GetMapping("/grants") public Page<Map<String,Object>> grants(@RequestParam Map<String,String> query,Authentication auth){admin(auth);return reports.grants(query);}
    @GetMapping("/workspaces/{workspaceId}/credits") public Map<String,Object> credits(@PathVariable UUID workspaceId,@RequestParam Map<String,String> query,Authentication auth){admin(auth);return reports.workspaceCredits(workspaceId,query);}

    public record SupportAction(@NotBlank String action,@NotBlank String reason) {}
    @PostMapping("/subscriptions/{workspaceId}/actions") @Transactional
    public Map<String,Object> support(@PathVariable UUID workspaceId,@Valid @RequestBody SupportAction request,Authentication auth) throws com.fasterxml.jackson.core.JsonProcessingException {
        User actor=admin(auth);
        String reason=request.reason().trim();if(reason.length()>1000)throw new IllegalArgumentException("Reason must be at most 1000 characters.");
        // Support can schedule/undo access instructions, but cannot forge provider success or
        // silently extend a paid period. Compensation belongs in a separate complimentary grant.
        switch(request.action()) {
            case "CANCEL_AT_PERIOD_END" -> lifecycle.cancel(workspaceId,actor.getId());
            case "UNDO_CANCELLATION" -> lifecycle.undoCancellation(workspaceId,actor.getId());
            case "CANCEL_SCHEDULED_CHANGE" -> lifecycle.cancelPending(workspaceId,actor.getId());
            default -> throw new IllegalArgumentException("Select a supported subscription support action.");
        }
        audit.record(actor.getId(),"ADMIN",null,null,AuditEventType.ADMIN_SUBSCRIPTION_SUPPORT_ACTION,
                "Workspace",workspaceId,json.writeValueAsString(Map.of("action",request.action(),"reason",reason)));
        return lifecycle.lifecycleStatus(workspaceId);
    }
}
