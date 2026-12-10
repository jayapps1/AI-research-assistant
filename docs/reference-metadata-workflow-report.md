# Reference metadata workflow

## Audit and resulting behavior

ProjectReference is a project-owned association to a potentially shared ReferenceEntry. ReferenceEntry and its structured authors remain the canonical bibliographic record. PDF versions, pages, chunks and vectors supply evidence independently. The audit found weak non-null completeness checks and a separate frontend formatter; incomplete metadata was not a valid reason to delete the PDF.

Research usability now derives from the actual project-scoped source and readable chunks. Citation readiness derives independently from bibliographic plausibility and field provenance. A readable source can be READY_FOR_RESEARCH with INVALID, INCOMPLETE or NEEDS_REVIEW citation metadata. Metadata assessment never archives or deletes its evidence, and never changes explicit research/citation scope restrictions.

Validation checks missing/placeholder values, filenames/markup/URLs in titles and authors, heading-like authors, suspicious tokenization, numbered chapter titles, implausible years, body-text publication fields, DOI/URL syntax and malformed page ranges. COMPLETE/PARTIAL remain accepted legacy database values, but do not establish readiness. Imports alone become RESOLVED when plausible and confirmed; only independently matching authoritative provider metadata can become VERIFIED. Plausible manually confirmed metadata becomes RESOLVED. Conservative checks flag uncertainty without inventing replacements.

## Enriching an existing reference

The reference editor offers DOI, RIS, BibTeX, EndNote XML/tagged text, source URL, PDF re-scan and manual editing. Citation files can be uploaded or pasted after the PDF has been uploaded. Metadata-only references remain supported.

The project-authorized preview endpoint compares current and proposed fields. Apply Selected, Apply All Available and Keep Current are explicit actions. Stronger/user-confirmed fields are protected unless replacement is explicitly selected; DOI identity changes require additional confirmation. Equal imported values can confirm provenance. Empty imported fields do not erase existing values. A project/user-bound, expiring preview and fingerprint reject stale or replayed applications.

An enrichment keeps the same ProjectReference ID and never creates a PDF/RIS/DOI reference trio. Shared ReferenceEntry edits use the existing copy-on-write boundary, preserving other projects. Citation usages and aliases remain connected to the project association. Rendering, validation and bibliography resolve its current canonical metadata first. Merge fills retain donor field provenance rather than treating a merge as verification.

New migration V69 adds metadata statuses, field provenance and review proposals. Earlier migrations are unchanged. Review proposals participate in project purge; provenance belongs to its canonical reference and is removed only with that unshared canonical record.

Metadata-only changes update bibliographic values and linked document metadata, invalidate reference/report/source caches and record the existing reference-update security event. They do not change PDF bytes, versions, pages, chunks or embeddings, and consume no generation credits.

## Citation and report behavior

Reference cards, source cards and the citation picker distinguish research readiness from citation status. Reference previews and the picker use the backend canonical renderer across APA, Harvard, IEEE and other existing styles. Unready references retain structured bindings but do not emit malformed author/year or numeric citation labels.

The existing finalization/final-export validation policy now checks every cited reference through that renderer. Drafting remains available. Review messages and the Review References action stay in application UI rather than academic paragraphs.

Working documents refresh structured citation labels and generated bibliography blocks at render time without overwriting saved prose or version history. Approved/final snapshots remain immutable. Legacy snapshots without generated-bibliography markers need a fresh working compilation/revision to refresh their old bibliography safely.

## Operational limits

DOI resolution honors the existing `research-assistant.metadata.external.enabled` setting, which defaults to false locally. Resolver success and DOI identity matching are tested with a controlled provider; live external DOI resolution was not enabled for this task. A publisher/source URL is stored for review rather than fetched from an arbitrary host. Importing a file does not prove that it describes the attached PDF: the comparison and identity review remain the researcher's responsibility.

The local backend also reports that OPENAI_API_KEY is absent. Live AI generation remains unavailable until that existing configuration is supplied; metadata review/import and correction do not require an AI call.

Heuristic plausibility checks cannot authenticate every bibliographic fact. No corrected values for the agricultural examples are hardcoded into renderers, and existing project records are not silently rewritten.

## Verification

Backend clean compilation passes. The complete backend suite reports BUILD SUCCESS: 517 tests, zero failures/errors and one existing fixture-dependent skip (the local Farmer-to-Buyer final report is absent). New tests cover metadata plausibility, DOI matching, re-scan protection, RIS/BibTeX/EndNote enrichment, stale previews, field precedence, shared references, preserved citation usages, bibliography refresh and finalization warnings. Flyway validates all 69 migrations against the configured local PostgreSQL development database. Frontend typecheck and production build pass; 211 tests in 38 files pass. The final route/review regression run also passes 26 tests in four files. Lint has zero errors and 20 existing warnings. Backend compilation emits existing Redis deprecation warnings; frontend build emits a non-blocking bundle-size warning. A local browser check of the actual metadata editor passes at 1100, 390 and 320 pixels with no horizontal overflow.

The generated frontend dist directory initially failed cleanup with EPERM. Only that verified generated directory was removed; the rebuild passed. Backend clean compile passes and V64/V65/V69 plus the ownership resource match their source copies. Normal local startup subsequently validates all 69 migrations, reports schema version 69, and serves health status UP at http://localhost:8096/actuator/health. No application source or migration was changed to bypass output permissions. No push was performed.
