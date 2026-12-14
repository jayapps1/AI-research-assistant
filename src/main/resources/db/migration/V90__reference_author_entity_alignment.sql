-- These persisted author attributes previously existed only in the entity model.
-- Preserve existing names, roles and ordering; do not infer corporate identities.
ALTER TABLE reference_authors
    ADD COLUMN IF NOT EXISTS middle_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS suffix VARCHAR(80),
    ADD COLUMN IF NOT EXISTS corporate_author BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS author_sequence INTEGER;

UPDATE reference_authors SET author_sequence = display_order WHERE author_sequence IS NULL;
ALTER TABLE reference_authors ALTER COLUMN author_sequence SET DEFAULT 1;
ALTER TABLE reference_authors ALTER COLUMN author_sequence SET NOT NULL;
ALTER TABLE reference_authors ADD CONSTRAINT chk_reference_authors_sequence CHECK (author_sequence >= 1);
