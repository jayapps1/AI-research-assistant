package com.researchassistant.template.controller;
import com.researchassistant.template.dto.TemplateIntelligence.*;
import com.researchassistant.template.service.TemplateIntelligenceService;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.*;
@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public class TemplateIntelligenceController {
    private final TemplateIntelligenceService service;
    private final AuthenticatedUserResolver users;
    public TemplateIntelligenceController(TemplateIntelligenceService service,AuthenticatedUserResolver users) { this.service=service; this.users=users; }
    public record Request(@NotNull UUID templateId) {}
    @GetMapping("/template-recommendations")
    public List<Recommendation> recommendations(@PathVariable UUID projectId,Authentication auth) { return service.recommendations(projectId,users.requireActiveUser(auth)); }
    @GetMapping("/template-compatibility/{templateId}")
    public Recommendation compatibility(@PathVariable UUID projectId,@PathVariable UUID templateId,Authentication auth) { return service.compatibility(projectId,templateId,users.requireActiveUser(auth)); }
    @PostMapping("/template-impact-preview")
    public Impact preview(@PathVariable UUID projectId,@Valid @RequestBody Request request,Authentication auth) { return service.preview(projectId,request.templateId(),users.requireActiveUser(auth)); }
    @PostMapping("/template-selection")
    public Impact apply(@PathVariable UUID projectId,@Valid @RequestBody Request request,Authentication auth) { return service.apply(projectId,request.templateId(),users.requireActiveUser(auth)); }
    @GetMapping("/workflow-descriptor")
    public Workflow workflow(@PathVariable UUID projectId,Authentication auth) { return service.workflow(projectId,users.requireActiveUser(auth)); }
}
