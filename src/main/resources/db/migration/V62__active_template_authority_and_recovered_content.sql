-- ============================================================================
-- V62: Authoritative Active Template Tracking, Application Audit, and
--      Unmapped/Recovered Report Section Storage
-- ============================================================================

ALTER TABLE research_projects
    ADD COLUMN IF NOT EXISTS active_template_source VARCHAR(40) NOT NULL DEFAULT 'SKILITE_DEFAULT',
    ADD COLUMN IF NOT EXISTS active_guideline_id UUID REFERENCES academic_document_guidelines(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS active_template_version INTEGER NOT NULL DEFAULT 1;

ALTER TABLE research_reports
    ADD COLUMN IF NOT EXISTS active_template_source VARCHAR(40) NOT NULL DEFAULT 'SKILITE_DEFAULT',
    ADD COLUMN IF NOT EXISTS active_guideline_id UUID REFERENCES academic_document_guidelines(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS active_template_version INTEGER NOT NULL DEFAULT 1;

CREATE INDEX IF NOT EXISTS idx_research_projects_active_guideline
    ON research_projects(active_guideline_id);

CREATE INDEX IF NOT EXISTS idx_research_reports_active_guideline
    ON research_reports(active_guideline_id);

-- Backfill existing projects that already have an APPROVED academic guideline
WITH latest_approved AS (
    SELECT DISTINCT ON (project_id)
        id AS guideline_id,
        project_id,
        COALESCE(version, 1) AS version
    FROM academic_document_guidelines
    WHERE project_id IS NOT NULL
      AND status = 'APPROVED'
    ORDER BY project_id, version DESC, approved_at DESC NULLS LAST, uploaded_at DESC
)
UPDATE research_projects p
SET active_template_source = 'UPLOADED_INSTITUTION',
    active_guideline_id = la.guideline_id,
    active_template_version = la.version
FROM latest_approved la
WHERE p.id = la.project_id;

UPDATE research_reports r
SET active_template_source = p.active_template_source,
    active_guideline_id = p.active_guideline_id,
    active_template_version = p.active_template_version
FROM research_projects p
WHERE r.project_id = p.id;

-- Safe storage for non-empty sections that could not be deterministically mapped
-- during a template switch. Completely isolated from active report hierarchy,
-- TOC, A4 preview, final editor, DOCX, and PDF unless explicitly reinserted.
CREATE TABLE IF NOT EXISTS recovered_report_sections (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES research_projects(id) ON DELETE CASCADE,
    report_id UUID NOT NULL REFERENCES research_reports(id) ON DELETE CASCADE,
    source_template_name VARCHAR(255),
    applied_guideline_id UUID REFERENCES academic_document_guidelines(id) ON DELETE SET NULL,
    original_chapter_title VARCHAR(255),
    original_section_number VARCHAR(32),
    original_heading VARCHAR(255) NOT NULL,
    semantic_purpose VARCHAR(80),
    content TEXT,
    content_json TEXT,
    plain_text TEXT,
    status VARCHAR(30) NOT NULL DEFAULT 'RECOVERED',
    reinserted_section_id UUID,
    created_by UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_recovered_report_sections_project_status
    ON recovered_report_sections(project_id, status);

CREATE INDEX IF NOT EXISTS idx_recovered_report_sections_report_status
    ON recovered_report_sections(report_id, status);

-- Audit record of atomic template applications
CREATE TABLE IF NOT EXISTS template_application_records (
    id UUID PRIMARY KEY,
    project_id UUID NOT NULL REFERENCES research_projects(id) ON DELETE CASCADE,
    report_id UUID REFERENCES research_reports(id) ON DELETE SET NULL,
    previous_template_source VARCHAR(40),
    previous_template_id UUID,
    previous_guideline_id UUID,
    new_template_source VARCHAR(40) NOT NULL,
    new_template_id UUID REFERENCES research_report_templates(id) ON DELETE SET NULL,
    new_guideline_id UUID REFERENCES academic_document_guidelines(id) ON DELETE SET NULL,
    new_template_name VARCHAR(255),
    new_template_version INTEGER NOT NULL DEFAULT 1,
    mapped_sections_count INTEGER NOT NULL DEFAULT 0,
    recovered_sections_count INTEGER NOT NULL DEFAULT 0,
    chapters_created_count INTEGER NOT NULL DEFAULT 0,
    sections_created_count INTEGER NOT NULL DEFAULT 0,
    applied_by UUID REFERENCES users(id) ON DELETE SET NULL,
    applied_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_template_application_records_project
    ON template_application_records(project_id, applied_at DESC);
