# Live section draft assistant repair

## Root causes and live flow

The report page (`OperationsPages.tsx`) opens the existing `AcademicSectionDraftAssistant`. That component rendered `TemporaryGenerationInstructions` without its `sectionPurpose` prop. Consequently, the instruction component always used its missing-purpose fallback, including the misleading “Section Drafting” placeholder. The capabilities response already carried a semantic purpose, but neither that purpose nor the existing backend guidance endpoint was wired into the field.

The command failure had a separate cause: `AcademicCommandRegistry.ts` advertised 13 commands, and `CommandDefinitionRegistry.java` described the same commands, but `GenerationInstructions.parse` ignored both and accepted only IMAGE, TABLE and CHART. Adding a registry previously had not connected it to execution.

The repaired path is selected report section → resolved semantic purpose → authorized generation capabilities (including guidance and command definitions) → existing modal → placeholder and insertion controls → existing generation DTO/controller → registry-driven parser → source-grounded citation generation or application artifact executor. No alternate modal or generation endpoint was introduced.

## Semantics and helper behavior

1. Explicit non-CUSTOM semantics, including template semantics copied into the report section, take precedence.
2. Known canonical section type is next. This schema has no separate live template-role property to consult after instantiation.
3. Unclassified nested sections inherit a known parent purpose, with cycle protection.
4. Existing normalized-heading inference supplies the fallback; CUSTOM remains available for unknown sections.
5. Backend guidance refines the existing coarse SYSTEM_REQUIREMENTS purpose into functional or non-functional helper text. It also supports justification and project schedules without adding database enum values. Heading refinement cannot override an unrelated explicit purpose.

Capabilities now include the existing backend guidance DTO, including proposal-aware guidance and context-specific suggestions. The modal passes those values directly to the instruction field. The helper is a placeholder, never React instruction state, a request value, or Project Brief data. Changing target IDs remounts request-local state and fetches the new target's capabilities. Recoverable errors do not remount the component or clear instructions, source scope, selected sources, or replacement confirmation.

## Canonical command contract and execution

`CommandDefinitionRegistry` is the sole production command definition. The frontend registry file now contains only capability types, filtering and deterministic input validation; it contains no advertised command list. Definitions include canonical spelling, aliases, label, description, artifact type, executor type, argument/data policy, ordering, primary grouping, availability and execution support.

| Command | Execution path |
| --- | --- |
| /image | Existing local conceptual illustration renderer |
| /table | Existing structured project-fact/reviewed-evidence table builder |
| /chart | Existing numeric-data/dataset/analysis chart renderer |
| /diagram | Local project-concept diagram renderer, returning PNG figure nodes |
| /flowchart | Supplied ordered steps or grounded project activities rendered as a process figure |
| /cite | Scoped scholarly retrieval, evidence-bound answer citations, and citation-result validation |
| /figure | Captioned conceptual diagram executor |
| /matrix | Structured project-detail or reviewed-evidence table executor |

UML, ERD, timeline, equation and code are not advertised because this application has no corresponding command executor. Existing diagrams-disabled configuration removes image/diagram/flowchart capabilities, including the figure alias. A renderer may still report a specific context/data failure; capability support does not invent missing project facts or bypass model availability.

The parser accepts case-insensitive commands and aliases, trims command-boundary whitespace, and preserves argument case/content. Bare diagram/flowchart/table commands use grounded project context. Bare chart requests are rejected before AI invocation and explained locally in the UI. Unknown commands return `UNKNOWN_GENERATION_COMMAND` with command, supported commands and a suggested command in the existing structured `validationErrors` map. The UI offers readable error text with expandable diagnostic code/request ID.

Clicking a command inserts its token at the textarea selection. It does not run generation. Slash commands occupy their own lines so the existing parser can distinguish them from ordinary prose. Suggestions append concise contextual instructions and disable duplicate selections. Neither menu triggers an AI call.

## Layout and accessibility

The existing modal has an 800px maximum width, a compact target/document/policy summary, collapsible generation-basis details, instruction field, wrapping command toolbar, replacement confirmation and a fixed action footer. The existing scrolling modal body and fixed header remain in use. Narrow widths wrap controls and action buttons naturally.

More Commands and Suggestions use the installed Radix Dropdown Menu implementation with a portal, viewport collision handling, focus navigation, arrow keys, Enter/Space, Escape dismissal and visible focus. Each popup uses theme surface/text/border tokens and its own `max-height: min(360px, 55vh, available-height)`, `overflow-y: auto` and `overscroll-behavior: contain`. Opening either menu does not add modal layout height. Escape dismisses the menu without dismissing the assistant. Quick Insert uses one wrapping flex row; /cite has no forced line break.

## Focused verification

As requested, the full project test suites were not rerun for this change.

- Java 21 clean compile: passed (`draft-assistant-clean-compile.log`).
- Focused backend run: 21 tests passed, zero failures/errors (`draft-assistant-backend-verified.log`): command/policy tests, guidance/normalization/contract tests, the new every-command execution integration test, and existing nested-generation tests.
- A final explicit-purpose precedence assertion is validated separately in `draft-assistant-precedence-verified.log`.
- The final explicit-purpose precedence run passed all 11 command/policy/guidance unit tests. The earlier affected nested-generation and every-command integration results remain applicable; no unrelated backend source changed afterward.
- Final focused frontend run: all 38 tests in three files passed (`draft-assistant-frontend-final-tests.log`), including known semantic helper wiring, helper-only requests, target changes, supported/unsupported commands, cursor insertion, chart/unknown-command prevalidation, dropdown keyboard interaction, duplicate suggestions, loading and recoverable errors. The run also includes the existing rich editor tests and a new lazy structured-preview reopen test in React StrictMode.
- Frontend typecheck and production build passed. Lint of changed frontend files reports zero errors and seven existing Fast Refresh export warnings in the rich editor. The build retains its existing chunk-size warning.
- The contract integration test takes every command returned by the actual capabilities service, parses it, and runs it through generation and the real artifact router. Diagrams/flowcharts must return PNG figure nodes. Citation execution without reviewed sources returns the specific `CITATION_SOURCE_REQUIRED` outcome, rather than a generic execution failure or invented citation.

## Live acceptance and limits

The initial complete browser run used an updated backend on port 8098 and the actual frontend on localhost:5175, an existing allowed CORS origin. Final acceptance was repeated on the default IntelliJ backend (`http://localhost:8096`) and the actual frontend (`http://localhost:5173`), with results in `draft-assistant-default-final.log`. The original frontend process had stopped responding and was restarted on 5173; the IntelliJ backend had already reloaded the compiled capability changes. The normal authenticated API creates disposable project/report/section data; the browser opens the real report page and the existing modal. No network API responses or AI results are mocked in this browser run. The script purges its disposable project in a finally block.

Observed live results:

- Background, Problem Statement, Literature Review, Functional Requirements and Non-Functional Requirements each displayed their backend-resolved helper, with an empty instruction value.
- Clicking /diagram inserted the token. Generate Preview returned HTTP 200, a DIAGRAM outcome with status READY and PNG figure data in the structured document. No UNKNOWN_GENERATION_COMMAND error occurred.
- Both dropdowns stayed within the viewport and left modal height unchanged at 1280, 768, 390 and 320 pixels. Computed styles confirmed independent overflow and overscroll containment. Escape dismissed each menu while retaining the modal; actions remained reachable and no modal horizontal overflow was found.
- Dark-theme menu surface color matched the modal. Suggestion selection inserted an instruction. Screenshots supplement these DOM, API and interaction assertions.
- The live run exposed an additional structured-preview defect: the lazy rich editor accessed `editor.view.dom` before Tiptap had mounted its view. Pagination now checks lifecycle state and reschedules on mount/create; keyboard listeners attach only to a mounted editor and are unnecessary for read-only previews. The fixed default-app run completed, and the focused editor tests retain Ctrl+S behavior.

The temporary acceptance backend diagnosed an absent OpenAI key. The successful local diagram preview does not establish successful external AI prose generation: these conceptual visuals use the existing local renderer and the acceptance project has no indexed scholarly evidence. Literature helper behavior was tested without claiming successful source-grounded generation from an empty library. Conceptual diagrams are not photorealistic images or inferred empirical evidence. No user project was changed by acceptance; disposable project data was purged. Temporary registered acceptance accounts remain ordinary local test accounts.

`ops/verify-draft-assistant.mjs` holds the repeatable acceptance checks. Set `PLAYWRIGHT_MODULE` to an installed Playwright module if it is not otherwise resolvable, and `DRAFT_API_BASE`/`DRAFT_UI_BASE` to the application endpoints. Tokens/passwords are transient and are not printed or saved by the script.
