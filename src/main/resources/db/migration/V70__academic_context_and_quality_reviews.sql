-- Context snapshots and advisory review decisions are exclusively project-owned.
CREATE TABLE academic_generation_contexts (
    query_id uuid PRIMARY KEY REFERENCES rag_queries(id) ON DELETE CASCADE,
    project_id uuid NOT NULL REFERENCES research_projects(id),
    report_id uuid REFERENCES research_reports(id),
    section_id uuid REFERENCES research_report_sections(id),
    fingerprint varchar(64) NOT NULL,
    selected_context text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_academic_generation_context_project ON academic_generation_contexts(project_id);
CREATE TABLE academic_section_contexts (
    section_id uuid PRIMARY KEY REFERENCES research_report_sections(id) ON DELETE CASCADE,
    project_id uuid NOT NULL REFERENCES research_projects(id),
    query_id uuid REFERENCES rag_queries(id) ON DELETE SET NULL,
    fingerprint varchar(64) NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_academic_section_context_project ON academic_section_contexts(project_id);
CREATE TABLE academic_quality_reviews (
    id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES research_projects(id),
    report_id uuid NOT NULL REFERENCES research_reports(id) ON DELETE CASCADE,
    issue_key varchar(255) NOT NULL,
    fingerprint varchar(64) NOT NULL,
    action varchar(20) NOT NULL CHECK(action IN ('IGNORE','REOPEN')),
    note varchar(1000),
    reviewed_by uuid NOT NULL REFERENCES users(id),
    reviewed_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE(report_id,issue_key,fingerprint)
);
CREATE INDEX idx_academic_quality_review_project ON academic_quality_reviews(project_id);
