CREATE TABLE temporary_visual_references (
 id UUID PRIMARY KEY,
 project_id UUID NOT NULL REFERENCES research_projects(id) ON DELETE CASCADE,
 target_section_id UUID NOT NULL REFERENCES research_report_sections(id) ON DELETE CASCADE,
 created_by UUID NOT NULL REFERENCES users(id),
 source_type VARCHAR(32) NOT NULL CHECK (source_type IN ('TEMP_UPLOAD','REMOTE_IMAGE','PROJECT_EVIDENCE')),
 storage_object_id UUID REFERENCES storage_objects(id),
 project_evidence_id UUID REFERENCES project_evidence(id) ON DELETE CASCADE,
 storage_key TEXT,
 original_filename VARCHAR(255) NOT NULL,
 mime_type VARCHAR(100) NOT NULL,
 source_url TEXT,
 analysis_json TEXT,
 analysis_status VARCHAR(32) NOT NULL DEFAULT 'NOT_ANALYZED',
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 expires_at TIMESTAMPTZ NOT NULL DEFAULT now() + interval '24 hours'
);
CREATE INDEX idx_temp_visual_scope ON temporary_visual_references(project_id,created_by,target_section_id);
CREATE INDEX idx_temp_visual_expiry ON temporary_visual_references(expires_at);
