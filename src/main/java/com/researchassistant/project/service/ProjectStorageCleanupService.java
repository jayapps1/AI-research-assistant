package com.researchassistant.project.service;

import com.researchassistant.common.storage.ObjectStorageService;
import com.researchassistant.document.storage.DocumentStorageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.slf4j.LoggerFactory;
import java.nio.file.*;
import java.util.*;

/** Durable, idempotent post-commit binary cleanup. Never deletes a currently referenced key. */
@Service
public class ProjectStorageCleanupService {
    record FileCandidate(String key, String backend, String provider) {}
    record StorageCandidate(UUID id, String key, String provider) {}
    record Candidates(Set<FileCandidate> files, List<StorageCandidate> objects) {}
    private final JdbcTemplate jdbc;
    private final ObjectStorageService objects;
    private final DocumentStorageService documents;
    private final Path datasetRoot;
    private final TransactionTemplate cleanupTx;

    public ProjectStorageCleanupService(JdbcTemplate jdbc, ObjectStorageService objects, DocumentStorageService documents,
            PlatformTransactionManager transactions, @Value("${app.dataset.import.storage-dir:./data/dataset-imports}") String datasetDirectory) {
        this.jdbc=jdbc; this.objects=objects; this.documents=documents;
        this.datasetRoot=Path.of(datasetDirectory).toAbsolutePath().normalize();
        this.cleanupTx=new TransactionTemplate(transactions);
        cleanupTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    Candidates collect(ProjectPurgeGraph.Plan plan, UUID projectId) {
        Set<FileCandidate> files=new LinkedHashSet<>();
        Map<String,String> backends=Map.of("document_versions","DOCUMENT", "project_evidence","OBJECT",
                "report_export_jobs","OBJECT", "dataset_import_jobs","DATASET", "reference_import_jobs","OBJECT");
        for (var entry:backends.entrySet()) {
            jdbc.query("select storage_key from "+plan.rows(entry.getKey())+" where storage_key is not null", rs -> {
                String provider=entry.getValue().equals("DATASET") ? "LOCAL" : objects.provider().name();
                files.add(new FileCandidate(rs.getString(1),entry.getValue(),provider));
            });
        }
        Set<UUID> ids=new HashSet<>(jdbc.queryForList("select id from storage_objects where project_id=?",UUID.class,projectId));
        for (String table:List.of("document_versions","project_evidence","report_export_jobs","academic_document_guidelines","conversation_attachments")) {
            ids.addAll(jdbc.queryForList("select storage_object_id from "+plan.rows(table)+" where storage_object_id is not null",UUID.class));
        }
        List<StorageCandidate> metadata=new ArrayList<>();
        for(UUID id:ids) metadata.addAll(jdbc.query("select id,storage_key,provider from storage_objects where id=? for update",
                (rs,n)->new StorageCandidate(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3)),id));
        return new Candidates(files,metadata);
    }

    void enqueue(Candidates candidates, ProjectPurgeGraph.Plan plan, UUID projectId) {
        Set<FileCandidate> files=new LinkedHashSet<>(candidates.files());
        for (StorageCandidate object:candidates.objects()) {
            boolean referenced=plan.foreignKeys().stream().filter(k->k.parent().equals("storage_objects"))
                    .anyMatch(k->Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public."+k.child()+" where "+k.column()+"=?)",Boolean.class,object.id())));
            if (referenced) continue;
            jdbc.update("delete from storage_objects where id=?",object.id());
            boolean document=files.stream().anyMatch(f->f.key().equals(object.key()) && f.backend().equals("DOCUMENT"));
            files.add(new FileCandidate(object.key(),document?"DOCUMENT":"OBJECT",object.provider()));
        }
        for(FileCandidate file:files) {
            if (referencedKey(file.key())) continue;
            jdbc.update("""
                    insert into project_storage_cleanup(id,deleted_project_id,storage_key,storage_backend,provider)
                    values (?,?,?,?,?) on conflict(deleted_project_id,storage_key,storage_backend) do nothing
                    """,UUID.randomUUID(),projectId,file.key(),file.backend(),file.provider());
        }
    }

    boolean referencedKey(String key) {
        var tables=jdbc.queryForList("select table_name from information_schema.columns where table_schema='public' and column_name='storage_key' and table_name<>'project_storage_cleanup'",String.class);
        return tables.stream().anyMatch(t->Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public."
                +ProjectPurgeGraph.identifier(t)+" where storage_key=?)",Boolean.class,key)));
    }

    @Scheduled(fixedDelayString="${app.project-purge.cleanup-delay-ms:60000}", initialDelayString="${app.project-purge.cleanup-delay-ms:60000}")
    public void retryPending() { process(null); }

    public void process(UUID projectId) {
        // Each object has its own committed result; a failed object never undoes a successful purge.
        for(int i=0;i<20;i++) {
            Boolean more=cleanupTx.execute(tx->{
                var rows=jdbc.queryForList("select * from project_storage_cleanup where completed_at is null and next_attempt_at<=now()"
                        +(projectId==null?"":" and deleted_project_id=?")+" order by created_at for update skip locked limit 1",
                        projectId==null?new Object[]{}:new Object[]{projectId});
                if(rows.isEmpty())return false;
                var row=rows.getFirst(); UUID id=(UUID)row.get("id"); String key=(String)row.get("storage_key");
                try {
                    if(referencedKey(key)) {
                        jdbc.update("update project_storage_cleanup set completed_at=now(),last_error_code='SHARED_RESOURCE_RETAINED' where id=?",id);
                        return true;
                    }
                    String backend=(String)row.get("storage_backend");
                    if(!"DATASET".equals(backend) && !objects.provider().name().equals(row.get("provider")))
                        throw new IllegalStateException("STORAGE_PROVIDER_UNAVAILABLE");
                    switch(backend) {
                        case "DOCUMENT" -> documents.delete(key);
                        case "OBJECT" -> objects.delete(key);
                        case "DATASET" -> {
                            Path path=datasetRoot.resolve(key).toAbsolutePath().normalize();
                            if(!path.startsWith(datasetRoot) || path.equals(datasetRoot))throw new IllegalArgumentException("INVALID_STORAGE_PATH");
                            Files.deleteIfExists(path);
                        }
                        default -> throw new IllegalStateException("UNKNOWN_STORAGE_BACKEND");
                    }
                    jdbc.update("update project_storage_cleanup set attempts=attempts+1,completed_at=now(),last_error_code=null where id=?",id);
                } catch(Exception failure) {
                    jdbc.update("update project_storage_cleanup set attempts=attempts+1,next_attempt_at=now()+interval '5 minutes',last_error_code=? where id=?","PROJECT_PURGE_STORAGE_FAILURE",id);
                    LoggerFactory.getLogger(getClass()).warn("Project file cleanup deferred: cleanupId={} errorType={}",id,failure.getClass().getSimpleName());
                }
                return true;
            });
            if(!Boolean.TRUE.equals(more))break;
        }
    }
}
