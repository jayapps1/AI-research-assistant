ALTER TABLE reference_entries DROP CONSTRAINT IF EXISTS chk_reference_entries_metadata_status;
ALTER TABLE reference_entries ADD CONSTRAINT chk_reference_entries_metadata_status
    CHECK(metadata_status IN ('COMPLETE','PARTIAL','INCOMPLETE','NEEDS_REVIEW','VERIFIED','RESOLVED','INVALID'));
ALTER TABLE documents DROP CONSTRAINT IF EXISTS chk_documents_bibliographic_metadata_status;
ALTER TABLE documents ADD CONSTRAINT chk_documents_bibliographic_metadata_status
    CHECK(bibliographic_metadata_status IN ('COMPLETE','PARTIAL','INCOMPLETE','NEEDS_REVIEW','VERIFIED','RESOLVED','INVALID'));

CREATE TABLE reference_metadata_fields (
    reference_id uuid NOT NULL REFERENCES reference_entries(id) ON DELETE CASCADE,
    field_name varchar(40) NOT NULL,
    source varchar(100) NOT NULL,
    confirmed_by uuid REFERENCES users(id),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY(reference_id,field_name)
);
CREATE TABLE reference_metadata_proposals (
    id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES research_projects(id),
    project_reference_id uuid NOT NULL REFERENCES project_references(id),
    created_by uuid NOT NULL REFERENCES users(id),
    expected_fingerprint varchar(64) NOT NULL,
    proposed_json text NOT NULL,
    source varchar(100) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL DEFAULT (now()+interval '1 day'),
    applied_at timestamptz
);
CREATE INDEX idx_reference_metadata_proposals_project ON reference_metadata_proposals(project_id);
