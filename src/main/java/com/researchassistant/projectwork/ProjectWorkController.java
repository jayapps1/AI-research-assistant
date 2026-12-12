package com.researchassistant.projectwork;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import jakarta.validation.Valid;
import java.util.*;
import static com.researchassistant.projectwork.ProjectWorkDtos.*;
@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public class ProjectWorkController {
    private final ProjectIntelligenceService intelligence;
    private final ProjectWorkService work;
    private final AuthenticatedUserResolver users;
    public ProjectWorkController(ProjectIntelligenceService intelligence,ProjectWorkService work,AuthenticatedUserResolver users) {
        this.intelligence=intelligence;this.work=work;this.users=users;
    }
    @GetMapping("/project-intelligence") public Summary summary(@PathVariable UUID projectId,Authentication auth) {return intelligence.summary(projectId,users.requireActiveUser(auth));}
    @GetMapping("/work/requirements") public List<Requirement> requirements(@PathVariable UUID projectId,Authentication auth) {return work.requirements(projectId,users.requireActiveUser(auth));}
    @PostMapping("/work/requirements") @ResponseStatus(HttpStatus.CREATED)
    public Requirement createRequirement(@PathVariable UUID projectId,Authentication auth,@Valid @RequestBody RequirementInput input) {return work.createRequirement(projectId,users.requireActiveUser(auth),input);}
    @PutMapping("/work/requirements/{id}") public Requirement updateRequirement(@PathVariable UUID projectId,@PathVariable UUID id,Authentication auth,@Valid @RequestBody RequirementInput input) {return work.updateRequirement(projectId,id,users.requireActiveUser(auth),input);}
    @GetMapping("/work/records") public List<WorkRecord> records(@PathVariable UUID projectId,Authentication auth) {return work.records(projectId,users.requireActiveUser(auth));}
    @PostMapping("/work/records") @ResponseStatus(HttpStatus.CREATED)
    public WorkRecord createRecord(@PathVariable UUID projectId,Authentication auth,@Valid @RequestBody WorkInput input) {return work.createRecord(projectId,users.requireActiveUser(auth),input);}
    @PutMapping("/work/records/{id}") public WorkRecord updateRecord(@PathVariable UUID projectId,@PathVariable UUID id,Authentication auth,@Valid @RequestBody WorkInput input) {return work.updateRecord(projectId,id,users.requireActiveUser(auth),input);}
}
