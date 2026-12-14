package com.researchassistant.project.service;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import com.researchassistant.common.error.CodedApiException;
import org.springframework.http.HttpStatus;
import java.util.*;
import java.io.IOException;

/** A closed, audited ownership graph. Referencing an owned row does not confer ownership. */
@Component
public class ProjectPurgeGraph {
    public enum Ownership { PROJECT_OWNED, SHARED, EXTERNAL, SYSTEM }
    public Ownership ownershipOf(String table) {
        if (table.equals("research_projects") || ownership.containsKey(table)) return Ownership.PROJECT_OWNED;
        return switch (table) {
            case "reference_entries", "reference_authors", "reference_identifiers", "reference_metadata_fields",
                    "storage_objects", "research_report_templates" -> Ownership.SHARED;
            case "audit_events", "ai_requests", "usage_ledger_entries",
                    "project_storage_cleanup", "subscription_renewal_reminders" -> Ownership.SYSTEM;
            default -> Ownership.EXTERNAL;
        };
    }
    record ForeignKey(String child, String column, String parent, String target, String deleteAction, String constraint) {}
    record Plan(Map<String, String> tables, List<ForeignKey> foreignKeys) {
        String rows(String table) { return tables.get(table); }
    }
    private final JdbcTemplate jdbc;
    private final Properties ownership = new Properties();
    public ProjectPurgeGraph(JdbcTemplate jdbc) throws IOException {
        this.jdbc = jdbc;
        try (var in = new ClassPathResource("project-purge-ownership.properties").getInputStream()) { ownership.load(in); }
    }

    private List<ForeignKey> keys() {
        // A composite FK must never silently be interpreted as ownership through its first column.
        boolean composite = Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from pg_constraint c join pg_class t on t.oid=c.conrelid
                  join pg_namespace n on n.oid=t.relnamespace
                  where c.contype='f' and n.nspname='public' and cardinality(c.conkey)<>1)
                """, Boolean.class));
        if (composite) throw new CodedApiException(HttpStatus.CONFLICT,
                CodedApiException.PROJECT_PURGE_DEPENDENCY_FAILURE,
                "Purge requires an ownership review for a composite foreign key. No project data was deleted.");
        return jdbc.query("""
                select child.relname,a.attname,parent.relname,b.attname,c.confdeltype::text,c.conname
                from pg_constraint c join pg_class child on child.oid=c.conrelid
                join pg_namespace ns on ns.oid=child.relnamespace
                join pg_class parent on parent.oid=c.confrelid
                join pg_attribute a on a.attrelid=c.conrelid and a.attnum=c.conkey[1]
                join pg_attribute b on b.attrelid=c.confrelid and b.attnum=c.confkey[1]
                where c.contype='f' and ns.nspname='public' and parent.relnamespace=child.relnamespace
                """, (rs, n) -> new ForeignKey(identifier(rs.getString(1)), identifier(rs.getString(2)),
                identifier(rs.getString(3)), identifier(rs.getString(4)), rs.getString(5), rs.getString(6)));
    }

    public Plan plan(UUID projectId) {
        // These are the only cross-table ownership cycles in the audited schema.
        jdbc.update("update documents set current_version_id=null where project_id=?", projectId);
        jdbc.update("update research_projects set active_guideline_id=null where id=?", projectId);
        List<ForeignKey> keys = keys();
        String prefix = "purge_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8) + "_";
        Map<String, String> planned = new LinkedHashMap<>();
        materialize(planned, prefix, "research_projects", "select t.ctid::text as purge_tid,t.* from research_projects t where t.id='" + projectId + "'");
        Set<String> remaining = new TreeSet<>(ownership.stringPropertyNames());
        while (!remaining.isEmpty()) {
            boolean progressed = false;
            for (String table : List.copyOf(remaining)) {
                String column = ownership.getProperty(table);
                var owner = keys.stream().filter(k -> k.child().equals(table) && k.column().equals(column)).findFirst()
                        .orElseThrow(() -> new CodedApiException(HttpStatus.CONFLICT, CodedApiException.PROJECT_PURGE_DEPENDENCY_FAILURE, "Purge ownership FK missing: " + table + "." + column));
                if (!planned.containsKey(owner.parent())) continue;
                String query = "select t.ctid::text as purge_tid,t.* from public." + identifier(table)
                        + " t join " + planned.get(owner.parent()) + " p on t." + identifier(column) + "=p." + owner.target();
                if (table.equals("academic_document_guidelines")) {
                    // Workspace/global guidelines and guidelines used by another project survive.
                    query += " where not exists(select 1 from research_projects x where x.active_guideline_id=t.id and x.id<>'" + projectId + "')"
                            + " and not exists(select 1 from research_reports x where x.active_guideline_id=t.id and x.project_id<>'" + projectId + "')"
                            + " and not exists(select 1 from recovered_report_sections x where x.applied_guideline_id=t.id and x.project_id<>'" + projectId + "')"
                            + " and not exists(select 1 from template_application_records x where x.new_guideline_id=t.id and x.project_id<>'" + projectId + "')";
                }
                materialize(planned, prefix, table, query);
                remaining.remove(table); progressed = true;
            }
            if (!progressed) throw new CodedApiException(HttpStatus.CONFLICT, CodedApiException.PROJECT_PURGE_DEPENDENCY_FAILURE, "Unresolved purge ownership: " + remaining);
        }
        Plan plan = new Plan(planned, keys);
        checkBoundaries(plan);
        return plan;
    }

    private void materialize(Map<String, String> planned, String prefix, String table, String query) {
        String temp = identifier(prefix + table);
        // Freeze rows before capturing CTIDs; workers cannot move or mutate them during the purge.
        jdbc.query(query + " for update of t", rs -> { });
        jdbc.execute("create temporary table " + temp + " on commit drop as " + query);
        planned.put(table, temp);
    }

    private void checkBoundaries(Plan plan) {
        for (ForeignKey key : plan.foreignKeys()) {
            if (!plan.tables().containsKey(key.parent())) continue;
            // SET NULL is retention authority only for audited root-level system/shared metadata.
            // It must not silently detach another project's citation, source, context or report.
            boolean retainedRootLink=key.deleteAction().equals("n") && key.parent().equals("research_projects")
                    && key.column().equals("project_id") && (ownershipOf(key.child())==Ownership.SYSTEM
                    || ownershipOf(key.child())==Ownership.SHARED || key.child().equals("academic_document_guidelines"));
            boolean retainedRenewalLink=key.deleteAction().equals("n") && key.child().equals("subscription_renewal_reminders")
                    && key.column().equals("notification_id") && key.parent().equals("notifications");
            if (retainedRootLink || retainedRenewalLink) continue;
            String except = plan.rows(key.child()) == null ? "" : " and not exists(select 1 from " + plan.rows(key.child()) + " owned where owned.purge_tid=c.ctid::text)";
            boolean external = Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public." + key.child()
                    + " c join " + plan.rows(key.parent()) + " p on c." + key.column() + "=p." + key.target() + " where true" + except + ")", Boolean.class));
            if (external) throw new CodedApiException(HttpStatus.CONFLICT,
                    CodedApiException.PROJECT_PURGE_EXTERNAL_REFERENCE,
                    "Purge rolled back: a resource is still referenced outside this project's ownership in " + key.child() + ".",
                    Map.of("table", key.child(), "constraint", key.constraint(),
                            "ownership", ownershipOf(key.child()).name()), null);
        }
    }

    public void delete(Plan plan) {
        Set<String> remaining = new LinkedHashSet<>(plan.tables().keySet());
        while (!remaining.isEmpty()) {
            List<String> leaves = remaining.stream().filter(parent -> plan.foreignKeys().stream()
                    .noneMatch(k -> k.parent().equals(parent) && !k.child().equals(parent) && remaining.contains(k.child())
                            && !(k.child().equals("documents") && k.column().equals("current_version_id"))
                            && !(k.child().equals("research_projects") && k.column().equals("active_guideline_id")))) .toList();
            if (leaves.isEmpty()) throw new CodedApiException(HttpStatus.CONFLICT, CodedApiException.PROJECT_PURGE_DEPENDENCY_FAILURE, "Unexpected FK cycle in purge: " + remaining);
            for (String table : leaves) {
                // Immutable snapshots are deleted only by their dataset's FK cascade.
                // They remain in the audited plan for boundary checks and row counts.
                if (table.equals("dataset_revisions")) { remaining.remove(table); continue; }
                long expected=jdbc.queryForObject("select count(*) from " + plan.rows(table),Long.class);
                int deleted=jdbc.update("delete from public." + table + " t using " + plan.rows(table) + " p where t.ctid::text=p.purge_tid");
                if (deleted!=expected) throw new CodedApiException(HttpStatus.CONFLICT,
                        CodedApiException.PROJECT_PURGE_DEPENDENCY_FAILURE,
                        "Purge row set changed for " + table + "; deletion was rolled back.");
                remaining.remove(table);
            }
        }
    }
    public Map<String,Long> counts(Plan plan) {
        Map<String,Long> counts=new LinkedHashMap<>();
        plan.tables().forEach((table,temp)->counts.put(table,jdbc.queryForObject("select count(*) from "+temp,Long.class)));
        return counts;
    }

    static String identifier(String value) {
        if (value == null || !value.matches("[a-z][a-z0-9_]{0,62}")) throw new IllegalArgumentException("Invalid schema identifier.");
        return value;
    }
}
