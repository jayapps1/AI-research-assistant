-- Preserve the base profile requirements in the specialized software template.
UPDATE research_report_templates t SET intelligence_profile_json = jsonb_set(t.intelligence_profile_json::jsonb, '{sections}',
 (SELECT intelligence_profile_json::jsonb->'sections' FROM research_report_templates WHERE id='00000000-0000-0000-0000-000000000522') || (t.intelligence_profile_json::jsonb->'sections'))::text
 WHERE id='00000000-0000-0000-0000-000000000578';
