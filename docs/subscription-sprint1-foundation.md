# Subscription Sprint 1: foundation

## Scope and pre-flight

The existing subscription, pricing, entitlement, complimentary-access, Paystack and AI wallet/bucket/ledger systems are extended in place. No replacement subscription or credit system is introduced. Internal codes and canonical plan IDs remain unchanged.

Java and javac are Temurin 21.0.12.1. Maven initially used JAVA_HOME pointing to Java 17 and an inaccessible C:\.m2 repository. Verification explicitly selects Java 21 and C:\Users\Admin\.m2\repository. Pre-change compile passed. The referencedEntries compilation defect was not present; the existing report compiler was left alone.

The working tree already contained extensive unrelated changes. They are preserved.

## Architecture inspected

SubscriptionPlan, SubscriptionPlanPrice, PlanEntitlement, WorkspaceSubscription/history, EntitlementService, FreeSubscriptionProvisioningService, QuotaService, UsageAggregationService, usage metrics, BillingController and existing complimentary grants; public pricing; AdminSubscriptionPlanController and AdminPlansPage; Document/DocumentVersion, AcademicFileRole, document upload/version/archive/restore; ResearchProjectService/status/repository; StorageObjectEntity/repository/metadata lifecycle; persistent document, export, evidence, generated figure, section artifact, conversation attachment, template guideline, profile and temporary visual storage entry points. Existing AI credit allowance identifiers, migrations V20/V26/V28/V32/V38/V45/V54/V55/V61/V77 and current highest V90 were reviewed.

## Migration

V91__subscription_capacity_foundation.sql updates existing canonical rows by code and upserts entitlements/prices by their existing unique keys. Historical migrations are untouched. No workspace, subscription, history, payment, grant, wallet, purchased bucket, project, document or evidence is deleted or recreated.

| Code | Public name | Monthly GHS | Annual GHS | Projects | Active sources | Storage (binary GB) | Included credits/month | Collaborators/project |
|---|---|---:|---:|---:|---|---:|---:|---:|
| FREE | Basic | 0 (NONE) | — | 1 | 5 | 2 | 50 | 1 |
| STUDENT | Student Companion | 50 | 500 | 5 | 20 | 10 | 650 | 3 |
| PRO | Platinum Researcher | 150 | 1500 | 25 | Unlimited within storage | 50 | 2500 | 10 |
| INSTITUTION | Institution | Custom/private | Custom/private | Administrator controlled | Administrator controlled | Administrator controlled | Administrator controlled | Administrator controlled |

Monthly and annual price rows refer to the same plan ID and consequently the same entitlements. Institution is non-public; custom configuration is preserved.

DOCX and semantic search are enabled for the three public plans. PDF and Advanced Statistics are disabled for Basic and enabled for Student/Platinum. Priority Support is enabled for Platinum. Provider AI remains subject to the existing credit wallet/meter; no unlimited credit entitlement is created. Top-ups, purchased buckets, ledger entries and reservations are unchanged. Deterministic operations receive no new credit charges.

## Quota semantics

PlanFeature.quotaScope() explicitly classifies CAPACITY, SUBSCRIPTION_PERIOD and CAPABILITY independently of LimitUnit. Storage, DOCUMENT_COUNT, PROJECT_CREATION and collaborators are capacities. Included AI credits and intentionally metered request/token/export/similarity usage are period allowances. Feature gates are capabilities.

PROJECT_CREATION is deliberately retained as the single backward-compatible project-capacity feature. There is no competing ACTIVE_PROJECTS quota. DRAFT, ACTIVE, ON_HOLD and COMPLETED projects occupy slots; ARCHIVED and TRASHED projects do not. Creation, restoration and direct reactivation of archived/trashed projects check capacity. Merely changing an already counted project's working status does not consume another slot.

DOCUMENT_COUNT counts logical Document entities with RESEARCH_SOURCE role and status other than ARCHIVED, scoped to their project workspace. Versions, guidelines, report exports and other roles do not add source slots. Archiving a source frees its slot; restoring it checks capacity. Archiving a project alone does not silently archive its source entities; source status remains authoritative.

New source upload checks source capacity plus storage. Version upload checks storage only. Workspace row locks serialize capacity increases until the surrounding mutation transaction ends. Limits are database/admin-driven, including null for unlimited sources. Existing over-capacity data remains intact; additional growth is blocked.

Capacity aggregation reads current persisted state and never reads the period ledger. Enforcement passes no period dates for capacity calculations. Capacity errors expose feature, used, limit, remaining, requestedQuantity and scope through the established validationErrors/metadata contract, with no resetAt. Period errors include resetAt when available. Usage summaries now also expose sources.

## Storage accounting

storage_objects is the primary accounting authority for new persistent workspace-owned objects. PENDING reservations, AVAILABLE objects and TRASHED retained objects count; FAILED and DELETED objects do not. Temporary visual references under the dedicated /temporary-visuals/ namespace are excluded, including expired references awaiting cleanup. Objects without workspace ownership (for example personal profile images) are outside workspace storage.

Legacy DocumentVersion and report-export bytes without a storage-object link are added as a compatibility fallback. Linked rows and legacy rows with an existing storage-object key are excluded from that fallback, avoiding counting their bytes twice. Retained versions and archived sources continue consuming bytes. Evidence, images, persistent generated figures/assets, workspace conversation attachments, workspace template uploads and exports use the shared createPending quota check before binary storage. markAvailable also checks any growth beyond reserved bytes. Database metadata, embeddings, scratch/conversion files and token counts are not included. 1 GB = 1024^3 bytes.

No enforcement operation deletes customer data. Existing explicit user deletion/purge behavior is unchanged.

## Public pricing and admin

Public pricing lists active public plans, reads their actual entitlements and active price rows, and uses plan.featured. The old hardcoded plan-code marketing fallback was removed. Source count, included AI credits, storage, project capacity, PDF/DOCX, Advanced Statistics and Priority Support summaries derive from entitlement rows.

The existing Admin Plans feature list now uses real backend feature IDs and units, with labels Active Projects, Active Research Sources, Persistent Storage, Collaborators per Project and Included AI Credits per Month. Existing admin mutation cache eviction for workspace entitlements and public pricing is retained; monthly AI credits also receive the correct default CREDITS unit.

Default subscription processing and AI surcharges are zero, so the authoritative configured price is also the default checkout total (50/500 and 150/1500 GHS). Explicit custom fee configuration remains supported by the existing calculator; payment intents and verification are preserved.

New workspaces still receive FREE through FreeSubscriptionProvisioningService; their public name is Basic. Paystack test defaults and payment-intent architecture are unchanged.

## Verification

See final verification results below. New QuotaFoundationTest covers capacity boundaries, no reset date, period changes, binary storage exact boundaries and unlimited sources. SubscriptionFoundationIntegrationTests covers canonical pricing/names, interval ownership, automatic FREE provisioning, all plan capacity values, source/project boundaries, archive capacity release, workspace isolation, retained storage/temporary exclusions and real source upload/version/archive behavior. ops/verify-subscription-sprint1.mjs runs HTTP acceptance using disposable workspaces and TESTER_ACCESS grants, with an isolated test-only administrator role fixture. It creates no successful financial transactions.

## Remaining Sprint 2 work

No new cancellation, renewal, proration, upgrade/downgrade scheduling, grace-period, expiry/fallback or recurring authorization lifecycle is implemented. Existing lifecycle behavior is preserved. Promotions/credit-bucket lifecycle and dashboard/revenue UX remain for later sprints.

## Sprint 1 file manifest

Production files changed:

- `src/main/resources/db/migration/V91__subscription_capacity_foundation.sql`
- `src/main/java/com/researchassistant/subscription/{PlanFeature,QuotaScope,ComplimentaryAccessGrantRepository}.java`
- `src/main/java/com/researchassistant/subscription/controller/AdminSubscriptionPlanController.java`
- `src/main/java/com/researchassistant/usage/{QuotaService,QuotaExceededException,UsageAggregationService,WorkspaceUsageSummary}.java`
- `src/main/java/com/researchassistant/common/error/GlobalExceptionHandler.java`
- `src/main/java/com/researchassistant/common/storage/{StorageObjectMetadataService,StorageObjectRepository}.java`
- `src/main/java/com/researchassistant/document/repository/{DocumentRepository,DocumentVersionRepository}.java`
- `src/main/java/com/researchassistant/document/service/DocumentService.java`
- `src/main/java/com/researchassistant/project/repository/ResearchProjectRepository.java`
- `src/main/java/com/researchassistant/project/service/ResearchProjectService.java`
- `src/main/java/com/researchassistant/analysis/repository/ReportExportJobRepository.java`
- `src/main/java/com/researchassistant/billing/BillingPricingProperties.java`
- `src/main/java/com/researchassistant/publicsite/service/PublicPricingService.java`
- `frontend/src/pages/admin/AdminPlansPage.tsx`

Verification files added/updated:

- `src/test/java/com/researchassistant/usage/QuotaFoundationTest.java`
- `src/test/java/com/researchassistant/subscription/{SubscriptionFoundationIntegrationTests,SubscriptionTestAccess}.java`
- Existing billing calculator/upgrade tests and workspace quota test were updated for the new prices and Basic capacity.
- Existing multi-project/collaboration fixtures in academic, nested generation, statistical revision, document/project controllers, evidence, purge, typed project brief, project-work, reference lifecycle/metadata and template replacement tests receive explicit complimentary access. Their original behavioral assertions remain in place.
- `ops/verify-subscription-sprint1.mjs`
- `frontend/src/features/workspaces/AcademicWorkspaceArchitecture.test.tsx`, `frontend/src/pages/{DashboardPages,BillingPage}.test.tsx`, `frontend/src/test/setup.ts`, `frontend/vite.config.ts`: remove artificial typing delays and allow async rendering more time under build contention; assertions remain unchanged.
- This document.

Active complimentary grants now fetch their plan in the repository query. This avoids detached-plan lazy-loading failures in the billing subscription response with OSIV disabled; it does not change access-grant lifecycle semantics.

## Continuation verification (December 13, 2026)

Live HTTP acceptance passed for Basic, Student Companion and Platinum Researcher against the disposable subscription_sprint1 schema on loopback port 8191. It checked plan names, project/source/storage/credit limits, PDF and statistics capabilities, project capacity rejection and archive release, source capacity rejection, retained versions, source archive/replacement, administrator entitlement changes and over-capacity preservation. Platinum accepted 26 sources with no source-count ceiling. Complimentary subscription responses loaded successfully with OSIV disabled. Only synthetic accounts and TESTER_ACCESS grants were used; no payments were created. Machine-readable results are saved in [subscription-sprint1-acceptance.json](verification/subscription-sprint1-acceptance.json).

Existing verification logs establish successful Java 21 compilation, frontend typecheck, frontend build and lint with zero errors and 29 warnings. Earlier incomplete or failed regression logs are not represented as passes. Full backend and frontend regression results are recorded separately below when completed.

The backend regression environment is the existing disposable PostgreSQL cluster on 127.0.0.1:5546, database research_subscription_sprint1, role phase6. The default research_assistant_test database is absent. A run using that default failed during context initialization and was stopped; it provides no application regression result. The disposable cluster was recovered and restarted before repeating the suite. The first sandboxed compilation also failed reading a cached Maven dependency; the host run uses the existing Maven repository and Java 21 without a source workaround.

Frontend full regression: PASS, 55 files / 301 tests, using npm test -- --run --pool=threads --maxWorkers=1 (556 seconds). Log: .subscription-resumed-host-frontend.log. The jsdom navigation diagnostic did not fail a test. Live acceptance log: .subscription-resumed-host-acceptance.log. The acceptance backend was stopped after verification.

The earlier full backend run completed 790 tests with 11 failures, all in document/project controller fixtures that lacked paid access for collaboration or multiple projects. Those fixtures now explicitly flush their workspaces before creating complimentary access grants; their original authorization assertions are unchanged. A focused rerun passed all 29 tests in the two affected classes (`.subscription-resumed-fixture-regression.log`).

On the next continuation, `AnalysisWorkflowService.java` contained only a blank line, preventing compilation. It was restored from the preserved Phase 6 release snapshot and its SHA-256 verified against `.local-builds/phase6-release-manifest.json` (`accdae433827bbf86bb149ed19a7b8851948ddc18b166b8deb0605007e46e4fb`). This retains the existing report integrity, read-only structure, analysis locking and result-origin changes. The failed compilation log is `.subscription-continuation-full-backend.log`; it is not a regression pass.
Final backend full regression: PASS, 790 tests total / 786 passed / 4 conditionally skipped / 0 failures / 0 errors, across 122 test classes. Java 21 compilation and the full Maven test lifecycle completed successfully in 10:44 on December 13, 2026. Log: `.subscription-continuation-restored-backend.log`. Both previously failing controller classes pass in this full run. The four skips are marketplace cases requiring unavailable local uploaded sources/reports, not passes. Machine-readable totals and individual skip reasons: [subscription-sprint1-regression.json](verification/subscription-sprint1-regression.json).

Sprint 1 verification is complete: backend regression, the existing 301-test frontend regression and the recorded three-plan HTTP acceptance pass. This does not certify remote CI or production deployment, and no Sprint 2 lifecycle work is included.