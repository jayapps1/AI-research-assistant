# Phase 5 hardening — implementation and verification record

Status: **PHASE 5 COMPLETE** for the requested statistical execution and immutable revision scope. Final verification is recorded below. Earlier incomplete-status statements are historical and superseded by this completion record.

## Audit

Work began on the local `main` branch with a clean working tree. No remote-main synchronization is claimed. Reviewed Phase 1–4 reports (Phase 1 is named `template-intelligence-phase1.md`, rather than `project-intelligence-phase1.md`), Project Work definitions/DTOs/service/projections, readiness/traceability policies, template scoring/application, analysis run/result entities and completion workflow, dataset variable/value models, existing tests, frontend Objective Analysis/Project Work/navigation/types, build configuration, migration sequence through V83, and Phase 3/4 acceptance scripts.

The audit found that testing completion required PASSED, despite a separate failed/blocked indicator. Legacy requirements prose could supply the empty structured-requirements gate. Design/database each accepted any one matching fact. Template document scoring depended on the currently selected template. Objective Analysis always selected DESCRIPTIVE_SUMMARY. Analysis completion records submitted payloads; it does not execute statistical procedures. Existing provenance captures counts/timestamps, without immutable dataset values.

## Changes

- `TestingPolicy` centralizes executed-outcome semantics: PASSED, FAILED or BLOCKED plus a nonblank actual result. PLANNED/NOT_EXECUTED and expected-only records do not count. Metrics cover required defined/executed/passed/failed/blocked/notExecuted/withEvidence/withoutEvidence tests. Evidence must be available and empirical.
- Project Intelligence exposes these metrics and separate execution/evidence checks. Completed work with adverse outcomes can use COMPLETED_WITH_FAILURES. Readiness emits TEST_OUTCOME_REVIEW independently of missing execution. Failed outcomes never become missing-result warnings when actual results exist. The Project Work testing panel displays execution, evidence and outcome separately.
- Empty structured requirements remain incomplete even when legacy prose exists. LEGACY_DOCUMENTATION_AVAILABLE explains the need for explicit review. Existing prose and the requirement editor remain available; no requirements are synthesized.
- Template section validationPolicy supports explicit `FACT:<decision label>` atomic checks. V85 adds architecture/component/responsibility/integration/security/technology and database/entity/relationship/schema/dictionary/normalization requirements only to the existing software template. Architecture and database remain separate. Component Responsibilities is available in the existing decision editor. Evidence requirements retain the existing template mechanism.
- Template document preference is inferred from workspace metadata, independent of the selected template. Explicit project preference persistence remains unimplemented. Compatibility aliases are configured in `template-compatibility-aliases.properties`, including example institution and document-type aliases; the same mechanism accepts department/programme aliases. There is no fuzzy authority. Unknown/ambiguous aliases remain distinct.
- Section matching supports normalized headings and compatible chapter+semantic context, conservatively excluding broad SYSTEM_DESIGN semantic-only matches. Multiple candidates remain reviewable. Existing application preserves node IDs, content and linked data; no report text rewrite is added. Persistent explicit mapping management remains outstanding.
- V84 adds first-class statistical method enum/database values without removing old values. These are plan vocabulary, **not a claim of implemented execution**.
- `StatisticalRecommendationService` deterministically advises descriptive/frequency, chi-square, correlation, independent/paired t tests, ANOVA and continuous-predictor regression from explicit intent/measurement/design inputs. Unsupported or missing variable combinations return blocking issues instead of a descriptive fallback. Missing sample-size/missingness information produces warnings. Assumptions are requirements to evaluate, never fabricated outcomes. Alternatives and dataset-derived design validation need further implementation.
- The recommendation endpoint requires an active authenticated user with project viewer access. Inputs contain design metadata, not independently trusted resource IDs. It calls no provider and debits no credits.
- Objective Analysis requires explicit method selection. It retains Advanced Analysis and clearly states that creating a plan does not execute it. A full variable-selection/recommendation/execution UI remains outstanding.
- Desktop academic-project sidebar hides duplicate primary workflow links while retaining supporting links. Primary links remain in the project navigation and in the sidebar below 901px. Existing routes and Copilot mounting remain unchanged. Responsive browser acceptance remains outstanding.
- GitHub Actions adds Java 21 compile/tests and Node 24 install/typecheck/lint/tests/build. PostgreSQL uses a pgvector service with isolated CI credentials, explicitly overriding local test datasource settings. AI providers remain disabled by existing test configuration. The workflow has not run on GitHub.

## Migrations and preservation

Only V84/V85 are added. No historical migration was changed. V84 expands the existing CHECK constraint; V85 changes only software template metadata. Neither migration deletes report/project/evidence/reference/result data. Existing JPA models, APIs, authentication/authorization, RAG, credits and export implementation remain in place.

## Verification

Java and javac report Temurin 21.0.12.1. Initial Maven used Java 17 via JAVA_HOME; verification commands explicitly select Java 21. Standard Maven first encountered an inaccessible default repository, then a dependency-cache access restriction. An isolated build with the existing cache and permitted execution passed compilation (`phase5-isolated-compile.log`). This is not a claim that the standard target-directory build passed.

Backend full regression, frontend full regression, fresh live backend and acceptance results are recorded below as they complete. Frontend lint initially reported zero errors and 29 existing warnings. New tests cover testing semantics, aliases/document independence and statistical recommendation combinations; ObjectiveAnalysis has an explicit-method selection regression test. `ops/verify-phase5.mjs` creates labelled synthetic observed assertions, records 8 passing and 2 failing outcomes with observation evidence, and verifies execution/health/AI-usage separation against the running API.

## Outstanding work and acceptance limits

This change does **not** complete the requested statistical engine, immutable revision/snapshot storage, analysis-run design persistence, deterministic assumption calculations, result-origin schema, snapshot staleness, result execution/retry pipeline, or quantitative/snapshot acceptance. No statistics have been invented or attributed to AI.

Section readiness still uses the existing module projection; the expanded section contract, linked-source staleness and deterministic report consistency comparisons remain outstanding. Copilot execution counts now reuse TestingPolicy, including observed BLOCKED outcomes. Existing traceability and Copilot safeguards are preserved; new chain warnings and safe Copilot action expansion remain outstanding. Qualitative coding persistence remains unsupported, as existing messaging states.

No successful provider-backed AI request is claimed. The acceptance backend intentionally disables providers. Full export/publication/browser/mobile acceptance and remote CI success are not claimed. Full Phase 5 must remain open until those checks and outstanding implementations are completed.

## Recorded checks

- Isolated Java 21 compilation passed.
- Focused backend regression: **33 passed**, zero failures/errors (`phase5-focused-backend.log`).
- Frontend initial full suite: **298 passed, 2 failed** across 54 files (`frontend/phase5-tests.log`). The failing WorkspaceFlow and AcademicSectionDraftAssistant tests passed unchanged on a focused single-worker rerun, together with the new ObjectiveAnalysis test: **33 passed** (`frontend/phase5-recheck-tests.log`). The new ObjectiveAnalysis test also passed alone. This does not constitute a clean full-suite result.
- Frontend typecheck passed; lint: **0 errors, 29 warnings**. Production build passed with the existing chunk-size advisory (`frontend/phase5-build.log`).
- Live new acceptance passed against port 8105 (`phase5-live-acceptance.log`): 10 defined/executed, 8 passed, 2 failed, 10 with empirical observation evidence; two outcome warnings, no missing-result warnings; CHI_SQUARE recommendation; unchanged AI usage.
- Replaying Phase 3 acceptance exposed a fallback-workflow evidence-warning regression. The fallback per-test evidence gate was restored using the existing definition evidence requirements; final live rerun is required.
- Full backend regression finished with **737 tests, 3 failures, 0 errors, 1 skipped** (`phase5-final-backend-tests.log`). All three failures were the inherited `legacyFactsAndApprovedDecisionsAreReusedWithoutCopyingOrClaimingImplementation` assertion expecting the retired aggregate `DESIGN` check instead of the software template's atomic fact checks. This is not a passing full regression.

## Final live reruns

The rebuilt acceptance backend passed both `ops/verify-phase5.mjs` and the existing `ops/verify-phase3.mjs`. See `phase5-live-final-acceptance.log` and `phase5-phase3-final-acceptance.log`. The latter verifies objective plan/dataset validation, imported backend-profile payload and finding snapshots, approval, derived traceability, readiness refresh, evidence-warning resolution, saved report linkage, cross-project rejection and unchanged AI usage. It does not execute a statistical hypothesis test or prove immutable revisions.

## Changed file manifest

- `.github/workflows/ci.yml`
- `docs/project-intelligence-hardening-phase5.md`
- `frontend/src/features/intelligence/ObjectiveAnalysis.test.tsx`
- `frontend/src/features/intelligence/ObjectiveAnalysis.tsx`
- `frontend/src/features/projectWork/ProjectIntelligenceWorkspace.tsx`
- `frontend/src/features/projectWork/types.ts`
- `frontend/src/index.css`
- `frontend/src/layouts/AppShell.tsx`
- `ops/verify-phase5.mjs`
- `src/main/java/com/researchassistant/analysis/controller/StatisticalRecommendationController.java`
- `src/main/java/com/researchassistant/analysis/entity/AnalysisRun.java`
- `src/main/java/com/researchassistant/analysis/service/StatisticalRecommendationService.java`
- `src/main/java/com/researchassistant/copilot/CopilotContextService.java`
- `src/main/java/com/researchassistant/intelligence/ProjectReadinessService.java`
- `src/main/java/com/researchassistant/projectwork/ProjectIntelligenceService.java`
- `src/main/java/com/researchassistant/projectwork/ProjectWorkDtos.java`
- `src/main/java/com/researchassistant/projectwork/ProjectWorkflowDefinitions.java`
- `src/main/java/com/researchassistant/projectwork/TestingPolicy.java`
- `src/main/java/com/researchassistant/template/service/CompatibilityNames.java`
- `src/main/java/com/researchassistant/template/service/TemplateIntelligenceService.java`
- `src/main/resources/db/migration/V84__first_class_statistical_analysis_methods.sql`
- `src/main/resources/db/migration/V85__software_template_atomic_design_checks.sql`
- `src/main/resources/template-compatibility-aliases.properties`
- `src/test/java/com/researchassistant/analysis/StatisticalRecommendationTests.java`
- `src/test/java/com/researchassistant/projectwork/TestingPolicyTests.java`
- `src/test/java/com/researchassistant/projectwork/ProjectWorkIntegrationTests.java`
- `src/test/java/com/researchassistant/template/CompatibilityNamesTests.java`
- `src/test/java/com/researchassistant/template/TemplateIntelligenceTests.java`

Final full frontend rerun: **55 files / 301 tests passed**, with `--pool=threads --maxWorkers=1 --testTimeout=60000` (`frontend/phase5-final-tests.log`). Final typecheck passed (`frontend/phase5-final-typecheck.log`). No test assertions were relaxed.

## Continuation: atomic design regression

Updated the inherited Project Work regression to assert the individual architecture fact and remaining incomplete component facts. Added integration coverage for all six architecture and six database facts, verifying that the two modules remain independent and that complete decision documentation still does not replace required diagram evidence or create implementation records. The same coverage runs in the Phase 3 and Copilot Phase 4 subclasses.

The CI frontend test command now uses the single-worker configuration from the successful full frontend rerun above. GitHub execution is still unverified.

Verification: Java 21 compilation and all **25 affected integration tests passed**, with zero failures, errors or skips (`phase5-continued-focused-verified.log`): Project Work 6, Phase 3 8, Copilot Phase 4 11. This rerun includes every previously failing inherited test and the new atomic fact/evidence checks. `git diff --check` passed. This is an affected-suite rerun; the entire backend suite was not rerun after this test-only correction. The statistical execution, immutable snapshots and other Phase 5 work listed above remain outstanding.


## Statistical execution and revision completion - 2026-12-12

Both outstanding implementations are functional and verified. No historical migration was edited. Existing working-tree Phase 5 work was retained.

### Supported and deferred procedures

Implemented DESCRIPTIVE, FREQUENCY, CROSSTAB, CHI_SQUARE, CORRELATION (Pearson), T_TEST (Welch independent samples), PAIRED_T_TEST (same-record pairs), ONE_WAY_ANOVA, and LINEAR_REGRESSION (simple OLS with one predictor). Legacy enum values remain supported as stored vocabulary; DESCRIPTIVE_SUMMARY, ANOVA and REGRESSION aliases execute the corresponding supported procedures. Other legacy procedures retain imported-result workflows.

Apache Commons Math 3.6.1 supplies descriptive statistics, probability distributions, chi-square, Pearson correlation and simple regression. Raw numeric results and parameters are persisted, not just formatted summaries. Deferred: multiple regression, Spearman, post-hoc comparisons, automatic normality/linearity/variance diagnostics, imputation and effect sizes. Degenerate inferential configurations, unsupported metadata and unsupported missing-data policies produce validation errors.

### Execution, recommendations and assumptions

A plan is created through the existing analysis-runs API. The separate authenticated execute API locks the planned run, captures/reuses a dataset revision, calculates exclusively from its stored values, saves the run's revision before inserting its result, and records SYSTEM_CALCULATED with DETERMINISTIC_SYSTEM content origin. Existing completion/import APIs remain distinct and reject AI-generated/AI-assisted empirical results. Origins also include IMPORTED_EXTERNAL, USER_RECORDED and LEGACY_IMPORTED.

Dataset-based recommendations inspect project ownership, stored measurement levels/types, observed groups, sample size and requested intent/pairing. Unsupported multiple-predictor configurations are blocked. The planner requires an explicit method or backend recommendation; selecting a dataset does not execute anything. Chi-square expected-cell frequencies are evaluated with real counts and threshold warnings. Independence, normality, linearity and equal variance remain explicitly NOT_EVALUATED.

### Immutable revision schema and strategy

`dataset_revisions` stores id, dataset_id, project_id, revision_number, created_at, source_updated_at, row_count, variable_count, content_hash and snapshot_json. Unique keys cover (dataset_id, content_hash), (dataset_id, revision_number), and (id, dataset_id, project_id). Run/result revision foreign keys and ownership triggers enforce project/dataset provenance; revision indexes support tracing.

The full snapshot contains ordered variable definitions, names, data types, measurement levels, category definitions, ordered record identities and all typed values/missing flags. One PostgreSQL SELECT captures all arrays and source timestamp under one consistent MVCC view. SHA-256 identifies identical state; a per-dataset transaction advisory lock serializes allocation/deduplication. There are no table-wide capture locks. Database triggers reject revision mutation and changes to executed run provenance or calculated results. Existing authorized project deletion retains its cascade behavior.

Legacy results retain null revision references and display the legacy warning. Findings preserve exact result payloads and existing report/finding/result/run links retain the revision trace. A changed live dataset creates a new revision; old results are not recalculated. The UI displays analysis/current revision numbers and the rerun recommendation.

### Final verification evidence

- Java and javac 21.0.12.1; Maven 3.9.16 explicitly ran with Java 21.
- Requested root clean compile passed: `phase5-completion-root-compile.log`.
- Full backend regression passed: 763 tests run, 0 failures, 0 errors, 1 existing conditional skip: `phase5-completion-final-backend.log`. Executed tests passed: 762. The skip is `currentMarketplaceCanonicalBreaksReachFinalSnapshotWordAndPhysicalPdfPages`, which requires an absent hard-coded local Farmer-to-Buyer report; no tests were disabled for this task.
- New backend coverage: 16 statistical + 3 recommendation + 7 revision/security tests, all passed without skips. Includes exact results, invalid numeric input, missing policies, metadata restrictions, immutable snapshots/results/run provenance, deduplication, live-value mutation, foreign-project isolation, unauthorized run execution, AI-origin rejection and capture while an unrelated writer holds a ROW EXCLUSIVE lock.
- Full frontend suite: 55 files / 301 tests passed: `frontend/phase5-completion-ui-final.log`. The objective workflow test passed again after final label corrections: `frontend/phase5-completion-objective-final.log`.
- Final frontend typecheck passed; lint 0 errors / 29 existing warnings; production build passed: `frontend/phase5-completion-typecheck-final.log`, `frontend/phase5-completion-lint-final.log`, `frontend/phase5-completion-build-final.log`. Existing chunk-size advisory remains.
- Final live API/browser acceptance passed: `phase5-completion-live-final-success.log`. Chi-square observed [[20,10],[10,20]], expected [[15,15],[15,15]], N=60, statistic=6.666666666666667, df=1, p=0.009823274507519186. Welch groups N=3 each, means 2 and 5, SD=1 each, t=-3.6742346141747673, df=4, p=0.021311641128756716, 95% difference CI [-5.266957935381095,-0.7330420646189051].
- Live acceptance verified revision IDs, finding creation, unchanged-state reuse, R1 preservation after a schema edit/R2 creation, unchanged old payloads, cross-project and AI-origin rejection, visible browser staleness, and objective recommendation -> plan -> execute -> finding. Screenshot: `.local-acceptance/statistical-objective-workflow.png`.
- Windows output-directory permission failures were handled by archiving verified build paths and using isolated build directories, without changing implementation to accommodate locks. Temporary verification configs were removed; task-started servers were stopped. `git diff --check` passed.

### Statistical/revision file manifest

- `pom.xml`
- `src/main/java/com/researchassistant/analysis/entity/AnalysisRun.java`
- `src/main/java/com/researchassistant/analysis/entity/AnalysisResult.java`
- `src/main/java/com/researchassistant/analysis/dto/AnalysisDtos.java`
- `src/main/java/com/researchassistant/analysis/service/AnalysisWorkflowService.java`
- `src/main/java/com/researchassistant/analysis/service/StatisticalAnalysisService.java`
- `src/main/java/com/researchassistant/analysis/service/StatisticalExecutionService.java`
- `src/main/java/com/researchassistant/analysis/service/StatisticalRecommendationService.java`
- `src/main/java/com/researchassistant/analysis/service/DatasetRevisionService.java`
- `src/main/java/com/researchassistant/analysis/controller/StatisticalExecutionController.java`
- `src/main/java/com/researchassistant/analysis/controller/StatisticalRecommendationController.java`
- `src/main/java/com/researchassistant/project/service/ProjectPurgeGraph.java`
- `src/main/resources/project-purge-ownership.properties`
- `src/main/resources/db/migration/V86__immutable_dataset_revisions_and_execution.sql`
- `src/main/resources/db/migration/V87__analysis_revision_ownership_guards.sql`
- `src/main/resources/db/migration/V88__statistical_snapshot_integrity.sql`
- `src/main/resources/db/migration/V89__allow_deterministic_statistical_origin.sql`
- `src/test/java/com/researchassistant/analysis/StatisticalAnalysisTests.java`
- `src/test/java/com/researchassistant/analysis/StatisticalRecommendationTests.java`
- `src/test/java/com/researchassistant/analysis/StatisticalRevisionIntegrationTests.java`
- `frontend/src/features/intelligence/ObjectiveAnalysis.tsx`
- `frontend/src/features/intelligence/ObjectiveAnalysis.test.tsx`
- `frontend/src/features/intelligence/StatisticalPlanner.tsx`
- `ops/verify-statistical-execution.mjs`
- `docs/project-intelligence-hardening-phase5.md`

V84/V85 and the other earlier Phase 5 files listed in the historical manifest above were retained. V86/V87 and the initial execution files were already present in the task's working tree; this continuation verified and completed that implementation, including new V88/V89 integrity/origin migrations.
