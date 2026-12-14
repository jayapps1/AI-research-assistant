-- Additive vocabulary expansion. Existing runs and result payloads remain intact.
ALTER TABLE analysis_runs DROP CONSTRAINT analysis_runs_analysis_type_check;
ALTER TABLE analysis_runs ADD CONSTRAINT analysis_runs_analysis_type_check CHECK (analysis_type IN (
 'DATASET_PROFILE','DESCRIPTIVE_SUMMARY','QUALITATIVE_CODING','DOCUMENT_SYNTHESIS','MIXED_METHODS_SYNTHESIS','CUSTOM',
 'DESCRIPTIVE','FREQUENCY','CROSSTAB','T_TEST','PAIRED_T_TEST','ANOVA','CHI_SQUARE','CORRELATION','REGRESSION','VISUALIZATION'
));
