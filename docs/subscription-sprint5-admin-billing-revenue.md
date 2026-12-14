# Subscription Sprint 5 — Admin Billing & Revenue

Implemented in the existing application. Sprint 1–4 work is preserved. This sprint adds reporting projections and audited support operations over the existing subscription, payment, promotion, quota and AI-credit services; it does not store a second billing system.

## Pre-flight

- Inspected `git status`, `git diff` and the last 15 commits before changes. The working tree already contained legitimate subscription and research work; it was not reset, stashed or overwritten.
- Confirmed all four preceding documents: `subscription-sprint1-foundation.md`, `subscription-sprint2-lifecycle.md`, `subscription-sprint3-promotions-ai-credits.md`, `subscription-sprint4-user-dashboard.md`.
- Confirmed Java and javac 21. Maven initially inherited a Java 17 `JAVA_HOME`; commands explicitly select the installed Adoptium Java 21 directory. The project Java release remains 21.
- Backend compile and frontend typecheck passed before implementation.
- Inspected the existing Admin Plans/Payments pages, admin layout/routes, canonical authorization, promotion administration, complimentary-access administration, credit-pack/wallet/ledger administration and audit services.

## Navigation and components

The existing admin application now has **Billing & Revenue**, with eight linked sections:

| Section | Route | Purpose |
|---|---|---|
| Overview | `/admin/billing` | Current access and commercial activity |
| Plans | `/admin/plans` | Existing pricing/entitlement editor |
| Subscriptions | `/admin/subscriptions` | Who has access to what |
| Promotions | `/admin/promotions` | Campaigns, transitions and impact |
| Payments | `/admin/payments` | Financial intents, attempts and legacy records |
| AI Credits | `/admin/ai-credits` | Packs, workspace balances, grants and ledger |
| Complimentary Access | `/admin/complimentary-access` | Grant, schedule, inspect, extend and revoke access |
| Analytics | `/admin/billing/analytics` | Aggregated lifecycle, usage and payment trends |

Shared components provide labelled filter bars, semantic tables, controlled table scrolling, paging, safe loading/error/empty states, facts and confirmation forms. Formatting helpers and mutation invalidation are separate from components. Existing shared `Modal` supplies focus containment, Escape, focus restoration and pending-close protection.

The header's old hardcoded TEST badge was removed. Billing navigation reads the environment from the backend and conditionally explains TEST mode. A narrow-screen header refinement keeps navigation, workspace return, theme and account controls accessible.

## Backend APIs

All new commercial routes enforce persisted `SYSTEM_ADMIN` authorization before reading or changing data.

| API | Use |
|---|---|
| `GET /api/v1/admin/billing/configuration` | Dynamic payment environment, server time and timezone |
| `GET /api/v1/admin/billing/overview` and `/analytics` | Server aggregates |
| `GET /api/v1/admin/billing/subscriptions` | Search, access/status filters and pagination |
| `GET /api/v1/admin/billing/subscriptions/{workspaceId}` | Access, history, usage, credits, grants and recent financial history |
| `POST /api/v1/admin/billing/subscriptions/{workspaceId}/actions` | Reason-required cancellation, undo and scheduled-change cancellation |
| `GET /api/v1/admin/billing/promotions/search` | Paginated campaign list |
| `GET /api/v1/admin/billing/promotions/{id}/impact` | Historical financial snapshots, redemptions and checkout outcomes |
| `GET /api/v1/admin/payments` and `/{id}` | Safe paginated intent list and attempt/result inspection |
| `GET /api/v1/admin/payments/legacy` | Retained legacy transactions |
| `GET /api/v1/admin/billing/grants` | Searchable paginated grant projection |
| `GET /api/v1/admin/billing/workspaces/{id}/credits` | Existing balance/usage plus paginated ledger |
| `POST /api/v1/admin/complimentary-access/{id}/extend` | Audited, reason-required finite grant extension |

Existing APIs remain authoritative for plan/pricing/entitlement changes, campaign create/edit/status, credit packs, credit grants and complimentary grant/revocation. The frontend plan client now unwraps the actual paginated plan response, including additional configuration pages. It also accepts the legacy array shape.

## Overview and analytics rules

- Current access counts are an **as-of snapshot**, separately labelled from date-filtered financial/event activity. Counts include registered workspaces, Basic, paid Student/Platinum, monthly/annual paid, expiring within seven days, cancellation scheduled, scheduled downgrades, expired current access, past due/grace, complimentary, sponsored, promotional, trial, tester and developer access.
- Effective-plan distribution includes complimentary access. Paid-plan distribution only includes a valid paid subscription. Stored subscription and effective access remain separate fields.
- Time validity and grace are applied on the server so stale ACTIVE rows cannot imply paid access after expiry. Trial grants are associated with redeemed trial campaigns.
- Financial and event periods support Today, Last 7 Days, Last 30 Days, This Month, Previous Month and custom ranges with explicit offsets. Ranges are half-open, server-derived UTC calendar intervals; custom reports are limited to 366 days.
- Recognition requires a PAID intent with settlement timestamp and a successful provider-verified attempt whose provider status, expected amount and currency match. Each intent is recognized once, even with multiple successful retry records.
- Retained legacy subscription payments require SUCCESS, verification and completion. Legacy rows represented by a modern attempt are excluded from totals to prevent double counting.
- Failed, pending, cancelled, abandoned, review-required and unverified payments do not contribute. Basic access, trials, sponsored access, admin grants and promotion-only plan grants create no revenue.
- **TEST and LIVE remain separate groups**, as do currencies and purchase types. The UI does not calculate a combined financial total or infer environment from the build. TEST amounts are labelled test transaction volume, not actual business revenue.
- Reports include verified credit-pack purchases, payment failure attempts, daily payment groups, plan distributions, lifecycle/paid activation events, recorded promotion activity and storage distribution.
- AI totals count CONSUMPTION by bucket. EXPIRY is shown separately; grants, purchases, reservations and releases are excluded. Complete bucket totals are separate from the top 50 category groups.
- Storage aggregates retained storage objects and unlinked legacy versions/exports without counting the same physical object twice. Capacity reporting does not delete content.
- Recorded provider costs are labelled **Estimated** and grouped by currency/source. Missing costs stay unavailable. No fabricated margin, FX conversion or historical conversion percentage is produced without sufficient data.

## Administration behavior

**Plans:** Preserved the existing editor, public visibility, featured/order, monthly/yearly prices, capabilities and human-readable entitlement labels. Existing stable internal plan codes remain immutable on edit. Quota reductions retain research and apply existing capacity-growth enforcement. Legacy pack/grant shortcuts remain available and use the same services. Replaced bespoke dialog shells with the existing accessible Modal and corrected light-theme surface tokens.

**Subscriptions:** Server search covers workspace, customer name/email and subscription ID. Filters cover plan, status, expiry, cancellation, complimentary and access-source types. Rows show effective/stored plan, interval, dates, grace, schedule, capacity and credit summary. Detail links to the same Payments/AI/Complimentary sections. Backend-provided action availability controls support buttons. Support cancellation, undo and scheduled-change cancellation require an audit reason and reuse lifecycle semantics. There is no paid-period rewrite or provider-success operation.

**Promotions:** Create campaigns with type, purchase target, UTC dates, plan/interval eligibility, limits, discount, credit bonus or access/trial terms. Draft editing and confirmed schedule/activate/pause/resume/end/disable actions use existing services. Detail shows immutable collected base/discount/final amounts by environment/currency, historical redemption/grant links and checkout outcomes. Campaign changes apply to future terms; historical intent/redemption snapshots remain unchanged. No hard delete control is provided.

**Payments:** Inspect customer/workspace, purchase target, interval, immutable base/discount/final amounts, promotion, environment, intent status, attempts, latest reference and verification dates. Filter by status, type, environment, dates, customer and workspace. Detail shows safe attempts/failure messages, promotion snapshots, activation and credit results. A separate source selector preserves legacy inspection. Raw provider payloads, checkout access codes, credentials and arbitrary idempotency keys are not returned. Intent IDs/attempt numbers provide safe retry context. No manual verification, forged settlement or mark-success control exists.

**AI Credits:** Backend-configured packs support create/edit/activation/order/quantity/price. Workspace search and inspection show included limit/used/remaining/reset, purchased/promotional/total balance, recorded categories and paginated ledger with source, actor/request/payment/promotion/lot linkage. Administrative grants require a reason; optional expiry applies to promotional credits. Ledger source remains ADMIN_GRANT, even when support grants use the purchased bucket. This is not a customer purchase.

**Complimentary Access:** List/search/filter grants and create workspace or user-scoped access, including scheduled grants. All existing types are available, including TESTER_ACCESS, DEVELOPER_ACCESS, PROMOTIONAL, SPONSORED and feature/quota overrides. Details show scope, reason, granter, dates and revocation. Extension requires a later finite expiry and reason; linked override expiry changes with its parent. Revoked grants cannot be extended. Access support does not mutate payments or paid periods.

## Authorization, audit and comments

- UI routes use the canonical SYSTEM_ADMIN guard; generic ADMIN and workspace ADMIN do not qualify. Backend checks are independently enforced using persisted system roles.
- Cross-role tests exercise 15 read routes for USER, workspace ADMIN, ICT_ADMIN, generic ADMIN and SYSTEM_ADMIN. New support/extension writes are also tested across those roles. A fabricated MARK_PAYMENT_SUCCESSFUL action is rejected.
- Existing plan, entitlement, campaign, pack and credit-grant audit operations are reused. Complimentary create/revoke now record safe scope/type/reason context; extension records old/new expiry and reason. Support actions record actor, target, action and reason atomically with the lifecycle operation.
- Added precise comments around revenue recognition/deduplication, TEST/LIVE and currency separation, valid access projection, AI consumption versus grants/holds, immutable promotion history, complimentary versus financial access, safe payment details, admin authorization, support compensation, cache invalidation and responsive table/header behavior.
- Related admin commercial caches refresh together after mutations; known affected user billing caches refresh without reloading the browser or invalidating unrelated research data. Plan changes refresh pricing and entitlement/billing caches because they can affect many workspaces.
- Audit and responses contain safe business values, never keys, passwords, raw provider payloads or card data.

## Responsive and accessibility verification

Verified all eight sections at each requested viewport:

| Viewport | Eight screens | Dialog/actions/focus | Page overflow |
|---|---|---|---|
| 360 × 800 | PASS | PASS | None |
| 390 × 844 | PASS | PASS | None |
| 430 × 932 | PASS | PASS | None |
| 768 × 1024 | PASS | PASS | None |
| 1024 × 768 | PASS | PASS | None |
| 1366 × 768 | PASS | PASS | None |
| 1440 × 900 | PASS | PASS | None |
| 1920 × 1080 | PASS | PASS | None |

Seven dialog types were exercised: create promotion, campaign pause confirmation, complimentary grant, AI grant, credit pack, plan entitlements and subscription detail. Forms scroll within viewport, actions are reachable and keyboard focus remains in dialogs. Cards adapt from four columns to two and then one; filters wrap; wide tables scroll inside labelled focusable regions. The small-screen admin header collision was corrected. Explicit form label/control IDs, semantic buttons/tables/captions, visible focus, safe alerts and text-based statuses are present.

Evidence: `verification/subscription-sprint5-responsive.json`, representative `verification/sprint5-*.png`, and `ops/verify-subscription-sprint5.mjs`. Layout fixtures are explicitly identified as fixtures and are not financial acceptance. Representative mobile and desktop screenshots were visually inspected. Browser run recorded no uncaught errors.

## Targeted validation

No complete backend or frontend suite was run for Sprint 5.

| Backend class | Tests |
|---|---:|
| AdminCommercialIntegrationTests | 17 |
| AdminBillingPeriodTest | 1 |
| AdminSubscriptionPlanIntegrationTests | 5 |
| SubscriptionPromotionCreditIntegrationTests | 41 |
| Total | 64 |

Final targeted backend result: 64 passed, zero failures/errors/skips. Covers TEST 50 versus LIVE 100 isolation; failed/pending/unverified/review/complimentary exclusions; retry deduplication; effective versus paid plan counts; immutable promotion 50/10/40 snapshots; AI consumption without grant/release/purchase double counting; tester grant/extension/revocation without payments; server search/paging/dates; authorization and support action restrictions.

Frontend targeted files: `AdminCommercialPages.test.tsx`, `AdminBillingAuthorization.test.tsx`, `AdminPlanApi.test.ts`, existing `AdminPlansPage.test.tsx`. Result: 27 passed. Covers all new commercial pages, plan response pagination, legacy payment inspection, financial/environment labels, support confirmation/reason, promotion transitions, pack editing and complimentary access.

Backend `compile -DskipTests`: PASS with Maven Java 21. Frontend `typecheck`: PASS. Production `build`: PASS. Affected-file lint: PASS with zero errors and zero warnings. Results are recorded in `verification/subscription-sprint5-validation.json`. Existing backend deprecation/Mockito and application bundle-size warnings do not represent test failures. No new dependency or E2E framework was installed.

Commands use explicit test class/file names, Java 21 and the existing Maven cache. Backend integration tests use disposable `research_subscription_sprint5_test` on the local acceptance Postgres instance. Production frontend output uses an ignored unique `dist_sprint5_final` directory to avoid existing Windows output locks.

## Paystack TEST / real-data acceptance

`ops/verify-subscription-sprint5-live.mjs` uses an isolated loopback backend on port 8195 and the existing disposable `research_subscription_sprint4_live` database. The launcher loads IntelliJ environment values in memory. No payment key is read by React or the verification script.

- Inspected genuine earlier TEST subscription and credit-pack payment attempts, including safe failure detail. Existing intents remain PAYMENT_PENDING where their provider attempts failed; the UI displays both fields rather than inventing a PAID outcome.
- Tested a real normal-user API denial and loaded canonical SYSTEM_ADMIN membership through the backend profile API.
- UI TESTER_ACCESS grant, audited extension and UI revocation resolved effective access from PRO back to FREE without changing financial rows or recognized volume.
- UI promotional credit grant created 100 ADMIN_GRANT credits without a purchase.
- Existing credit-pack create/edit/deactivate and campaign draft/activate/pause/resume/end operations passed.
- All eight screens rendered real backend data at 390 px.

Evidence: `verification/subscription-sprint5-live-acceptance.json`. Prior hosted Paystack TEST checkout was blocked by a security verification challenge in Sprint 4; Sprint 5 did not repeat or fabricate a successful external checkout. TEST mode remains enabled; LIVE was not enabled. A value-only credential scan found zero configured Paystack TEST key matches in checked source, logs, evidence or built JavaScript. The temporary port-8195 backend was stopped after acceptance; existing services and PostgreSQL were left running.

## File manifest

Backend new: `billing/admin/AdminBillingController.java`, `AdminBillingReportService.java`, `AdminBillingSql.java`, `AdminBillingPeriod.java`. Backend modified: `billing/controller/AdminPaymentController.java`, `billing/promotion/PromotionService.java`, `admin/AdminController.java`, `subscription/ComplimentaryAccessService.java`, `audit/AuditEventType.java`. New tests: `billing/AdminCommercialIntegrationTests.java`, `billing/AdminBillingPeriodTest.java`. No Sprint 5 migration was needed.

Frontend new: `features/adminBilling/{api.ts,components.tsx,presentation.ts,useCommercialMutation.ts,adminBilling.css,AdminCommercialPages.test.tsx,AdminBillingAuthorization.test.tsx,AdminPlanApi.test.ts}`; `pages/admin/{AdminBillingOverviewPage.tsx,AdminSubscriptionsPage.tsx,AdminPromotionsPage.tsx,AdminAiCreditsPage.tsx,AdminComplimentaryAccessPage.tsx}`. Overview also exports Analytics. Modified: existing `AdminPlansPage.tsx`, `AdminPaymentsPage.tsx`, `layouts/admin/AdminLayout.tsx`, `App.tsx`, `auth/guards.tsx`, `api/endpoints.ts`, `types/api.ts` (optional promotional grant expiry). Prior Sprint 1–4 changes in shared files are retained.

## Limits and Sprint 6 handoff

- Financial settlement means the existing verified intent/legacy completion state. Provider bank-settlement reconciliation, invoice-level cost accounting and LIVE activation remain outside this sprint.
- No historical eligible-cohort denominator exists for trustworthy conversion rates, and no authoritative FX basis exists for a margin total; those values remain unavailable.
- Detailed subscription history is bounded to the latest 50 records; linked financial/promotional histories show the latest 20 with navigation to paginated management sections. Category analytics show the top 50 groups; aggregate bucket totals remain complete.
- Existing PageImpl serialization and application bundle-size/deprecation warnings remain. Large-dataset query performance and final operational/security review belong to Sprint 6.
- Responsive automation covers the affected admin area and its shared header/dialogs, not unrelated application pages or a complete assistive-technology audit.
- Disposable acceptance users, grants, campaigns and deactivated packs remain in the acceptance database for review. No production records or research content were deleted.
- **Sprint 6 full hardening was not prematurely performed.** Final callback/replay/production security, operational checks and completed hosted Paystack TEST acceptance remain Sprint 6 work.
