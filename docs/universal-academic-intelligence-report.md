# Universal academic intelligence and quality review

The implementation reuses the existing report tree, section generation service, structured Project Brief, project reference registry, scoped RAG pipeline, deterministic citation renderers and project purge service. It adds shared context and quality policies rather than separate discipline-specific generators.

## Audit and changes

The existing root/nested report generator was already canonical. Gaps were found around the surrounding entry points and validation: the orchestrator did not use its context builder; Research Setup could swallow provider failures, fabricate an agricultural example and automatically save it; methodology prompts assumed proposal/sampling language; report validation did not cover semantic repetition, alignment or independently edited Final Editor prose.

`academic/context` now provides an authorized detached context, one semantic context selector and type policies for Research, Academic Project and Coursework. Software, engineering, research-based and business projects have relevant policy guidance; general/OTHER projects retain generic context and arbitrary custom fields. No technology, country, population or material value is supplied by those policies. Retrieval queries also avoid software-specific terms outside software projects.

The context includes project identity, institution information, saved structured/custom brief details, aim, stored objectives/questions/hypotheses, problem, methodology, accepted gap, active template identity, accepted previous report content and supplied execution/result records. Section preparation adds actual chapter/section IDs, structural ancestors, template guidance and temporary instructions. The selected node remains authoritative at every depth. The current target is excluded from previous accepted content.

Project Brief stays optional. The existing simple title/value custom editor and normalized persistence remain the source of truth. Optional type-aware suggestions create ordinary empty custom fields; they do not invent values or require new columns. Saved context can be reviewed in Project Settings. Temporary instructions remain request-only. Existing legacy custom-field metadata is preserved internally.

One selector supplies the report generator, the general AI orchestrator and direct project RAG tasks. Technical and sampling details are excluded from broad background context unless specifically relevant. Unknown field names remain usable in approach/scope sections or when explicitly requested by template guidance. Sources, template instructions, project facts and temporary instructions remain distinct authorities. Source restriction, billing, evidence verification and citation binding paths remain in place.

Research Setup now returns a preview through the same academic engine. It neither fabricates fallback research designs nor automatically persists drafts. Explicit Save remains required.

## Claims and evidence

Document type is independent of project type and template structure. PROJECT_PROPOSAL and RESEARCH_PROPOSAL use planned/future language. Completed research, data collection, development, prototype, testing and outcome statements are checked across disciplines, including Final Editor prose. Clearly attributed prior-study findings remain permitted. FINAL_RESEARCH_REPORT is accepted as an alias for the existing RESEARCH_REPORT type rather than creating a duplicate enum.

Final-work generation requires relevant project execution/result records where appropriate. Literature, figures and declared brief statuses alone cannot establish completed work. Mixed methodology/context sections can use authorized sources when available while project-derived sections remain usable without papers. Strict source-grounded sections and explicitly selected-source restrictions retain the existing RAG/citation pipeline.

| Semantic purpose | Primary basis |
| --- | --- |
| Background / problem | Project context plus selective, relevant external evidence |
| Objectives / questions / scope | Project decisions; no artificial citation quota |
| Literature / theory / related work / gap | Source-grounded synthesis and claim/reference bindings |
| Methodology / conceptual framework / rationale | Relevant project decisions and appropriate methodological/conceptual evidence |
| Requirements / design | Approved project requirements and design decisions |
| Implementation / testing / results | Actual supplied execution, test and result records |
| Discussion / conclusion | Actual findings and relevant literature; coursework follows its argument and assignment |

Gap confidence considers reviewed source coverage, bibliographic quality signals, comparability and documented system evidence when a system comparison is claimed. Confidence never licenses universal absence claims. Accepted gaps are preserved. Coursework does not acquire a mandatory research-gap requirement.

Citation metadata assessment and research usability remain separate. Existing DOI/RIS/BibTeX/EndNote/manual enrichment, provenance, metadata precedence, canonical ProjectReference bindings, safe merge aliases and deterministic bibliography rendering are reused. Incomplete bibliographic metadata produces review findings without deleting usable source content or re-embedding PDFs.

## Quality review and persistence

`academic/quality` provides advisory concept-normalized similarity, objective/question and aim alignment, substantial section/paragraph repetition, potential contradictory negation, stale context fingerprints, bounded-gap checks, selective uncited-claim review, citation metadata/trace/scope checks, bibliography duplicates and template-required sections. Research population/sample checks, engineering performance checks, software testing checks and business-model checks run only under relevant policies. Coursework does not require empirical results, population, sampling or system architecture by default.

Structured editor checks validate canonical citation IDs, project-owned figure/evidence bindings and empty table structures. Existing merged/copy-on-write reference aliases remain accepted within their project. A displayed citation label is never treated as proof of a valid binding.

The report editor and Final Editor can preflight draft content without saving it. Draft saves preserve researcher text. Finalization and full final DOCX/PDF export use the existing report validation boundary with shared quality findings. Independently edited Final Editor prose is included when its source revision is current.

The UI offers Review/Edit and version-bound Ignore/Reopen for advisory warnings. Integrity/template errors cannot be ignored. Review decisions never rewrite approved content. Project/context or document changes invalidate earlier review decisions. Quality validation itself makes no AI call or generation-credit charge.

New migrations V70 and V71 persist generation context fingerprints and advisory reviews, with project ownership registered in the existing purge graph. V71 makes optional report/section links nullable on deletion so ordinary structural editing can retain query history. Project purge still removes the project-owned history. Earlier applied migrations are unchanged.

## Verification

- `mvnw.cmd clean compile -DskipTests`: BUILD SUCCESS (Java 21, 1,073 source files). No target/classes access-denied errors. Copied V64/V65/V70/V71 and project-purge-ownership.properties match their source hashes.
- `mvnw.cmd test`: BUILD SUCCESS, 552 tests, zero failures/errors, one existing skip. The skipped physical-PDF/Word final-snapshot acceptance test requires a local Farmer-to-Buyer report fixture that is absent. The 35 new universal tests pass, including six workspace/discipline cases, root/child/grandchild context, selected-source dispatch, auth/isolation, exact preview saving, stale context, non-mutating review, Final Editor validation and structured bindings. Existing metadata, citations, retrieval, template, purge, storage, vector and security regressions pass.
- Frontend typecheck/lint/build pass. Full suite: 227 tests in 41 files pass. After the final bibliography-review action adjustment, all 17 affected tests pass, including the added regression (228 unique tests covered across those runs).
- Browser fixture using the actual Project Brief and Quality Review components passes at 1100, 390 and 320 pixels without horizontal field/page overflow. Advisory findings have Ignore actions; integrity errors do not.
- Normal local startup succeeds on port 8096; health is UP and Flyway validates 71 migrations. The new context/quality routes return 401 without authentication. The backend is left running.
- Warnings: 20 frontend lint warnings (zero errors), existing Redis serializer deprecations and the frontend bundle-size warning. jsdom logs its existing unsupported navigation warning during passing tests. Runtime generation is enabled but OPENAI_API_KEY is absent, so live external-model prose generation was not performed. No provider configuration or security settings were weakened.

## Practical limits

Similarity, alignment, contradiction, tense and uncited-claim checks are conservative local heuristics, not an exhaustive semantic entailment proof. Explicit objective links and researcher review remain authoritative; warnings may need dismissal for legitimate quotations or intentional repetition. Presence of an execution/result record is a gate, not proof that every sentence describes that record correctly.

System-gap confidence remains conservative unless comparable sources have verified documentation/evaluation provenance. Source URL enrichment stores authoritative URLs safely; arbitrary publisher-page scraping is not enabled. Approved/final historical snapshots remain immutable, and old unmarked bibliography projections require a fresh working revision to refresh safely.

Controlled provider tests exercise context propagation and orchestration; they do not certify the prose quality of a live external model. Runtime provider availability and the local fixture-dependent acceptance skip are reported separately from compile/test success. No GitHub push is performed.
