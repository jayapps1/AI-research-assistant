package com.researchassistant.intelligence;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import java.util.*;
import static com.researchassistant.intelligence.IntelligenceDtos.*;
@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public class ProjectReadinessController {
 private final ProjectReadinessService readiness;private final ProjectTraceabilityService trace;private final AuthenticatedUserResolver users;
 public ProjectReadinessController(ProjectReadinessService readiness,ProjectTraceabilityService trace,AuthenticatedUserResolver users) {this.readiness=readiness;this.trace=trace;this.users=users;}
 @GetMapping("/analysis-intelligence") public AnalysisIntelligence analysis(@PathVariable UUID projectId,Authentication a) {return readiness.analysis(projectId,users.requireActiveUser(a));}
 @GetMapping("/readiness") public Readiness readiness(@PathVariable UUID projectId,Authentication a) {return readiness.readiness(projectId,users.requireActiveUser(a));}
 @GetMapping("/next-actions") public List<Action> actions(@PathVariable UUID projectId,Authentication a) {return readiness.readiness(projectId,users.requireActiveUser(a)).nextActions();}
 @PostMapping("/traceability-links") public Link link(@PathVariable UUID projectId,Authentication a,@Valid @RequestBody LinkInput input) {return trace.create(projectId,users.requireActiveUser(a),input);}
 @DeleteMapping("/traceability-links/{id}") public void delete(@PathVariable UUID projectId,@PathVariable UUID id,Authentication a) {trace.delete(projectId,id,users.requireActiveUser(a));}
}
