CREATE TABLE academic_artifact_previews (
    query_id uuid PRIMARY KEY REFERENCES rag_queries(id) ON DELETE CASCADE,
    project_id uuid NOT NULL REFERENCES research_projects(id),
    section_id uuid REFERENCES research_report_sections(id) ON DELETE SET NULL,
    created_by uuid NOT NULL REFERENCES users(id),
    temporary_instructions text NOT NULL,
    content_json text NOT NULL,
    artifacts_json text NOT NULL,
    saved_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_academic_artifact_preview_project ON academic_artifact_previews(project_id);
