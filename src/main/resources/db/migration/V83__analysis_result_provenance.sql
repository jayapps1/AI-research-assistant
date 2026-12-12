-- Existing results remain intact. NULL provenance means historical metadata was not captured.
ALTER TABLE analysis_results ADD COLUMN dataset_observed_updated_at TIMESTAMPTZ,
 ADD COLUMN dataset_record_count BIGINT, ADD COLUMN dataset_variable_count INTEGER,
 ADD COLUMN parameters_snapshot TEXT;
