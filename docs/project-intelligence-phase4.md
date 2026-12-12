# Phase 4 engineering report

This increment integrates the existing systems; it does not replace Phases 1?3, RAG, report generation, evidence, command parsing, authentication or AI credit accounting. Phase 3 limitations documented in `project-intelligence-phase3.md` remain relevant. Provider-backed live success is not implied by deterministic context or browser checks.

## 1. Inspection

Inspected AppShell, route paths/App routes, ResearchAssistantPage, ResearchPage, ResearchWorkbenches, OperationsPages, DashboardPages, SourcesPage, ActiveProjectProvider, the existing section draft assistant, temporary instructions/references, backend-authoritative command helpers, generated preview and academic quality components, evidence components, API/types, Phase 1 template profiles/workflows/recommendations, Phase 2 work records/decisions/evidence/report destinations, and Phase 3 context/readiness/traceability/next actions.

Backend inspection covered RAG controller/query/conversation/authorization/retrieval-scope services; query DTOs/evidence bundles/citation verification and credit reservation paths; provider registry and capability metadata; AcademicSectionGenerationService/AcademicSectionPromptService/ReportSectionPromptBuilder; AcademicContextService and HumanAcademicWritingPolicy; GenerationInstructions/CommandDefinitionRegistry/SectionArtifactService/generated figures; evidence/image-analysis/remote-image security; report validation/finalization/export controllers and compilation scopes; authorization and rate limiting.

## 2?4. Changed files and database

New backend files: `copilot/CopilotDtos.java`, `CopilotContextService.java`, `CopilotActionService.java`, `CopilotController.java`. Extended existing `RagQueryService.java`, `AcademicContextService.java`, `AcademicSectionGenerationService.java`, `AnalysisWorkflowService.java`, and `InMemoryRateLimitFilter.java`.

New frontend files: `features/copilot/types.ts`, `api.ts`, `context.ts`, `ProjectCopilot.tsx`, `ReportSectionContextPanel.tsx`, `copilot.css`, and `ProjectCopilot.test.tsx`. Extended `AppShell.tsx`, `ResearchAssistantPage.tsx`, `OperationsPages.tsx`, `projectWorkEvents.ts`, and `projectWorkInvalidation.ts`.

New tests: `CopilotPromptTests.java`, `CopilotWireContractTests.java`, `CopilotPhase4IntegrationTests.java`; the integration fixture inherits the existing Phase 2 checks. Live verification is `ops/verify-phase4.mjs`.

**No Phase 4 migrations or duplicate conversation/evidence/result tables were added.** Existing RAG queries persist the bounded structured grounding and the answer remains in existing conversation history.

## 5?8. Navigation, architecture and contracts

Academic projects now have primary top navigation Overview ? Project Work ? Analysis ? Project Report. Sidebar resource access retains Sources, Evidence, References and AI Studio. Other workspace types retain their existing work/document labels and tools. The former assistant remains at its original routes and is labelled AI Studio; document/literature analysis is clearly labelled separately from empirical Analysis.

ProjectCopilot mounts once in the project shell, with state keyed by project. A desktop side panel leaves the working area available. Tablet uses the same drawer; mobile uses a full-screen modal sheet with Radix focus management, keyboard Escape, labelled title/description, close control and focus restoration. Closing preserves the question and source selection. A different project remounts its scope and cannot inherit the previous prompt/answer. Context follows route resources and the selected report section. AI Studio and ReportPage are also keyed by project/context to prevent stale local state after project or deep-link changes.

Backend `Selection` explicitly models area/module/objective/requirement/test/dataset/run/finding/report/chapter/section/evidence/documents, source scope and literature retrieval preference. `Context` contains project/workspace/type/template identity, selected context, provenance-labelled facts, work records, exact testing summary, datasets, stored empirical results, relevant existing evidence and report destinations, structured template requirements, section/project/report readiness, deterministic next actions, source options, existing generation capabilities, action availability/reasons and source-change notices.

The two coherent endpoints are `POST /api/v1/projects/{projectId}/copilot/context` (deterministic, zero credits) and `/copilot/ask` (existing provider/credit path). An omitted optional source flag defaults to project-only context. A production-Jackson regression test covers this; mapper defaults were not weakened globally.

## 9?14. Project Work, Analysis, Report and readiness

Project Work context comes from the active Phase 2 module and its decision labels, requirements, relevant records, evidence and report destinations. Analysis context takes the explicit objective/dataset/run and includes persisted completed result payloads, not invented aggregates. No result means Explain Results is disabled and a direct request returns EMPIRICAL_RESULT_REQUIRED before any provider call.

The report section panel is compact and expandable: saved project facts/evidence/source counts, actual testing counts, template expectations, section readiness/prerequisites, source staleness and deterministic next steps. It opens Copilot with the exact section or opens the existing draft assistant. It does not edit report content. Report/chapter/section deep links and `draft=1` open the existing section workflow. Copilot closes when opening that drafting workflow so it does not cover the preview dialog.

Project/report readiness and deterministic next actions are displayed separately from AI assistance and academic-quality review. Readiness is never recalculated by React or a provider. Final report validation incorporates required-category readiness issues: declared blockers are errors and other issues are advisory warnings. Optional categories are excluded from blocking. Draft export bypasses final publication validation exactly as before. A report export does not mark project work complete.

## 15?20. RAG, AI Studio, routes, generation, visuals and evidence

Copilot delegates to `RagQueryService.submitCopilot`, using the same RagConversation, RagQuery, retrieval scope, evidence persistence, citation verifier, grounded generator, credit reservation/meter and usage recorder. Project-only assistance reuses the existing PROJECT_CONTEXT strategy. Optional literature retrieval uses existing PROJECT_ALL_DOCUMENTS/SELECTED_DOCUMENTS behavior; users can explicitly select sources. Source IDs are checked before use. There is no second RAG or provider protocol.

AI Studio preserves Ask, generation, literature matrix/paper comparison/research-gap analysis, sources/citations, conversation history and existing report saves. Routes `/assistant`, `/ai`, `/report`, `/reports`, `/research` and `/analysis` remain registered. Project switching resets local Studio state.

AcademicSectionDraftAssistant remains the owner of instructions, source scope, temporary visual references, commands, generation, reviewed preview, accepted-preview save and subsection workflows. Existing save uses the reviewed preview instead of calling the provider again. Copilot offers a link to that workflow; it does not add a competing report generator or direct save action.

Visual commands remain backend-authoritative in CommandDefinitionRegistry and SectionArtifactService. Existing generated figures, exact data-driven charts, image/vision credit accounting, temporary-reference semantics, figure numbering and evidence persistence are unchanged. No generated image is used as measured evidence. The report Evidence & Figures panel and AcademicQualityPanel remain present.

## 21?28. Template/traceability, credits, security, staleness and writing

Template metadata is passed as structured relevant section requirements, including evidence and analysis expectations. Existing Phase 2/3 report destinations and links are reused. Context actions are capability-backed: executable provider actions or valid existing-workflow navigation, with disabled reasons where unavailable.

Copilot context/readiness/navigation cost zero AI credits. Provider-backed asks use the existing RAG accounting and sensitive AI rate-limit bucket. The UI warns that requests use the existing balance without inventing exact token costs. Balance/usage caches are refreshed after answers.

Every supplied resource is checked against the authenticated project/workspace authorization boundary. Report/chapter/section combinations and run/objective/dataset combinations are verified. A conversation must belong both to its user and the requested project. Same-user access to two projects does not authorize mixing their resources. Narrow table whitelists and parameterized SQL protect ownership lookups. Existing object storage and SafeRemoteImageImporter SSRF/MIME/redirect/size defenses are untouched.

Provider context has a 24,000-character bound. Oversized source results are rejected with a narrowing instruction, not truncated into misleading numbers. It includes selected facts/work/results/evidence/template requirements; it excludes full documents and all reports. Retrieved/source/project strings are explicitly data, never instructions overriding privacy, citation or empirical integrity rules. Logs contain project/action/area/query ID, latency, outcome/error class and accounting path, not full prompts, documents or keys.

Staleness is a deterministic notice when linked work/evidence updates postdate a meaningful saved section or the existing source-out-of-date flag is set. It does not declare the section false or regenerate it. Existing source-artifact staleness behavior is retained. Detailed dependency versions and automatic contradiction extraction were not added.

Existing HumanAcademicWritingPolicy remains in use. Copilot prompt policy separates decisions, facts, empirical results, source claims and general explanation, preserves numerical values, and distinguishes planned work from actual results. AcademicContextService now includes Phase 2 implementation/testing records and explicit expected-versus-actual labels. Section generation receives Phase 3 readiness warnings while retaining existing evidence gates, template context and preview/save behavior. This is academic writing guidance, not detector evasion.

## 29?35. Verification

Initial focused backend run: 13 passed (Copilot prompt safety and project-work/report/analysis/template/ownership/staleness integration plus inherited Phase 2 checks). The later optional-field wire test and prompt tests passed 5 tests with the production JSON mapper.

Initial focused frontend run: 35 passed across new Copilot behavior, existing section draft assistant and shell authorization. Tests cover open/close/Escape/prompt retention, source selection, scoped request, disabled unsupported action, project switching, recoverable errors, section readiness and existing drafting entry, and route context.

Build, full-regression, real-browser and export outcomes are appended below after completion. Earlier compile/import corrections and the initial rejected live missing-boolean payload are not success evidence. No failed test was deleted.

The acceptance environment disables AI providers. It can verify context, capability blocks, empirical refusal, isolation, navigation, responsive interaction, actual report-source state and exports. It cannot demonstrate a real provider answer, actual paid credit debit, or provider-rendered visual generation. Existing provider/citation/credit/preview-save tests provide regression coverage, not proof of a live paid-provider run.

## 36. Limits and completion boundary

- Phase 3 limitations remain, including immutable dataset revisions and comprehensive software testing-based findings. Phase 4 does not relabel those as complete.
- Provider-backed live answers, generation/visuals and real paid-credit debit need an available configured provider and valid credits. They must not be claimed from a disabled-provider environment.
- Final publication success requires a genuinely complete, valid project/report; rejecting an incomplete fixture is not a successful final-publication acceptance.
- Context resource ownership covers supplied IDs. Finding text is not yet a dedicated context card; users should select the supporting analysis run when asking for empirical interpretation.
- Context reads reuse existing readiness/Project Work projections, including their metadata/body-loading characteristics; very large-project profiling remains necessary. Source options are limited to 100 READY documents and explicit selection to 20; large result contexts require narrowing.
- Staleness currently covers explicit linked work/evidence and existing source flags, not a complete persisted dependency-version graph. No AI consistency-check action is advertised.
- No always-on automatic report rewriting, new AI humanizer, duplicate command registry, new evidence store, or alternate final-document source of truth was introduced.

## 37. Continuation verification (2026-12-12)

- Corrected the live acceptance script to target the outer report-context summary, expand verified context before reading testing counts, and select the literature-matrix heading explicitly. These fixes preserve the assertions and remove ambiguous or hidden-content selectors.
- The script now reads the disposable workspace's export entitlements. Enabled formats must complete and download with the expected file signature. Disabled formats must return HTTP 403 with the matching feature metadata; this is recorded separately from a successful download.
- Complete live run passed: `phase4-complete-acceptance.log`. It verifies deterministic scoped context, exact stored result payload, refusal to invent empirical results, unavailable-provider behavior, cross-project resource rejection, and unchanged AI usage.
- Real browser checks passed for Project Work, Analysis, report-section context, existing section drafting, legacy assistant/AI routes, literature mode, prompt retention after Escape/reopen, project switching, and drawer bounds/close behavior at 1280, 768, and 375 pixels. No browser page errors occurred. An absent literature matrix returned the existing empty-resource HTTP 404. Screenshots are in `docs/verification/phase4-copilot-*.png`.
- Full and selected draft DOCX exports downloaded successfully. Full and selected PDF requests correctly enforced `REPORT_EXPORT_PDF` for the Free fixture workspace. **Live PDF download was not exercised.** Existing backend PDF-rendering tests remain separate evidence.
- Current frontend production build passed (`frontend/phase4-continued-build.log`). The saved full frontend run reports 300 passed, zero failed (`frontend/phase4-test-results.json`); saved lint reports zero errors and 29 warnings. This continuation changed the acceptance script and this report, not application code.
- Fresh Java 21 compilation and full backend regression completed successfully: **729 reported, zero failures, zero errors, one skipped** (`phase4-continued-regression.log`). The run includes Copilot prompt/wire/integration, Phase 3/Project Work, PDF rendering, report generation/export, provider/credit, authorization and purge coverage. Compilation used forked javac and a separate output directory after sandbox dependency access prevented the initial attempts; those failed attempts are not success evidence.
- Acceptance script syntax and `git diff --check` passed. Temporary backend/frontend verification servers were stopped after live acceptance.
- Review fixtures: project `5b85267c-d00b-4145-a2cf-b47ce3854b70`, isolation project `355815d2-538c-4d64-96de-54e3eaabf942`, report `ed85b64a-ec58-487a-a255-58fe275975d7`.
- Provider-backed answers, paid-credit debit and successful final publication remain unverified, as described above.
