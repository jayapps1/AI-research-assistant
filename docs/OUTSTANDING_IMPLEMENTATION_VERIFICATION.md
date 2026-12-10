# Outstanding implementation verification

Full upgrade status: **not yet accepted**. A successful build alone does not establish live image, browser, or export acceptance.

Changes in this continuation:

- `AcademicDiagramRenderer.java`: center narrower hierarchy levels; preserve words when wrapping labels; enlarge long process labels within row gutters.
- `OpenAiAcademicVisualGenerationProvider.java`: high quality by default; retain existing OpenAI credentials, provider, access checks, usage accounting and explicit failure codes.
- `application.yaml`: environment mappings for image enabled/model/quality and modality pricing. No credential values added.
- `SectionArtifactService.java`: explicit ordinary JSON serialization of artifact node/provenance across the internal Jackson 2 and HTTP Jackson 3 boundary.
- `AcademicDiagramRoutingTests.java`: centered-parent hierarchy regression and retained PNG for inspection.
- `ArtifactSerializationTests.java`: HTTP serialization and preview-cache round-trip regression.
- `ops/verify-multimodal.mjs`: authenticated architecture/branch/image generation, stored-content preview isolation, evidence persistence, compiled preview, optional browser asset checks, and authenticated DOCX/PDF downloads.

No frontend application source changed in this continuation. Existing branding and editor remain in use. No new endpoints: changes use `/report-sections/{id}/generate`, `/report-sections/{id}/generated-preview`, chapter section retrieval, project evidence, report preview and export endpoints.

Verified observations:

- Backend port 8096 initially belonged to an independent terminal-launched Java process. Another backend process was launched by IntelliJ. The saved IntelliJ run configuration contains an OpenAI key, and `spring.ai.openai.api-key` maps to `OPENAI_API_KEY`.
- The existing local launcher loads the IntelliJ run environment into process memory and reports only key presence. The independent backend was restarted using that launcher; completion must be checked in `outstanding-backend-live.log`.
- Live authenticated registration/login, project/report/section creation and diagram capability passed. Temporary reference upload, exact-byte authenticated download, unauthenticated rejection, removal and no permanent-evidence creation passed. Disposable acceptance projects were purged.
- Live generation returned a READY diagram and exposed an artifact JSON serialization defect; corrected as described above. Image quality, browser insertion, persistence and exports require the corrected backend acceptance rerun.
- Frontend TypeScript/Vite production build passed with `npm.cmd run build -- --outDir dist_outstanding`; the normal output directory was locked. Bundle-size warning remains.
- Focused frontend tests: 34 passed, 4 failed (including timeout and disabled-control failures). These are unresolved; no passing full frontend suite is claimed.
- Isolated backend compilation succeeded. Diagram routing (3), image-provider HTTP contract (4), writing contract (4) tests passed before the final serialization correction. Provider contract tests use a local HTTP server and are not live OpenAI proof. Database integration tests were running; final results must be read from `outstanding-isolated-tests.log`.

Outstanding acceptance:

- Recompile and run the final artifact-serialization and centered-hierarchy regressions.
- Confirm updated backend startup, then run `node ops/verify-multimodal.mjs --generate` against port 8096. Set `PLAYWRIGHT_MODULE` to the existing Playwright `index.mjs` to include browser acceptance and ensure the existing frontend is listening on 5173.
- Inspect generated PNGs and DOCX/PDF contents in `target/multimodal-acceptance`; file headers alone are not visual export verification.
- Resolve the four focused frontend test failures and rerun relevant checks.

No claim is made that all outstanding acceptance criteria have passed.
