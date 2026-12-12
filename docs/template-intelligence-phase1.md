# Phase 1 template intelligence engineering report

Scope: template intelligence and workflow-descriptor foundation. Phases 2?4 are not implemented.

## Model and migrations

The existing `ResearchReportTemplate` entity gains `intelligenceProfile`, persisted as TEXT through a typed JPA converter. No parallel template entity is created. The versioned profile describes workspace/project/research/methodology/institution/department/programme/stage compatibility, document type, workflow modules, section purposes and requirements, evidence/analysis expectations, generation policies and validation rules. Empty compatibility lists mean unknown.

V78 adds the nullable column, profiles the existing generic templates and adds an institution-neutral software template using existing report configuration/formatting. V79 adds inherited base requirements to that software profile. Existing report content is not migrated. V78 was preserved byte-for-byte after application; subsequent refinement is additive in V79. No Flyway repair was performed.

## APIs

All new endpoints are under `/api/v1/projects/{projectId}`:

- GET `/template-recommendations`
- GET `/template-compatibility/{templateId}`
- POST `/template-impact-preview` with `{ "templateId": "..." }`
- POST `/template-selection` with `{ "templateId": "..." }`
- GET `/workflow-descriptor`

Existing API names and routes remain. The legacy global recommendation endpoint now delegates scoring to the same explicit-metadata scorer. Project creation requests backend-ranked templates; project settings renders project-scoped recommendations and impact previews. Frontend does not calculate scores.

## Recommendation logic

Exact, case-insensitive declared matches earn points: workspace 25, project type 25, research type 10, methodology 10, institution 5, department 5, programme 5, final document 10, stage 5. Known mismatches subtract the corresponding weight and produce warnings. Unknown project or template information contributes no points and is reported explicitly. Scores are clamped to 0?100. A result is recommendation-eligible only with no mismatch warnings and at least 25 points. Results are sorted by score then name; the UI highlights the first eligible result. Template names never establish compatibility. Final document comparison uses the selected project template's type; it does not invent a missing document choice. Research design uses the latest persisted methodology revision.

## Impact and application

Preview reads existing sections from the latest project report. It identifies missing required headings, preserved headings, ambiguous mappings, compatibility warnings, and a switch away from uploaded guideline authority.

Application rechecks editor authorization and locks the report. Existing sections are retained in place, preserving IDs, content, citations, evidence links and version records. Exact heading matches receive updated requirement/semantic metadata; ambiguous matches are left for review. Missing required sections are appended, without regenerating content. Old system-defined requirements become optional rather than being deleted. Existing chapter order is retained; missing chapters/sections append safely. Application changes template authority and evicts project metadata caches. It does not call an AI provider or charge credits.

## Workflow and generation

The workflow API exposes active profile modules and section requirements alongside project type, stage and persisted research design. Frontend retrieves and presents the descriptor in template settings; Project Work is not redesigned. The existing section prompt builder and central section-generation service receive profile context. Evidence expectations are instructions about required support, not evidence that implementation or empirical work has happened. Existing generation, RAG, citations, previews, accepted saves and credit mechanisms remain in use.

## Security

Recommendation, compatibility, preview and workflow reads require project viewer access. Application requires editor access. Published system templates are the only catalog entries exposed by the new endpoints; legacy custom rows have no ownership metadata and are excluded. No project-private template state is exposed globally. The generation context verifies section ownership against the selected project.

## Verification

- New backend tests cover matching, ranking, incompatible warnings, unknown metadata, coursework distinction, profile round-trip, authorization rejection, impact preview, required section addition and preservation of existing content/revision state.
- New frontend tests cover recommendation explanations, warnings, preview, cancel, apply and preservation messaging.
- Existing ranking test is retained with explicit compatibility fixtures replacing name-based assumptions.
- Live acceptance script creates disposable software, quantitative research and coursework projects. It verifies different recommendations, preserved section IDs and saved content, workflow requirements, real browser recommendation/preview/cancel/apply behavior, and cross-project rejection for all new read/write categories.
- No paid AI generation is performed by acceptance tests.

## Recorded build and test results

- Java 21 `clean compile -DskipTests`: passed. Final template/prompt changes were subsequently compiled and verified by the focused Maven run.
- Focused backend regression: **27 passed**, including **8 new template-intelligence tests**. See `phase1-focused-backend.log`.
- Frontend typecheck: passed. See `frontend/phase1-typecheck-final.log`.
- Frontend lint: **0 errors, 29 warnings** in existing code. See `frontend/phase1-lint-complete.log`.
- Final frontend production build: passed after the panel layout correction, with existing chunk-size warnings. See `frontend/phase1-frontend-build-final.log`.
- Full frontend suite: **268 passed, 5 interaction timeouts**, 49 files / 273 tests. See `frontend/phase1-frontend-thread-tests.log`.
- Final full frontend rerun: **49 files / 273 tests passed**, using a 60-second runner deadline. See `frontend/phase1-frontend-full-final.log`.
- Final focused frontend rerun: **34 passed**, covering the new template panel and all three files with full-suite timeouts; runner deadline 60 seconds, assertions unchanged. See `frontend/phase1-frontend-focused-final.log`.
- Final live API/browser acceptance: passed on the final isolated backend (`http://localhost:8098`) and frontend (`http://localhost:5174`). See `phase1-final-live-acceptance.log` and `phase1-template-browser.png`.
- Full backend suite: **683 tests, 0 failures, 0 errors, 1 skipped ? BUILD SUCCESS**. See `phase1-backend-regression-final.log`. Earlier attempts affected by migration-development checksum differences and concurrent compiler output were not counted as valid results. Applied migration 78 is preserved; migration 79 carries the later refinement. No schema repair was performed.
- `git diff --check`: passed.

All backend tests and all frontend assertions passed in the final runs. The frontend full pass used `--pool=threads --maxWorkers=2 --testTimeout=60000`; the default 10-second deadline produced the five interaction timeouts documented above. No test assertions were removed or relaxed.

## Limits

- Uploaded guideline review/application remains on its existing implementation. Uploaded/custom templates without intelligence profiles explicitly report unavailable workflow intelligence. The new non-destructive application endpoint applies published structured catalog profiles; it does not retrofit every legacy guideline.
- Existing legacy catalog entries without profiles report unknown compatibility. Institution, programme, methodology and stage restrictions are intentionally unpopulated unless explicitly declared.
- There is no new profile-management editor. Profiles are typed extensible persistence/contracts, with initial seed data supplied by migration.
- Workflow modules and expectations are exposed as a foundation. Full operational module state/progress, analysis orchestration, readiness/traceability and Copilot redesign belong to later phases.
- Existing section ordering is preserved; incompatible ordering and ambiguous mappings need human review. Report export has not been separately verified through a browser in this phase.

## Files changed

- `frontend/src/api/endpoints.ts`
- `frontend/src/types/api.ts`
- `frontend/src/pages/DashboardPages.tsx`
- `frontend/src/features/projects/CreateProjectModal.tsx`
- `frontend/src/features/templates/TemplateIntelligencePanel.tsx`
- `frontend/src/features/templates/TemplateIntelligencePanel.test.tsx`
- `src/main/java/com/researchassistant/analysis/entity/ResearchReportTemplate.java`
- `src/main/java/com/researchassistant/template/dto/TemplateIntelligence.java`
- `src/main/java/com/researchassistant/template/service/TemplateProfileConverter.java`
- `src/main/java/com/researchassistant/template/service/TemplateIntelligenceService.java`
- `src/main/java/com/researchassistant/template/service/TemplateRelevanceService.java`
- `src/main/java/com/researchassistant/template/controller/TemplateIntelligenceController.java`
- `src/main/java/com/researchassistant/analysis/service/ReportSectionPromptBuilder.java`
- `src/main/java/com/researchassistant/analysis/service/AcademicSectionGenerationService.java`
- `src/main/resources/db/migration/V78__template_intelligence_profiles.sql`
- `src/main/resources/db/migration/V79__software_template_inherited_requirements.sql`
- `src/test/java/com/researchassistant/template/TemplateIntelligenceTests.java`
- `src/test/java/com/researchassistant/template/AcademicTemplatePhase2Tests.java`
- `ops/verify-template-intelligence.mjs`

- `docs/template-intelligence-phase1.md` (this report)
- `phase1-template-browser.png` (live browser evidence)
