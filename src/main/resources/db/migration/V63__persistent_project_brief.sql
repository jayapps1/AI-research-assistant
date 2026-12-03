-- Nullable additive fields preserve existing projects. Brief describes planned scope, not completion.
ALTER TABLE research_projects ADD COLUMN brief_development_type VARCHAR(40);
ALTER TABLE research_projects ADD COLUMN brief_problem_being_addressed TEXT;
ALTER TABLE research_projects ADD COLUMN brief_proposed_solution TEXT;
ALTER TABLE research_projects ADD COLUMN brief_target_users TEXT;
ALTER TABLE research_projects ADD COLUMN brief_core_features TEXT;
ALTER TABLE research_projects ADD COLUMN brief_scope TEXT;
ALTER TABLE research_projects ADD COLUMN brief_project_context TEXT;
ALTER TABLE research_projects ADD COLUMN brief_expected_output TEXT;
