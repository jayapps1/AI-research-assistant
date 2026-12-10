package com.researchassistant.project.service;

import com.researchassistant.identity.entity.User;
import com.researchassistant.project.entity.ResearchProjectStatus;
import com.researchassistant.project.exception.InvalidProjectOperationException;
import com.researchassistant.project.repository.ResearchProjectRepository;
import com.researchassistant.security.audit.*;
import com.researchassistant.audit.*;
import com.researchassistant.cache.CacheInvalidationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.dao.DataAccessException;
import com.researchassistant.common.error.CodedApiException;
import org.springframework.http.HttpStatus;
import org.slf4j.LoggerFactory;
import java.util.*;

@Service
public class ProjectPurgeService {
    private final ProjectAuthorizationService authorization;
    private final ProjectPurgeGraph graph;
    private final ProjectStorageCleanupService files;
    private final JdbcTemplate jdbc;
    private final EntityManager entities;
    private final SecurityAuditService securityAudit;
    private final AuditEventService audit;
    private final CacheInvalidationService caches;
    private final ObjectMapper json;
    private final com.researchassistant.reference.service.ReferenceCanonicalCleanupService references;

    public ProjectPurgeService(ProjectAuthorizationService authorization,ProjectPurgeGraph graph,ProjectStorageCleanupService files,
            JdbcTemplate jdbc,EntityManager entities,SecurityAuditService securityAudit,AuditEventService audit,
            CacheInvalidationService caches,ObjectMapper json,com.researchassistant.reference.service.ReferenceCanonicalCleanupService references) {
        this.authorization=authorization;this.graph=graph;this.files=files;this.jdbc=jdbc;this.entities=entities;
        this.securityAudit=securityAudit;this.audit=audit;this.caches=caches;this.json=json;
        this.references=references;
    }

    @Transactional
    public PurgeResult purge(UUID projectId,User user,String confirmation) {
        var project=authorization.requireProjectAdminAccess(projectId,user).project();
        jdbc.queryForObject("select id from research_projects where id=? for update",UUID.class,projectId);
        entities.refresh(project); // recheck state after locking against concurrent restore
        if(project.getStatus()!=ResearchProjectStatus.TRASHED)throw new InvalidProjectOperationException("Only trashed projects can be permanently deleted.");
        String token=confirmation==null?"":confirmation.trim();
        if(!"DELETE".equals(token) && !project.getTitle().equals(token))throw new InvalidProjectOperationException("Permanent delete confirmation did not match.");
        var workspace=project.getWorkspace(); UUID actorId=user.getId();
        entities.flush();
        PurgeResult result;
        try {
            var referenceCandidates=references.projectCandidates(projectId);
            var plan=graph.plan(projectId);
            var counts=graph.counts(plan);
            var candidates=files.collect(plan,projectId);
            graph.delete(plan);
            int canonicalDeleted=references.deleteUnreferenced(referenceCandidates);
            files.enqueue(candidates,plan,projectId);
            long scheduled=jdbc.queryForObject("select count(*) from project_storage_cleanup where deleted_project_id=?",Long.class,projectId);
            result=new PurgeResult(counts.getOrDefault("project_references",0L),counts.getOrDefault("research_report_citations",0L),
                    counts.getOrDefault("rag_query_evidence",0L)+counts.getOrDefault("answer_citations",0L),counts.getOrDefault("documents",0L),
                    counts.getOrDefault("rag_queries",0L)+counts.getOrDefault("rag_conversations",0L),scheduled,counts.getOrDefault("research_reports",0L),canonicalDeleted,Map.copyOf(counts));
            // Existing audit and billing project FKs are already ON DELETE SET NULL.
            entities.clear();
            String snapshot=json.writeValueAsString(Map.of("deletedProjectId",projectId,"purgeResult",result));
            audit.record(actorId,"USER",workspace,null,AuditEventType.PROJECT_PERMANENTLY_DELETED,"ResearchProject",projectId,snapshot);
            securityAudit.record(actorId,SecurityAuditEventType.RESEARCH_PROJECT_PERMANENTLY_DELETED);
        } catch(CodedApiException failure) {
            LoggerFactory.getLogger(getClass()).warn("Project purge outcome=ROLLED_BACK projectId={} actorId={} timestamp={} failureCode={}",
                    projectId, actorId, java.time.Instant.now(), failure.getCode());
            throw failure;
        } catch(DataAccessException failure) {
            LoggerFactory.getLogger(getClass()).error("Atomic project purge failed: projectId={} databaseCause={}",projectId,
                    Objects.toString(failure.getMostSpecificCause().getMessage(), "unknown constraint").split("\\R",2)[0]);
            throw new CodedApiException(HttpStatus.CONFLICT,
                    failure instanceof org.springframework.dao.DataIntegrityViolationException
                            ? CodedApiException.PROJECT_PURGE_DEPENDENCY_FAILURE : "PROJECT_PURGE_DATABASE_FAILURE",
                    "Project purge rolled back because a database dependency prevented deletion. Use the request ID when reporting this failure.",
                    Map.of("projectId", projectId.toString()), failure);
        } catch(com.fasterxml.jackson.core.JsonProcessingException failure) { throw new IllegalStateException("Purge audit snapshot could not be recorded.",failure); }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization(){
            @Override public void afterCommit(){
                try { caches.evictPurgedProject(projectId); } catch(Exception failure) {
                    LoggerFactory.getLogger(ProjectPurgeService.class).warn("Committed purge cache invalidation deferred: projectId={}",projectId);
                }
                try {files.process(projectId);}catch(Exception failure){
                    LoggerFactory.getLogger(ProjectPurgeService.class).warn("Committed project purge has pending file cleanup: projectId={}",projectId);
                }
            }
        });
        return result;
    }
    public record PurgeResult(long referencesDeleted,long citationUsagesDeleted,long evidenceBindingsDeleted,long documentsDeleted,
            long ragRecordsDeleted,long storageObjectsScheduledForCleanup,long reportsDeleted,int canonicalReferencesDeleted,Map<String,Long> tableCounts) {}
}
