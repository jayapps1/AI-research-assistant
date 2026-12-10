-- Custom fields remain ordered, project-owned rows. Multiple values/options share a stable key.
ALTER TABLE project_brief_items ADD COLUMN field_key varchar(80);
ALTER TABLE project_brief_items ADD COLUMN field_type varchar(30);
ALTER TABLE project_brief_items ADD COLUMN custom_category varchar(60);
ALTER TABLE project_brief_items ADD COLUMN field_status varchar(30);
ALTER TABLE project_brief_items ADD COLUMN value_kind varchar(10);
UPDATE project_brief_items SET field_key=gen_random_uuid()::text,field_type='TEXT',
    field_status='PLANNED',value_kind='VALUE' WHERE category='CUSTOM';
CREATE INDEX idx_project_brief_field_key ON project_brief_items(project_id,field_key);
