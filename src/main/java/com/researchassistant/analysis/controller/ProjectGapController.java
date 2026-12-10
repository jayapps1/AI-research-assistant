package com.researchassistant.analysis.controller;

import com.researchassistant.analysis.service.ProjectGapService;
import com.researchassistant.analysis.service.ProjectGapService.*;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/research-gap")
public class ProjectGapController {
    private final ProjectGapService service;
    private final AuthenticatedUserResolver users;
    public ProjectGapController(ProjectGapService service, AuthenticatedUserResolver users) {
        this.service = service; this.users = users;
    }
    @GetMapping public GapView get(@PathVariable UUID projectId, Authentication authentication) {
        return service.get(projectId, users.requireActiveUser(authentication));
    }
    @PostMapping public GapView generate(@PathVariable UUID projectId, Authentication authentication,
                                         @RequestBody GenerateGapRequest request) {
        return service.generate(projectId, users.requireActiveUser(authentication), request);
    }
    @PatchMapping public GapView review(@PathVariable UUID projectId, Authentication authentication,
                                        @Valid @RequestBody ReviewGapRequest request) {
        return service.review(projectId, users.requireActiveUser(authentication), request);
    }
}
