package com.researchassistant.academic.context;

import com.researchassistant.identity.service.AuthenticatedUserResolver;
import com.researchassistant.analysis.entity.SectionSemanticPurpose;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/academic-context")
public class AcademicContextController {
    public record View(String summary,String documentType,String policy,String fingerprint) {}
    private final AcademicContextService contexts;private final ProjectContextSelector selector;private final AuthenticatedUserResolver users;
    public AcademicContextController(AcademicContextService contexts,ProjectContextSelector selector,AuthenticatedUserResolver users){this.contexts=contexts;this.selector=selector;this.users=users;}
    @GetMapping public View get(Authentication authentication,@PathVariable UUID projectId,@RequestParam(required=false) UUID reportId,
            @RequestParam(defaultValue="CUSTOM") SectionSemanticPurpose purpose) {
        var c=contexts.load(projectId,reportId,users.requireActiveUser(authentication),false);
        return new View(selector.select(c,purpose,""),c.documentType(),AcademicTypePolicies.resolve(c.workspaceType(),c.projectType()).name(),contexts.fingerprint(c));
    }
}
