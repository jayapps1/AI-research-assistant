package com.researchassistant.reference.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

/** Collect only candidate records detached by this operation, never the entire global library. */
@Service
public class ReferenceCanonicalCleanupService {
    private final JdbcTemplate jdbc;
    public ReferenceCanonicalCleanupService(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public List<UUID> projectCandidates(UUID projectId) {
        return jdbc.queryForList("""
                select reference_id from project_references where project_id=?
                union select l.reference_id from reference_source_links l join documents d on d.id=l.document_id where d.project_id=?
                union select a.alias_id from project_reference_aliases a join reference_entries e on e.id=a.alias_id where a.project_id=?
                union select c.reference_id from research_report_citations c join research_report_sections s on s.id=c.section_id
                    join research_report_chapters ch on ch.id=s.chapter_id join research_reports r on r.id=ch.report_id
                    where r.project_id=? and c.reference_id is not null
                """,UUID.class,projectId,projectId,projectId,projectId);
    }
    public int deleteUnreferenced(Collection<UUID> candidates) {
        var incoming=jdbc.queryForList("""
                select t.relname as table_name,a.attname as column_name from pg_constraint c
                join pg_class t on t.oid=c.conrelid join pg_namespace ns on ns.oid=t.relnamespace
                join pg_attribute a on a.attrelid=c.conrelid and a.attnum=c.conkey[1]
                where c.contype='f' and c.confrelid='public.reference_entries'::regclass and ns.nspname='public'
                  and t.relname not in ('reference_authors','reference_identifiers','reference_metadata_fields')
                """);
        int deleted=0;
        for(UUID id:new TreeSet<>(candidates)) {
            if(jdbc.queryForList("select id from reference_entries where id=? for update",UUID.class,id).isEmpty())continue;
            boolean referenced=incoming.stream().anyMatch(fk->{
                String table=identifier((String)fk.get("table_name")),column=identifier((String)fk.get("column_name"));
                return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from public."+table+" where "+column+"=?)",Boolean.class,id));
            });
            // Historical final documents retain their original bibliographic snapshots.
            boolean snapshot=Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from report_document_versions where position(? in coalesce(references_snapshot_json,''))>0)",Boolean.class,id.toString()));
            if(!referenced&&!snapshot)deleted+=jdbc.update("delete from reference_entries where id=?",id);
        }
        return deleted;
    }
    private String identifier(String value) {
        if(value==null||!value.matches("[a-z][a-z0-9_]{0,62}"))throw new IllegalArgumentException("Invalid schema identifier");return value;
    }
}
