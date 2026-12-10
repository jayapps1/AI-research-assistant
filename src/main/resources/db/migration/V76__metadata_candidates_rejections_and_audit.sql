-- Candidate evidence and correction history remain project-owned, not global bibliography authority.
CREATE TABLE reference_doi_candidates (
 id uuid PRIMARY KEY, project_id uuid NOT NULL REFERENCES research_projects(id),
 project_reference_id uuid REFERENCES project_references(id), document_version_id uuid REFERENCES document_versions(id),
 doi varchar(500) NOT NULL, location varchar(40) NOT NULL, page_number integer, line_number integer,
 confidence double precision NOT NULL, status varchar(40) NOT NULL, provider varchar(100), reason text,
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_doi_candidate_project ON reference_doi_candidates(project_id);
CREATE TABLE reference_metadata_corrections (
 id uuid PRIMARY KEY, project_id uuid NOT NULL REFERENCES research_projects(id),
 project_reference_id uuid NOT NULL REFERENCES project_references(id), actor_id uuid REFERENCES users(id),
 field_name varchar(40) NOT NULL, old_value text, new_value text, source varchar(100) NOT NULL,
 reason text NOT NULL, candidate_identity text, user_confirmed boolean NOT NULL, provider varchar(100),
 created_at timestamptz NOT NULL DEFAULT now()
);
ALTER TABLE reference_metadata_fields ADD COLUMN confidence double precision;
ALTER TABLE reference_metadata_fields ADD COLUMN verification_state varchar(40) NOT NULL DEFAULT 'UNVERIFIED';
ALTER TABLE reference_metadata_fields ADD COLUMN value_json text;
