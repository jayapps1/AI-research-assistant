CREATE TABLE project_brief_items (
    project_id uuid NOT NULL REFERENCES research_projects(id),
    display_order integer NOT NULL,
    category varchar(40) NOT NULL,
    detail_label varchar(120),
    item_value text NOT NULL,
    PRIMARY KEY(project_id, display_order)
);
-- Preserve legacy text; edits write ordered items without changing existing report prose.
INSERT INTO project_brief_items(project_id,display_order,category,item_value)
SELECT project_id,(row_number() OVER(PARTITION BY project_id ORDER BY category,ordinality)-1)::integer,category,value
FROM (
    SELECT p.id project_id, v.category, split.ordinality, trim(split.value) value
    FROM research_projects p
    CROSS JOIN LATERAL (VALUES ('TARGET_USER',p.brief_target_users),('CORE_FEATURE',p.brief_core_features)) v(category,body)
    CROSS JOIN LATERAL regexp_split_to_table(v.body,E'\\r?\\n|;') WITH ORDINALITY split(value,ordinality)
    WHERE trim(split.value)<>''
) legacy;
