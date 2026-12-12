-- Explicit links supplement existing authoritative relationships; no evidence/results are copied.
CREATE TABLE project_traceability_links (
 id UUID PRIMARY KEY,
 project_id UUID NOT NULL REFERENCES research_projects(id),
 source_type VARCHAR(40) NOT NULL, source_id UUID NOT NULL,
 target_type VARCHAR(40) NOT NULL, target_id UUID NOT NULL,
 relationship_type VARCHAR(40) NOT NULL CHECK(relationship_type IN ('ADDRESSED_BY','IMPLEMENTED_BY','VERIFIED_BY','SUPPORTED_BY','ANALYZED_BY','SUPPORTS','USED_IN')),
 created_by UUID NOT NULL REFERENCES users(id), created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 UNIQUE(project_id,source_type,source_id,target_type,target_id,relationship_type)
);
CREATE INDEX idx_traceability_project ON project_traceability_links(project_id);

CREATE FUNCTION traceability_endpoint_project(kind TEXT, entity UUID) RETURNS UUID LANGUAGE plpgsql AS $$
DECLARE owner_project UUID; relation_table TEXT;
BEGIN
 IF kind='REPORT_SECTION' THEN
  SELECT r.project_id INTO owner_project FROM research_report_sections s JOIN research_report_chapters c ON c.id=s.chapter_id JOIN research_reports r ON r.id=c.report_id WHERE s.id=entity;
  RETURN owner_project;
 END IF;
 relation_table := CASE kind
  WHEN 'OBJECTIVE' THEN 'research_objectives' WHEN 'QUESTION' THEN 'research_questions'
  WHEN 'HYPOTHESIS' THEN 'research_hypotheses' WHEN 'REQUIREMENT' THEN 'project_work_requirements'
  WHEN 'IMPLEMENTATION' THEN 'project_work_records' WHEN 'TEST_CASE' THEN 'project_work_records'
  WHEN 'DATASET' THEN 'research_datasets' WHEN 'ANALYSIS_RUN' THEN 'analysis_runs'
  WHEN 'FINDING' THEN 'research_findings' WHEN 'DISCUSSION' THEN 'finding_discussions'
  WHEN 'CONCLUSION' THEN 'research_conclusions' WHEN 'RECOMMENDATION' THEN 'research_recommendations'
  WHEN 'EVIDENCE' THEN 'project_evidence' ELSE NULL END;
 IF relation_table IS NULL THEN RAISE EXCEPTION 'TRACEABILITY_LINK_INVALID'; END IF;
 EXECUTE format('SELECT project_id FROM %I WHERE id=$1 FOR KEY SHARE',relation_table) INTO owner_project USING entity;
 RETURN owner_project;
END $$;
CREATE FUNCTION verify_traceability_project() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
 IF traceability_endpoint_project(NEW.source_type,NEW.source_id) IS DISTINCT FROM NEW.project_id OR
    traceability_endpoint_project(NEW.target_type,NEW.target_id) IS DISTINCT FROM NEW.project_id THEN
  RAISE EXCEPTION 'TRACEABILITY_CROSS_PROJECT';
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER project_traceability_same_project BEFORE INSERT OR UPDATE ON project_traceability_links
 FOR EACH ROW EXECUTE FUNCTION verify_traceability_project();
