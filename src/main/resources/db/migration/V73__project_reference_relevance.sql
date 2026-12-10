-- Relevance is a project decision, independent of global bibliographic validity.
ALTER TABLE project_references ADD COLUMN relevance_status varchar(20) NOT NULL DEFAULT 'UNCERTAIN'
    CHECK (relevance_status IN ('RELEVANT','UNCERTAIN','EXCLUDED'));
