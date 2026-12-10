package com.researchassistant.researchdesign.controller;

import com.researchassistant.common.enums.ContentOrigin;
import com.researchassistant.identity.entity.User;
import com.researchassistant.identity.service.AuthenticatedUserResolver;
import com.researchassistant.project.entity.ResearchProject;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.researchdesign.entity.ResearchHypothesis;
import com.researchassistant.researchdesign.entity.ResearchObjective;
import com.researchassistant.researchdesign.entity.ResearchObjectiveType;
import com.researchassistant.researchdesign.entity.ResearchProblem;
import com.researchassistant.researchdesign.entity.ResearchQuestion;
import com.researchassistant.researchdesign.repository.ResearchHypothesisRepository;
import com.researchassistant.researchdesign.repository.ResearchObjectiveRepository;
import com.researchassistant.researchdesign.repository.ResearchProblemRepository;
import com.researchassistant.researchdesign.repository.ResearchQuestionRepository;
import com.researchassistant.project.repository.ResearchProjectRepository;
import com.researchassistant.rag.dto.request.SubmitRagQueryRequest;
import com.researchassistant.rag.dto.response.GroundedAnswerResponse;
import com.researchassistant.rag.scope.RetrievalScopeType;
import com.researchassistant.rag.service.RagQueryService;
import com.researchassistant.researchdesign.service.ResearchDesignExportService;
import com.researchassistant.reference.entity.ProjectReference;
import com.researchassistant.reference.entity.ProjectReferenceStatus;
import com.researchassistant.reference.repository.ProjectReferenceRepository;
import com.researchassistant.reference.repository.ReferenceSourceLinkRepository;
import jakarta.validation.Valid;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/research-design")
public class ResearchDesignController {
    private final AuthenticatedUserResolver userResolver;
    private final ProjectAuthorizationService authorizationService;
    private final ResearchProblemRepository problemRepository;
    private final ResearchObjectiveRepository objectiveRepository;
    private final ResearchQuestionRepository questionRepository;
    private final ResearchHypothesisRepository hypothesisRepository;
    private final ResearchProjectRepository projectRepository;
    private final ResearchDesignExportService exportService;
    private final ObjectProvider<RagQueryService> ragQueryServiceProvider;
    private final ProjectReferenceRepository projectReferenceRepository;
    private final ReferenceSourceLinkRepository sourceLinkRepository;

    public ResearchDesignController(
            AuthenticatedUserResolver userResolver,
            ProjectAuthorizationService authorizationService,
            ResearchProblemRepository problemRepository,
            ResearchObjectiveRepository objectiveRepository,
            ResearchQuestionRepository questionRepository,
            ResearchHypothesisRepository hypothesisRepository,
            ResearchProjectRepository projectRepository,
            ResearchDesignExportService exportService,
            ObjectProvider<RagQueryService> ragQueryServiceProvider,
            ProjectReferenceRepository projectReferenceRepository,
            ReferenceSourceLinkRepository sourceLinkRepository
    ) {
        this.userResolver = userResolver;
        this.authorizationService = authorizationService;
        this.problemRepository = problemRepository;
        this.objectiveRepository = objectiveRepository;
        this.questionRepository = questionRepository;
        this.hypothesisRepository = hypothesisRepository;
        this.projectRepository = projectRepository;
        this.exportService = exportService;
        this.ragQueryServiceProvider = ragQueryServiceProvider;
        this.projectReferenceRepository = projectReferenceRepository;
        this.sourceLinkRepository = sourceLinkRepository;
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.analysis.service.AcademicSectionGenerationService academicGeneration;

    @GetMapping
    @Transactional(readOnly = true)
    public ResearchDesignResponse get(Authentication authentication, @PathVariable UUID projectId) {
        User user = userResolver.requireActiveUser(authentication);
        authorizationService.requireProjectViewer(projectId, user);
        return response(projectId);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            Authentication authentication,
            @PathVariable UUID projectId,
            @RequestParam(defaultValue = "docx") String format
    ) {
        User user = userResolver.requireActiveUser(authentication);
        ResearchDesignExportService.ExportResult result = exportService.exportResearchDesign(projectId, format, user);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + result.filename() + "\"")
                .contentType(MediaType.parseMediaType(result.contentType()))
                .body(result.content());
    }

    @PostMapping("/generate")
    public GenerateResearchDesignResponse generate(Authentication authentication,@PathVariable UUID projectId,
            @RequestBody(required=false) GenerateResearchDesignRequest request) {
        User user=userResolver.requireActiveUser(authentication);
        ResearchProject project=authorizationService.requireProjectEditor(projectId,user).project();
        Set<UUID> selected=request==null||request.documentIds()==null?Set.of():new LinkedHashSet<>(request.documentIds());
        String instructions="""
                Produce a REVIEWABLE design/setup draft for this project's actual discipline and workspace.
                Use the common project context. Preserve stored objectives/questions as authoritative decisions;
                propose additions separately. Do not invent a gap, population, methods, technology or completed work.
                Return labeled sections [PROBLEM STATEMENT], [RESEARCH AIM], [SPECIFIC OBJECTIVES],
                [RESEARCH QUESTIONS], [HYPOTHESES]. Use only relevant items, not a fixed count.
                Hypotheses are optional and require a supplied hypothesis-testing design; otherwise leave that
                section empty. For coursework, follow the assignment and do not impose full research architecture.
                This is a preview. Nothing will be saved until the researcher explicitly saves the reviewed fields.
                """+java.util.Objects.toString(request==null?null:request.instructions(),"");
        var draft=academicGeneration.generate(new com.researchassistant.analysis.service.AcademicSectionGenerationService.AcademicSectionGenerationContext(
                project.getWorkspace().getId(),project.getWorkspaceType(),projectId,project.getAcademicProjectType(),null,null,
                com.researchassistant.analysis.entity.ReportSectionType.CUSTOM,com.researchassistant.analysis.entity.SectionSemanticPurpose.CUSTOM,
                selected.isEmpty()?com.researchassistant.analysis.entity.SectionGenerationPolicy.PROJECT_DERIVED_AI:com.researchassistant.analysis.entity.SectionGenerationPolicy.SOURCE_GROUNDED_AI,
                "Project / Study Design Setup",null,null,project.getTitle(),project.getDescription(),project.getResearchAim(),List.of(),List.of(),null,project.getStudyArea(),project.getResearchType(),null,0,0,
                "Follow the active project and institution instructions; no fixed discipline or questionnaire is assumed.",selected.isEmpty()?"NONE":"SELECTED_DOCUMENTS",selected,instructions,10,"PREVIEW"),user);
        String body=draft.draftText();
        return new GenerateResearchDesignResponse(java.util.Objects.toString(extractSection(body,"PROBLEM STATEMENT"),""),
                java.util.Objects.toString(extractSection(body,"RESEARCH AIM"),""),extractNumberedList(body,"SPECIFIC OBJECTIVES"),extractNumberedList(body,"RESEARCH QUESTIONS"),extractNumberedList(body,"HYPOTHESES"));
    }

    @PutMapping
    @Transactional
    public ResearchDesignResponse save(
            Authentication authentication,
            @PathVariable UUID projectId,
            @Valid @RequestBody SaveResearchDesignRequest request
    ) {
        User user = userResolver.requireActiveUser(authentication);
        ResearchProject project = authorizationService.requireProjectEditor(projectId, user).project();

        if (request.problemStatement() != null && !request.problemStatement().isBlank()) {
            List<ResearchProblem> problems = problemRepository.findAllByProjectId(projectId);
            ResearchProblem problem = problems.stream()
                    .max(Comparator.comparing(ResearchProblem::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                    .orElseGet(ResearchProblem::new);
            if (problem.getProject() == null) {
                problem.setProject(project);
                problem.setCreatedBy(user);
                problem.setOrigin(ContentOrigin.USER);
                problem.setCreatedAt(OffsetDateTime.now());
            }
            problem.setStatement(request.problemStatement().trim());
            problemRepository.save(problem);
        }

        upsertObjectives(project, user, request.objectives());
        upsertQuestions(project, user, request.questions());
        upsertHypotheses(project, user, request.hypotheses());

        return response(projectId);
    }

    private void upsertObjectives(ResearchProject project, User user, List<String> values) {
        List<String> cleaned = clean(values);
        List<ResearchObjective> existing = objectiveRepository.findAllByProjectId(project.getId()).stream()
                .sorted(Comparator.comparingInt(ResearchObjective::getDisplayOrder))
                .toList();
        for (int i = 0; i < cleaned.size(); i++) {
            ResearchObjective objective = i < existing.size() ? existing.get(i) : new ResearchObjective();
            if (objective.getProject() == null) {
                objective.setProject(project);
                objective.setCreatedBy(user);
                objective.setOrigin(ContentOrigin.USER);
            }
            objective.setType(i == 0 ? ResearchObjectiveType.GENERAL : ResearchObjectiveType.SPECIFIC);
            objective.setText(cleaned.get(i));
            objective.setDisplayOrder(i + 1);
            objectiveRepository.save(objective);
        }
    }

    private void upsertQuestions(ResearchProject project, User user, List<String> values) {
        List<String> cleaned = clean(values);
        List<ResearchQuestion> existing = questionRepository.findAllByProjectId(project.getId()).stream()
                .sorted(Comparator.comparingInt(ResearchQuestion::getDisplayOrder))
                .toList();
        for (int i = 0; i < cleaned.size(); i++) {
            ResearchQuestion question = i < existing.size() ? existing.get(i) : new ResearchQuestion();
            if (question.getProject() == null) {
                question.setProject(project);
                question.setCreatedBy(user);
                question.setOrigin(ContentOrigin.USER);
            }
            question.setText(cleaned.get(i));
            question.setDisplayOrder(i + 1);
            questionRepository.save(question);
        }
    }

    private void upsertHypotheses(ResearchProject project, User user, List<String> values) {
        List<String> cleaned = clean(values);
        List<ResearchHypothesis> existing = hypothesisRepository.findAllByProjectId(project.getId()).stream()
                .sorted(Comparator.comparing(ResearchHypothesis::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        for (int i = 0; i < cleaned.size(); i++) {
            ResearchHypothesis hypothesis = i < existing.size() ? existing.get(i) : new ResearchHypothesis();
            if (hypothesis.getProject() == null) {
                hypothesis.setProject(project);
                hypothesis.setCreatedBy(user);
                hypothesis.setOrigin(ContentOrigin.USER);
            }
            hypothesis.setText(cleaned.get(i));
            hypothesisRepository.save(hypothesis);
        }
    }

    private ResearchDesignResponse response(UUID projectId) {
        String problem = problemRepository.findAllByProjectId(projectId).stream()
                .max(Comparator.comparing(ResearchProblem::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(ResearchProblem::getStatement)
                .orElse("");
        List<DesignTextItem> objectives = objectiveRepository.findAllByProjectId(projectId).stream()
                .sorted(Comparator.comparingInt(ResearchObjective::getDisplayOrder))
                .map(item -> new DesignTextItem(item.getId(), item.getText(), item.getDisplayOrder(), item.getOrigin()))
                .toList();
        List<DesignTextItem> questions = questionRepository.findAllByProjectId(projectId).stream()
                .sorted(Comparator.comparingInt(ResearchQuestion::getDisplayOrder))
                .map(item -> new DesignTextItem(item.getId(), item.getText(), item.getDisplayOrder(), item.getOrigin()))
                .toList();
        List<DesignTextItem> hypotheses = hypothesisRepository.findAllByProjectId(projectId).stream()
                .sorted(Comparator.comparing(ResearchHypothesis::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(item -> new DesignTextItem(item.getId(), item.getText(), 0, item.getOrigin()))
                .toList();
        return new ResearchDesignResponse(problem, objectives, questions, hypotheses);
    }

    private List<String> clean(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .map(value -> value == null ? "" : value.trim())
                .filter(value -> !value.isBlank())
                .toList();
    }

    private String extractSection(String text, String heading) {
        if (text == null || text.isBlank()) return null;
        Pattern p = Pattern.compile("(?i)\\[" + Pattern.quote(heading) + "\\]([\\s\\S]*?)(?=\\[[A-Z\\s]+\\]|$)");
        Matcher m = p.matcher(text);
        if (m.find()) {
            return m.group(1).trim();
        }
        return null;
    }

    private List<String> extractNumberedList(String text, String heading) {
        String sec = extractSection(text, heading);
        if (sec == null || sec.isBlank()) return List.of();
        List<String> result = new ArrayList<>();
        for (String line : sec.split("\\n")) {
            String trimmed = line.trim();
            if (trimmed.matches("^(?:\\d+\\.|[•\\-*]|(?:RQ|H)\\d+:?)\\s+.*")) {
                String clean = trimmed.replaceAll("^(?:\\d+\\.|[•\\-*]|(?:RQ|H)\\d+:?)\\s*", "").trim();
                if (!clean.isBlank()) result.add(clean);
            } else if (!trimmed.isBlank() && result.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    public record GenerateResearchDesignRequest(List<UUID> documentIds, String instructions) {}
    public record GenerateResearchDesignResponse(
            String problemStatement,
            String researchAim,
            List<String> objectives,
            List<String> questions,
            List<String> hypotheses
    ) {}

    public record SaveResearchDesignRequest(
            String problemStatement,
            List<String> objectives,
            List<String> questions,
            List<String> hypotheses
    ) {}

    public record ResearchDesignResponse(
            String problemStatement,
            List<DesignTextItem> objectives,
            List<DesignTextItem> questions,
            List<DesignTextItem> hypotheses
    ) {}

    public record DesignTextItem(UUID id, String text, int displayOrder, ContentOrigin origin) {}
}
