# Subscription Sprint 4: user billing and usage experience

## Baseline and scope

The existing Sprint 1–3 working tree was preserved. Pre-flight inspected git status, diff statistics and the last 15 commits, and confirmed all three subscription sprint documents exist. `java`, `javac` and the Maven wrapper used Java 21. The required backend compile and frontend typecheck passed before UI implementation. No unrelated research features or admin dashboards were redesigned.

Sprint 4 uses the existing `/app/billing`, `/app` dashboard and `/app/billing/payment-result` routes. Basic, Student and Platinum share the same components. There are no plan-specific dashboard applications. No migration or second credit wallet was introduced.

## Screens and components

| File | Responsibility |
| --- | --- |
| `frontend/src/pages/BillingPage.tsx` | Workspace-scoped data fetching, mutations, section navigation and action orchestration |
| `frontend/src/features/billing/BillingSummaryCards.tsx` | Current-plan overview, capacity meters, included AI usage, credit buckets, environment badge and compact dashboard card |
| `frontend/src/features/billing/BillingPurchases.tsx` | Plan comparison, backend checkout quote, promotion input, trusted checkout link, current/legacy payment history and AI ledger |
| `frontend/src/features/billing/SubscriptionActionDialog.tsx` | Cancellation, renewal, upgrade, scheduled-change and top-up confirmations |
| `frontend/src/features/billing/billingQueries.ts` | Shared workspace queries, presentation clock, reset-boundary invalidation, formatting and checkout-host validation |
| `frontend/src/features/billing/billingTypes.ts` | Typed subscription, capacity, action and payment responses |
| `frontend/src/features/billing/billing.css` | Billing grids, controlled table scrolling, mobile confirmations and affected-screen header layout |
| `frontend/src/pages/DashboardPages.tsx` | Compact `WorkspaceBillingCard` in the existing user dashboard; removes the client-derived expiry reminder |
| `frontend/src/pages/billing/PaymentResultPage.tsx` | Verified-result refresh, TEST environment, safe retry URL, credit-pack wording, terminal failure states and conditional payment guidance without claiming a handset prompt was sent |
| `frontend/src/pages/billing/paymentResultUtils.ts` | Safe fallback for unknown payment exceptions |
| `frontend/src/api/endpoints.ts`, `frontend/src/types/api.ts` | Typed read APIs, new scoped payment history and credit-pack wire-name normalization |

The billing sections are Overview, Usage, AI Credits, Plans, Payments and Subscription Settings. They are anchor sections within one experience, not separate applications. Workspace changes remount local purchase forms so a checkout or promotion cannot leak into another workspace.

## Backend APIs consumed

All paths below are relative to `/api/v1`.

| API | Use |
| --- | --- |
| `GET /workspaces/{id}/billing/subscription` | Effective plan, paid plan, status, dates, access source, permissions, environment and allowed actions |
| `GET /workspaces/{id}/usage` | Current capacity, remaining slots, quota scope, over-quota amount and growth permission |
| `GET /workspaces/{id}/ai-credits` | Included usage/reset/reservations, purchased and promotional balances, authoritative total |
| `GET /workspaces/{id}/ai-credits/usage` | Only recorded AI usage categories |
| `GET /public/pricing` | Current public plan cards and configured monthly/yearly prices |
| `GET /billing/plans/{code}/breakdown` | Server checkout-price preview |
| `GET /workspaces/{id}/billing/ai-credit-packs` | Active configured top-ups; normalize the public DTO's `credits`/`price` names |
| `POST /workspaces/{id}/billing/initialize` | Subscription checkout, renewal or upgrade |
| `POST /workspaces/{id}/billing/ai-credits/purchase` | Credit-pack checkout by pack code |
| `POST /workspaces/{id}/billing/promotions/validate` | Authoritative promotion preview |
| `POST /workspaces/{id}/billing/promotions/redeem` | Direct redemption with a stable idempotency key |
| `POST /workspaces/{id}/billing/cancel` | Cancel at period end |
| `POST /workspaces/{id}/billing/undo-cancellation` | Keep the current subscription |
| `POST /workspaces/{id}/billing/scheduled-change` | Deferred downgrade or interval change |
| `POST /workspaces/{id}/billing/scheduled-change/cancel` | Remove the scheduled instruction |
| `GET /workspaces/{id}/billing/payments` | New read-only modern subscription/top-up history |
| `GET /workspaces/{id}/billing/transactions` | Preserve legacy transaction history |
| `GET /billing/payment-attempts/by-reference/{reference}` | Trusted payment verification and result refresh |
| `POST /billing/payment-intents/{id}/retry` | Retry an eligible checkout |
| `GET /workspaces/{id}/ai-credits/ledger` | Paginated credit activity |

## Authoritative backend response additions

`SubscriptionChangeService` adds effective access start/expiry and paid-plan name, and reads payment environment from `PaymentProperties`. The controller returns `canManageBilling` from authenticated workspace membership. Every mutation and private payment-history read still checks authorization on the server. A false or missing permission flag disables management controls.

The subscription overview's price now resolves the configured interval price and server fee calculation. A yearly subscription must not display the legacy monthly price as its annual cost. Missing yearly configuration produces an unavailable quote rather than a guessed multiplier. Historical paid amounts remain in payment history.

`UsageMetric` adds `scope`, `overQuota`, `overQuotaAmount` and `growthAllowed`. `QuotaService` derives these from the same authoritative entitlements and retained usage that enforce growth. Existing metric fields remain available. React does not decide whether another upload or project is allowed.

`BillingDashboardService` supplies the new read-only, owner/admin payment-history endpoint. Rows include purchase type, plan/pack name, interval, immutable quote amounts and promotion snapshots, intent/attempt status, dates and actual attempt environment. The response contains no provider payload, access code, authorization URL or credentials. Membership/tenant authorization precedes the read. Legacy transactions remain separately labelled within the same Payments section. History is paginated at ten rows; latest-attempt lookup is bounded by that page size.

Payment-attempt details now include `environment` and `purchaseType`, so a top-up is not falsely presented as an activated plan. No payment settlement rules were moved into React.

Backend files added/extended:

- `billing/BillingDashboardService.java` (new), `billing/BillingController.java`, `billing/BillingService.java`, `billing/dto/BillingDtos.java`.
- `subscription/SubscriptionChangeService.java`.
- `usage/UsageMetric.java`, `usage/QuotaService.java`.

Backend paths above begin with `src/main/java/com/researchassistant/`.

## Subscription and action experience

- **Overview:** effective plan name, interval, server status, current period, access source, manual renewal and payment environment. Dates for a complimentary grant are separate from underlying paid subscription dates.
- **Cancellation:** a confirmation explains the period-end date, possible Basic fallback and preserved research. The server's ACTIVE status remains visible with a Cancellation Scheduled notice. No immediate cancellation is invented.
- **Undo:** Keep My Subscription calls the existing endpoint, shows a completion message and refreshes workspace billing queries.
- **Renewal:** Renew Subscription follows the backend RENEW action and paid plan/interval. The browser does not extend periods. Manual payment semantics remain explicit.
- **Upgrade:** confirmation explains verified payment, immediate new billing period and no proration. A checkout response does not switch the displayed plan.
- **Downgrade/interval change:** only server SCHEDULE actions use the scheduled-change operation. Paid targets clearly require payment; Basic is described as a period-end switch preserving existing content.
- **Scheduled change:** target, interval, effective date and payment requirement remain visible, with cancellation available.
- **Complimentary/trial:** source and grant expiry/countdown are shown without claiming payment. Backend access resolution determines subsequent access.

## Capacity and AI usage

Projects, research sources and storage show current used/limit/remaining capacity. Storage conversion to GB is formatting only. They never claim a monthly reset. Unlimited sources are described as unlimited within storage capacity.

An over-quota flag produces “Your research is safe,” the server-reported excess and the affected growth restriction. Existing projects/sources/files remain available. There is no scary data-loss message or deletion action.

Included AI usage is a separate period meter with Normal, Warning (70–89%), High (90–99%) and Exhausted (100%) labels. The percentage is presentation, not an entitlement calculation. Included remaining, purchased, promotional and total available balances are displayed directly from the backend. Reserved credits are described as work in progress, not falsely labelled consumed/exhausted. Existing bucket expiry/no-rollover semantics remain clear.

The display clock formats the returned `resetAt`/`periodEnd`; it never assumes 30 days. At the exact returned boundary, it invalidates the workspace's billing queries and waits for the server's new allowance. Polling every 30 seconds and refetch on focus cover resets, grants and payment/lifecycle changes without a page reload. No decreasing days-remaining value is persisted. The reset-boundary test deliberately returns 600 spendable credits for a nominal 650 allowance, proving React does not manufacture the reset balance.

Exhaustion messaging applies to AI only. If other credits remain, the screen explains continued AI access from those balances. Otherwise it offers a top-up or reset while preserving ordinary research access. Category rows come only from recorded backend categories. The ledger is paginated and has loading/error/empty states.

## Checkout, promotions and payments

Top-up packs come from the server. The API adapter supports actual `credits`/`price` DTO fields and legacy canonical names, without guessing missing amounts. Purchase confirmation sends the pack code. Initialization presents a trusted external checkout link; it grants nothing locally.

Checkout URL validation parses the URL and accepts only HTTPS `checkout`/`standard` Paystack `.com`/`.co` hosts, rejecting credentials, nonstandard ports, deceptive suffixes and non-HTTPS schemes. The same guard protects payment retries. TEST labels and no-real-charge wording depend on the backend environment, not a permanently hardcoded frontend badge.

Promotion validation displays returned base, discount, payable and bonus values. React performs no percentage-discount calculation. A validated offer applies only to its selected target and interval. Changing code/target/interval clears the applied preview, and a late response for an old selection cannot attach its discount to the new selection. Direct access/credit redemption has a confirmation and stable idempotency key. Safe validation messages remain visible; unknown exceptions use generic user-safe text.

Current payment history includes modern subscription and pack intents, quote/promotion fields, status and TEST/LIVE environment. Legacy transactions remain available. Explicit payment verification refreshes balance, usage, history and ledger queries for the affected workspace. Success and terminal failure on the result page also refresh related billing data; no optimistic plan activation or credit grant occurs. Failed upgrades preserve the backend's actual current access.

## Responsive and accessibility verification

`ops/verify-subscription-sprint4.mjs` uses the existing Playwright installation against the real local application shell with intercepted API fixtures. Fixture rendering is explicitly separate from external provider acceptance.

| Viewport | Screens checked |
| --- | --- |
| 360 × 800 | Billing, dashboard card, payment result |
| 390 × 844 | Billing, dashboard card, payment result |
| 430 × 932 | Billing, dashboard card, payment result |
| 768 × 1024 | Billing, dashboard card, payment result |
| 1024 × 768 | Billing, dashboard card, payment result |
| 1366 × 768 | Billing, dashboard card, payment result |
| 1440 × 900 | Billing, dashboard card, payment result |
| 1920 × 1080 | Billing, dashboard card, payment result |

Each size checks page/main-container overflow, clipped billing containers, mobile-header collision, and accessible confirmation actions. Cancellation, upgrade, downgrade, top-up and promotion confirmations use the existing focus-trapping Modal. The modal body scrolls while actions remain accessible. Keyboard focus remains within the dialog; Escape closes it when no mutation is in progress.

Mobile cards stack and buttons wrap/full-width where appropriate. Capacity grids collapse without cramped four-column tablet cards. Payment/ledger tables scroll only inside labelled focusable regions. Desktop content is bounded to a readable width. Screenshot review found header crowding that a page-width-only check missed; affected screens now reserve two mobile header rows and align the navigation drawer accordingly. Unrelated application screens keep their existing header layout.

Forms have labels, controls are semantic buttons, native progress elements have accessible names, focus is visible, and status/warning meaning is stated in text. TEST status is textual. Loading, empty and safe error states exist for all queried sections. This is an accessibility-basics check, not a full screen-reader/WCAG conformance audit.

Screenshots and machine-readable viewport evidence are under `docs/verification/sprint4-*` and `docs/verification/subscription-sprint4-responsive.json`.

## Important explanatory comments

Comments explain why effective access differs from selected/paid plans, why cancellation preserves ACTIVE status, why schedules/renewals remain server-owned, why checkout initialization grants nothing, why capacity does not reset, why reservation holds are not consumption, why credit buckets must not be recomputed, why reset boundaries refetch, why late promotion previews are rejected, why related workspace queries refresh together, why checkout hosts are parsed, and why mobile table/header constraints exist. They do not annotate trivial syntax.

## Targeted validation

Only affected test classes/files were selected. No whole-repository backend or frontend suite was run for Sprint 4.

Backend classes:

- `BillingDashboardServiceTest`.
- `SubscriptionPromotionCreditIntegrationTests` (includes new HTTP authorization, grant dates, annual pricing and response tests).
- `SubscriptionLifecycleIntegrationTests`.
- `SubscriptionFoundationIntegrationTests`.
- `QuotaFoundationTest`.

Frontend files:

- `src/pages/BillingPage.test.tsx`.
- `src/features/billing/billingQueries.test.tsx`.
- `src/api/billing.test.ts`.
- `src/pages/billing/PaymentResultPage.test.tsx`.
- `src/pages/DashboardPages.test.tsx`.
- The billing-specific case in `src/features/workspaces/WorkspaceFlow.test.tsx` (only that case selected).

The tests cover Basic/Student/Platinum, cancellation/undo, scheduling, over-quota preservation, AI thresholds/exhaustion/reservations, real pack DTO names, valid/invalid/stale promotion previews, direct redemption, checkout host security, complimentary access, payment results, scoped refresh and reset boundaries. Compilation, explicit typecheck, production build and affected-file lint results are recorded in `docs/verification/subscription-sprint4-regression.json` after final validation.

Final results: **83 unique backend tests passed** across the five named classes, with zero failures/errors/skips. The final affected backend run passed 47 tests after the annual-price correction. **56 frontend tests passed**: 55 across the five billing/dashboard/API files, plus the single billing-specific workspace-flow case. Its four unrelated cases were deliberately not selected. The seven payment-result tests also passed after the final payment-guidance correction. An existing project-creation test in the shared dashboard file timed out during concurrent compilation; the final targeted run passed unchanged. Affected-file lint has zero errors and warnings. Explicit TypeScript checking, backend compilation and production build passed.

The existing `frontend/dist/assets` directory was permission-locked. The final production build uses the ignored fresh `frontend/dist_sprint4_verified` output instead of deleting or moving another process's artifacts. Vite's existing large-chunk warning is not addressed by this billing sprint. Screenshot review also corrected a clipped account action at 360px and replaced dark receipt fallbacks with theme tokens; the viewport checks now verify header actions stay inside the screen and receipt text contrast is at least 4.5:1. Light and dark receipt screenshots were inspected.

## Real Paystack TEST user flow

`ops/verify-subscription-sprint4-live.mjs` uses a disposable PostgreSQL database and live loopback backend, with the existing IntelliJ environment imported only into the backend process. It creates disposable accounts/campaign/pack through existing APIs and exercises the user-facing subscription and top-up flows. No key is hardcoded, copied to source, printed or passed to the frontend. LIVE mode remains disabled.

Real Basic/usage/credit responses rendered successfully. A real percentage promotion returned GHS 50 base, GHS 10 discount and GHS 40 payable, and that exact preview rendered in the UI. Both discounted subscription and credit-pack initialization succeeded against Paystack TEST. Both hosted checkouts presented a security-verification challenge. Authenticated provider verification returned `FAILED` / `abandoned`; the result screen showed unsuccessful payment and returned to billing. Paid activation and purchased-credit grants remained zero. Both real TEST intents appeared in the new history endpoint.

**EXTERNAL PAYSTACK TEST CHECKOUT NOT COMPLETED.** Completed provider settlement is not claimed. Mocked success tests and intercepted UI states are not external payment evidence. Safe live results are recorded in `docs/verification/subscription-sprint4-live-acceptance.json`.

## Limits and remaining work

- Successful real hosted TEST settlement remains for Sprint 6 because of the provider challenge; no bypass was attempted.
- This sprint does not implement recurring LIVE billing, proration, automatic refunds or arbitrary promotion scripting.
- Non-expiring grants display no expiry rather than an invented countdown. Missing data displays unavailable/error states instead of a guessed plan or price.
- Broader assistive-technology testing and production deployment acceptance remain outside this targeted responsive check.
- Sprint 5 still owns the Admin Billing & Revenue control centre: admin subscription, promotion, payment/revenue and operational review dashboards. **No Sprint 5 admin dashboard was implemented.** Existing admin APIs were used only to configure disposable acceptance fixtures.
- Sprint 6 still owns final deployment hardening and completed Paystack TEST acceptance.

Prior legitimate work remains uncommitted and preserved; no commit, push or deployment was performed by Sprint 4.

The dedicated Sprint 4 acceptance backend on port 8194 was stopped after verification. The pre-existing development server and shared PostgreSQL instance were left running. The disposable acceptance database was retained; no research data was deleted. Existing IntelliJ TEST credentials were scanned against Sprint 4 source, logs and documentation without printing their values; no matches were found. Safe scan results are in `docs/verification/subscription-sprint4-secret-safety.json`.
