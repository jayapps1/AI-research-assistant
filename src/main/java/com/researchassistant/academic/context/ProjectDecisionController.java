package com.researchassistant.academic.context;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import java.util.*;
@RestController @RequestMapping("/api/v1/projects/{projectId}/decisions")
public class ProjectDecisionController {
 private final ProjectDecisionService decisions;private final AuthenticatedUserResolver users;
 public ProjectDecisionController(ProjectDecisionService decisions,AuthenticatedUserResolver users){this.decisions=decisions;this.users=users;}
 @GetMapping public List<ProjectDecisionService.Decision> list(@PathVariable UUID projectId,Authentication a){return decisions.list(projectId,users.requireActiveUser(a));}
 @PostMapping public ProjectDecisionService.Decision create(@PathVariable UUID projectId,Authentication a,@Valid @RequestBody ProjectDecisionService.Request r){return decisions.create(projectId,users.requireActiveUser(a),r);}
 public record Review(boolean approve){}
 @PostMapping("/{decisionId}/review") public ProjectDecisionService.Decision review(@PathVariable UUID projectId,@PathVariable UUID decisionId,Authentication a,@RequestBody Review r){return decisions.review(projectId,decisionId,users.requireActiveUser(a),r.approve());}
}
