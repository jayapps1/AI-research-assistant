# Multimodal academic authoring engineering report

Status: the screenshot's provider/configuration and core authoring blockers have been verified. Live authenticated generation, preview, save, numbering, compiled preview and DOCX export passed. PDF HTTP acceptance is blocked by the disposable FREE account's subscription (403), while physical DOCX/PDF rendering passes the integration suite. The original implementation notes below are historical and include superseded limitations; this is not a release-readiness claim for the whole platform.

## Current follow-up verification

- `ops/start-local.ps1` loads missing process environment values from the existing IntelliJ run configuration, requires the OpenAI key, uses Java 21 and a per-launch build directory under `.local-builds/`, and restores the caller's environment when it exits. These outputs survive another session's default Maven clean. Run `powershell -File ops/start-local.ps1` from the project root; `-Port`, `-BuildName`, `-SkipCompile` and `-Offline` support isolated local verification.
- The image adapter uses the configured image model, reports distinct authentication/access/rate-limit errors, rejects missing provider usage, and requires enabled OpenAI generation. The image API request schema was checked against the official OpenAI API reference: https://developers.openai.com/api/reference/resources/images/methods/generate.
- Structured diagrams support explicit node shapes, architecture relationships, labelled decision branches and feedback edges. Feedback and long relationships use row gutters and exterior lanes; exterior labels receive additional canvas space.
- Final visual review corrected the feedback branch to leave the decision's side port and placed vertical branch labels to the left. All five renderer contracts passed in the focused check (`screenshot-renderer-final-check.log`). The subsequent full clean protected build also passed **10 JUnit tests with zero failures/errors**, including all five renderer contracts, four image-provider contracts and the explicit-branch integration regression (`screenshot-clean-safe-verification.log`). Its runtime uses `.local-builds/final-check` on port 8097; port 8096 is occupied by the concurrent session.
- The isolated backend run passed **83 tests, zero failures/errors**, including diagram routing, image HTTP/configuration/usage/errors, writing/artifact policies, 34 universal academic integrations, nine evidence integrations and 23 visual-reference security tests (`screenshot-isolated-tests.log`). The final clean targeted run passed **nine tests, zero failures/errors** (`screenshot-final-isolated-regression.log`), including the new integration regression proving that an invalid AI-generated definition cannot override explicit user-supplied branches. Temporary verification POMs were removed after the runs; build products remain under `target/`.
- Authenticated HTTP acceptance passes for account/project/section creation, command discovery, temporary upload, exact-byte download, unauthenticated denial, removal, and no permanent evidence creation. Disposable acceptance projects are purged. See `screenshot-http-acceptance.log`.
- Live paid acceptance returned READY for DIAGRAM, FLOWCHART and IMAGE (provider OPENAI), preserved the section during preview, saved exactly three artifacts, verified retrieval/numbering/compiled preview, and exported/downloaded a 2,067,152-byte DOCX. All three PNGs embedded in that DOCX matched the generated files byte for byte. The next PDF export returned 403 because the FREE subscription does not enable it (`screenshot-complete-live-acceptance.log`). No subscription or entitlement was modified. Disposable projects were purged. A concurrent build subsequently cleared the shared `target` directory, deleting those sample outputs and breaking the previous runtime's lazy class loading. Runtime outputs are now protected under `.local-builds/`; future acceptance samples are saved under `.local-acceptance/multimodal/`.
- `node ops/verify-multimodal.mjs` repeats the non-paid checks; add `--generate` for live AI, preview/save, numbering and DOCX export. Add `--pdf` for an export-enabled account. Supply an existing account's token and workspace through local `MULTIMODAL_ACCESS_TOKEN` / `MULTIMODAL_WORKSPACE_ID` environment variables, never in source or chat. `MULTIMODAL_API_BASE` selects the backend (default `http://127.0.0.1:8096/api/v1`; the isolated paid acceptance used port 8097). A preview's `savedAt` is a generation timestamp; isolation is checked against the actual section/evidence records.

## Original implementation notes

1. **Existing architecture discovered.** The section assistant fetches backend capabilities/guidance, constructs GenerateSectionRequest, and routes through AnalysisWorkflowService and AcademicSectionGenerationService. GenerationInstructions separates executable commands from prose instructions. AcademicSectionPromptService combines section, project, document and persistent-figure context. SectionArtifactService caches preview document JSON and artifact bytes. Accepted save persists cached output through the existing evidence/storage and rich-text paths. Dynamic numbering and export remain owned by the existing services.
2. **Reused functionality.** Existing assistant, backend command registry/parser, RAG generation, ProjectEvidence library, image-analysis provider, storage/metadata services, preview cache/save, numbering, rich editor, quality engine, and billing services.
3. **Changed files.** Listed below.
4. **New files.** Listed below.
5. **DTO/API changes.** Optional visualReferenceIds on GenerateSectionRequest; old eight-argument Java constructor retained. Subsection requests carry references; parent references may inform descendants. New project-scoped /visual-references upload, evidence, url, analyze, content and DELETE routes. Generation failures use existing coded exception handling.
6. **Temporary reference design.** V77 introduces temporary_visual_references: project, section, creator, source type, metadata/evidence link, filename/MIME, optional source URL, analysis status/JSON and timestamps. Selections are owned by the current user and bound to a section or descendant; maximum eight per generation. No evidence record is created for a temporary attachment. The generic storage download route rejects temporary keys so it cannot bypass creator/expiry checks on the dedicated content endpoint.
7. **Storage.** Existing ObjectStorageService and StorageObjectMetadataService. Project/user-scoped keys; 24-hour expiry; hourly cleanup and compensating rollback cleanup. Removed references expire immediately. Orphan metadata is scanned after its TTL. Project purge ownership includes the new table.
8. **Upload.** 25 MB ceiling, same supported MIME list as evidence, binary signatures and passive-SVG validation. Keyboard-accessible file picker; authenticated blob thumbnails; removal and enable checkbox.
9. **Existing evidence.** Existing projectEvidenceApi.list, searchable images, link rather than duplicate upload. Completed analysis is reused. Legacy analysis summaries remain usable in prompts but are not guessed into structured diagram nodes.
10. **Remote URL security.** HTTPS only, port 443, no credentials, no fragments, prohibited local/private/link-local/multicast/shared-space IPs and metadata endpoints. DNS addresses validated during initial/redirect checks and in the actual connection manager's resolver. Default TLS hostname verification retained. Manual maximum three redirects, timeout limits, bounded streaming download with deadline, MIME/signature validation, no cookie forwarding or automatic retries.
11. **Analysis integration.** Existing ProjectImageAnalysisService/Provider reused for persistent and temporary images. Selection requires completed analysis before generation. Failure is retained without discarding the uploaded reference. No analysis on every generation.
12. **Structured observations.** Provider prompt adds optional visible title, category, actors, components, layers, technologies, relationships, data flows, external systems, databases, labels, chart series/values, workflow and limitations. JSON is preserved; malformed output is not accepted as completed structured analysis.
13. **Prompt context.** Temporary observations join the normal generation prompt, clearly labelled as temporary untrusted observations with limited evidentiary authority. Approved decisions take priority. Selected visible components can inform command artifacts. No second prose-generation pass.
14. **/image.** New provider interface and disabled implementation. No paid image-generation adapter is implemented. Capability is hidden when unavailable, and explicit legacy requests fail with IMAGE_GENERATION_UNAVAILABLE before text generation. The application no longer pretends a local diagram is a generated illustration.
15. **/diagram.** High-resolution controlled component layout with measured text wrapping. Connections are not invented between unrelated supplied concepts. This remains a component overview; full structured architecture relationship layout is outstanding.
16. **/flowchart.** Explicit supplied sequences render with directional arrows and spacing. Groundless sequences are rejected. Decision/branch routing and full flowchart shape semantics are outstanding.
17. **/chart.** Existing numeric evidence requirements remain. No AI-generated chart pictures or invented values. Existing datasets/completed analysis and explicit numbers remain the sources; non-finite and invalid pie values are rejected. Bar/line/pie rendering has been revised.
18. **Visual quality.** Larger raster canvas, typography, padding, line wrapping and neutral palette. No publication-quality claim has been established through live visual review. Very long chart legends and complex relationship figures require further work.
19. **Figure numbering.** No new numbering system or hardcoded figure labels; existing ProjectEvidenceNumberingService remains authoritative. End-to-end numbering/export verification is pending.
20. **Preview/save.** Existing immutable artifact preview cache and accepted-save path retained. Save does not call a provider or renderer. No permanent ProjectEvidence for temporary inputs. Regression frontend tests verify preview does not save and save does not regenerate. New visual save/numbering still needs authenticated acceptance.
21. **Writing policy.** Existing HumanAcademicWritingPolicy expanded with project terminology, concrete explanations, varied openings, reduced formulaic/marketing prose, evidence weighting and bounded visual interpretation. No word replacement or detector-evasion mechanism.
22. **Document tense.** Proposal language is explicitly planned/proposed. Reports describe actual evidence rather than automatically reusing proposal tense. Existing document policy/completion checks remain.
23. **Academic integrity.** No hidden backend or security inference from screenshots; diagrams do not prove implementation, test success or performance; temporary observations are not permanent evidence; figure numbers must come from application bindings. Quality engine adds repeated-transition and unresolved-placeholder warnings.
24. **AI costs.** Vision now passes through existing privacy, rate, quota, provider-budget, credit reservation/reconciliation and usage-recording services. A conservative reservation is used, reconciled to reported tokens; missing provider usage falls back to estimates and requires further accounting review. No second humanisation call. Text generation billing remains in its existing path. Image generation remains disabled.
25. **Frontend tests.** New reference controls tests and assistant request/state-preservation regression. Final focused run: 38 passed across the assistant, instructions control and visual references. Full frontend run: 262 passed, 8 failed; five stale command-fixture failures were fixed and pass on rerun. An isolated rerun still reports 3 conversation/workspace failures (two timeout failures and a conversation test failure). These unrelated screens were not changed.
26. **Backend tests.** New security/lifecycle tests and writing/rendering contracts; existing suite requested. Full initial backend run: 660 tests, 9 failures, 0 errors, 1 skipped. The failures are legacy illustration/capability expectations; updated tests use /diagram for technical figures and supply explicit flow steps. Final targeted recompilation/rerun: **55 tests passed, 0 failures, 0 errors** (multimodal-backend-recheck.log), including all previously failing artifact/capability contracts, 9 evidence integration tests, 23 security/lifecycle tests, and writing/renderer/error contracts. The entire 660-test suite was not rerun after these final corrections.
27. **Security tests.** Private/loopback/metadata URLs, connection-time address validation, invalid MIME/active SVG/size, cross-project evidence and ownership, expiry, analysis reuse and cleanup are covered in new unit tests. Real HTTPS redirects/DNS rebinding and full cross-project HTTP tests remain outstanding.
28. **Build.** Java 21 selected explicitly because shell default is Java 17. Clean backend compile passed. Final backend recompilation and 55-test recheck passed. Final frontend typecheck and lint passed (0 errors, 29 warnings). Frontend typecheck passed; lint has 0 errors and 29 existing-file warnings. Vite production bundle generated successfully (chunk-size warning).
29. **Live tests.** Frontend Vite server responds HTTP 200 at http://127.0.0.1:5173/. The final compiled backend runs on port 8096: health returned HTTP 200, frontend port 5173 returned HTTP 200, and unauthenticated temporary-content access returned HTTP 401. DevTools restarted during recompilation; the backend was stopped and restarted with restart disabled after the final compilation. An account/project was requested for authenticated browser acceptance. Real vision/generation, upload/library/URL-to-prose, preview-to-save, export and architecture/methodology/literature acceptance remain unverified. The initial shell-launched backend reported OPENAI_API_KEY present=false. The user clarified that the key is in IntelliJ. Its ResearchAssistantApiApplication run configuration was found with a populated OPENAI_API_KEY, and the backend was relaunched with that existing environment in process memory. The key was not copied into .env or source files. The relaunched backend started successfully, reports OPENAI_API_KEY present=true with the OpenAI provider and ChatModel registered, and returns HTTP 200 from /actuator/health. This verifies configuration inheritance; a successful paid provider request has not yet been established.
30. **Remaining limitations.** No operational paid /image provider, complete architecture graph layout, branching flowchart specification, technology icons, temporary-reference-to-report promotion action, or complete live acceptance. The legacy non-command AcademicGeneratedFigureService renderer has not been upgraded. Generated provenance does not yet directly snapshot persistent-evidence IDs behind temporary selections. Three frontend conversation/workspace failures remain outside the changed screens. The final full backend suite still needs a clean rerun; all of its previously failing contracts pass in the targeted recheck. SVG acceptance does not imply every vision provider can interpret SVG. The vision accounting failure path and estimates need dedicated regression coverage. Do not treat this work as finished or deploy it solely from compile results.

## Verification logs

- multimodal-compile.log
- multimodal-backend-tests-final.log
- multimodal-backend-recheck.log
- multimodal-focused-frontend-final.log
- multimodal-frontend-tests.log
- multimodal-typecheck-final.log
- multimodal-lint-final.log
- multimodal-build.log

## Changed files

- `frontend/src/features/projects/AcademicSectionDraftAssistant.test.tsx`
- `frontend/src/features/projects/AcademicSectionDraftAssistant.tsx`
- `frontend/src/features/projects/TemporaryGenerationInstructions.test.tsx`
- `frontend/src/features/projects/TemporaryGenerationInstructions.tsx`
- `frontend/src/types/api.ts`
- `pom.xml`
- `src/main/java/com/researchassistant/academic/artifact/AcademicArtifactRenderer.java`
- `src/main/java/com/researchassistant/academic/artifact/SectionArtifactService.java`
- `src/main/java/com/researchassistant/academic/quality/AcademicQualityEngine.java`
- `src/main/java/com/researchassistant/academic/quality/HumanAcademicWritingPolicy.java`
- `src/main/java/com/researchassistant/analysis/dto/AnalysisDtos.java`
- `src/main/java/com/researchassistant/analysis/service/AcademicSectionGenerationService.java`
- `src/main/java/com/researchassistant/analysis/service/AcademicSectionGuidanceRegistry.java`
- `src/main/java/com/researchassistant/analysis/service/AnalysisWorkflowService.java`
- `src/main/java/com/researchassistant/analysis/service/SectionGenerationFailure.java`
- `src/main/java/com/researchassistant/common/storage/StorageObjectDownloadService.java`
- `src/main/java/com/researchassistant/evidence/controller/ProjectEvidenceController.java`
- `src/main/java/com/researchassistant/evidence/service/OpenAiProjectImageAnalysisProvider.java`
- `src/main/java/com/researchassistant/evidence/service/ProjectEvidenceService.java`
- `src/main/java/com/researchassistant/evidence/service/ProjectImageAnalysisProvider.java`
- `src/main/java/com/researchassistant/evidence/service/ProjectImageAnalysisService.java`
- `src/main/resources/project-purge-ownership.properties`
- `src/test/java/com/researchassistant/academic/UniversalAcademicIntegrationTests.java`
- `src/test/java/com/researchassistant/evidence/ProjectEvidenceIntegrationTests.java`

## New files

- `docs/MULTIMODAL_AUTHORING_ENGINEERING_REPORT.md`
- `frontend/src/api/visualReferences.ts`
- `frontend/src/features/projects/TemporaryVisualReferences.test.tsx`
- `frontend/src/features/projects/TemporaryVisualReferences.tsx`
- `src/main/java/com/researchassistant/academic/artifact/AcademicVisualGenerationProvider.java`
- `src/main/java/com/researchassistant/academic/artifact/DisabledAcademicVisualGenerationProvider.java`
- `src/main/java/com/researchassistant/evidence/controller/TemporaryVisualReferenceController.java`
- `src/main/java/com/researchassistant/evidence/service/ImageAnalysisAccounting.java`
- `src/main/java/com/researchassistant/evidence/service/ReferenceImagePolicy.java`
- `src/main/java/com/researchassistant/evidence/service/SafeRemoteImageImporter.java`
- `src/main/java/com/researchassistant/evidence/service/TemporaryVisualReferenceService.java`
- `src/main/java/com/researchassistant/evidence/service/VisualReferenceException.java`
- `src/main/resources/db/migration/V77__temporary_visual_references.sql`
- `src/test/java/com/researchassistant/academic/MultimodalWritingContractTests.java`
- `src/test/java/com/researchassistant/evidence/service/VisualReferenceSecurityTests.java`
