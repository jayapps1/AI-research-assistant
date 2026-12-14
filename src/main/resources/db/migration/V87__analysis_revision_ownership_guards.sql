-- Preserve the existing audited purge graph's single-column FK contract.
ALTER TABLE analysis_runs DROP CONSTRAINT analysis_run_revision_owner;
CREATE FUNCTION check_analysis_revision_owner() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.dataset_revision_id IS NOT NULL AND NOT EXISTS (
  SELECT 1 FROM dataset_revisions r WHERE r.id=NEW.dataset_revision_id
   AND r.project_id=NEW.project_id
   AND r.dataset_id=CASE WHEN TG_TABLE_NAME='analysis_runs' THEN (to_jsonb(NEW)->>'dataset_id')::uuid
    ELSE (SELECT a.dataset_id FROM analysis_runs a WHERE a.id=(to_jsonb(NEW)->>'analysis_run_id')::uuid) END
 ) THEN RAISE EXCEPTION 'Revision does not belong to analysis dataset/project'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER analysis_run_revision_owner BEFORE INSERT OR UPDATE ON analysis_runs FOR EACH ROW EXECUTE FUNCTION check_analysis_revision_owner();
CREATE TRIGGER analysis_result_revision_owner BEFORE INSERT OR UPDATE ON analysis_results FOR EACH ROW EXECUTE FUNCTION check_analysis_revision_owner();
