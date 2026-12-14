-- Keep empirical provenance fixed once assigned, and bind each result to its run.
CREATE FUNCTION guard_statistical_provenance() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_TABLE_NAME = 'analysis_runs' THEN
  IF TG_OP = 'UPDATE' AND OLD.dataset_revision_id IS NOT NULL AND
   (NEW.dataset_revision_id IS DISTINCT FROM OLD.dataset_revision_id OR
    NEW.dataset_id IS DISTINCT FROM OLD.dataset_id OR NEW.project_id IS DISTINCT FROM OLD.project_id OR
    NEW.parameters_json IS DISTINCT FROM OLD.parameters_json OR NEW.analysis_type IS DISTINCT FROM OLD.analysis_type) THEN
   RAISE EXCEPTION 'Executed analysis provenance is immutable';
  END IF;
 ELSE
  IF NOT EXISTS (SELECT 1 FROM analysis_runs a WHERE a.id=NEW.analysis_run_id AND a.project_id=NEW.project_id
    AND (NEW.result_origin <> 'SYSTEM_CALCULATED' OR a.dataset_revision_id=NEW.dataset_revision_id)) THEN
   RAISE EXCEPTION 'Result must belong to its analysis run and calculated revision';
  END IF;
  IF NEW.generated_by IN ('AI_GENERATED','AI_ASSISTED') THEN
   RAISE EXCEPTION 'AI cannot be an empirical calculation origin';
  END IF;
  IF TG_OP = 'UPDATE' AND OLD.result_origin='SYSTEM_CALCULATED' AND
    to_jsonb(NEW) IS DISTINCT FROM to_jsonb(OLD) THEN
   RAISE EXCEPTION 'Calculated results are immutable; create a new analysis';
  END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER statistical_run_provenance BEFORE UPDATE ON analysis_runs FOR EACH ROW EXECUTE FUNCTION guard_statistical_provenance();
CREATE TRIGGER statistical_result_provenance BEFORE INSERT OR UPDATE ON analysis_results FOR EACH ROW EXECUTE FUNCTION guard_statistical_provenance();
