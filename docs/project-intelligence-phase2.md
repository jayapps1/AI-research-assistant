# Phase 2: Project Intelligence Workspace

Scope: Project Work and its operational contracts. Existing `/app/projects/:projectId/research` remains the entry point. Global traceability/readiness and AI Copilot changes are outside this phase. This report distinguishes implemented behavior from verification results; see section 28 for the acceptance status.

## 1. Files inspected

Frontend: `ResearchPage.tsx`, `DashboardPages.tsx`, `AppShell.tsx`, `routes/paths.ts`, `workspaceMeta.ts`, `ActiveProjectProvider.tsx`, `ProjectBriefFields.tsx`, `ProjectContextSummary.tsx`, `ProjectDecisions.tsx`, evidence components, `ResearchWorkbenches.tsx`, `OperationsPages.tsx`, `api/endpoints.ts`, `types/api.ts`, existing research/dashboard/template tests, query providers and shared UI controls.

Backend: project authorization, project/brief/decision services and repositories; research design, methodology, populations, sampling, instruments, participants and collection services; dataset/import entities and services; evidence/storage services; report, chapter, section and template entities/services/repositories; purge ownership registry; relevant Flyway migrations through V81. Phase 1 profile, recommendations, compatibility, impact, application, generation context and workflow descriptor were inspected and retained.

## 2. Frontend files changed

New `frontend/src/features/projectWork/`: `types.ts`, `ProjectIntelligenceWorkspace.tsx`, `ProjectIntelligenceOverview.tsx`, `WorkEditors.tsx`, `useProjectIntelligence.ts`, `projectWorkEvents.ts`, `projectWorkInvalidation.ts`, `projectWork.css`, and workspace/invalidation tests. New `frontend/src/pages/ProjectDatasetLinks.test.tsx` and `frontend/src/test/projectWorkFixtures.ts`.

Integration changes: `ResearchPage.tsx`, `DashboardPages.tsx`, `ResearchWorkbenches.tsx`, `OperationsPages.tsx`, `api/endpoints.ts`, `api/client.ts`, `main.tsx`, `index.css` (mobile/tablet grid sizing), `MethodologyWorkflow.test.tsx`, and Phase 1 `TemplateIntelligencePanel.tsx`. Existing Phase 1 changes elsewhere in the working tree remain; this phase does not replace them.

## 3. Backend files changed

New `com.researchassistant.projectwork`: `ProjectWorkDtos`, `ProjectWorkRepository`, `ProjectWorkService`, `ProjectWorkController`, `ProjectWorkflowDefinitions`, and `ProjectIntelligenceService`. Integration changes: Phase 1 `TemplateIntelligenceService`, `project-purge-ownership.properties`, and one uploader assignment in `DatasetImportService` exposed by live dataset acceptance. New policy/integration tests and `DatasetImportOwnershipTests`.

## 4. Database migrations

V80 adds operational work tables, indexes, enum/status checks, optimistic versions, atomic numbering, and foreign keys. V81 adds link lifecycle rules: removed objectives/evidence detach relationships, while removed report sections or requirements set optional work-record links to null. Work records and report content are preserved. Applied V80 is immutable; V81 is a separate migration. No Flyway repair or historical content migration is used. All five tables are registered with the existing project purge ownership system.

## 5. New persisted models

`project_work_requirements`, `project_work_records`, `project_work_counters`, `project_work_requirement_objectives`, and `project_work_record_evidence`. Persistence follows the existing JDBC project-decision pattern; no duplicate JPA project, evidence, report, dataset or architecture entity is introduced.

## 6. New DTOs

Explicit Java records and matching TypeScript interfaces describe requirements, implementation/test records, project identity, modules, checks, actions, evidence summaries, dataset summaries, report destinations, chapter coverage, legacy facts and the aggregated summary. Typed enums constrain requirement types, priorities, statuses, record kinds and test types. Update inputs include `expectedVersion`; server IDs and audit fields are not submitted as editable input.

## 7. New APIs

All are under `/api/v1/projects/{projectId}`:

| Method | Path | Purpose |
|---|---|---|
| GET | `/project-intelligence` | Aggregated identity, Phase 1 workflow, operational state, coverage and counts |
| GET, POST | `/work/requirements` | List/create structured requirements |
| PUT | `/work/requirements/{requirementId}` | Version-checked update |
| GET, POST | `/work/records` | List/create implementation records and test cases |
| PUT | `/work/records/{recordId}` | Version-checked update |

Existing API names, research APIs and routes remain valid.

## 8. Workflow descriptor integration

Phase 1 `workflow()` and the aggregate endpoint use the same `ProjectWorkflowDefinitions` vocabulary. Explicit intelligent-template modules remain authoritative; keys from existing numeric profiles are normalized. Conservative generic defaults depend on workspace/project type and saved research design. Unknown research methods do not silently mandate empirical datasets/sampling. Literature-based and qualitative variants remain distinct. An optional Evidence access module is available when a profile omitted it. React dispatches the returned editor capability; it does not score templates or decide workflows independently.

## 9. Project Intelligence summary

One project-scoped endpoint aggregates saved project/brief facts, approved decisions, objective IDs, operational records, evidence metadata, dataset counts, analysis counts and actual report structure. It never downloads evidence files or full dataset values to populate cards. Read-only/edit capabilities come from project/workspace authorization. Cached summaries are scoped by project; an app-level mutation listener marks only matching project/resource summaries stale, including inactive summaries after report or dataset edits.

## 10. Software/System workflow

Compatible software profiles expose Overview, Requirements, System Design, Database, Implementation, Testing and Evidence. Users can perform the work within each module, inspect missing milestones, and open report destinations. Proposal features remain labelled planned information rather than implementation proof.

## 11. Research preservation

The existing ResearchPage editors are retained as embedded research tools, including setup synthesis, objectives/questions/hypotheses, methodology generation previews and explicit saves, instruments and participant/data collection entry points. Saved research information is reused without migration or re-entry. The embedded editor remains mounted across module changes to preserve local research form state. Approved draft/safety behavior remains covered by the existing methodology tests.

## 12. Coursework

Coursework defaults to Brief, Outline, optional Research Notes, Draft Work and optional Evidence. Draft Work opens the current report editor. Software Database/Implementation/Testing and empirical population/dataset requirements are not imposed by that default. Explicit template metadata may further specialize the workflow.

## 13. Requirements

Functional/non-functional requirements, constraints, actors and use cases are individual records with title, description, priority, explicit state, source, required flag and existing objective IDs. Codes are allocated atomically by the backend: FR, NFR, CON, ACT and UC. Updates retain identity/type/code and reject stale versions. Foreign objective links are rejected.

## 14. System design

Architecture pattern, components, integration, security boundaries, UI flows, deployment and technology choices reuse approved project decisions and legacy brief information. The existing decision API handles supersession. No second architecture store is introduced.

## 15. Database module

Database technology, entities, relationships, schema notes, normalization, dictionary and migration strategy are existing project decisions with canonical labels. Existing legacy schema text remains visible. No graphical ERD editor or duplicate schema repository is claimed.

## 16. Implementation

Individual components have explicit PLANNED, IN_PROGRESS, IMPLEMENTED, VERIFIED or BLOCKED state, technologies, description, implementation notes and optional scoped requirement/objective/report links. Existing project evidence IDs can be attached. Recorded proposal features never automatically create implemented components.

## 17. Testing

Tests have typed category, expected result, separately entered actual result, explicit execution state, required flag and existing evidence/requirement/objective/report links. NOT_EXECUTED is the default. PASSED/FAILED require a nonblank actual result in service validation and database constraints. No AI or deterministic logic manufactures results. Evidence is required for a test to satisfy operational completion, even when a user explicitly recorded a pass.

## 18. Evidence

The existing ProjectEvidencePanel and upload/storage APIs are reused. The summary exposes type, availability, report usage and illustrative/empirical provenance. AI-generated illustrations cannot fulfill empirical implementation/testing evidence checks. A test/implementation record attaches evidence IDs; it never stores duplicate files. Read-only users see evidence metadata without new upload controls.

## 19. Report coverage

Saved sections in the current project report are matched to module semantic purposes from template metadata. Backend report/chapter/section IDs produce scoped deep links, and the report editor honors those parameters only after validating against the selected report structure. Chapter coverage counts required sections with meaningful saved text, not empty headings or unsaved AI previews. Existing report generation/save/export remains separate and is never triggered automatically by Project Work.

## 20. Progress calculation

Overall percentage is `floor(100 * completed required checks / total required checks)`. Only required modules contribute. Checks represent operational milestones: recorded definition/objectives/scope, confirmed required requirements, documented design/schema, evidenced implementation, actual evidenced tests, persisted research records, or saved report content as appropriate. Template-declared evidence requirements add checks. Per-record optional items are excluded. Unknown/empty denominators return null. The UI exposes numerator/denominator and missing items; these percentages measure declared milestones, not elapsed project effort.

## 21. Status and stage

Status derives from checks and actual stored records: NOT_STARTED, IN_PROGRESS, MISSING_EVIDENCE, BLOCKED, READY_FOR_REVIEW or COMPLETE. Failed/blocked tests remain actionable. Implemented but unverified components can be ready for review. Active stages summarize concurrent work rather than enforce a waterfall lock. The saved Phase 1 project stage remains visible alongside operational active stages. Local next actions are deterministic module links, not the Phase 3 global next-action engine.

## 22. Security

Every read requires the existing project viewer authorization and every mutation requires editor authorization. Workspace membership and project membership are checked by the existing authorization service. Trashed projects reject edits. Requirement/objective/evidence/report IDs are checked against the selected project before writing links; update lookup includes project ID. Read-only capability is reflected in the UI. SQL table names used for ownership checks are whitelisted, values are bound, and conflict/invalid/unsupported/foreign-link errors use structured codes. Cross-project URL parameters do not authorize fetching foreign report chapters or datasets.

## 23. Phase 1 compatibility

Recommendation scoring, impact preview, non-destructive template application, semantic section metadata and generation context remain in Phase 1 services. A template change recomputes workflow and progress while retaining operational records and accepted report text. Records unsupported by the new workflow remain stored and are available again when a compatible workflow is selected. No competing template engine is added.

## 24. Backend tests

`ProjectWorkPolicyTests`: software/research/qualitative/literature/coursework definitions; explicit template adaptation; required/optional milestone arithmetic; empty/zero values; saved-content recognition; evidence/blocked status; empirical result safety. `ProjectWorkIntegrationTests`: real database persistence/numbering/versions, approved legacy decisions, evidence and saved coverage, foreign resource rejection, membership/read-only enforcement, template change preservation and normal purge cleanup. `DatasetImportOwnershipTests`: authenticated uploader assignment and import ownership. Existing Phase 1 template tests are retained.

## 25. Frontend tests

Workspace tests cover descriptor-driven software/research/coursework rendering, backend progress, active navigation, missing reasons, report/dataset/analysis links, existing evidence integration, failed-save input retention, dirty-navigation choices, requirement objective links, separate expected/actual test values, existing decision APIs, retry and read-only behavior. Invalidation tests exercise inactive scoped report/dataset/methodology mutations. Dataset-link tests cover a selected dataset outside the first page and rejection of a foreign URL ID. Existing methodology/template tests remain.

## 26. Backend build result

Java 21 clean compilation passed in isolated `.local-builds/phase2-review-verification` output (`phase2-isolated-compile.log`). Focused backend regression: **33 passed**, zero failures/errors (`phase2-isolated-backend-verified.log`), including Project Work policy/integration, dataset import ownership and Phase 1 templates. The requested full backend suite is currently running in the isolated build with bounded memory and workspace-local temporary files (`phase2-review-full-backend.log`). Earlier local file/cache permission failures are not reported as successful runs. No Java version or application architecture was changed to bypass them.

## 27. Frontend build result

Typecheck passed (`frontend/phase2-review-typecheck.log`); lint passed with **0 errors, 29 existing warnings** (`frontend/phase2-review-lint.log`). Production build passed in fresh ignored `frontend/dist_phase2_review_verified` output (`frontend/phase2-production-verified.log`); replacing the older `dist/assets` directory was blocked by Windows file permissions. Focused final regression: **26 passed** across workspace, invalidation, dataset links, methodology, templates and reference isolation (`frontend/phase2-current-focused.log`). Earlier full run: 289 passed and one reference-isolation timing failure; its three tests passed unchanged on rerun. A final full run is in progress (`frontend/phase2-review-full-frontend.log`).

## 28. Live browser acceptance

Final live acceptance **passed**, exit code 0 (`phase2-workspace-acceptance-verified.log`). `ops/verify-project-work.mjs` creates local fixture accounts/projects and checks software/research/coursework/legacy descriptors, real dataset counts, browser create/save/refresh for requirements, design, database, implementation and test cases, evidence-driven progress, report/dataset links, template-change preservation, and cross-project read/link rejection. It checks actual content bounds at 1600, 1280, 768 and 375 pixels after sidebar transitions; mobile/tablet shell grid tracks use `minmax(0, 1fr)` so hidden document overflow cannot conceal clipping. No paid AI request is made. Test cases only receive explicitly recorded observed results.

Verified screenshots: [desktop](verification/phase2-project-work-1600-1797022246445.png), [mobile](verification/phase2-project-work-375-1797022246445.png). Screenshots use unique run names to avoid overwriting files owned by earlier verification processes. Decision-save waits observe the cleared editor before navigating; a save does not erase accepted report content.

## 29. Known limitations

Progress measures declared milestones and is explained by checks, not a prediction of remaining effort. Saved-content coverage uses a conservative text heuristic rather than academic quality grading. Database/design work uses structured decision labels and notes rather than an ERD editor or component graph. Full qualitative coding execution remains unavailable. Workflow switching preserves unsupported records in storage; it does not migrate them to unrelated modules. Dirty warnings cover module switching, workspace links and browser unload; global application navigation is not replaced. Existing analysis execution, credits, RAG and export internals are outside this phase and require their existing regression checks.

## 30. Deferred Phase 3 and Phase 4 work

Phase 3: global traceability matrix, objective-driven analysis redesign, project-wide readiness/issues and ordered Next Best Action engine, findings/conclusions/recommendations graph, and qualitative persistence expansion. Phase 4: contextual AI Copilot, AI Studio/navigation repositioning, structured cross-workspace AI context, report section readiness/source projection and Copilot credit UX. Phase 2 supplies scoped IDs and operational metadata only; it adds no provider calls, new RAG pipeline or competing report generator.
