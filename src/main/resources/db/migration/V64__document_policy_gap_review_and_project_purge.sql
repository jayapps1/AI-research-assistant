ALTER TABLE research_reports ADD COLUMN document_type_confirmed boolean NOT NULL DEFAULT false;
-- Historic choices have no reliable provenance: preserve them until the user changes them.
UPDATE research_reports SET document_type_confirmed = true;

CREATE TABLE project_gaps (
    project_id uuid PRIMARY KEY REFERENCES research_projects(id),
    candidate_text text NOT NULL,
    approved_text text,
    status varchar(30) NOT NULL CHECK (status IN ('PROVISIONAL','ACCEPTED','REJECTED')),
    confidence varchar(20) NOT NULL CHECK (confidence IN ('LOW','MODERATE','HIGH')),
    confidence_reason text NOT NULL,
    query_id uuid REFERENCES rag_queries(id) ON DELETE SET NULL,
    reviewed_by uuid REFERENCES users(id),
    revision integer NOT NULL DEFAULT 1,
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- Independent of the deleted project: a committed purge must retain retryable cleanup work.
CREATE TABLE project_storage_cleanup (
    id uuid PRIMARY KEY,
    deleted_project_id uuid NOT NULL,
    storage_key text NOT NULL,
    storage_backend varchar(30) NOT NULL CHECK (storage_backend IN ('DOCUMENT','OBJECT','DATASET')),
    provider varchar(30),
    attempts integer NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL DEFAULT now(),
    completed_at timestamptz,
    last_error_code varchar(100),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (deleted_project_id, storage_key, storage_backend)
);
CREATE INDEX idx_project_storage_cleanup_pending ON project_storage_cleanup(next_attempt_at) WHERE completed_at IS NULL;
