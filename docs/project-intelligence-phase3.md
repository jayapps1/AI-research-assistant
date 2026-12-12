# Phase 3 engineering report

Status: implementation increment with live API validation; **not a declaration that all Phase 3 acceptance criteria are complete**. Phase 1 and Phase 2 changes already present in the working tree were preserved. No commits, deployments, or changes to existing project data were performed. Live acceptance creates explicitly labelled test projects through application APIs.

## 1. Files inspected

Frontend: `pages/ResearchWorkbenches.tsx`, `pages/ResearchPage.tsx`, `pages/DashboardPages.tsx`, `pages/OperationsPages.tsx`, `layouts/AppShell.tsx`, `features/projects/`, `features/evidence/ProjectEvidencePanel.tsx`, `api/endpoints.ts`, `api/client.ts`, `types/api.ts`, `types/academic.ts`, Phase 2 `features/projectWork/` (workspace, overview, types, events, invalidation and tests). Phase 1 `features/templates/TemplateIntelligencePanel.tsx` was located; backend template intelligence/profile/workflow contracts were traced.

Backend: analysis controller, workflow service, DTOs, run/result/finding/discussion/conclusion/recommendation entities and repositories; dataset controller, service, validation service, model and repositories; objective/question/hypothesis ownership loaders; project authorization; Phase 2 work DTOs/repository/service/controller/intelligence/workflow definitions; template intelligence DTOs/service; evidence metadata queries and lifecycle; report section entities/repository/semantic purposes; reference ownership/metadata; security audit boundary and enum; Flyway V11?V17 and Phase 1/2 migrations V78?V81; purge ownership configuration.

## 2. Frontend changes in this increment

- Added `features/intelligence/types.ts`, `api.ts`, `ObjectiveAnalysis.tsx`, `ProjectReadiness.tsx`, `Intelligence.test.tsx`.
- Extended `pages/ResearchWorkbenches.tsx`: objective landing tab, readiness/traceability tabs, contextual advanced plans, actual stored results in history, real result selection and manual finding creation replacing random placeholder IDs.
- Extended `api/endpoints.ts` with existing-run result retrieval.
- Integrated readiness into Phase 2 `ProjectIntelligenceOverview.tsx` and `ProjectIntelligenceWorkspace.tsx`.
- Extended `projectWorkEvents.ts` and `projectWorkInvalidation.ts` for analysis/findings/conclusions/recommendations and focused intelligence invalidation.

## 3?6. Backend, database and contracts

Added `intelligence/IntelligenceDtos.java`, `ProjectReadinessService.java`, `ProjectTraceabilityService.java`, `ProjectReadinessController.java`. Extended `AnalysisWorkflowService.java`, `AnalysisWorkflowController.java`, `AnalysisDtos.java`, `AnalysisResult.java`, `ProjectEvidenceService.java`, `SecurityAuditEventType.java`, and `project-purge-ownership.properties`.

New Flyway migrations: **V82** explicit traceability links, uniqueness/index, database endpoint ownership trigger; **V83** nullable historical-safe result provenance columns. No released migration was edited. Existing analysis runs remain the plan entity; no duplicate numerical-result or evidence entity was added. The new relational link table uses JDBC and does not require a new JPA entity.

Strong DTOs: severity/entity/relation/plan-status enums; link input/link; node/trace row/traceability; run/objective analysis/analysis intelligence; issue/category/section readiness/action/readiness; result provenance. Frontend intelligence contracts mirror these data structures.

## 7. API changes

- `GET /api/v1/projects/{projectId}/analysis-intelligence`
- `GET /api/v1/projects/{projectId}/readiness`
- `GET /api/v1/projects/{projectId}/next-actions`
- Existing `GET /api/v1/projects/{projectId}/traceability-matrix` retains legacy fields and adds `structured`.
- `POST /api/v1/projects/{projectId}/traceability-links`
- `DELETE /api/v1/projects/{projectId}/traceability-links/{id}`
- `GET /api/v1/analysis-runs/{runId}/results`

Existing create/complete-run and findings APIs remain in use. There is no second statistical API.

## 8?11. Objective analysis, dataset linking, plans and recommendations

Existing `AnalysisRun` stores project/objective/question/hypothesis/dataset, method, parameters, actor and timestamps. The objective panel creates an explicit objective-owned dataset plan through that API. Advanced analysis retains variable selection, requested method, alpha and missing-data policy in parameter JSON. Unsupported inferential methods are represented as CUSTOM plans, not claimed as executed descriptive results.

Derived plan status checks actual run status, result existence, dataset readiness and approved linked findings. Creating a plan cannot complete an objective. Completing a dataset run requires READY validation, actual records and variables. AI-origin numerical result submissions are rejected. Invalid datasets can have a plan but cannot be completed through this endpoint.

The template's expected analysis capabilities are displayed as workflow context. **A new design-aware statistical recommender and inferential executor were not implemented.** No test recommendation is inferred from a dropdown. The current API saves planned runs and records externally performed or imported results; the new landing page does not claim to execute those methods.

## 12?19. Traceability and report linkage

The structured matrix projects existing relationships and explicit new links without copying source files or numerical payloads. It follows objective ? question/requirement/analysis/finding/conclusion, requirement ? implementation/test, test/implementation ? existing evidence, analysis ? dataset/finding, finding ? discussion/conclusion/recommendation, conclusion ? recommendation, and work/evidence ? existing report section.

Supported relationships are whitelisted by endpoint types: ADDRESSED_BY, IMPLEMENTED_BY, VERIFIED_BY, ANALYZED_BY, SUPPORTED_BY, SUPPORTS, USED_IN. The UI groups reached records under objectives, shows missing findings/conclusions/report links and missing test results/evidence, and lists unlinked records. It does not expose an editable raw SQL graph.

Findings preserve exact saved result payloads as their source snapshot; client-supplied replacement snapshots are ignored on create/update and recomputed from source records on approval. Numerical result, manual interpretation and report content remain distinct. Existing conclusion source approval checks and recommendation source checks are retained. AI drafting APIs remain present but unavailable where the existing backend intentionally disables them.

Report section links reuse Phase 2 report/chapter/section routes. Explicit links supplement rather than replace native links. A full user-facing editor for all relationship combinations is still outstanding.

## 20?24. Readiness and next actions

The backend reuses template-aware workflow checks, then adds objective-result/finding checks, required test actual-result/evidence and requirement-test issues, dataset blockers, meaningful saved required-section coverage, reference metadata/citation availability, and section prerequisite projections. Required atomic checks have equal weight; optional modules do not lower the percentage. Empty sets return unknown where appropriate. Overall project and report percentages are separate. A saved report draft does not prove empirical work happened.

Categories follow the selected workflow rather than a universal static research/software list, with explicit analysis/report/reference categories where applicable. Issues contain stable code, shared severity, entity identity, category, explanation, recommended action, route and blocking flag. Finalization readiness additionally checks blockers/high issues; this projection does not silently bypass the existing report finalization checks.

Actions are deterministically ordered by severity and dependency code (validation, actual test results, test evidence, requirement coverage, unfinished analysis, missing findings), then category/code/entity identity, capped at five. No readiness-impact percentage is invented.

No intelligence service depends on an AI provider or credit service. Live acceptance compares AI usage before and after deterministic operations.

## 25?27. Security, data protections and performance

Read projections enter through existing project viewer authorization; edits require editor authorization. Existing structured evidence creation and evidence updates also now validate section ownership, closing paths that previously accepted a same-user foreign project section. Endpoint ownership is checked against a fixed entity/table whitelist, including report sections through report/chapter ownership. The V82 database trigger independently verifies same-project endpoint ownership and takes key-share locks. Explicit link uniqueness makes retries idempotent. Creator/time metadata and existing audit services cover plan creation and link writes; finding approval keeps its original audit event. Purge ownership includes the new project-owned link table.

Readiness and traceability use metadata/aggregate queries and Phase 2 projections. They do not read file bytes or all dataset values. Existing Phase 2 report-summary code still loads saved section bodies to determine meaningful content; replacing that with a persisted content marker is an outstanding performance improvement. Large native graph queries have bounded round trips, though correlated result/finding count subqueries should be profiled for very large projects.

## 28?32. Verification

- New backend `ReadinessPolicyTests`: planned/completed distinction, validation gate, required result/finding, optional exclusion, unknown readiness, action priority/cap and allowed relation chains.
- New `Phase3IntegrationTests` extends the existing Phase 2 fixture: native software objective/requirement/test projection, missing result/evidence issues, explicit link persistence, service and database cross-project rejection, old empty-project behavior. Inherited Phase 2 cases are also exercised.
- New frontend tests cover objective empty state/software context, advanced deep link, backend readiness values and expansion, next-action links, traceability/warnings, loading/errors and no analysis mutation for deterministic reads. Together with existing Project Work tests, the focused run passed **17 tests**.
- Java 21 isolated compile passed. The requested default clean failed because existing target class files were locked; Maven also initially selected Java 17 through JAVA_HOME. Dedicated local POMs preserve Java 21 and only change output directory. Earlier overlapping output-directory test runs are invalid and excluded from results.
- Full backend and frontend suite outcomes and final build/lint outcomes are recorded below. No failed test was deleted.
- Live API acceptance script: `ops/verify-phase3.mjs`; successful output: `phase3-live-acceptance.log`. It registers a disposable user, creates research/software projects, uploads a labelled synthetic categorical fixture, validates it, records exact backend dataset-profile output, verifies exact finding snapshot and approval, native graph linkage, readiness refresh, test warnings, action ordering, cross-project rejection and unchanged AI usage. It uses no direct SQL.
- Live test projects retained for review: research `e32d35a2-be66-4bff-84cd-c45506e0f82d`; software `d209efce-1cf5-46c5-9e72-9b2b30cf4851`.

## 33?35. Remaining Phase 3 work and Phase 4 boundary

These are **Phase 3 gaps**, not work reclassified as Phase 4:

- Full browser acceptance at desktop/mobile sizes and all requested scenario combinations.
- Software testing-based findings without forcing an analysis-result source, with complete implementation ? testing finding ? report UI.
- Immutable dataset revisions/snapshots. New provenance observes dataset metadata/counts/parameters only; historical fields remain null. The response explicitly describes this limitation.
- More complete instrument/literature/citation validity, figure-reference and section-specific dependency rules. Current section readiness is a conservative projection of existing workflow prerequisites, not a comprehensive academic validation engine.
- Inline dataset validation/missingness details on objective cards; existing dataset workbench remains the detailed source.
- Complete visual relationship editing, qualitative persistence, richer design metadata validation, and finer requirement-test coverage scoring.
- Full finalization integration, issue persistence/dismissal policy and broader scale/performance measurements.

Qualitative codes/themes/memos and AI qualitative suggestions remain disabled; no qualitative results were invented. Statistical chart renderers remain data-driven and separate from report-image generation.

Phase 4 deferred exactly as requested: full AI Copilot / AI Studio navigation redesign, deeper report-side readiness presentation and copilot orchestration. Existing AI/report/RAG/auth/credit functionality was not replaced.

## Final verification results

- Full frontend JSON run: **294 passed, 0 failed**, 98 reported suites (`frontend/phase3-test-results.json`). This run completed naturally; the attempted diagnostic stop found it had already exited. A redundant verbose diagnostic rerun was started just as the successful full run completed; it is not used as validation evidence.
- Latest focused frontend: **17 passed** (`frontend/phase3-focused-final.log`).
- Latest frontend production build: passed (`frontend/phase3-build-final.log`). Separate typecheck passed; lint passed with **0 errors / 29 warnings** (`frontend/phase3-typecheck-final.log`, `frontend/phase3-lint-final.log`).
- Phase 3 backend policy + database integration: **15 passed** (`phase3-verified-focused-backend.log`).
- Subsequent evidence ownership fix and policy regression: **9 passed**, fresh Java 21 compile passed (`phase3-security-tests.log`).
- Full backend suite: **713 reported, 0 failures, 0 errors, 1 skipped** (`phase3-final-backend.log`). This full run precedes the final evidence ownership guard; that small subsequent change received the separate fresh compile and 9-test security/policy run above.
- Live API acceptance passed (`phase3-live-acceptance.log`); complete browser acceptance was not performed.

Extended live API acceptance also verified that an actual observed traceability test result and its recorded observation note resolve TEST_RESULT_MISSING and TEST_EVIDENCE_MISSING, that the objective reaches the linked report section, and that a meaningful section save updates report readiness. The note describes the assertion actually executed; no screenshot, benchmark, usability score or statistical outcome was invented. This is API acceptance, not a browser acceptance claim.

Latest extended acceptance fixture projects: research `734d315b-c7d2-4509-a8f3-73cf7260d35e`, software `f3f1e1bf-baf5-4ad6-8fe6-f0759b1e1d69`. Earlier fixture projects remain labelled test data. The isolated acceptance backend on port 8103 was used for verification only; it is separate from any pre-existing project runtime.
