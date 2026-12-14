package com.researchassistant.analysis.controller;
import com.researchassistant.analysis.service.*;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
@RestController
@RequestMapping("/api/v1")
public class StatisticalExecutionController {
 private final StatisticalExecutionService service;private final AuthenticatedUserResolver users;
 public StatisticalExecutionController(StatisticalExecutionService service,AuthenticatedUserResolver users){this.service=service;this.users=users;}
 @PostMapping("/analysis-runs/{id}/execute") public Object execute(@PathVariable UUID id,Authentication auth){return service.execute(id,users.requireActiveUser(auth));}
 @GetMapping("/analysis-runs/{id}/revision-status") public Object provenance(@PathVariable UUID id,Authentication auth){return service.provenance(id,users.requireActiveUser(auth));}
 public record RecommendationRequest(@NotNull UUID datasetId,@NotEmpty List<UUID> variableIds,@NotNull StatisticalRecommendationService.Intent intent,boolean paired){}
 @PostMapping("/projects/{projectId}/statistical-recommendation/dataset") public Object recommend(@PathVariable UUID projectId,Authentication auth,@Valid @RequestBody RecommendationRequest request){return service.recommend(projectId,request.datasetId(),users.requireActiveUser(auth),request.intent(),request.variableIds(),request.paired());}
}
