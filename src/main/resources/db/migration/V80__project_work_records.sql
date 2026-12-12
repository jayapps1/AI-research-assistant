-- Additive project-owned operational records. Existing brief/decision/evidence/report data remains authoritative.
CREATE TABLE project_work_counters (
 id UUID PRIMARY KEY, project_id UUID NOT NULL REFERENCES research_projects(id), kind VARCHAR(40) NOT NULL,
 next_number BIGINT NOT NULL CHECK(next_number>0), UNIQUE(project_id,kind)
);
CREATE TABLE project_work_requirements (
 id UUID PRIMARY KEY, project_id UUID NOT NULL REFERENCES research_projects(id), requirement_code VARCHAR(40) NOT NULL,
 type VARCHAR(40) NOT NULL CHECK(type IN ('FUNCTIONAL','NON_FUNCTIONAL','CONSTRAINT','ACTOR','USE_CASE')),
 title VARCHAR(255) NOT NULL, description TEXT, priority VARCHAR(20) NOT NULL CHECK(priority IN ('LOW','MEDIUM','HIGH','CRITICAL')),
 status VARCHAR(30) NOT NULL CHECK(status IN ('PROPOSED','CONFIRMED','IMPLEMENTED','VERIFIED')),
 source VARCHAR(255), required BOOLEAN NOT NULL DEFAULT true, version BIGINT NOT NULL DEFAULT 1,
 created_by UUID REFERENCES users(id), created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 UNIQUE(project_id,requirement_code)
);
CREATE INDEX idx_project_work_requirements_project ON project_work_requirements(project_id);
CREATE TABLE project_work_requirement_objectives (
 requirement_id UUID NOT NULL REFERENCES project_work_requirements(id), objective_id UUID NOT NULL REFERENCES research_objectives(id),
 PRIMARY KEY(requirement_id,objective_id)
);
CREATE TABLE project_work_records (
 id UUID PRIMARY KEY, project_id UUID NOT NULL REFERENCES research_projects(id), record_code VARCHAR(40) NOT NULL,
 kind VARCHAR(30) NOT NULL CHECK(kind IN ('IMPLEMENTATION','TEST_CASE')), title VARCHAR(255) NOT NULL, description TEXT,
 status VARCHAR(30) NOT NULL, required BOOLEAN NOT NULL DEFAULT true, technology VARCHAR(255), implementation_notes TEXT,
 test_type VARCHAR(40), expected_result TEXT, actual_result TEXT,
 linked_requirement_id UUID REFERENCES project_work_requirements(id), linked_objective_id UUID REFERENCES research_objectives(id),
 linked_report_section_id UUID REFERENCES research_report_sections(id), version BIGINT NOT NULL DEFAULT 1,
 created_by UUID REFERENCES users(id), created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 UNIQUE(project_id,record_code),
 CONSTRAINT project_work_status_by_kind CHECK(
   (kind='IMPLEMENTATION' AND status IN ('PLANNED','IN_PROGRESS','IMPLEMENTED','VERIFIED','BLOCKED')) OR
   (kind='TEST_CASE' AND status IN ('NOT_EXECUTED','IN_PROGRESS','PASSED','FAILED','BLOCKED'))),
 CONSTRAINT project_work_empirical_result CHECK(kind<>'TEST_CASE' OR status NOT IN ('PASSED','FAILED') OR length(trim(coalesce(actual_result,'')))>0),
 CONSTRAINT project_work_test_type CHECK(kind<>'TEST_CASE' OR test_type IN ('UNIT','INTEGRATION','SYSTEM','USABILITY','PERFORMANCE','SECURITY','USER_ACCEPTANCE','OTHER'))
);
CREATE INDEX idx_project_work_records_project ON project_work_records(project_id,kind);
CREATE TABLE project_work_record_evidence (
 record_id UUID NOT NULL REFERENCES project_work_records(id), evidence_id UUID NOT NULL REFERENCES project_evidence(id),
 PRIMARY KEY(record_id,evidence_id)
);
