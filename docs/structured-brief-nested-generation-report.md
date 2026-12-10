# Structured Project Brief and generic nested generation

1. **Existing architecture.** `ResearchProject` already embedded a `ProjectBrief`; creation/update DTOs, an authorized brief PATCH endpoint, the shared `ProjectBriefFields` editor and permanent generation context existed. Repeatable concepts were text, and project-type labels were mostly static. Existing work was extended.
2. **Creation.** The existing short workspace/type → details → template flow remains. Basic details include a document-type choice; an empty choice preserves template/workspace defaults. The optional recommended brief is collapsed after basic details. Explicit document type is confirmed through the existing report policy within the creation transaction.
3. **Repeatable values.** Actors, features/activities, scope boundaries, expected outputs, impacts, revenue streams and stakeholders use ordered arrays with add/remove controls. Single-value problem, solution, context, scope summary and output summary remain comfortable textareas.
4. **Project types.** Software offers Development Type and planned features; engineering uses engineering problem/design, beneficiaries, components and constraints; research uses research problem, study approach/context, objectives and contributions; business uses product/service, target market, value propositions, operational scope and revenue. General/Other remain generic. No acceptance-example actors or features are defaulted globally.
5. **Custom details.** Additional key/value rows support adding, editing and removal, bounded labels/values, validation and ordered persistence. They enter permanent generation context.
6. **Settings.** Edit Setup uses the same editor and DTO as creation. Save Project Brief calls the existing authorized endpoint and refreshes project metadata. The dashboard's separate response mapper now includes the stored brief, fixing actual settings reloads; HTTP tests check both edited context and structured rows through that endpoint. Brief edits do not rewrite report sections.
7. **Persistence.** V66 adds normalized `project_brief_items` and migrates legacy actor/feature strings without deleting legacy columns. The existing embedded brief owns an ordered element collection. Legacy text requests remain readable through adapters for the internal Jackson 2 and HTTP Jackson 3 mappers; responses use arrays. Both formats are tested at the real HTTP boundary. Empty rows are ignored, exact duplicates are removed after trimming, and meaningful ordering is preserved. The project purge ownership map now covers 166 owning relationships, including the new table. Applied V64/V65 were not edited.
8. **Canonical context.** Persistent brief snapshots are materialized inside a short transaction before the provider call. Project title/type/description, document type, development type, approved project context, template guidance and temporary instructions continue through the canonical generation engine. Temporary instructions never update the brief.
9. **Confirmed generic defect.** The workflow previously fetched a section/chapter/report/project graph, then accessed its lazy parent heading outside a transaction. The repository did not fetch parents. A database-backed regression with OSIV disabled reproduces `org.hibernate.LazyInitializationException` on that detached access. The fixed route snapshots required relationships while attached, then performs retrieval/AI outside the transaction.
10. **Historical request.** `fe0d6f50-8d98-4049-8517-f320ae6050a0` was not found in retained local logs. Its historical exception, project/report/chapter/section IDs and provider stage cannot be truthfully reconstructed. The reproduced detached-parent exception is evidence of a generic defect, not proof of that historical request's cause. New context logs include request ID, project/report/chapter/section/parent IDs, semantic purpose, policy, document type and source scope; batch logs retain the original stack trace. The regression logs its separate reproduction IDs and exact exception.
11. **One engine.** `generateSection(sectionId, request)` prepares root and descendant context identically. Parent orchestration still calls that method for each eligible leaf; it does not have a separate provider implementation. Structural parents retain the existing introduction/child-placement safeguards.
12. **Selection.** The sidebar descendant renderer is recursive instead of depth-limited. It preserves selection, reorder, rename, delete and add-child controls. Explicit child selection no longer falls back to the first section while data is loading. The assistant is keyed by the exact selected ID.
13. **Brief at every depth.** The same persistent brief snapshot enters root, child, grandchild and deeper generation. Ancestors are traversed by database relationships, checked for cycles/cross-chapter ancestry and supplied as an ordered context path. Numbers are labels, never routing keys.
14. **Document type.** Every depth resolves the owning report's confirmed/template document type through `AcademicDocumentPolicy`. Proposal language and completed-outcome guards remain active, including saved previews.
15. **Project-derived nodes.** Objectives, questions, scope, requirements and design use project context without requiring papers. Project-derived methodology no longer forces scholarly retrieval merely because of its semantic purpose. Proposal testing remains a plan, preserving the existing evidence gates for completed-work reporting.
16. **Source-grounded nodes.** Descendants retain staged literature/RAG retrieval, selected-document restrictions and the existing canonical reference/citation pipeline. Parent capabilities expose source selection when an eligible descendant needs sources. No source authorization or citation checks were removed.
17. **Objectives.** Parent orchestration produces separate general/specific child previews and saves each by its own ID. Regression tests check that the parent stays empty and saving does not issue additional generation requests.
18. **Literature.** Nested literature uses the existing multi-source literature route with the selected document IDs. Existing real-source diversification, metadata, binding, compiler and export tests remain part of regression verification.
19. **Design.** Architecture and design descendants use the permanent brief and requirements/design context at each depth. An empty parent or sibling does not block a leaf.
20. **Deep nesting.** The detached-boundary test exercises four section levels, including unnumbered, alphabetic/Roman and numeric labels. The recursive UI selects the exact deep node and supports adding a further descendant.
21. **Preview.** Preview stores the existing auditable AI/RAG result but does not write report-section content or revisions. Batch results stay keyed by child ID; successful previews survive sibling failures.
22. **Save and credits.** Saving uses the stored verified answer and citation bindings, checks the expected revision and project ownership, and does not call generation again. Existing credit behavior is retained; tests count provider-bound generation requests before/after saving.
23. **Mutation boundaries.** Database assertions verify that root/deep previews leave report content unchanged, and saving a selected child changes neither its parent nor siblings. Brief edits affect later prompts while earlier saved prose is preserved.
24. **Errors and retry.** Batch responses preserve provider codes, budget/rate-limit errors, source/context validation and citation-verification failures. Unexpected errors return a safe internal-error message while the original exception remains logged. Retry calls the canonical endpoint for the failed child and merges only its preview, retaining successful siblings.
25. **Backend verification.** Final results are recorded below. Builds run under the normal development account with Java 21 to preserve the repaired Windows output ownership. No compiler/resource-copy bypass was introduced.
26. **Frontend verification.** Final results are recorded below. Tests cover creation payloads, optional expansion, dynamic field labels, array/custom-detail editing, clearing optional development type, settings save, arbitrary-depth selection and partial-success retry. An existing conversation test now awaits user typing/clicking; production conversation code and its assertions were not changed. The multi-field brief-editor test pastes individual row values to avoid a typing timeout; it retains all behavior assertions.
27. **Limits.** The historical request log is unavailable. Live paid-provider prose quality and browser-level visual acceptance were not exercised; new execution-boundary tests stub provider responses, while existing RAG/evidence tests verify those controls separately. Model availability, source sufficiency and context budgets still apply. A local-data-dependent acceptance test may skip if its specific pre-existing report is absent; disposable fixtures do not require that report. No GitHub push was performed.

## Final verification

- Java 21 `clean compile -DskipTests`: **PASS**, with generated output owned by the normal development account, `Admin`.
- Full backend suite: **482 run, 481 passed, 1 skipped, zero failures/errors** (`brief-complete-backend.log`). All 19 project HTTP tests and seven generic nested-generation integration tests pass, including dashboard brief reloads.
- Flyway: **66 migrations validated**, local schema version 66. V64/V65 were not edited.
- The skipped test is `MarketplaceAcceptanceIntegrationTests.currentMarketplaceCanonicalBreaksReachFinalSnapshotWordAndPhysicalPdfPages`; it requires a specific pre-existing local Farmer-to-Buyer report. Other disposable report/compilation/export tests run normally.
- Frontend final result: **185 tests passed across 32 files**, zero failures (`npm.cmd test -- --run --maxWorkers=1`, `frontend/brief-release-tests.log`). Typecheck, lint and production build all passed (`brief-release-*.log`). The optional-enum clear, settings save, creation payload, retry and deep-selection checks are included.
- Warnings: 21 existing frontend lint warnings; existing Java deprecation/dynamic-agent notices. No global compiler settings, ACL weakening or security-product exceptions were introduced. No GitHub push was performed.

## Controlled detached-parent reproduction

This is a disposable test fixture from `brief-http-focused.log`, not the unavailable historical request.

| Context | Recorded value |
|---|---|
| Project | `41440804-337b-460f-829d-7cdfe907c984` |
| Report | `942d6a3e-dc3d-4875-8fd6-d848928c31b8` |
| Chapter | `1b2ce717-2fa5-44d6-b20f-0cf63d576089` |
| Parent | `1ff2916c-90dd-4bfa-802d-dc46a5987943` |
| Child | `2d192824-43a2-4b7a-9e24-fe5c54d09797` |
| Purpose / policy | `SYSTEM_DESIGN` / `PROJECT_DERIVED_AI` |
| Document / scope | `PROJECT_PROPOSAL` / `NONE` |
| Stage | Detached parent-heading access after repository fetch; before RAG/provider |

Exact exception:

```text
org.hibernate.LazyInitializationException: Could not initialize proxy [com.researchassistant.analysis.entity.ResearchReportSection#1ff2916c-90dd-4bfa-802d-dc46a5987943] - no session
```

Relevant stack: `AbstractLazyInitializer.initialize` → `AbstractLazyInitializer.getImplementation` → ByteBuddy proxy interception → `ResearchReportSection$HibernateProxy.getHeading` → `NestedGenerationIntegrationTests.detachedParentWasTheGenericFailureAndCanonicalPreparationSupportsEveryDepth`. The same test then generates all four levels successfully through the fixed canonical workflow.
