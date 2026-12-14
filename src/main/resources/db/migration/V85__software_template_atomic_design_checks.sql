-- Only the explicitly scoped software template gains these requirements.
-- Other templates keep their declared workflow; report text is never updated.
UPDATE research_report_templates t
SET intelligence_profile_json = jsonb_set(t.intelligence_profile_json::jsonb, '{sections}',
    (SELECT jsonb_agg(CASE section->>'key'
        WHEN 'SYSTEM_ARCHITECTURE' THEN jsonb_set(section, '{validationPolicy}',
            '["EVIDENCE_REQUIRED","FACT:System Architecture","FACT:System Components","FACT:Component Responsibilities","FACT:Communication / Integration","FACT:Security Boundaries","FACT:Technology / Tools"]'::jsonb)
        WHEN 'DATABASE_DESIGN' THEN jsonb_set(section, '{validationPolicy}',
            '["EVIDENCE_REQUIRED","FACT:Database Technology","FACT:Database Entities","FACT:Database Relationships","FACT:Schema Notes","FACT:Data Dictionary","FACT:Normalization Decisions"]'::jsonb)
        ELSE section END ORDER BY ordinal)
     FROM jsonb_array_elements(t.intelligence_profile_json::jsonb->'sections') WITH ORDINALITY AS entries(section,ordinal)))::text
WHERE t.id='00000000-0000-0000-0000-000000000578';
