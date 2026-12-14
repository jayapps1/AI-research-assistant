package com.researchassistant.billing.controller;

import com.researchassistant.admin.SystemAdminAuthorizationService;
import com.researchassistant.billing.admin.AdminBillingReportService;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import org.springframework.data.domain.Page;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.*;

/** Transaction inspection only: no endpoint marks a payment successful or edits settlement. */
@RestController
@RequestMapping("/api/v1/admin/payments")
public class AdminPaymentController {
    private final AuthenticatedUserResolver users;
    private final SystemAdminAuthorizationService admins;
    private final AdminBillingReportService reports;
    public AdminPaymentController(AuthenticatedUserResolver users,SystemAdminAuthorizationService admins,AdminBillingReportService reports){this.users=users;this.admins=admins;this.reports=reports;}
    private void admin(Authentication auth){var user=users.requireActiveUser(auth);admins.requireSystemAdmin(user.getId());}
    @GetMapping public Page<Map<String,Object>> payments(@RequestParam Map<String,String> query,Authentication auth){admin(auth);return reports.payments(query);}
    @GetMapping("/legacy") public Page<Map<String,Object>> legacy(@RequestParam Map<String,String> query,Authentication auth){admin(auth);return reports.legacyPayments(query);}
    @GetMapping("/{id}") public Map<String,Object> payment(@PathVariable UUID id,Authentication auth){admin(auth);return reports.payment(id);}
}
