# Phase 6 production readiness

## Executive summary

Release status of the frozen Phase 6 source artifact: **PRODUCTION READY WITH DOCUMENTED NON-BLOCKING LIMITATIONS**.

**Certification scope:** `.local-builds/phase6-release-snapshot`, also packaged as `.local-builds/phase6-validated-release.zip`. Later subscription/quota edits appeared in 17 existing code files plus new files, including V91, during validation. They are preserved in the working tree and excluded from this release artifact under the instruction not to begin billing enhancements. The current combined tree is unverified and must not be deployed on the strength of this snapshot result. No passing result below is attributed to those later edits.

The outstanding release gates were exercised against running code, isolated PostgreSQL databases and a release snapshot containing the legitimate uncommitted Phase 5/6 work. Both complete disposable project/report journeys reached FINAL after validation and document preparation. Cross-workspace/resource substitution, roles, actual historical-project preservation, clean installation, actual entitled PDF/DOCX downloads and the npm advisory were verified. No unresolved P0 or P1 defect remains identified in the certified snapshot by these checks. This is bounded release evidence, not a claim that every endpoint, assistive technology, provider or deployment topology was exercised.

The original checkout and its existing changes were preserved. No tests were disabled or deleted, no readiness/finalization rule was weakened and no subscription/payment feature was developed. The test workspace received the existing audited, expiring STUDENT complimentary entitlement; no payment or LIVE revenue was created.

## Release evidence and clean-checkout validation

| Gate | Executed result |
|---|---|
| Java / compiler / Maven | Java 21.0.12.1, javac 21.0.12.1, Maven wrapper 3.9.16 |
| Backend clean compile | Passed |
| Backend full regression | 782 total, 778 passed, 0 failures, 0 errors, 4 conditional skips |
| Empty PostgreSQL startup | 89 migration files V1 through latest V90; Hibernate schema validation passed |
| Earlier focused fresh-database verification | 30 tests passed, 0 skips |
| Frontend clean npm ci | Passed; Node 24.15.0 / npm 11.12.1 |
| Frontend typecheck / lint | Passed; 0 lint errors, 29 existing warnings |
| Frontend full regression | 55 files, 301 tests passed |
| Frontend production build | Passed; existing large-chunk advisory |
| Backend / frontend start | Clean-built backend served acceptance; snapshot Vite index and entry module both HTTP 200 |
| Endpoint/role matrix | 87/87 enumerated rejection checks passed, plus positive owner/editor/admin controls |
| Actual legacy reads | Three October projects; scoped before/after fingerprints unchanged |
| PDF / DOCX | Both report types downloaded and physically parsed; manual bibliography and observed numeric content present |
| npm security scan | 0 vulnerabilities; Zod 4.6.7 |
| CI | Local configuration and equivalent jobs verified; remote run unverified |

`ops/create-release-snapshot.py` copied tracked and non-ignored untracked release inputs into `.local-builds/phase6-release-snapshot`, excluding .git, .env, IDE state, target and node_modules. Subsequent fixes were synchronized explicitly and hashed before final clean compilation/regression. The snapshot was never represented by an older GitHub checkout. Build input digest: `7db86bcba8756032da99f98e0fa6732a48e0fbe81275f7bdff611d3b1895f20e`. The later quota/V91 edits were detected by the final hash comparison and were not silently incorporated or overwritten. The manifest and raw logs remain local; [machine-readable release evidence](verification/phase6-release-evidence.json) records the final results without credentials or uploaded content.

Exact final logs: `.local-builds/phase6-verified-release-compile.log`, `phase6-verified-release-backend.log`; frontend `.local-builds/phase6-release-{npm-ci,typecheck,lint,tests,build}-verified.log`. `phase6-verified-isolation.log` and `phase6-verified-finalization.log` record the final live runs. The four inherited backend skips require an unavailable Farmer-to-Buyer report, a Gebresenbet source and two local Ridolfi/Hoffmann/Baral review fixtures. They were not disabled. Physical PDF acceptance below replaces reliance on the absent local-report PDF fixture.

Earlier interrupted builds and failing frontend runs remain historical evidence, not passes. Three initial asynchronous lookup failures passed unchanged focused tests. A subsequent full run exposed an actual caret/focus race; the production component was corrected and the unchanged strict assertion and complete 301-test suite passed. An interrupted backend run compiled an earlier version of a newly added test fixture; it is excluded. The final stable snapshot full suite above is authoritative. Two added acceptance readback calls initially assumed unsupported resource URLs; the harness was corrected against the actual run-results and chapter-sections controllers, and the complete acceptance was repeated successfully. These attempts are not counted as finalization passes.

## Architecture validation and authoritative models

The dependency chain is implemented as template descriptors -> Project Intelligence projections -> Project Work records -> analysis runs/results -> traceability -> readiness -> report services. Copilot consumes those projections and routes provider-backed questions through RAG. AI Studio retains advanced existing routes.

| Domain | Authoritative persisted model / service | Relationship to other representations |
|---|---|---|
| Project identity/setup | research_projects; ResearchProjectService | Project Intelligence is a projection |
| Template selection | project template association; TemplateIntelligenceService | Workflow descriptors derive from selection |
| Requirements | project_work_requirements and objective links | Legacy prose remains context, not structured completion |
| Implementation/tests | project_work_records with kind | TestingPolicy determines execution, separately from outcome |
| Evidence | project_evidence and linked storage objects | Notes/generated visuals do not establish empirical success |
| Mutable dataset | research_datasets, dataset_variables/records/values | Dataset Workbench edits live state |
| Historical dataset | dataset_revisions; DatasetRevisionService | Immutable JSON snapshots; identity scoped to dataset |
| Analysis plan/execution | analysis_runs; StatisticalExecutionService | Imported completion remains a distinct supported workflow |
| Numerical results | analysis_results | Calculated results retain revision and parameters |
| Findings/discussion/conclusions | research_findings and existing downstream output tables | Findings reference results rather than replacing them |
| Traceability | project_traceability_links plus derived links | Manual and automatic relations coexist intentionally |
| Readiness/next actions | ProjectReadinessService | Derived, not independent editable project state |
| References | reference_entries/authors; project_references registry | Library identity and project usage are distinct |
| Report structure/content | research_reports/chapters/sections | Compiled/final document versions are snapshots |
| Conversations | existing conversation and RAG conversation/query/answer models | General chat and source-grounded project chat have different scopes |
| Credits | credit wallet/reservations/ledger; AiCreditService | Provider request/cost records do not replace the credit ledger |

Competing-authority risks remain in legacy prose versus structured facts, imported versus calculated results, and editable report text versus underlying project facts. Existing provenance, legacy warnings and review flows must remain; destructive consolidation is inappropriate. This pass does not claim an exhaustive endpoint deletion/alias audit.


## Database validation and migration validation

All tests use disposable databases in a separate PostgreSQL 18.3 cluster bound to 127.0.0.1:5546. Final regression started from empty `research_assistant_phase6_release_verified`, applying 89 files through V90. The earlier V89-to-V90 transition and 30 focused fresh-database tests also passed. The ordinary development database was not used for regression or migrated by this task.

V90, already introduced during Phase 6, additively aligns reference authors' corporate_author, middle_name, suffix and author_sequence fields. The fresh install originally exposed this entity/schema mismatch; populated-database regression had hidden it. Author names/order are preserved and corporate authorship is not inferred. **No additional migration was authored in this Phase 6 continuation; no applied migration was rewritten.** The concurrent V91 subscription migration is outside the certified snapshot and was not exercised by these migration results.

V86-V89 enforce immutable revisions and run/result provenance with project/dataset ownership; V82 enforces traceability ownership. Purge ownership includes revisions, work and traceability. Test Hibernate DDL mode is validate. Database/index inspection was not substituted for migration execution or authorization tests.

## Security validation and authorization matrix

| Actual role | Tenant/project reads | Mutation / administration |
|---|---|---|
| Project VIEWER, REVIEWER, SUPERVISOR under workspace MEMBER | Active project membership required | Read-only |
| Project EDITOR under workspace MEMBER | Member project | Edit; cannot approve findings or finalize reports |
| Project LEAD under workspace MEMBER | Member project | Project administration |
| Workspace OWNER / ADMIN | Active workspace only | Edit/administer that workspace's projects |
| SYSTEM_ADMIN | Explicit system endpoints | Does not bypass unrelated project/workspace membership |

`ProjectAuthorizationMatrixTests` covers 15 workspace/project combinations. The HTTP matrix additionally exercised viewer mutation denial, editor create with admin-operation denial, authorized workspace administration and an unrelated tenant request by a system administrator.

Fixed evidence mutations that previously relied on view access: upload, structured creation, updates, deletion, reorder and image analysis require editor access. Evidence section filters and reordered IDs must belong to the requested project. Foreign/missing traceability deletion now returns safe 404 instead of falsely reporting success; owner deletion and repeated deletion are tested, and foreign-row retention is asserted.

Production/default credential regression verifies disabled automatic admin seeding, no embedded bootstrap-password fallback, environment JWT/encryption keys, rate limiting enabled and a separate test database. Repository signature scanning found no provider LIVE/GitHub/AWS key patterns among release text inputs; this is not a claim to scan external history or revoke existing credentials. Sensitive runtime configuration remains environment-backed. No secret values are reproduced here.

The forwarded-header bypass regression passed: changing caller-controlled X-Forwarded-For does not reset the budget. Structured 429 and Retry-After were exercised live. Reference-author persistence and statistical overflow handling passed fresh-database/full regression. No compilation-only security claim is used.

## Project isolation and IDOR validation

`ops/verify-phase6-isolation.mjs` created Workspace A/Project A and Workspace B/Project B with separate actors/resources. All 87 enumerated rejection cases passed with safe 404/403/validated 400; no foreign data was returned or mutated. Positive controls exercised legitimate reads/creation, editor actions, workspace administration and owner traceability deletion.

Covered resources: projects; requirements/work/test records; evidence/figures/storage; documents/imports; datasets/variables/records/revisions; runs/results; findings/discussions/discussion evidence/conclusions/recommendations; traceability/readiness; reports/chapters/sections/capabilities; references; RAG conversations/queries; exports/jobs/downloads; AI usage/section context; figure/table lists. Eleven Copilot selectors and foreign-context ask were rejected before provider dispatch. The matrix is systematic for these critical paths, not an assertion that every application route was fuzzed. Automated integration regressions cover the evidence/section-filter and traceability gaps.

## Statistical validation and dataset revision validation

Twenty independent numeric/edge tests and seven revision integration tests passed in final full regression. Supported expected-value fixtures cover descriptive statistics, frequency/crosstab, Pearson chi-square, correlation, Welch independent t, paired t, ANOVA and simple OLS. Examples: chi-square 6.6666666667 (p=0.0098232745), Welch t=-3.674234614 (p=0.0213116411), ANOVA F=27 (p=0.001), with tolerances 1e-8 or tighter.

Overflow/non-finite intermediate output is rejected before persistence; empty/all-missing, zero variance, constant/perfect correlation, missing policy and tiny groups have guarded behavior. Limits remain Pearson correlation, one-predictor OLS, no post-hoc comparisons and no automatic verification of design/distribution assumptions. No logistic regression claim is made.

Snapshot schema/records/values are ordered, SHA-256 hashed and captured consistently with serialized allocation. Identical state reuses a revision; changed schema/values create another. Record identities are included, so independently recreated datasets are not promised a shared identity. Direct historical update/provenance mutation tests are rejected by database guards. Earlier live R1/R2 acceptance verified the old payload remained unchanged; final journeys retain explicit revision/run/result IDs and independently assert mean 3 and sample variance 2.5 for [1,2,3,4,5].

TestingPolicy retains execution completeness separately from outcome: ten executed with eight passed/two failed is 100% executed, with failed outcomes still reported. Template, objective-driven analysis, traceability and section-specific readiness regressions remain enabled. Optional-only legacy report templates now require meaningful saved body content instead of an impossible absent required-section score; empty body and other prerequisites still block.

## AI/RAG validation and credit accounting validation

RAG tests verify current eligible project sources, selected-document ownership, page/citation provenance, citation marker validation and prompt-injection delimiters. Copilot authorizes selectors before assembly and caps serialized context at 24,000 characters; oversized context requires narrowing without silently truncating empirical results. The endpoint matrix verifies foreign RAG/Copilot resources are rejected.

Credit regression covers insufficient balance, reservations/reconciliation, meter calculations and provider budgets. New controlled provider failure/retry coverage verifies release on failure, one successful reconciliation and no duplicate release/debit; request reconciliation replay does not consume the wallet twice. Earlier deterministic live acceptance checked unchanged AI usage. Central accounting tests and provider-disabled acceptance do not constitute a real paid-provider success or a test of every external provider's retry behavior. Paid provider success remains an operational verification limitation, not a fabricated pass. No provider or payment LIVE credentials are required by normal CI.

## Report/export validation and end-to-end acceptance

A real defect discovered in physical export review was fixed: manual editor citations without uploaded documents were omitted from the generated bibliography. The compiler, bibliography refresh and validation now share one collector that resolves canonical citation bindings through the current project's registry, preserves deterministic document order and retains legacy document citations. It does not invent uploaded-document provenance or include uncited project sources. Regressions cover manual references, deduplication/order, foreign/archived/disabled bindings, selected-scope exclusion and existing cited-only behavior.

`ops/verify-phase6-finalization.mjs` completed both disposable projects through setup, objective, actual imported five-value dataset, immutable revision, live deterministic run/result, approved finding/discussion/conclusion/recommendation, references, factual report prose, validation, final-document preparation and finalization. The software fixture additionally supplies requirements, architecture/database decisions, implementation, an actually executed/documented integration assertion, real harness-output screenshot and supporting evidence. Schematics are labelled hand-authored; no deployment, participant evaluation or empirical image-model chart is claimed. Synthetic title-page metadata identifies the acceptance fixture explicitly.

| Journey | Project ID | Report ID | Readiness / validation / state | Actual PDF | Actual DOCX |
|---|---|---|---|---|---|
| SOFTWARE | `e6e7f4ce-e1fb-4604-9f83-f62d8578d8d7` | `9783f14c-c86f-4df9-a255-59aa815cf859` | 100% / 0 errors / FINAL | 14 pages; 7706 bytes | 5906 bytes |
| QUANTITATIVE | `e3534af6-a4f2-4f26-874b-6421e325144d` | `99e0e678-e0b6-4356-89eb-f73610531fbc` | 100% / 0 errors / FINAL | 13 pages; 6534 bytes | 5458 bytes |

Both used existing STUDENT complimentary TEST access with REPORT_EXPORT_PDF. Export jobs completed, downloads returned 200, PDFs have valid %PDF signatures and non-empty pages; DOCX ZIP/XML structures parse correctly. `ops/verify-phase6-export-artifacts.py` confirms real numeric content and the manual book's title/publisher in both file formats. Physical parsing is not a visual pagination/typography acceptance claim. Prior PDF denial without entitlement remains a successful entitlement test, distinct from these actual entitled downloads.

Final validation returned zero blocking errors in both cases. Remaining fixture warnings are retained verbatim in the machine evidence:

- SOFTWARE: GAP_EVIDENCE_REVIEW: The stated gap needs reviewed evidence. Bound it to supplied sources; do not assert universal absence.; METHODOLOGY_NEEDS_PROJECT_INPUT: Missing approved information: Requirements gathering approach; Testing / evaluation approach. Supply project details or review suggestions; no values were invented.; SCOPE_REQUIREMENTS_ALIGNMENT: Review how these requirements stay within the approved project scope.; SCOPE_REQUIREMENTS_ALIGNMENT: Review how these requirements stay within the approved project scope.; APPROVED_PROJECT_FACT_CONFLICT: The section's 'Database Relationships' differs from the saved project value 'A run references a project dataset revision and results reference the same run/project; report sections belong through chapters.'. Review the discrepancy; approved facts were preserved.; SOURCE_RELEVANCE_REVIEW: A cited source has uncertain or excluded project relevance. Bibliographic validity does not establish relevance; review its intended use.
- QUANTITATIVE: GAP_EVIDENCE_REVIEW: The stated gap needs reviewed evidence. Bound it to supplied sources; do not assert universal absence.; METHODOLOGY_NEEDS_PROJECT_INPUT: Missing approved information: Sampling method; Sample size or explicit census rationale; Data collection method; Instrument / data source; Analysis method. Supply project details or review suggestions; no values were invented.; SOURCE_RELEVANCE_REVIEW: A cited source has uncertain or excluded project relevance. Bibliographic validity does not establish relevance; review its intended use.

These review warnings are not suppressed or automatically rewritten. They describe advisory methodology/evidence/scope review in a bounded synthetic study; the finalization contract allowed them. Existing document-engine regressions cover empirical-generation blocking, preview/save, final snapshots/reopen, figure/table numbering, selected exports and empty-overwrite protection. Earlier full/selected DOCX browser downloads also passed. A complete new coursework browser journey was not repeated; existing coursework/document-engine tests remain the evidence for its separate rules.

## Actual legacy-project validation

Three genuine projects created October 1, 7 and 9 were read through a dedicated PostgreSQL read-only backend. Metadata, Project Intelligence, Readiness, report/structure, documents, references and analysis lists loaded. Before/after scoped fingerprints for ten table families remained identical; reports/documents/references were retained (counts respectively 1/1/1, 1/5/5 and 1/7/7). These projects had no populated old analysis or legacy structured-fact rows, so preservation of populated historical analysis/text is not claimed from those real projects; existing controlled imported-analysis and legacy-fact tests cover those paths.

Report structure GET is now read-only and does not automatically recreate missing template sections; explicit initialization/repair remain available. No source legacy project was edited or destructively converted. Broader development-database copying was rejected by automatic approval review as a privacy risk and was not executed; bounded read-only inspection supplied the required evidence. Actual historical editing and every possible historical schema remain outside this acceptance.

## Accessibility, frontend state and UX validation

Project-specific React Query keys include project IDs or globally unique resource IDs. Existing routes and primary/supporting navigation were preserved. Earlier browser acceptance covered project switching, retained input, Escape/reopen and Copilot drawers at desktop/tablet/mobile with no page errors. The temporary generation-instructions caret race was corrected using post-commit focus restoration and guarded menu auto-focus; the strict original frontend test now passes. Full screen-reader/mobile/accessibility certification remains a documented limitation.

## Performance results

Earlier five-sample sequential loopback measurements used 100 objectives, 200 requirements, 200 test records, 200 evidence metadata records, two datasets and a report; no fixture was sent to AI. Project Intelligence: 84.4-90.9 ms; readiness: 73.5-83.9; traceability: 181.2-199.0; Copilot context: 123.7-134.2; empty dataset summary: 15.2-15.9; report structure: 132.9-473.4; empty references: 14.2-51.8. These are local observations under concurrent regression load, not capacity or production percentile claims. Large response bodies (intelligence 296,088 characters; traceability 247,508) merit profiling before increased scale. No speculative cache/index changes were made.

The final live completed-result measurements add the previously missing result endpoint:

- SOFTWARE completed analysis-result GET, five warm loopback samples (ms): [17.05, 17.53, 15.25, 15.54, 15.02].
- QUANTITATIVE completed analysis-result GET, five warm loopback samples (ms): [13.67, 14.04, 13.05, 13.15, 13.47].

Large-project browser usability and large populated reference/dataset performance are not established by empty lists or prompt limits.

## Reliability, observability, backup and purge

Live production-profile health checks returned status-only 200 for liveness/readiness. During a deliberate disposable DB outage, liveness remained 200 and readiness became 503; readiness recovered to 200 after restart. Optional AI failure is excluded from application readiness. Correlation/error contracts and safe duration/project logging remain; full prompts/uploaded contents were not added to logs.

Safe remote image import enforces HTTPS, restricted ports, public network targets, redirects, byte/time limits and image policy. Existing file/security tests passed. Operational scanner availability and secure edge/proxy configuration remain deployment responsibilities. In-memory rate limits are per instance, not a shared cluster quota.

Whole-database custom-format backups include new revision/traceability tables; object storage must be backed up separately. An earlier disposable restore retained three revisions and 410 work records; traceability existed but contained zero manual links at dump time. Production RPO/RTO, populated manual-link/object restore and comprehensive durable audit-event coverage remain limitations. Purge ownership includes project work, traceability and revisions; no destructive purge of real user projects was performed.

## CI status and dependency security

**CI CONFIGURATION VERIFIED LOCALLY; REMOTE GITHUB EXECUTION NOT VERIFIED.**

Workflow YAML parsed and required jobs were checked: Java 21 clean compile/test, PostgreSQL pgvector/pg16 service and an independent Node 24 npm ci/typecheck/lint/test/build job. No provider or Paystack LIVE secrets are required. Equivalent local clean jobs passed. The certified Phase 6 artifact remains unpublished; later quota/V91 edits in the shared working tree are not included; no remote result is attributed to this snapshot. A GitHub run is still required after publication, but lack of a remote run from this local session is not classified as an application correctness defect.

The direct dependency path `research-assistant-web -> zod@3.25.76` was affected by npm audit identifier 1243066, [GHSA-mrhx-c7xc-m3w5](https://github.com/advisories/GHSA-mrhx-c7xc-m3w5): oversized constrained collections can exhaust memory; versions below 4.6.6 are affected. Existing application schemas are fixed browser form objects using strings/enums, without those collection validators. No patched compatible Zod 3 release was available in the audit result. The security upgrade to exact 4.6.7 was reviewed against the installed resolver's Zod 4 support and all application usages; only the package/lock changed. No `npm audit fix --force` was used. Clean install, full frontend regression/build and final npm audit passed with zero advisories. A full Java CVE database scan remains unverified; no absence-of-Java-vulnerabilities claim is made.

## P0 issues

None remain identified in the executed release checks. Unsafe credential defaults, evidence authorization/isolation and fresh-install reference schema defects were corrected. Deployment must still rotate any previously exposed/default credentials; changing source cannot revoke existing accounts or Git history.

## P1 issues

None remain identified. Manual-reference bibliography loss was corrected and physically verified; full software/research finalization, entitled PDF generation, clean full regression, critical endpoint isolation and actual legacy read/preservation gates now pass. No validator or test was weakened to obtain this result.

## P2 issues and known limitations

- Remote CI is unverified for the unpublished snapshot. Complete a GitHub run before distribution/deployment sign-off.
- Rate limiting is in-memory per instance; multi-instance deployment needs appropriate shared/edge controls. Large-project projection payloads/database work need capacity profiling.
- Unknown routes/unsupported methods returned a structured 500 instead of 404/405; no data disclosure was observed. This error-contract issue remains non-blocking.
- Paid-provider success/every external retry, full Java CVE scanning, complete accessibility/large UI usability and production backup recovery are not certified by this local acceptance.
- Actual legacy projects lacked populated old analysis/fact rows; read preservation passed, while those populated paths rely on existing controlled regression.
- Four conditional backend skips remain documented. No skipped fixture is represented as a pass.

These limits do not conceal a known security/data-integrity/finalization/export defect. They constrain deployment claims and operational verification rather than changing application validation.

## Excluded concurrent work

Later quota/V91 work is outside this certified release and needs its own full regression, migration and acceptance validation before incorporation. It is not classified as a tested non-blocking change. The [observed exclusion inventory](verification/phase6-excluded-concurrent-work.json) identifies the preserved files. The current combined working tree has no release certification from this run.

## P3 issues

Existing 29 lint warnings, large frontend bundle advisory and Java deprecation warnings remain. Fixture review warnings above require human review before treating a synthetic report as a real academic submission. No cosmetic redesign was attempted.

## Deployment prerequisites

Live acceptance helpers additionally used psql, pypdf and a headless Playwright installation supplied through PLAYWRIGHT_MODULE. These are verification tools, separate from the application build/runtime dependencies.

Use Java 21, Maven wrapper, Node 24 and a supported PostgreSQL installation with required production extensions. Supply an independent TEST_DATABASE/SPRING_DATASOURCE configuration for tests. Set production profile, POSTGRES credentials/host/database/TLS, strong JWT_SECRET and CREDENTIAL_ENCRYPTION_KEY, exact API_ALLOWED_ORIGINS/FRONTEND_URL, storage settings and TLS/edge controls. Set VITE_API_BASE_URL before building the production frontend. Provider capabilities/credits and optional scanner/external integrations require separate configured credentials and operational verification. Preserve the credential encryption key when retaining encrypted provider records. Seed admin only through explicit one-time environment configuration; rotate historical defaults and affected sessions. Enable verified DB/object backups.

Commands used: `mvnw.cmd -v`, `mvnw.cmd clean compile -DskipTests`, `mvnw.cmd test`; frontend `npm ci`, `npm run typecheck`, `npm run lint`, `npm test -- --run --pool=threads --maxWorkers=1 --testTimeout=60000`, `npm run build`, `npm run dev -- --host 127.0.0.1 --port 5178 --strictPort --force`. JAVA_HOME selected Temurin 21; the installed Maven cache was supplied via `-Dmaven.repo.local=C:\Users\Admin\.m2\repository` because sandbox cache access failed. No source workaround was used for file locks/cache permissions.

## Files changed in this continuation

- Report integrity/read behavior: ReportDocumentCompiler, AnalysisWorkflowService and AcademicDocumentBindings; manual references now appear in refreshed bibliographies, validation and exports, and legacy structure reads do not mutate reports.
- Authorization/readiness: ProjectEvidenceService, ProjectImageAnalysisService, ProjectTraceabilityService and ProjectReadinessService; focused integration/security regressions were added.
- Frontend: TemporaryGenerationInstructions cursor/focus handling; package.json/package-lock.json pin reviewed Zod 4.6.7.
- Verification: reference/accounting/authorization tests, release snapshot and live finalization/isolation/legacy/export artifact helpers under ops, this report and machine-readable evidence. Existing Phase 5/6 local changes were preserved.
- No new migration was authored in this continuation. V90 remains in the certified artifact; concurrent V91 is excluded.

## Rollback considerations

Back up DB and object storage together before deployment. V90 is additive; retain author columns on application rollback rather than deleting data. Do not edit migration history or run Flyway repair to conceal defects. Assess older binary compatibility with Phase 5 deterministic origins and immutable provenance against a restored copy. Retain report versions and dataset snapshots. Rollback cannot revoke exposed credentials; rotate them separately and preserve required encryption keys. No production deployment or production credential mutation was performed in this task. The isolated acceptance backend is on loopback 8106 and snapshot frontend on 5178 for review; the ordinary development backend was stopped during test isolation and was not restarted against the user database.

PRODUCTION READY WITH DOCUMENTED NON-BLOCKING LIMITATIONS
