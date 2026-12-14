package com.researchassistant.billing.promotion;
import com.researchassistant.admin.SystemAdminAuthorizationService;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import com.researchassistant.workspace.service.WorkspaceAuthorizationService;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import java.util.*;
@RestController
public class PromotionController {
 private final PromotionService promotions;private final AuthenticatedUserResolver users;private final WorkspaceAuthorizationService workspaces;private final SystemAdminAuthorizationService admins;
 public PromotionController(PromotionService promotions,AuthenticatedUserResolver users,WorkspaceAuthorizationService workspaces,SystemAdminAuthorizationService admins){this.promotions=promotions;this.users=users;this.workspaces=workspaces;this.admins=admins;}
 private User admin(Authentication auth){var user=users.requireActiveUser(auth);admins.requireSystemAdmin(user.getId());return user;}
 @PostMapping("/api/v1/workspaces/{workspaceId}/billing/promotions/validate") public Map<String,Object> preview(@PathVariable UUID workspaceId,@RequestBody PromotionService.PreviewRequest request,Authentication auth){var user=users.requireActiveUser(auth);workspaces.requireActiveMembership(workspaceId,user);return promotions.preview(workspaceId,request);}
 public record RedeemRequest(String code){}
 @PostMapping("/api/v1/workspaces/{workspaceId}/billing/promotions/redeem") public Map<String,Object> redeem(@PathVariable UUID workspaceId,@RequestBody RedeemRequest request,@RequestHeader("Idempotency-Key") String key,Authentication auth){var user=users.requireActiveUser(auth);workspaces.requireAdminOrOwner(workspaceId,user);return promotions.redeem(workspaceId,request.code(),key,user);}
 @GetMapping("/api/v1/workspaces/{workspaceId}/billing/promotions/redemptions") public org.springframework.data.domain.Page<Map<String,Object>> redemptions(@PathVariable UUID workspaceId,org.springframework.data.domain.Pageable page,Authentication auth){var user=users.requireActiveUser(auth);workspaces.requireActiveMembership(workspaceId,user);return promotions.redemptions(workspaceId,page);}
 @GetMapping("/api/v1/admin/billing/promotions") public org.springframework.data.domain.Page<Map<String,Object>> list(org.springframework.data.domain.Pageable page,Authentication auth){admin(auth);return promotions.list(page);}
 @GetMapping("/api/v1/admin/billing/promotions/{id}") public Map<String,Object> get(@PathVariable UUID id,Authentication auth){admin(auth);return promotions.get(id);}
 @PostMapping("/api/v1/admin/billing/promotions") public Map<String,Object> create(@RequestBody PromotionCampaign request,Authentication auth){return promotions.response(promotions.save(null,request,admin(auth)));}
 @PutMapping("/api/v1/admin/billing/promotions/{id}") public Map<String,Object> update(@PathVariable UUID id,@RequestBody PromotionCampaign request,Authentication auth){return promotions.response(promotions.save(id,request,admin(auth)));}
 public record StatusRequest(PromotionStatus status){}
 @PostMapping("/api/v1/admin/billing/promotions/{id}/status") public Map<String,Object> status(@PathVariable UUID id,@RequestBody StatusRequest request,Authentication auth){return promotions.setStatus(id,request.status(),admin(auth));}
 @GetMapping("/api/v1/admin/billing/promotion-redemptions") public org.springframework.data.domain.Page<Map<String,Object>> allRedemptions(org.springframework.data.domain.Pageable page,Authentication auth){admin(auth);return promotions.redemptions(null,page);}
}
