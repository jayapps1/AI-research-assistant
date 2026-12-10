# Universal academic lifecycle implementation

Local implementation, 6 December 2026. This extends the existing platform rather than replacing its authentication, Spring AI integration, template hierarchy, canonical document model or reference registry. Workspace creation flows and action names are unchanged. No push or deployment was performed.

## 1. Existing architecture audited

The repository already contained the shared academic context loader/selector, generic section service, typed artifact commands, reviewable reference enrichment, project-scoped retrieval, deterministic compilation and quality review. These are retained. Important gaps found in this audit were unmodelled decision approval, a separate legacy methodology generator with discipline-specific fallback values and automatic persistence, provider candidates merged with the input before identity matching, no immutable reference identity anchor, and quality checks which did not distinguish an allocated asset from an artifact actually placed in the document.

## 2. Universal context architecture

`AcademicProjectContext`, `AcademicContextService` and `ProjectContextSelector` remain the common engine. Context includes workspace/project/document types, identity/institution/year, structured brief and arbitrary details, approved decisions, template identity, approved previous content, research design, methodology and actual evidence. The section service adds actual section ID, parent/hierarchy, semantic purpose, template guidance and current instructions. Selection is purpose-aware; methods/tools are not automatically injected into Problem Statement. Root, child and deeper descendants use the same service and source authorization.

## 3. User-approved versus AI-proposed decisions

New migration V74 adds normalized project decisions and immutable reference identity records; no applied migration was edited. Decisions retain USER_APPROVED, AI_PROPOSED, SOURCE_DERIVED or TEMPLATE_REQUIRED origin, independent approval status and actor/time. Explicit review is required before a proposed decision enters generation context. Approving a replacement supersedes the prior same-key approval while retaining history. Settings provides approval, editing, rejection and withdrawal. Durable audit events record changes. Only approved decisions affect the context fingerprint. Approval changes do not rewrite saved sections or silently alter Project Brief.

## 4. Temporary instructions

The existing textarea was functional, not mock UI: instructions already reached the request DTO, controller, shared generator, prompt and provider. Typed commands are separated before prompt construction. Ordinary instructions remain request-local and traceable in request/query history; they do not become brief fields, decisions or future instructions. The legacy methodology endpoint now uses the same canonical service and returns an explicitly unsaved AI_PROPOSED preview. Its previous hardcoded methods, technology choices and numeric fallback values were removed.

## 5. Slash commands

`GenerationInstructions` parses `/image`, `/table` and `/chart` as application commands, mixed with ordinary text, with explicit unknown-command/empty-description errors. The existing chips and slash suggestions are retained. `SectionArtifactService` executes requests for the selected authorized section at every nesting depth. Each artifact reports success/failure independently.

## 6. Images

The existing local diagram provider renders real PNG process/concept illustrations from supplied context. This is a simple diagram capability, not a photorealistic image model. Disabled capability returns IMAGE_GENERATION_UNAVAILABLE; insufficient context returns IMAGE_CONTEXT_REQUIRED. Empirical photographs or actual experimental evidence require a real asset and return EMPIRICAL_IMAGE_REQUIRED when absent. Generated illustrations have explicit provenance, captions and alt text.

## 7. Tables

Tables are native editable Tiptap table/row/cell nodes, not Markdown screenshots. Literature tables use actual retrieved passages and canonical ProjectReference/CitationUsage bindings, with unknown characteristics left unestablished. Project-derived tables use declared project context. Captions and numbering use the existing evidence numbering/compiler. Missing context/evidence produces a visible artifact failure.

## 8. Charts

Bar, line and pie charts retain a structured definition plus rendered bytes and dataset/result/field/aggregation provenance. Values must come from supplied numeric pairs, a suitable READY dataset or non-AI completed analysis. No suitable data returns CHART_DATA_REQUIRED. An unrelated recent analysis is not substituted. Scatter support remains unavailable pending a paired X/Y implementation.

## 9. Canonical artifacts and exact save

Artifacts remain within the canonical section JSON and project evidence/storage graph. Preview does not update sections, create evidence or write artifact files. Save Preview persists the exact immutable preview and bytes without another provider/render call or generation credit. Failures preserve successful prose/artifacts, and parent/sibling content is unchanged. The Final Editor, compiler, A4 and print projections consume the same document objects.

## 10. Citation validation

`ReferenceMetadataQuality` centrally evaluates plausibility, required fields and provenance. VERIFIED/RESOLVED/NEEDS_REVIEW/INCOMPLETE/INVALID remain separate from research usability. Additional checks cover lowercase/heading-like personal authors, broken parenthesized name fragments, dated review banners and online/publication header text mistaken for titles. Populated fields alone do not establish validity, and authoritative provenance cannot override malformed values. Incomplete evidence is retained.

## 11. Automatic bibliographic lookup

`BibliographicMetadataResolver` uses the existing Crossref, DataCite and OpenAlex provider interfaces: DOI first, otherwise raw title candidates. Crossref/OpenAlex title searches return multiple candidates for deterministic comparison. Candidates are no longer prefilled from the seed, preventing input metadata from manufacturing a match. One strong work may be resolved; conflicting or ambiguous candidates require review. Lookup runs before new canonical reference creation and is available in Review Reference. Provider unavailability preserves existing data. Keyless lookup is enabled by default with `BIBLIOGRAPHIC_LOOKUP_ENABLED`; deterministic tests explicitly disable external traffic and use controlled provider responses. A separate read-only public Crossref connectivity check successfully returned DOI `10.1016/j.jafr.2024.101286`, its 2024 title and seven authors. This smoke check did not modify any project reference and does not certify every external catalogue.

## 12. DOI identity

DOI normalization is shared. A successful DOI response is compared with title, authors, year and populated publication names before association. A different work returns DOI_IDENTITY_MISMATCH; uncertainty does not become VERIFIED. PDF identifier scanning stops at bibliography boundaries. Scoped assessment checks legacy DOI-derived metadata against the linked original source version, not a replacement file.

## 13. Cross-reference contamination

Raw provider responses, assembled field selections and existing source identity are checked before mutation. Registry DOI reuse requires a same-work match; a coincident DOI cannot attach a different paper to the existing canonical entry. Final quality checks verify that CitationUsage's ProjectReference, canonical reference and source document/version agree. A wrong binding produces CITATION_SOURCE_IDENTITY_MISMATCH even inside the same project. Topical similarity is insufficient.

## 14. Provenance and enrichment

Existing per-field provenance, optimistic previews and stronger-value protection are retained. DOI, RIS, BibTeX, EndNote, source URL, PDF re-scan and manual edits enrich the same project association. Current/imported comparisons support Apply All, Apply Selected and Keep Current. User-confirmed metadata has highest precedence. Matched reconstructions use RESOLVED provenance rather than falsely authoritative verification. Metadata-only corrections do not re-embed PDF content. Generic publisher/repository page scraping is not added.

## 15. Stable reference identity

`ReferenceIdentityService` stores an immutable project-local identity/source fingerprint once sufficiently plausible identity exists. Clearly different metadata is rejected with REFERENCE_IDENTITY_MISMATCH. Poor/uncertain extraction is not frozen as a trustworthy identity, allowing repair. Stale weak document headers cannot replace stronger canonical metadata for an already-bound version. Version-aware source links retain verified same-work versions. A replacement version needs a matching checksum or bibliographic identity before inheriting the reference. Otherwise it remains reviewable, is excluded from RAG, and research status reports IDENTITY_REVIEW_REQUIRED. Existing citation bindings remain attached to their original work/version. Safe shared-record copy-on-write is retained.

## 16. Claim-to-source validation

`ClaimSupportValidator` exposes SUPPORTED, PARTIALLY_SUPPORTED, UNCERTAIN and UNSUPPORTED from the bound claim/passage. Checks include material numeric values/units, explicit location/context, substantive concepts and overbroad assertions. Generation rejects clearly unsupported numeric/context claims; saved-content review exposes exact passages and advisory findings without rewriting. Source-binding identity errors are separate hard blockers. Passage support is conservative local analysis, not a proof of entailment or causal validity.

## 17. Citation rendering

APA/Harvard/IEEE and existing styles still render from canonical metadata. Existing adjacent parenthetical combination, numeric sorting and same-claim deduplication are retained. Invalid metadata is flagged rather than given fabricated authors. Bibliography compilation already derives entries from actual report CitationUsage; the misleading legacy scope enum name did not imply a global library bibliography, so a duplicate bibliography engine was not introduced.

## 18. Reference isolation and deletion

Project-owned ProjectReference associations may point to shared canonical entries. Lists, counts, review, evidence and lexical/vector/scope retrieval remain project-scoped. Trash retains recoverable data; restore reopens the same project's associations. The centralized atomic purge graph now also owns decisions and reference identity records. Existing shared-record preservation, citation/evidence purge, audit retention and after-commit idempotent storage cleanup remain in place. Version guards are shared by lexical, semantic and authorized-scope retrieval queries.

## 19. Duplicates

The existing observable Check Duplicates workflow already supported project-scoped normalized DOI matching, conservative title/author/year/publication matching, EXACT/HIGH_CONFIDENCE/POSSIBLE groups and confirmed transactional merge. It remains separate from purge and metadata repair. Merge now also checks identity anchors before repointing; existing CitationUsage, evidence, old-token aliases, scope and shared-project preservation are retained.

## 20. Source relevance

RELEVANT/UNCERTAIN/EXCLUDED remains independent of metadata validity. Excluded sources are removed from retrieval and citation suggestions; an already-cited excluded source is an actionable finalization error. Uncertain relevance is a warning. A valid bibliographic record does not automatically support every topical claim.

## 21. Objective/question mapping

The shared quality engine retains explicit links and suggested concept-based semantic mappings. One objective can map to several questions. Missing mappings, weak aim alignment and substantial duplicate questions/objectives warn without enforcing equal counts or rewriting approved work.

## 22. Repetition

Existing concept-normalized paragraph and section comparison remains report-wide, including nested nodes and the Final Editor projection. Repeated literature caveats and duplicated sections warn first. This is local semantic similarity, not embedding-based plagiarism certification.

## 23. Stale context

Generation fingerprints now include approved decisions and accepted context changes. Pending suggestions do not invalidate otherwise stable approved context. Stale evidence statements are checked against actual saved source bindings, rather than the initial empty retrieval state. No document is rewritten during validation.

## 24. Methodology completeness

`AcademicLifecycleChecks` reports COMPLETE, PARTIAL or NEEDS_PROJECT_INPUT plus specific missing approved facts. Requirements adapt to research, engineering, business, software, general/custom and coursework policies. Missing methods, participants, sampling, instruments, materials, standards or testing remain unknown. Unapproved generated sample sizes are flagged. The methodology page has no default population/sample/stack, keeps AI output in a preview and requires explicit acceptance/save. User-entered method details persist through the existing structured brief and approved decisions; AI-origin drafts do not become project facts.

## 25. Timeline completeness

Timeline/schedule sections require actual dates, durations or numbered time periods. A stage/sprint list alone yields TIMELINE_SCHEDULE_INCOMPLETE. AI-proposed dates without approved schedule facts require review. Approved Agile permits sprint planning; it does not approve invented dates, durations or outcomes.

## 26. Figures/tables/charts

Promised artifacts must actually be placed. Merely allocating a numbered asset or inserting an inline figure reference no longer satisfies the check. MISSING_REFERENCED_FIGURE/TABLE/CHART are finalization errors when prose references an absent artifact. Numbered references can point to placed artifacts elsewhere in the document. Canonical IDs and deterministic numbering continue to drive lists without duplicate entries.

## 27. Gaps

The evidence-bounded gap engine is retained: generic gap types, HIGH/MODERATE/LOW coverage confidence, approved-gap precedence and bounded absence language. Technology/integration is not a universal default, and coursework does not acquire an unnecessary gap requirement. Validation does not invent a gap or convert suggestions into approval.

## 28. Cross-chapter consistency

New lifecycle checks add problem/aim, objective/methodology, result/objective and scope/requirements alignment, plus explicit conflicts with saved titles, locations, methods, tools and actors. Discussion/conclusion require actual project findings/output where relevant. Completion statements must connect to their specific implementation/test/result evidence. These complement existing aim/objective/question, population/sample, proposal tense and template checks. Terminology checks currently detect explicit labelled fact conflicts; comprehensive synonym/entity resolution remains future work.

## 29. Claim policy

Document Type remains authoritative at every depth. Proposals use proposed/planned semantics; final implementation/testing/results require actual supplied records. AI-generated or incomplete analysis output no longer counts as actual completion evidence. Approved custom status text is not itself implementation proof. Validation is advisory/reviewable except serious source identity, citation integrity, canonical structure and phantom-artifact errors; it never silently rewrites academic content. The existing strict citation-readiness finalization policy is retained.

## 30. Existing marketplace regression

Both active same-title local projects were reviewed read-only, with before/after section hashes checked. The proposal is project `0906132e-5549-42e9-ad2f-122e6fec08a9`, report `2790b96d-6fdb-4d74-8e51-d7040a779523`; the other active same-title project is a final report. Existing findings remain for researcher review. No chapter was regenerated and no questionable bibliographic values were hardcoded or silently repaired.

## 31. Approved Agile regression

The user's explicit approval was recorded only on the identified proposal as Development Methodology = Agile, USER_APPROVED/APPROVED, with durable audit history. The guarded update checked project identity, active status and PROJECT_PROPOSAL document type. Generation context now includes this approved choice in relevant methodology/planning sections. The other project and existing section prose are unchanged. Agile is absent from universal defaults.

## 32. Non-software regressions

Shared-engine tests cover survey research, engineering design, business, coursework and OTHER alongside software, including root/child/grandchild context. Arbitrary fields require no per-concept schema. Coursework is not forced into a full empirical research or software methodology.

## 33. DOCX/PDF/print

Physical regression tests create real tables/figures/charts, save their previews, compile and inspect actual DOCX tables/images and rendered PDF content, then verify purge/storage cleanup. Print and A4 use the same canonical projection; a physical printer is not exercised. No second provider call occurs on preview save.

## 34. Backend verification

Final command results and counts are recorded after the complete suite finishes. Tests use the existing PostgreSQL integration environment and controlled AI/catalogue responses. Runtime provider credentials are not substituted with test credentials. Windows builds use the developer JDK/Maven cache after stopping only identified project backend processes.

## 35. Frontend verification

Typecheck, lint and production build pass. All 245 tests across 45 files pass. Lint reports zero errors and the same 22 warnings; the existing bundle-size warning and jsdom unsupported-navigation notice remain. Added coverage includes explicit decision approval/isolation, metadata lookup, completeness/claim review and the unsaved methodology workflow. Existing slash controls, artifacts, metadata import/comparison, duplicate/reference isolation and finalization UI tests remain part of the full suite. A real Chromium fixture of the actual new components passes approval, arbitrary decision text, missing-method inputs and source passage review at 1100, 390 and 320 pixels, without horizontal page overflow. Logs: `lifecycle-final-ui-typecheck.log`, `lifecycle-final-ui-lint.log`, `lifecycle-final-ui-tests.log`, `lifecycle-final-ui-build.log`, `lifecycle-browser-check-2.log`.

## 36. Limits

Live text generation still requires configured runtime provider credentials; controlled-provider regression tests do not demonstrate live generation quality. Metadata matching, claim support, repetition and alignment are conservative heuristics requiring researcher review. Catalogue outages/ambiguous identities preserve data and return reviewable status. No silent repairs were applied to the user's existing references or prose. Diagrams are simple local illustrations; scatter charts, arbitrary publisher scraping, comprehensive terminology entailment and full style certification remain outside the implemented capability. One existing physical marketplace fixture test may remain skipped when its historical report fixture is absent; actual current projects have separate read-only regression coverage.
