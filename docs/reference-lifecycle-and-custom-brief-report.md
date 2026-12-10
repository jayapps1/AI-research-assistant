# Reference lifecycle and custom Project Brief engineering report

## Ownership audit

`ProjectReference` is a **project-owned association** to a **shared `ReferenceEntry`**. Bibliography metadata lives in `reference_entries`; ordered authors and identifiers are children of that shared record. The same canonical record can legitimately be linked to two projects. Manual imports can also create distinct canonical records for the same paper.

| Artifact | Actual ownership / binding |
| --- | --- |
| Project library, usage flags, citation key | `project_references.project_id` |
| Bibliography metadata | Shared `reference_entries`; authors and identifiers reference it |
| Uploaded PDF/evidence source | Project-owned document → versions → pages/chunks → embeddings |
| Document/reference association | `reference_source_links.document_id`; canonical `reference_id` |
| Citation usage / claim trace | `research_report_citations.section_id` → chapter → report → project; reference, project-reference, document/version/chunk and claim snapshot |
| Conversational source selection | `conversation_sources.conversation_id` → project conversation; optional project-reference link |
| RAG evidence | Project conversation → queries → evidence/answers → answer citations |
| Literature matrix | Project-owned matrix and document evidence |
| RIS/BibTeX/import review | Project import job → import items; optional duplicate canonical reference pointer |
| Storage | Project/resource storage metadata; shared objects/keys protected by live reference checks |
| Final documents | Project-owned immutable content/reference snapshots |
| Merge aliases (new) | Project + old identifier → surviving project-reference association |

The existing project library list was already filtered by `projectId`; it did not use a global `findAll()` list. However, get/update/format fallback resolution scanned global project links and chose the first canonical-ID match. The active-project provider also accepted trashed projects, and reference-page mutation/edit state survived project changes. The purge deliberately kept canonical records, including unused ones. These are distinct lifecycle and state defects; retained data during Trash is intentional. No historical request/database snapshot was supplied that proves which combination caused the originally observed screen.

The original Check Duplicates click sent `{referenceIds:[...]}`, while the controller expected DOI/title/year/first-author fields. Consequently that click provided no matching criteria and returned empty findings. The previous matcher supported DOI and title/year candidates; there was no merge endpoint or useful grouped-result UI.

## Reference changes

1. Reference actions use `projectReferenceId`. Legacy canonical IDs resolve only when one authorized, non-trashed association is unambiguous; ambiguous writes fail closed. Shared metadata corrections use a project-local copy.
2. Reference access and RAG scope reject trashed projects. Lexical/vector queries retain project predicates and now exclude trashed ownership and inactive/excluded sources. Selected-document validation remains strict.
3. Project-wide counts are fetched independently of the visible search/page. The reference page remounts on project change, clearing old edit, preview and duplicate state. Trash/purge clears active-project storage and project reference/evidence/source/report caches. Reference edits/merge/removal also invalidate the editor's separate citation-picker and draft/gap-source queries. Restore makes the original associations usable again.
4. Purge uses the existing transactional `ProjectPurgeService` and audited FK graph. It collects candidate canonicals from this project's links, document associations, citation usages and merge aliases, removes the project graph, then deletes only candidates without surviving incoming references or historical document snapshots. It never scans and deletes all orphan canonicals globally.
5. Purge audit metadata now records reference/citation/evidence/document/RAG/report and scheduled-storage counts, plus per-table counts. Existing independent security audit snapshots survive. An unexpected dependency rolls back the database transaction. Binary cleanup remains durable, idempotent and after commit, with shared-key checks.
6. The new project-local duplicate scan returns groups: EXACT normalized DOI, HIGH_CONFIDENCE metadata, or POSSIBLE metadata. Conflicting DOIs are not merged. Title alone is insufficient; year/author/container corroboration is required. DOI URL prefixes, bare doi.org, case and whitespace normalize consistently.
7. The UI reports “No duplicates found” or group counts, confidence and records. Merge requires review, survivor selection and explicit irreversible confirmation. It keeps chosen metadata, fills missing fields, preserves source documents, repoints project citation/source/import/conversation bindings and retains exclusions. Metadata is never promoted merely by merging.
8. Project-scoped aliases preserve old citation tokens after merge and resolve to one survivor in compilation/export. New compilation produces one bibliography entry. Historical final-document snapshots remain historical records.
9. Individual removal displays citation/evidence binding counts. In-use references cannot be archived; unused references can be explicitly archived from the active library. This is separate from project purge.

Important files: `ReferenceLibraryService`, `ProjectReferenceLifecycleService`, `ReferenceCanonicalCleanupService`, `ReferenceDuplicateDetectionService`, `ReferenceController`, `ProjectPurgeService`, `ProjectPurgeGraph`, retrieval scope/repository, report compiler/export/workflow alias resolution, `ActiveProjectProvider`, `projectClientState`, `ReferenceDuplicateReview`, `ReferenceArchiveButton`, and `OperationsPages`.

## User-defined Project Brief fields

The existing optional brief and shared Create Workspace / Project Settings editor are retained. Existing ordered `project_brief_items` storage is extended; there is no concatenated brief blob or column per user field. Recommended fields remain alongside arbitrary custom fields.

Custom fields have a stable key independent of label, a label, type, optional category, status, ordered values and optional choices. Multiple values/options are normalized project-owned rows under the same key. Display order persists through the existing ordered collection. Existing fields are migrated to TEXT/PLANNED with stable keys.

Supported types: TEXT (default), LONG_TEXT, NUMBER, DATE, BOOLEAN, SINGLE_SELECT and its choices, MULTI_VALUE, URL. Supported statuses: IDEA, PLANNED, PREFERRED, CONFIRMED, IMPLEMENTED, TESTED, VERIFIED. Arbitrary field names work for every academic project subtype. Names/keys are validated, values trimmed and ordered, duplicates removed, and typed values validated. Empty named draft fields persist but their empty values never enter generation.

Create Workspace and Settings use the same editor: add/edit/delete/reorder, add/remove values, choose category/status/type and review a derived context summary. `customFields` is accepted as a request alias for the existing `customDetails` contract. Stable keys survive rename and reorder. Settings form state is keyed to project ID.

The canonical generation engine uses a derived semantic summary at every hierarchy depth. Technology/tool/material/evaluation fields are excluded from unrelated problem/background/gap context. The summary includes arbitrary relevant details, labels and statuses, omits empty fields and identifies them as project decisions rather than scholarly or verified completion evidence. They cannot override template authority, source scope or proposal policy. Temporary instructions do not change persistent fields.

Equivalent contradictory details (for example canonical location Ghana and custom Location Kenya) are flagged in UI/response summary. Drafts can be saved, but generation requires conflict review; neither value silently overrides the other.

New migrations only: **V67** typed custom fields; **V68** project reference aliases. V64/V65/V66 were not edited.

## Verification

| Check | Result |
| --- | --- |
| Clean Java 21 compile | PASS; generated target removed/recreated; no access-denied or Java compilation errors |
| Resource verification | V64, V65, purge ownership properties, V67/V68 output hashes equal source hashes |
| Focused backend run | 40 tests passed before the final regression additions |
| Full backend run | PASS: 497 run, 496 passed, 0 failures/errors, 1 existing fixture-dependent skip. An obsolete DTO-string assertion was updated to verify the actual expected-output value |
| Flyway | 68 migrations validated; V67/V68 applied successfully to configured localhost development database |
| Normal application startup | PASS; schema v68 up to date, backend running on localhost:8096, PID 38348; health endpoint HTTP 200 / UP |
| Frontend typecheck | PASS |
| Frontend lint | PASS; 0 errors, 21 pre-existing warnings |
| Frontend tests | PASS; 194 tests / 35 files |
| Frontend build | PASS |

Skipped test: `MarketplaceAcceptanceIntegrationTests.currentMarketplaceCanonicalBreaksReachFinalSnapshotWordAndPhysicalPdfPages` requires the pre-existing Farmer-to-Buyer final-document fixture. It is not represented as a successful live acceptance run.

Warnings are separate from errors: existing Redis serializer/deprecated API notices, test-agent/unchecked-operation notices, lint warnings and a jsdom navigation diagnostic. None was treated as a reason to disable checks.

The committed purge fixture contains four uploaded documents, versions/chunks/embeddings, RAG evidence, a report/citation graph, nine project reference associations, objectives, tasks/activity, membership and storage. It verifies invalid confirmation rejection, project-exclusive cleanup, preservation of another project's shared canonical/storage, durable audit, zero-reference fresh project and idempotent cleanup. A separate unexpected-FK test verifies rollback.

Reference integration tests cover A=9/B=3 isolation, Trash retaining nine associations, Restore restoring access, project-local duplicates, shared metadata edits/merge, citation/evidence repointing, bibliography deduplication, source restrictions and fresh projects. Typed brief tests cover all six academic project subtypes, arbitrary names, JSON/HTTP mapper compatibility, stable keys, rename/delete/reorder/status/category, typed validation, empty drafts and conflicts. Nested generation tests verify populated custom context at root/child/grandchild/deeper levels and reject conflicting values before provider calls.

Limitations: historical final-document snapshots are not rewritten by a merge. Old unattached canonical records whose project provenance has already been lost are not mass-deleted. Duplicate matching is deliberately conservative and project-local; uncertain groups require researcher review. Conflict checks use known equivalent labels, not general semantic inference over arbitrary prose. These changes do not claim to repair malformed author metadata. Browser behavior is covered by component tests; no live paid AI-provider acceptance run is included.

No GitHub push was performed. The earlier dirty implementation was preserved. The only stopped processes were this backend (PID 20024) and its project-associated IntelliJ compiler (PID 42800); unrelated Java tools were left running. Only generated `target` output was removed, and `Test-Path` returned False before the clean rebuild. No global ACL/security-product changes were made.
