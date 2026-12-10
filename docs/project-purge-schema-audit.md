# Project purge schema audit

Inspected PostgreSQL 18.3 public schema at Flyway V75 on 2026-12-10. Every entry below is an existing table. Ownership follows the FK shown, not arbitrary reachability.

## Project-owned resources

| Table | Owning FK | Parent |
|---|---|---|
| research_projects | id (purge root) | ? |
| academic_artifact_previews | project_id | research_projects |
| academic_document_guidelines | project_id | research_projects |
| academic_generation_contexts | project_id | research_projects |
| academic_project_decisions | project_id | research_projects |
| academic_quality_reviews | project_id | research_projects |
| academic_section_contexts | project_id | research_projects |
| academic_writing_issues | review_id | academic_writing_reviews |
| academic_writing_reviews | project_id | research_projects |
| ai_artifact_proposals | project_id | research_projects |
| analysis_results | project_id | research_projects |
| analysis_runs | project_id | research_projects |
| answer_citations | answer_id | grounded_answers |
| artifact_approvals | project_id | research_projects |
| artifact_comment_mentions | comment_id | artifact_comments |
| artifact_comments | project_id | research_projects |
| artifact_reviews | project_id | research_projects |
| background_jobs | project_id | research_projects |
| conceptual_frameworks | project_id | research_projects |
| conceptual_relationship_hypotheses | relationship_id | conceptual_relationships |
| conceptual_relationships | framework_id | conceptual_frameworks |
| conceptual_variable_objectives | variable_id | conceptual_variables |
| conceptual_variable_questions | variable_id | conceptual_variables |
| conceptual_variables | framework_id | conceptual_frameworks |
| consent_form_revisions | consent_form_id | consent_forms |
| consent_forms | project_id | research_projects |
| conversation_attachments | conversation_id | conversations |
| conversation_messages | conversation_id | conversations |
| conversation_runs | conversation_id | conversations |
| conversation_sources | conversation_id | conversations |
| conversations | project_id | research_projects |
| data_collection_method_objectives | method_id | data_collection_methods |
| data_collection_method_populations | method_id | data_collection_methods |
| data_collection_method_questions | method_id | data_collection_methods |
| data_collection_method_sampling_plans | method_id | data_collection_methods |
| data_collection_methods | methodology_id | methodologies |
| data_collection_session_participants | session_id | data_collection_sessions |
| data_collection_sessions | project_id | research_projects |
| dataset_import_column_mappings | job_id | dataset_import_jobs |
| dataset_import_jobs | dataset_id | research_datasets |
| dataset_records | dataset_id | research_datasets |
| dataset_validation_issues | dataset_id | research_datasets |
| dataset_values | record_id | dataset_records |
| dataset_variable_categories | variable_id | dataset_variables |
| dataset_variables | dataset_id | research_datasets |
| discussion_evidence | discussion_id | finding_discussions |
| document_chunk_embeddings | chunk_id | document_chunks |
| document_chunks | document_version_id | document_versions |
| document_pages | document_version_id | document_versions |
| document_processing_jobs | document_version_id | document_versions |
| document_text_extractions | document_version_id | document_versions |
| document_versions | document_id | documents |
| documents | project_id | research_projects |
| ethics_approvals | protocol_id | ethics_protocols |
| ethics_protocols | project_id | research_projects |
| expert_review_item_ratings | expert_review_id | expert_reviews |
| expert_reviews | instrument_id | research_instruments |
| final_report_conclusions | report_id | final_reports |
| final_report_findings | report_id | final_reports |
| final_report_recommendations | report_id | final_reports |
| final_reports | project_id | research_projects |
| finding_discussions | project_id | research_projects |
| focus_group_guides | instrument_id | research_instruments |
| focus_group_probes | question_id | focus_group_questions |
| focus_group_question_objectives | question_id | focus_group_questions |
| focus_group_question_research_questions | question_id | focus_group_questions |
| focus_group_questions | section_id | focus_group_sections |
| focus_group_sections | guide_id | focus_group_guides |
| grounded_answers | query_id | rag_queries |
| instrument_pilot_studies | instrument_id | research_instruments |
| instrument_reliability_assessments | instrument_id | research_instruments |
| instrument_response_options | response_id | instrument_responses |
| instrument_responses | session_id | data_collection_sessions |
| instrument_validity_assessments | instrument_id | research_instruments |
| interview_guide_sections | guide_id | interview_guides |
| interview_guides | instrument_id | research_instruments |
| interview_probes | question_id | interview_questions |
| interview_question_conceptual_variables | question_id | interview_questions |
| interview_question_hypotheses | question_id | interview_questions |
| interview_question_objectives | question_id | interview_questions |
| interview_question_research_questions | question_id | interview_questions |
| interview_questions | section_id | interview_guide_sections |
| literature_matrices | project_id | research_projects |
| literature_reviews | project_id | research_projects |
| message_citations | message_id | conversation_messages |
| methodologies | project_id | research_projects |
| methodology_objectives | methodology_id | methodologies |
| methodology_questions | methodology_id | methodologies |
| notifications | project_id | research_projects |
| notification_deliveries | notification_id | notifications |
| observation_checklist_sections | checklist_id | observation_checklists |
| observation_checklists | instrument_id | research_instruments |
| observation_item_conceptual_variables | item_id | observation_items |
| observation_item_objectives | item_id | observation_items |
| observation_item_questions | item_id | observation_items |
| observation_items | section_id | observation_checklist_sections |
| observation_options | item_id | observation_items |
| participant_consents | project_id | research_projects |
| participant_eligibility_assessments | participant_id | participants |
| participant_identities | participant_id | participants |
| participants | project_id | research_projects |
| project_activities | project_id | research_projects |
| project_brief_development_types | project_id | research_projects |
| project_brief_items | project_id | research_projects |
| project_collaboration_policies | project_id | research_projects |
| project_evidence | project_id | research_projects |
| project_gaps | project_id | research_projects |
| project_invitations | project_id | research_projects |
| project_memberships | project_id | research_projects |
| project_reference_aliases | project_id | research_projects |
| project_reference_identities | project_id | research_projects |
| project_references | project_id | research_projects |
| project_task_artifact_links | task_id | project_tasks |
| project_task_assignees | task_id | project_tasks |
| project_tasks | project_id | research_projects |
| questionnaire_item_conceptual_variables | item_id | questionnaire_items |
| questionnaire_item_hypotheses | item_id | questionnaire_items |
| questionnaire_item_objectives | item_id | questionnaire_items |
| questionnaire_item_questions | item_id | questionnaire_items |
| questionnaire_items | section_id | questionnaire_sections |
| questionnaire_options | item_id | questionnaire_items |
| questionnaire_sections | questionnaire_id | questionnaires |
| questionnaires | instrument_id | research_instruments |
| rag_conversations | project_id | research_projects |
| rag_queries | conversation_id | rag_conversations |
| rag_query_documents | query_id | rag_queries |
| rag_query_evidence | query_id | rag_queries |
| recovered_report_sections | project_id | research_projects |
| reference_import_items | import_job_id | reference_import_jobs |
| reference_import_jobs | project_id | research_projects |
| reference_metadata_proposals | project_id | research_projects |
| reference_source_links | document_id | documents |
| report_document_versions | project_id | research_projects |
| report_export_jobs | report_id | research_reports |
| research_conclusion_findings | conclusion_id | research_conclusions |
| research_conclusions | project_id | research_projects |
| research_datasets | project_id | research_projects |
| research_finding_analysis_results | finding_id | research_findings |
| research_finding_code_applications | finding_id | research_findings |
| research_finding_qualitative_themes | finding_id | research_findings |
| research_findings | project_id | research_projects |
| research_hypotheses | project_id | research_projects |
| research_instrument_hypotheses | instrument_id | research_instruments |
| research_instrument_objectives | instrument_id | research_instruments |
| research_instrument_questions | instrument_id | research_instruments |
| research_instruments | project_id | research_projects |
| research_integrity_issues | review_id | research_integrity_reviews |
| research_integrity_reviews | project_id | research_projects |
| research_objectives | project_id | research_projects |
| research_problems | project_id | research_projects |
| research_questions | project_id | research_projects |
| research_recommendation_conclusions | recommendation_id | research_recommendations |
| research_recommendation_findings | recommendation_id | research_recommendations |
| research_recommendation_objectives | recommendation_id | research_recommendations |
| research_recommendations | project_id | research_projects |
| research_report_artifact_references | report_id | research_reports |
| research_report_authors | report_id | research_reports |
| research_report_chapters | report_id | research_reports |
| research_report_citations | section_id | research_report_sections |
| research_report_section_versions | section_id | research_report_sections |
| research_report_sections | chapter_id | research_report_chapters |
| research_reports | project_id | research_projects |
| response_scale_options | scale_id | response_scales |
| response_scales | project_id | research_projects |
| sample_size_calculations | sampling_plan_id | sampling_plans |
| sampling_plans | methodology_id | methodologies |
| similarity_checks | project_id | research_projects |
| similarity_matches | check_id | similarity_checks |
| study_populations | methodology_id | methodologies |
| template_application_records | project_id | research_projects |
| theoretical_framework_evidence | theory_id | theoretical_framework_theories |
| theoretical_framework_hypotheses | theory_id | theoretical_framework_theories |
| theoretical_framework_objectives | theory_id | theoretical_framework_theories |
| theoretical_framework_questions | theory_id | theoretical_framework_theories |
| theoretical_framework_theories | framework_id | theoretical_frameworks |
| theoretical_framework_variables | theory_id | theoretical_framework_theories |
| theoretical_frameworks | project_id | research_projects |

All these rows are PROJECT_OWNED. Guideline rows are conditional: workspace/global rows and rows used by another project are SHARED and retained. Other incoming FKs grant no deletion authority.

## Retained resources

| Resource | Classification | Policy |
|---|---|---|
| reference_entries; reference_authors; reference_identifiers; reference_metadata_fields | SHARED | Only candidate canonical entries detached by this purge are considered; every incoming FK and historical reference snapshot is checked. Author/identifier/field cascades occur only for genuinely unreferenced canonical entries. |
| storage_objects | SHARED | Candidate metadata is locked; retain if any surviving FK references it. Project FK becomes NULL. Delete binary only if its key has no surviving usage. |
| research_report_templates | SHARED / SYSTEM for system_template | No project owner FK. Retain; delete only the project-owned template application record. |
| academic_document_guidelines | PROJECT_OWNED / SHARED | Project FK grants ownership only if no other project uses the guideline through projects, reports, recovered sections, or template applications. |
| workspace_creation_drafts | EXTERNAL (user owned) | user_id FK only; no project owner. Preserve the user draft. uploaded_guideline_file_id is not a project FK. |
| audit_events; ai_requests; usage_ledger_entries | SYSTEM | ON DELETE SET NULL keeps operational/billing history. |
| subscription_renewal_reminders | SYSTEM | Subscription-owned idempotency history. Retain with notification_id cleared by its audited SET NULL FK. |
| project_storage_cleanup | SYSTEM | Independent durable outbox keyed by deleted project UUID; survives commit for retries. |
| users; workspaces; workspace_memberships; workspace billing/entitlement/credit/subscription records | EXTERNAL | Own lifecycle; no project deletion authority. |
| Unclassified incoming resource | EXTERNAL | Fail closed for any surviving blocking reference, including database cascade FKs. |

## Relationship and order findings

ProjectBrief is @Embeddable inside ResearchProject, so Brief scalar columns disappear with research_projects. project_brief_items is an @ElementCollection. V75 project_brief_development_types has composite primary key (project_id, development_type) and one owning FK to research_projects with ON DELETE CASCADE. In the inspected Java source the multi-type table has no mapped collection yet; the scalar legacy developmentType remains. Purge operates on real database rows and handles the collection table independently of JPA mapping.

The ownership entry for project_brief_development_types already existed at task start, including in the compiled resource. The reported failure is the boundary-check behavior of an absent effective ownership entry: rows in an unplanned child table are considered external even for ON DELETE CASCADE. A previously running process can retain an older Properties instance; this audit cannot establish which binary produced the original error. Rebuild/restart is required to load the verified policy.

The plan locks the root and every owned row, materializes exact row sets in transaction-local tables, checks incoming references outside those sets, and derives child-before-parent deletion order from actual FKs. Development types and custom fields precede research_projects. Reports, sections, citations, RAG evidence, quality reviews and artifact/context rows follow their actual FK order. ClaimEvidenceTrace is a Java helper, not an entity/table; claim_text snapshots live on citation rows (including V65 research_report_citations) and are removed with those owned usages. No imaginary claim-trace table was added. Documents.current_version_id and research_projects.active_guideline_id are cleared inside the same transaction to break known cycles. Exact deletion counts now guard against silently changed row sets. Unknown cycles or composite FKs fail closed for review. SET NULL no longer bypasses boundary protection globally: only explicitly audited system/shared root links and the subscription reminder notification link may detach. The audit additionally found notification_deliveries missing from the ownership allowlist; these notification-owned children are now deleted first.

No Flyway migration, FK change, JPA cascade or orphanRemoval change is needed for this fix. Existing canonical metadata cascades remain controlled by the reference cleanup service. A schema-policy integration test requires an explicit classification for every direct project FK and every incoming FK to a project-owned table. V75 brief_other_development_type is a parent scalar column and disappears with the project.

Database deletion, canonical cleanup, storage outbox insertion and success audit are one transaction. External dependencies and database failures throw stable coded exceptions and roll back all these changes. External failures log project, actor, timestamp, outcome and code; success audit includes counts without retaining the deleted title/content. Storage runs after commit, rechecks surviving keys, records PROJECT_PURGE_STORAGE_FAILURE and retries. It cannot participate atomically in a PostgreSQL transaction.

Frontend uses structured codes, keeps confirmation/request IDs, removes the deleted project from local cached lists, invalidates projects/dashboard/workspaces/recent lists, clears project/report data and active project selection, and navigates away from an unavailable project route.

## Validation

Final clean Java 21 compile: BUILD SUCCESS (purge-final-compile.log). Java 21 was selected only in the command environment; global Windows JAVA_HOME was unchanged.

Final focused acceptance: 15 tests, zero failures/errors/skips, BUILD SUCCESS (purge-acceptance-20261210-verified.log): 13 real PostgreSQL integration cases, one structured HTTP error contract, one normal-login authenticated MockMvc permanent-delete case. The HTTP test flushes trash state between requests because its enclosing test transaction otherwise defers the update; normal application requests commit independently. No custom token or production expiry change was used.

Covered fixtures include no legacy/collection development type, one and two collection types, custom Brief fields, preservation of the user-owned creation draft, notification deliveries, documents/versions/pages/chunks/embeddings, RAG evidence/citations, generated report sections, quality reviews, artifact previews/comments, uploaded guideline storage, conversations, shared canonical publications and shared storage with Project B, exact committed counts, and storage path protection/retry auditing. External FK rollback is tested for NO ACTION, SET NULL and CASCADE; document pointers, multiple development types, report/project rows and absence of cleanup work are checked after rollback.

Independent SQL checked four committed two-type fixture deletions from the final run. All four had zero remaining project rows and zero rows across every directly project-owned table (purge-final-db-check.txt). Child ownership chains remain protected by their actual FKs. The final tests additionally verify Project B and its reference/canonical resource survive Project A deletion.

Full backend suite: 603 tests, one failure, one skip (purge-full-java21.log). The failure is NestedGenerationIntegrationTests.researchDetailsReachNestedMethodologyAndAnotherProjectRemainsEmpty:125: an expected-isolated generated context contains the text Spring Boot. This code path was not changed by the purge work. All 12 purge cases present at that full-suite compilation passed; the final expanded acceptance set was compiled and run separately afterward.

Frontend typecheck, lint and production build completed successfully. Lint: zero errors, 29 warnings. Build: bundle-size warning (purge-ui-build-verified.log). Four focused purge/navigation tests passed (purge-ui-focused.log). Full npm.cmd test -- --run was stopped after reporting the AcademicWorkspaceArchitecture.test.tsx workspace-configuration test timeout and then ceasing progress; final output is in purge-ui-tests-cmd.log. That full frontend run is not a passing suite.

The existing separately running IntelliJ/server process was not restarted, so its loaded policy/binary has not been verified. Restart with the rebuilt code to replace any stale Properties instance. HTTP acceptance uses the complete Spring Security MockMvc path against PostgreSQL; committed service tests independently verify actual database commits and post-commit file cleanup. Multi-type rows were inserted as disposable database fixtures because the inspected Java API still exposes the legacy scalar rather than a mapped multi-type collection. Completing the multi-type creation/read API is outside this purge change. Shared templates are retained by policy; this run does not create a new template through the upload UI.
