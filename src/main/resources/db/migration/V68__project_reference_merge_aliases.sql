-- Preserve old citation identifiers after an explicitly confirmed project-local merge.
CREATE TABLE project_reference_aliases (
    project_id uuid NOT NULL REFERENCES research_projects(id),
    alias_id uuid NOT NULL,
    survivor_project_reference_id uuid NOT NULL REFERENCES project_references(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY(project_id,alias_id)
);
CREATE INDEX idx_reference_alias_survivor ON project_reference_aliases(survivor_project_reference_id);
