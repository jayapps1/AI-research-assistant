-- Preserve historical content origins and permit actual server calculations.
ALTER TABLE analysis_results DROP CONSTRAINT analysis_results_generated_by_check;
ALTER TABLE analysis_results ADD CONSTRAINT analysis_results_generated_by_check
 CHECK (generated_by IN ('USER','AI_GENERATED','AI_ASSISTED','IMPORTED','DETERMINISTIC_SYSTEM'));
CREATE INDEX idx_analysis_runs_revision ON analysis_runs(dataset_revision_id);
CREATE INDEX idx_analysis_results_revision ON analysis_results(dataset_revision_id);
