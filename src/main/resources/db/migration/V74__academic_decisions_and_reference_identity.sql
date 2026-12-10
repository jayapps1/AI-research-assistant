CREATE TABLE academic_project_decisions (
 id uuid PRIMARY KEY, project_id uuid NOT NULL REFERENCES research_projects(id),
 decision_key varchar(160) NOT NULL, label varchar(120) NOT NULL, value text NOT NULL,
 origin varchar(30) NOT NULL CHECK(origin IN ('USER_APPROVED','AI_PROPOSED','SOURCE_DERIVED','TEMPLATE_REQUIRED')),
 status varchar(20) NOT NULL CHECK(status IN ('PROPOSED','APPROVED','REJECTED','SUPERSEDED')),
 created_by uuid NOT NULL REFERENCES users(id), approved_by uuid REFERENCES users(id),
 created_at timestamptz NOT NULL DEFAULT now(), approved_at timestamptz,
 CHECK(status<>'APPROVED' OR (approved_by IS NOT NULL AND approved_at IS NOT NULL))
);
CREATE UNIQUE INDEX uk_academic_approved_decision ON academic_project_decisions(project_id,decision_key) WHERE status='APPROVED';
CREATE INDEX idx_academic_decisions_project ON academic_project_decisions(project_id);
CREATE TABLE project_reference_identities (
 project_reference_id uuid PRIMARY KEY REFERENCES project_references(id) ON DELETE CASCADE,
 project_id uuid NOT NULL REFERENCES research_projects(id), identity_json text NOT NULL,
 source_document_ids text NOT NULL, fingerprint varchar(64) NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_reference_identity_project ON project_reference_identities(project_id);
