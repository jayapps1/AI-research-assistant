# Academic artifacts, metadata identity and universal quality review

Implementation report for the local Skilite Scholar project, 5 December 2026. Existing authentication, project authorization, reference registry, scoped retrieval, document hierarchy, institution templates, document-type policies and purge service are retained. Workspace creation flows and their action names are unchanged. No GitHub push was performed.

## 1. Temporary instructions before this change

The textarea was functional: `AcademicSectionDraftAssistant` sent `instructions` through `GenerateSectionRequest`, section preparation and `AcademicSectionPromptService` to `SubmitRagQueryRequest` and the generation provider. Instructions were request-local, although query history retained the prompt for traceability. There was no typed application-command execution. The new parser preserves ordinary instructions as request-local text, separates artifact commands before prompt construction, and stores the original request alongside its immutable artifact preview. Nothing writes temporary instructions into Project Brief or future section context.

## 2. Slash-command architecture

`GenerationInstructions` parses one `/image`, `/table` or `/chart` request per line, including multiple commands mixed with ordinary text. Unknown commands and empty command descriptions return explicit validation errors. The UI provides compact chips and slash suggestions. `SectionArtifactService` executes typed requests after canonical prose generation. It uses the same selected section, authorized project context and verified retrieval result at every nesting depth. Each artifact has a separate status and provenance. Execution failures retain successful prose and artifacts. General orchestration without a selected canonical section rejects artifact commands instead of promising an unbound artifact.

## 3. Image path

The repository already had generated-figure support and project evidence/storage ownership. A shared `AcademicArtifactRenderer` now supplies real PNG diagrams to that path and `/image`. It renders supplied project concepts as a simple process/concept diagram; provenance identifies `GENERATED_ILLUSTRATION` and `LOCAL_PROJECT_DIAGRAM`. There is no external bitmap model dependency. Disabling the diagram capability returns `IMAGE_GENERATION_UNAVAILABLE`. Insufficient project concepts return `IMAGE_CONTEXT_REQUIRED`. Actual locations, photographs and experimental-result requests return `EMPIRICAL_IMAGE_REQUIRED`; the existing uploaded-evidence figure flow remains available. Generated illustrations do not establish empirical facts.

## 4. Structured tables

`/table` creates native Tiptap table/row/header/cell nodes, a caption node and a project-owned TABLE evidence record on save. Cells remain editable. Literature tables use passages actually bound to the verified answer, canonical reference IDs and the selected report's citation style. They conservatively display source excerpts and identify unestablished comparison details rather than invent technologies, features or limitations. Project-derived tables use declared methods/details/components and label them as project decisions. Missing evidence/context returns an explicit artifact failure. Reviewed table passages are retained in the section's canonical citation claim bindings; missing bindings cause save rollback.

## 5. Charts and provenance

`/chart` supports bar, line and pie charts backed by explicit user-supplied numeric pairs, suitable non-AI-generated completed analysis results, or counts from a matching READY project dataset field. Provenance retains the dataset/result/variable IDs, fields, values, chart type and aggregation. Unrelated recent results are not substituted for the requested subject. Ambiguous fields, excessive categories and invalid numeric values return explicit failures. No numeric data returns `CHART_DATA_REQUIRED`. Scatter charts require a future paired-X/Y implementation and currently return a data-required failure instead of inventing coordinates. Charts reuse canonical figure nodes and CHART project evidence with a structured definition, rather than a parallel document model.

## 6. Preview and exact save

Preview stores immutable JSON and rendered bytes in a project/section/user-bound preview cache; it does not change the report, create evidence records or write physical artifact files. Save locks the preview and persists its exact content and bytes. It does not call the text provider, image renderer or chart renderer again. Repeated saves conflict instead of duplicating artifacts. Parent and sibling sections are untouched. A failed artifact remains visible beside successful output. APPEND combines canonical JSON with the existing selected-section document, including legacy sections that have prose but no JSON. Storage rollback compensation removes newly written unique files if the database transaction fails; permanent deletion uses the existing after-commit, idempotent storage cleanup.

## 7. Metadata validation

The existing universal `ReferenceMetadataQuality` and provenance architecture is strengthened centrally. Non-null authors/year/title do not establish readiness. Received/Accepted/Published banners, journal-homepage text, title/header words used as personal authors, implausible years and malformed fields produce review/invalid findings. Citation states remain VERIFIED, RESOLVED, NEEDS_REVIEW, INCOMPLETE and INVALID, with legacy COMPLETE compatibility. Strong source provenance does not bypass plausibility checks.

## 8. DOI identity

`BibliographicIdentity` compares normalized title terms, author identity, year and populated full container/publisher names. Conflicting publication names require review; short abbreviations remain inconclusive. A DOI resolving successfully is insufficient. Extraction stops DOI searching at a standalone References/Bibliography heading, and resolved metadata for a different work cannot replace the PDF identity. Explicit enrichment returns `DOI_IDENTITY_MISMATCH` for conflicting identities; uncertainty remains reviewable and does not become VERIFIED. Scoped metadata assessment also checks previously DOI-derived metadata against the linked original source, so old false associations are flagged in reference review and final citation checks. This is a conservative identity check, not an exhaustive bibliographic matching service.

## 9. Same-reference enrichment

The existing Review Reference workflow already supported DOI, RIS, BibTeX, EndNote, source URL, PDF re-scan and manual editing. It is reused, including Current/Imported comparisons, Apply All, Apply Selected and Keep Current. Metadata changes enrich the same ProjectReference; shared canonical records use existing copy-on-write behavior when necessary. Field provenance and stronger user-confirmed values are preserved. Bibliographic corrections refresh canonical citation/bibliography metadata without re-embedding the PDF. Arbitrary publisher/repository web-page scraping is not added.

## 10. Research usability versus citation readiness

Evidence readiness derives from document processing/readability, independently of bibliographic quality. A readable source can remain READY_FOR_RESEARCH while its citation metadata needs review or is invalid. No source is deleted for incomplete metadata. Final citation rendering suppresses misleading attribution and quality review directs the researcher to correction; drafting/retrieval is not disabled solely by missing bibliographic fields.

## 11. Reference isolation and lifecycle

The existing model uses project-owned ProjectReference associations with potentially shared canonical reference entries/source links. Retrieval, enrichment and artifact source queries are project-scoped. Trash retains the same project's recoverable references; restore restores that association. Confirmed purge removes project-owned references, citations, evidence and previews through the existing ownership graph, preserving legitimately shared canonical data and required audit history. New artifact files are owned storage objects covered by the existing purge cleanup. No indiscriminate cascade or global reference deletion was introduced.

## 12. Duplicates and source relevance

The existing Check Duplicates workflow already performed project-scoped normalized DOI and conservative title/author/year matching, displayed confidence groups and supported explicit transactional merge. Existing citation/evidence repointing and alias handling are retained and regression-tested. A separate RELEVANT/UNCERTAIN/EXCLUDED project-reference state now distinguishes relevance from metadata quality. Explicit exclusion disables research use and is enforced in retrieval SQL; uncertainty is reviewable rather than automatically deleting sources.

## 13. Deterministic citation rendering

Canonical ProjectReference metadata and the existing style renderer remain authoritative. Scoped formatting additionally checks source identity. `CitationClusters` combines adjacent canonical parenthetical citations into a sorted semicolon-separated cluster and removes repeated labels; numeric clusters are deduplicated and sorted. Structured citation IDs/usages remain present even when later display labels are hidden. The compiler refreshes labels before grouping, so grouping does not freeze stale metadata. Malformed metadata never receives fabricated replacement authors. Full conformance for every rare style/disambiguation case has not been independently certified.

## 14. Objective/question alignment

The shared quality engine exposes explicit and suggested semantic objective/question mappings. One objective can map to multiple questions. Missing mappings, substantial duplication and weak alignment produce actionable warnings rather than a count-equality rule or automatic edits. Explicit researcher links remain distinguishable from suggested similarity matches. The UI displays mappings and navigable findings.

## 15. Repetition

Existing concept-normalized section/paragraph similarity and repeated-content warnings are reused across the report and current Final Editor projection. Literature review additionally flags excessive repeated applicability caveats. Validation does not delete or rewrite approved content. These are conservative local heuristics; intentional quotations and close paraphrases still need researcher review.

## 16. Stale evidence statements

The quality layer flags assertions that no scholarly/relevant/external evidence was supplied when canonical source bindings exist. Existing context fingerprints still identify drafts generated from outdated project context. Checks use saved/final document state and current bindings rather than assuming source availability from the initial request alone.

## 17. Missing figures, tables and charts

`AcademicArtifactChecks` detects prose referring to absent figure/table/chart nodes and explicit artifact numbers that do not match registered deterministic labels. It checks sections and the independently editable Final Editor. Findings link to the affected section/document and do not silently insert placeholders. Lists of Figures/Tables use structured evidence IDs, deduplicate JSON/markdown projections and retain the existing numbering service as authority. Charts register as figures.

## 18. Gap behavior

The existing evidence-bounded gap engine and universal quality checks are retained. Approved gaps take precedence; provisional confidence uses coverage/quality/comparability and relevant system evidence, with HIGH/MODERATE/LOW confidence and bounded language. Coursework does not acquire a mandatory research gap, and technological gaps are not a universal default.

## 19. Cross-project-type behavior

The same context loader, semantic selector, section generator, artifact executor and quality engine serve Academic Research, Academic Project and Coursework. Tests cover software, survey-based research, engineering, business, coursework and OTHER with arbitrary custom details at root, child and grandchild depth. Project Brief supplies facts, template supplies structural requirements, document type governs claim semantics, evidence supports external claims and temporary instructions affect the current request. Proposal/final claim policies and selected-source restrictions remain enforced.

## 20. Farmer-to-Buyer regression

Existing marketplace citation/template/retrieval regressions remain in the backend suite. No farmer, Ghana or technology values were inserted into universal policies. The fixture-dependent current Farmer-to-Buyer physical final-snapshot test remains an existing explicit skip because its local report fixture is absent. Live regeneration of the user's current Chapters One/Two and repair of named questionable references were not performed; metadata corrections remain reviewable canonical edits, never renderer hardcoding.

## 21. Editor and exports

Artifact JSON survives the actual editor schema, compiler and preview projections. Captions, chart definitions, provenance, canonical source IDs and figure bytes are retained. DOCX uses native editable tables; PDF draws wrapped, paginated table grids. Physical export tests inspect real DOCX tables/images and rendered PDF images/text, followed by project purge and file-cleanup verification. A4/print consume the same canonical projection with embedded reviewed image bytes; a physical printer was not tested.

## 22. Backend verification

`mvnw.cmd clean compile -DskipTests` passes with Java 21 (1,079 main source files). `mvnw.cmd test` passes: 570 tests, zero failures, zero errors, one existing fixture-dependent marketplace skip. All 27 universal integration cases pass, including legacy append preservation, table claim bindings, real dataset/result chart values, project isolation, three hierarchy depths, exact preview saving and physical artifact export/purge. The PDF bibliography-DOI mismatch regression and stricter metadata policy tests pass. No tests were disabled for this task.

No target/classes access-denied errors recur. Final output copies of V64, V65, V72, V73 and project-purge-ownership.properties match their source hashes. Only new V72/V73 migrations were added for this task; applied migrations were not rewritten. Compile warnings are the existing deprecated Redis serializer APIs and deprecated-API notices. Expected negative-provider tests may log errors without representing test failures. Verification logs are `master-complete-clean-compile.log` and `master-complete-backend-tests.log`.

Normal local startup succeeds on port 8096 using the existing local development database. Flyway validates all 73 migrations and reports schema version 73 up to date. Health is UP, and unauthenticated quality review, metadata preview and relevance-change requests return 401. The backend is left running (application PID 3148). Startup logs are `master-application.out.log` and `master-application.err.log`. Runtime diagnostics confirm OPENAI_API_KEY is absent; generation and semantic retrieval remain configured but unavailable until valid runtime credentials are supplied. No provider/security configuration was weakened to obtain startup success.

## 23. Frontend verification

Typecheck and production build pass. Lint has zero errors and 22 warnings. All 236 tests across 43 files pass, including command entry/suggestions, line-boundary preservation, structured artifact preview, partial failure, editor node round-trip, refreshed citation visibility and the existing metadata/quality/reference workflows. A real browser fixture of the actual command control and structured preview passes at 1100, 390 and 320 pixels: native table rendered, image loaded, partial chart error retained, read-only preview and no page overflow. The existing A4 preview canvas can scroll horizontally on narrow screens. The frontend bundle-size warning and jsdom's existing unsupported navigation notice remain. A stale Dashboard test was updated to the already-existing Create Academic Workspace action; production workspace creation flows/action names were not changed. Verification logs are `master-confirmed-ui-typecheck.log`, `master-confirmed-ui-lint.log`, `master-confirmed-ui-tests.log`, `master-confirmed-ui-build.log` and `master-artifact-browser-check-4.log`.

## 24. Remaining limits

The local diagram renderer provides simple concept/process illustrations, not arbitrary photorealistic images or full semantic diagram planning. Literature tables are conservative evidence excerpts, not invented system comparisons. Chart aggregation is deliberately limited; paired scatter/statistical planning is not implemented. Alignment, repetition, plausibility and identity checks are advisory/conservative heuristics rather than comprehensive academic entailment proofs. An absent runtime provider key prevents live external-model prose acceptance, although controlled-provider integration tests exercise the full command/preview/save flow. The fixture-dependent marketplace skip and warnings are reported separately from passing checks. Historical finalized snapshots are not silently rewritten. No approved source content was automatically deleted or rewritten.

### Main files for this task

- `academic/artifact`: command parser, shared renderer and section-bound artifact execution/preview/save.
- `academic/quality`: artifact checks, explicit mapping output and universal findings.
- `reference/metadata`: bibliographic identity and scoped metadata assessment/enrichment.
- `reference/service/CitationClusters`, scoped citation formatter, reference relevance handling and retrieval guards.
- Existing academic section generator, rich-text compiler, structure extraction and DOCX/PDF exporters.
- Frontend temporary-instruction control, structured generated preview, editor nodes, reference relevance and quality mappings.
- New migrations V72/V73 and ownership registration; earlier applied migrations are unchanged.
