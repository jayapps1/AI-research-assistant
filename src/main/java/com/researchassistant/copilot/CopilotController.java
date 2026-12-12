package com.researchassistant.copilot;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import com.researchassistant.rag.dto.response.GroundedAnswerResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import jakarta.validation.Valid;
import java.util.UUID;
import static com.researchassistant.copilot.CopilotDtos.*;
@RestController
@RequestMapping("/api/v1/projects/{projectId}/copilot")
public class CopilotController {
    private final CopilotContextService contexts;private final CopilotActionService actions;private final AuthenticatedUserResolver users;
    public CopilotController(CopilotContextService contexts,CopilotActionService actions,AuthenticatedUserResolver users) {this.contexts=contexts;this.actions=actions;this.users=users;}
    @PostMapping("/context") public Context context(@PathVariable UUID projectId,Authentication auth,@Valid @RequestBody Selection selection) {return contexts.context(projectId,users.requireActiveUser(auth),selection);}
    @PostMapping("/ask") public GroundedAnswerResponse ask(@PathVariable UUID projectId,Authentication auth,@Valid @RequestBody Ask input) {return actions.ask(projectId,users.requireActiveUser(auth),input);}
}
