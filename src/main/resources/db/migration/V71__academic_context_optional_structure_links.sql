-- Generation history belongs to its project/query. Removing an optional report node
-- must not make normal section/report editing impossible or erase the query history.
ALTER TABLE academic_generation_contexts
    DROP CONSTRAINT academic_generation_contexts_section_id_fkey,
    ADD CONSTRAINT academic_generation_contexts_section_id_fkey
        FOREIGN KEY (section_id) REFERENCES research_report_sections(id) ON DELETE SET NULL;
ALTER TABLE academic_generation_contexts
    DROP CONSTRAINT academic_generation_contexts_report_id_fkey,
    ADD CONSTRAINT academic_generation_contexts_report_id_fkey
        FOREIGN KEY (report_id) REFERENCES research_reports(id) ON DELETE SET NULL;
