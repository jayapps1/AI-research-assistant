-- V61: Allow TEMPLATE_GUIDELINE category in storage_objects check constraint.

ALTER TABLE storage_objects
    DROP CONSTRAINT IF EXISTS chk_storage_objects_category;

ALTER TABLE storage_objects
    ADD CONSTRAINT chk_storage_objects_category
    CHECK (category IN (
        'GENERAL',
        'RESEARCH_DOCUMENT',
        'DATASET',
        'IMAGE',
        'CONVERSATION_ATTACHMENT',
        'PROJECT_ATTACHMENT',
        'TEMPLATE_GUIDELINE',
        'REPORT_EXPORT',
        'PROFILE_IMAGE',
        'OTHER'
    ));
