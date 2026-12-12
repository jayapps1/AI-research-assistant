# Phase 2 Project Work workspace

The Project Work route now presents operational modules from the selected template's workflow descriptor. Software projects expose requirements, system design, database, implementation, testing and evidence. Research and coursework retain their own modules and existing research tools. Phase 3 readiness/traceability and Phase 4 Copilot work remain outside this change.

## Persistence and APIs

Migrations V80 and V81 add project-owned requirements, implementation/test records, stable per-project codes, objective/evidence links and optimistic versions. Existing brief fields, approved decisions, research design, datasets, evidence and report sections remain the sources for their respective facts. Link deletion detaches references while preserving operational records. The project purge ownership registry includes the new tables.

All routes are under `/api/v1/projects/{projectId}`:

- `GET /project-intelligence` returns workflow modules, saved facts, progress checks, datasets, evidence and report destinations.
- `GET` and `POST /work/requirements` list and create requirements; `PUT /work/requirements/{id}` edits with an expected version.
- `GET` and `POST /work/records` list and create implementation/test records; `PUT /work/records/{id}` edits with an expected version.

Reads require project viewer access; writes require editor access and an active workflow that supports the module. Linked requirements, objectives, evidence and report sections must belong to the project. Stale edits return a conflict. Template switches preserve records and accepted report content.

## Progress and interface

Required workflow checks determine progress; optional modules are excluded from the overall percentage. Test cases start unexecuted. Passing or failing a test requires an actual result. Evidence-based completion requires available empirical evidence; planned features and generated text do not establish implementation or test execution. Saved report coverage measures persisted content, not preview text or academic quality.

The interface supports module navigation, requirement and record editors, existing research tools, evidence management, dataset links and report-section links. Unsaved edits receive a navigation prompt. Successful writes invalidate affected Project Work summaries, including inactive queries after navigation.

The live dataset check exposed an existing import ownership omission. `DatasetImportService` now assigns the authenticated uploader to the import job; a focused regression test checks both uploader and project ownership. The mobile check also exposed a shell grid track that could exceed the viewport while hiding document overflow. Mobile and tablet shell tracks now use `minmax(0, 1fr)`; acceptance checks assert the actual Project Work content bounds and wait for the sidebar transition before capturing screenshots.

## Verification

The reproducible live check is `ops/verify-project-work.mjs`. It uses disposable fixture projects and a labelled synthetic CSV, without paid AI generation. It covers browser save/reload, evidence-dependent progress, report and dataset navigation, template changes, cross-project rejection and responsive widths of 1600, 1280, 768 and 375 pixels. It saves desktop and mobile screenshots to `docs/verification`.

- Focused backend regression: **33 passed**, with zero failures/errors. Includes Project Work integration/policy, dataset import ownership, template intelligence and academic template tests. See `phase2-isolated-backend-verified.log`. The final run used a fresh `.local-builds/phase2-approved-tests` directory and workspace-local temporary files; earlier attempts encountered sandbox cache and output-file permission conflicts.
- Focused frontend regression: **20 passed** across Project Work, invalidation, dataset links and methodology. See `frontend/phase2-continued-frontend.log`.
- Full frontend regression: **289 passed, 1 failed**, 52 files / 290 tests. The existing reference-isolation test timed out waiting for initial reference data. Its isolated rerun passed **all 3 tests**, without changing assertions. See `frontend/phase2-continued-full-frontend.log` and `frontend/phase2-reference-isolation-recheck.log`. The full run used one thread worker and a 60-second test deadline; this is not recorded as a clean full-suite pass.
- Final live API/browser acceptance passed after the shell correction, including actual content bounds at all four responsive widths, dataset import, save/reload, evidence progress, research/coursework/legacy access, template changes and cross-project rejection. See `phase2-responsive-live-complete.log` and screenshots in `docs/verification`. The script waits for decision saves to clear their editor before navigating, avoiding a race with unsaved-edit protection.
- Final production build and TypeScript compilation passed after the responsive CSS correction. See `frontend/phase2-responsive-build.log`. `git diff --check` passed.
- The full backend suite was not completed in this continuation; only the focused backend run above is claimed.

## Limits

Progress represents the declared workflow checks, not a universal project readiness decision. Report destinations depend on initialized report sections. There is no new general template-profile editor or automatic empirical finding generation. Existing generation, review, credits and accepted-save mechanisms remain in use.
