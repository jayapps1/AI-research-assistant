package com.researchassistant.analysis.service;

import com.researchassistant.analysis.entity.*;
import com.researchassistant.identity.entity.User;
import com.researchassistant.project.service.ProjectAuthorizationService;
import com.researchassistant.cache.CacheInvalidationService;
import jakarta.validation.constraints.NotNull;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.*;

/** Reviewed project understanding; source-query provenance stays in the existing RAG graph. */
@Service
public class ProjectGapService {
    public record GapView(UUID projectId, String text, String status, String confidence,
                          String reason, UUID queryId, int revision) {}
    public record GenerateGapRequest(UUID reportId, String sourceScope, Set<UUID> documentIds, String instructions) {}
    public record ReviewGapRequest(@NotNull String action, String text, @NotNull Integer expectedRevision) {}
    private final JdbcTemplate jdbc;
    private final ProjectAuthorizationService authorization;
    private final AcademicSectionGenerationService generation;
    private final CacheInvalidationService caches;
    private final TransactionTemplate tx;
    private final ReportRichTextService richText;
    private final com.researchassistant.audit.AuditEventService audit;

    public ProjectGapService(JdbcTemplate jdbc, ProjectAuthorizationService authorization,
                             @Lazy AcademicSectionGenerationService generation, CacheInvalidationService caches,
                             PlatformTransactionManager transactions, ReportRichTextService richText, com.researchassistant.audit.AuditEventService audit) {
        this.jdbc = jdbc; this.authorization = authorization; this.generation = generation;
        this.caches = caches; this.tx = new TransactionTemplate(transactions); this.richText=richText; this.audit=audit;
    }

    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.reference.metadata.ReferenceMetadataAssessmentService metadataQuality;
    @org.springframework.beans.factory.annotation.Autowired
    private com.researchassistant.reference.repository.ProjectReferenceRepository references;

    public GapView get(UUID projectId, User user) {
        return tx.execute(status -> { authorization.requireProjectViewer(projectId, user); return display(find(projectId)); });
    }

    private GapView display(GapView gap) {
        if (gap == null) return null;
        String text=richText.documentJsonToRenderedMarkdown(richText.markdownToDocumentJson(gap.text()));
        return new GapView(gap.projectId(),text,gap.status(),gap.confidence(),gap.reason(),gap.queryId(),gap.revision());
    }

    private GapView find(UUID id) {
        var rows = jdbc.query("select * from project_gaps where project_id=?", (rs, n) -> new GapView(id,
                "ACCEPTED".equals(rs.getString("status")) ? rs.getString("approved_text") : rs.getString("candidate_text"),
                rs.getString("status"), rs.getString("confidence"), rs.getString("confidence_reason"),
                rs.getObject("query_id", UUID.class), rs.getInt("revision")), id);
        if (!rows.isEmpty() && "ACCEPTED".equals(rows.getFirst().status())) return rows.getFirst();
        // Already approved template sections remain authoritative; no duplicate gap is required.
        var approved = jdbc.queryForList("""
                select s.content from research_report_sections s
                join research_report_chapters c on c.id=s.chapter_id join research_reports r on r.id=c.report_id
                where r.project_id=? and s.status='ACCEPTED' and s.semantic_purpose='RESEARCH_GAP'
                and coalesce(s.content,'')<>'' order by s.updated_at desc limit 1
                """, String.class, id);
        return approved.isEmpty() ? (rows.isEmpty() ? null : rows.getFirst()) : new GapView(id, approved.getFirst(), "ACCEPTED", "MODERATE",
                "Existing user-approved gap section; confidence requires evidence review.", null, 0);
    }

    public String context(UUID id) {
        GapView gap = find(id);
        if (gap == null || !"ACCEPTED".equals(gap.status()))
            return "\nNo approved gap exists. Identify a provisional evidence-bounded gap where relevant; do not invent absence or treat a provisional gap as approved.\n";
        return "\nAPPROVED PROJECT GAP (user-reviewed project context; external claims still require source support):\n" + gap.text() + "\n";
    }

    public GapView generate(UUID projectId, User user, GenerateGapRequest request) {
        var context = tx.execute(status -> {
            var project = authorization.requireProjectEditor(projectId, user).project();
            GapView previous = find(projectId);
            if (previous != null && "ACCEPTED".equals(previous.status()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Review the accepted gap explicitly before replacing it.");
            return new AcademicSectionGenerationService.AcademicSectionGenerationContext(
                    project.getWorkspace().getId(), project.getWorkspaceType(), projectId, project.getAcademicProjectType(),
                    request.reportId(), null, ReportSectionType.RESEARCH_GAP, SectionSemanticPurpose.RESEARCH_GAP,
                    SectionGenerationPolicy.SOURCE_GROUNDED_AI, "Provisional Research / System Gap", null, "Reviewed Evidence",
                    project.getTitle(), project.getDescription(), project.getResearchAim(),
                    jdbc.queryForList("select text from research_objectives where project_id=? order by display_order", String.class, projectId),
                    jdbc.queryForList("select text from research_questions where project_id=? order by display_order", String.class, projectId),
                    String.join("\n", jdbc.queryForList("select statement from research_problems where project_id=?", String.class, projectId)),
                    project.getStudyArea(), project.getResearchType(), null, 0, 0,
                    "Derive a provisional, evidence-bounded gap. Consider empirical, contextual, methodological, theoretical, design/performance, market/process, integration, stakeholder or implementation limitations only where supported. Technology is not the default. "+com.researchassistant.academic.context.AcademicTypePolicies.resolve(project.getWorkspaceType(),project.getAcademicProjectType()).guidance()+" Do not assert universal absence or unverified system capabilities.",
                    request.sourceScope() == null ? "ALL_PROJECT_DOCUMENTS" : request.sourceScope(),
                    request.documentIds() == null ? Set.of() : request.documentIds(),
                    Objects.toString(request.instructions(), "") + "\n" + matrixContext(projectId), 12, "PREVIEW");
        });
        var draft = generation.generate(context, user); // existing provider, billing, selected-source and citation pipeline
        if (draft.citations().isEmpty()) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                "A defensible gap needs relevant source evidence. Add literature or comparable-system documentation and retry.");
        String body = generation.canonicalPreview(draft.previewQueryId(), user);
        validateBoundedGap(body);
        long sources = draft.citations().stream().map(c -> c.documentId()).distinct().count();
        return tx.execute(status -> {
            var currentProject=authorization.requireProjectEditor(projectId, user).project();
            jdbc.queryForObject("select id from research_projects where id=? for update", UUID.class, projectId);
            long ready=references.findAllByProjectIdAndStatusOrderByCitationKeyAsc(projectId,com.researchassistant.reference.entity.ProjectReferenceStatus.ACTIVE).stream()
                .filter(ref->metadataQuality.assess(ref.getReference()).citationReady())
                .filter(ref->jdbc.queryForObject("select count(*) from rag_query_evidence e join reference_source_links l on l.document_id=e.document_id where e.query_id=? and l.reference_id=?",Long.class,draft.previewQueryId(),ref.getReference().getId())>0).map(ref->ref.getReference().getId()).distinct().count();
            long comparable=jdbc.queryForObject("select count(distinct document_id) from rag_query_evidence where query_id=? and (semantic_score>=0.65 or rerank_score>=0.65)",Long.class,draft.previewQueryId());
            boolean systemClaim=body.matches("(?is).*\\b(?:existing systems?|platforms?|technology)\\b.*");
            boolean systems=jdbc.queryForObject("select count(*) from rag_query_evidence e join documents d on d.id=e.document_id where e.query_id=? and d.project_id=? and d.source_type in ('OFFICIAL_SYSTEM_DOCUMENTATION','VERIFIED_SYSTEM_EVALUATION')",Long.class,draft.previewQueryId(),projectId)>0;
            var confidence=com.researchassistant.academic.quality.GapConfidencePolicy.assess(sources,ready,comparable,systemClaim,systems);
            GapView current = find(projectId);
            if (current != null && "ACCEPTED".equals(current.status()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "An accepted gap was saved while generation was running; it was preserved.");
            jdbc.update("""
                    insert into project_gaps(project_id,candidate_text,status,confidence,confidence_reason,query_id)
                    values (?,?,'PROVISIONAL',?,?,?) on conflict(project_id) do update set
                    candidate_text=excluded.candidate_text,status='PROVISIONAL',confidence=excluded.confidence,
                    confidence_reason=excluded.confidence_reason,query_id=excluded.query_id,
                    approved_text=null,reviewed_by=null,revision=project_gaps.revision+1,updated_at=now()
                    """, projectId, body, confidence.level(),
                    confidence.reason(), draft.previewQueryId());
            return display(find(projectId));
        });
    }

    static String confidenceReason(long sources) {
        return com.researchassistant.academic.quality.GapConfidencePolicy.assess(sources,0,0,false,false).reason();
    }

    static void validateBoundedGap(String text) {
        if (text.matches("(?is).*\\b(?:no existing (?:system|platform)|no previous stud(?:y|ies)|no research (?:exists|has|on)|no platform (?:supports|integrates))\\b.*"))
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "The draft asserts unsupported universal absence. Regenerate with claims bounded to the reviewed evidence.");
    }

    private String matrixContext(UUID projectId) {
        var rows = jdbc.queryForList("select markdown_table from literature_matrices where project_id=? order by updated_at desc nulls last limit 1", String.class, projectId);
        String matrix = rows.isEmpty() ? "" : Objects.toString(rows.getFirst(), "");
        return "Stored literature matrix (project notes; verify against sources):\n" + matrix.substring(0, Math.min(3500, matrix.length()));
    }

    public GapView review(UUID projectId, User user, ReviewGapRequest request) {
        return tx.execute(status -> {
            authorization.requireProjectEditor(projectId, user);
            jdbc.queryForObject("select id from research_projects where id=? for update", UUID.class, projectId);
            GapView current = find(projectId);
            if (current == null || current.revision() != request.expectedRevision() || current.revision() == 0)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The gap changed; reload before reviewing. Existing approved report gaps can be edited in the section editor.");
            String action = request.action().toUpperCase(Locale.ROOT);
            if (!Set.of("ACCEPT", "REJECT").contains(action)) throw new IllegalArgumentException("Choose ACCEPT or REJECT.");
            String text = request.text() == null ? current.text() : request.text().trim();
            if (text.isBlank()) throw new IllegalArgumentException("A gap cannot be empty.");
            validateBoundedGap(text);
            jdbc.update("update project_gaps set approved_text=?, status=?, reviewed_by=?, revision=revision+1,updated_at=now() where project_id=?",
                    text, "ACCEPT".equals(action) ? "ACCEPTED" : "REJECTED", user.getId(), projectId);
            audit.record(user.getId(),"USER",null,null,com.researchassistant.audit.AuditEventType.PROJECT_GAP_REVIEWED,
                    "ResearchProject",projectId,"{\"action\":\""+action+"\"}");
            caches.evictProjectMetadata(projectId);
            return display(find(projectId));
        });
    }
}
