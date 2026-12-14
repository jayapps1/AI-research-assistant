package com.researchassistant.analysis.service;

import com.fasterxml.jackson.databind.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Full PostgreSQL row images preserve schema, missing flags, typed values and row identity. */
@Service
public class DatasetRevisionService {
 private final JdbcTemplate jdbc;
 private final ObjectMapper mapper = new ObjectMapper();
 public DatasetRevisionService(JdbcTemplate jdbc) { this.jdbc=jdbc; }
 public record Revision(UUID id, int number, String hash, JsonNode snapshot) {}
 @Transactional
 public Revision capture(UUID datasetId, UUID projectId) {
  // PostgreSQL gives every subquery in this single SELECT the same MVCC snapshot.
  // Avoid table-wide locks: unrelated project imports must remain independent.
  var owner=jdbc.queryForList("SELECT id FROM research_datasets WHERE id=? AND project_id=?",datasetId,projectId);
  if(owner.isEmpty()) throw new IllegalArgumentException("Dataset does not belong to project");
  var captured=jdbc.queryForObject("""
   SELECT d.updated_at AS source_updated_at, json_build_object(
    'variables', COALESCE((SELECT json_agg(row_to_json(v) ORDER BY v.display_order,v.id) FROM dataset_variables v WHERE v.dataset_id=d.id),'[]'),
    'categories', COALESCE((SELECT json_agg(row_to_json(c) ORDER BY c.variable_id,c.display_order,c.id) FROM dataset_variable_categories c JOIN dataset_variables v ON v.id=c.variable_id WHERE v.dataset_id=d.id),'[]'),
    'records', COALESCE((SELECT json_agg(row_to_json(r) ORDER BY r.row_number,r.id) FROM dataset_records r WHERE r.dataset_id=d.id),'[]'),
    'values', COALESCE((SELECT json_agg(row_to_json(x) ORDER BY x.record_id,x.variable_id,x.id) FROM dataset_values x JOIN dataset_records r ON r.id=x.record_id WHERE r.dataset_id=d.id),'[]'))::text AS snapshot_json
   FROM research_datasets d WHERE d.id=? AND d.project_id=?
   """,(rs,n)->new Captured(rs.getString("snapshot_json"),rs.getObject("source_updated_at",java.time.OffsetDateTime.class)),datasetId,projectId);
  String json=captured.json();
  try {
   String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8)));
   // Serializes revision-number allocation without changing any live data.
   jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?::text,0))",Object.class,datasetId.toString());
   var old=jdbc.queryForList("SELECT id FROM dataset_revisions WHERE dataset_id=? AND content_hash=?",datasetId,hash);
   if(!old.isEmpty()) return load((UUID)old.getFirst().get("id"),datasetId,projectId);
   UUID id=UUID.randomUUID(); JsonNode snapshot=mapper.readTree(json);
   jdbc.update("""
    INSERT INTO dataset_revisions(id,dataset_id,project_id,revision_number,source_updated_at,row_count,variable_count,content_hash,snapshot_json)
    SELECT ?,d.id,d.project_id,(SELECT COALESCE(MAX(revision_number),0)+1 FROM dataset_revisions WHERE dataset_id=d.id),?,?,?,?,?
    FROM research_datasets d WHERE d.id=?
    """,id,captured.updatedAt(),snapshot.path("records").size(),snapshot.path("variables").size(),hash,json,datasetId);
   return load(id,datasetId,projectId);
  } catch(java.security.NoSuchAlgorithmException|com.fasterxml.jackson.core.JsonProcessingException e) {throw new IllegalStateException(e);}
 }
 private record Captured(String json,java.time.OffsetDateTime updatedAt) {}
 public Revision load(UUID id,UUID datasetId,UUID projectId) {
  return jdbc.query("SELECT * FROM dataset_revisions WHERE id=? AND dataset_id=? AND project_id=?",(rs,n)->{
   try {return new Revision(id,rs.getInt("revision_number"),rs.getString("content_hash"),mapper.readTree(rs.getString("snapshot_json")));}
   catch(Exception e){throw new IllegalStateException(e);}
  },id,datasetId,projectId).stream().findFirst().orElseThrow(()->new IllegalArgumentException("Revision does not belong to dataset/project"));
 }
}
