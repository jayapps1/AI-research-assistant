CREATE TABLE dataset_revisions (
 id UUID PRIMARY KEY, dataset_id UUID NOT NULL REFERENCES research_datasets(id) ON DELETE CASCADE,
 project_id UUID NOT NULL REFERENCES research_projects(id) ON DELETE CASCADE, revision_number INTEGER NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(), source_updated_at TIMESTAMPTZ NOT NULL,
 row_count BIGINT NOT NULL, variable_count INTEGER NOT NULL, content_hash VARCHAR(64) NOT NULL,
 snapshot_json TEXT NOT NULL, UNIQUE(dataset_id,content_hash), UNIQUE(dataset_id,revision_number),
 UNIQUE(id,dataset_id,project_id)
);
CREATE INDEX idx_dataset_revisions_project ON dataset_revisions(project_id);
ALTER TABLE analysis_runs ADD COLUMN dataset_revision_id UUID REFERENCES dataset_revisions(id);
ALTER TABLE analysis_runs ADD CONSTRAINT analysis_run_revision_owner FOREIGN KEY(dataset_revision_id,dataset_id,project_id) REFERENCES dataset_revisions(id,dataset_id,project_id);
ALTER TABLE analysis_results ADD COLUMN dataset_revision_id UUID REFERENCES dataset_revisions(id),
 ADD COLUMN result_origin VARCHAR(30) NOT NULL DEFAULT 'LEGACY_IMPORTED'
 CHECK(result_origin IN ('SYSTEM_CALCULATED','IMPORTED_EXTERNAL','USER_RECORDED','LEGACY_IMPORTED')),
 ADD CONSTRAINT calculated_result_revision CHECK(result_origin <> 'SYSTEM_CALCULATED' OR (dataset_revision_id IS NOT NULL AND generated_by='DETERMINISTIC_SYSTEM'));
CREATE FUNCTION prevent_dataset_revision_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP='DELETE' AND pg_trigger_depth()>1 THEN RETURN OLD; END IF;
 RAISE EXCEPTION 'Dataset revisions are immutable'; END $$;
CREATE TRIGGER dataset_revision_immutable BEFORE UPDATE OR DELETE ON dataset_revisions FOR EACH ROW EXECUTE FUNCTION prevent_dataset_revision_mutation();
ALTER TABLE analysis_runs DROP CONSTRAINT analysis_runs_analysis_type_check;
ALTER TABLE analysis_runs ADD CONSTRAINT analysis_runs_analysis_type_check CHECK(analysis_type IN (
'DATASET_PROFILE','DESCRIPTIVE_SUMMARY','QUALITATIVE_CODING','DOCUMENT_SYNTHESIS','MIXED_METHODS_SYNTHESIS','CUSTOM','DESCRIPTIVE','FREQUENCY','CROSSTAB','T_TEST','PAIRED_T_TEST','ANOVA','ONE_WAY_ANOVA','CHI_SQUARE','CORRELATION','REGRESSION','LINEAR_REGRESSION','VISUALIZATION'));
