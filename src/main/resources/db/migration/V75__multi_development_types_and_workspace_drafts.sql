-- V75: Support multi-value development types and workspace creation draft persistence

CREATE TABLE IF NOT EXISTS project_brief_development_types (
    project_id UUID NOT NULL REFERENCES research_projects(id) ON DELETE CASCADE,
    development_type VARCHAR(40) NOT NULL,
    PRIMARY KEY (project_id, development_type)
);

ALTER TABLE research_projects
ADD COLUMN IF NOT EXISTS brief_other_development_type VARCHAR(255);

INSERT INTO project_brief_development_types (project_id, development_type)
SELECT id, brief_development_type
FROM research_projects
WHERE brief_development_type IS NOT NULL
ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS workspace_creation_drafts (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    workspace_type VARCHAR(60),
    title VARCHAR(255),
    project_type VARCHAR(60),
    document_type VARCHAR(60),
    description TEXT,
    problem TEXT,
    proposed_solution TEXT,
    location VARCHAR(255),
    institution VARCHAR(255),
    department VARCHAR(255),
    programme VARCHAR(255),
    citation_style VARCHAR(60),
    current_step INT DEFAULT 1,
    draft_data_json TEXT,
    uploaded_guideline_file_id UUID,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_workspace_creation_drafts_user UNIQUE (user_id)
);
