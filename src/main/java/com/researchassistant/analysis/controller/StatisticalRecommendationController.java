package com.researchassistant.analysis.controller;

import com.researchassistant.analysis.service.StatisticalRecommendationService;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/statistical-recommendation")
public class StatisticalRecommendationController {
    private final StatisticalRecommendationService service;
    private final ProjectAuthorizationService authorization;
    private final AuthenticatedUserResolver users;
    public StatisticalRecommendationController(StatisticalRecommendationService service,ProjectAuthorizationService authorization,AuthenticatedUserResolver users) {
        this.service=service;this.authorization=authorization;this.users=users;
    }
    @PostMapping
    public StatisticalRecommendationService.Advice recommend(@PathVariable UUID projectId,Authentication authentication,
            @Valid @RequestBody StatisticalRecommendationService.Design design) {
        authorization.requireProjectViewer(projectId,users.requireActiveUser(authentication));
        return service.recommend(design);
    }
}
