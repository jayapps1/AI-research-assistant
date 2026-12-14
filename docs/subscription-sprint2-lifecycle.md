# Subscription Sprint 2: manual subscription lifecycle

## Scope and pre-flight

Sprint 1 local changes were preserved. Git status, diff and the last 15 commits were inspected. The Sprint 1 foundation document and V91 canonical Basic/Student/Platinum prices and capacities were verified. Required Java 21 pre-flight compilation passed (`.sprint2-preflight-compile.log`). V91 was the highest local migration; this sprint adds V92, without editing applied migrations.

Existing architecture inspected: WorkspaceSubscription/status/history/repository, SubscriptionChangeService, SubscriptionPeriodService, FreeSubscriptionProvisioningService, EntitlementService, QuotaService, SubscriptionPlan/SubscriptionPlanPrice, renewal reminder entity/repository/service/scheduler, BillingController/BillingService, BillingPaymentIntent, PaymentAttempt, PaymentTransaction, PaystackPaymentProvider/PaystackClient, payment idempotency, complimentary grants and included-credit allowance calculation. The existing system Clock is reused; unrelated authentication time behavior is unchanged.

## Persistence and states

`V92__subscription_manual_lifecycle.sql` adds nullable configurable plan `tier_rank` (Basic 0, Student 100, Platinum 200; custom plans remain explicitly outside self-service), MANUAL renewal mode, a stable grace deadline, checkout baseline subscription ID, structured history provenance and persistent scheduled changes. The existing auto_renew column is retained and set false. A database constraint prevents automatic-renewal claims in this release.

Scheduled changes persist workspace/current subscription, type, target plan/interval, actor, requested/effective timestamps, status, application/cancellation timestamps and reason. Statuses are SCHEDULED, PAYMENT_REQUIRED, APPLIED, CANCELLED and EXPIRED. A partial unique index permits only one pending change per workspace. Required targets, dates, statuses and grace bounds are database constrained. Due-subscription and payment-baseline indexes support reconciliation.

Paid lifecycle: ACTIVE -> CANCELLED at explicitly requested cancellation boundary; ACTIVE -> EXPIRED on non-renewal; ACTIVE -> PAST_DUE only for an eligible provider-verified transient renewal; PAST_DUE -> ACTIVE on verified recovery, or EXPIRED on failure/deadline. Existing TRIALING and SUSPENDED states are retained. Basic has NONE interval and calendar-month allowance windows.

## Renewal and activation policy

Renewal is manual. `autoRenew=false` and `renewalMode=MANUAL` do not authorize Paystack automatic charging. No recurring provider authorization is implemented. Existing Paystack transaction initialization and trusted verification remain the only public paid-activation route.

SubscriptionPeriodService uses calendar months/years. Same-plan/same-interval early renewal extends the existing end and retains remaining paid days, using the same subscription row. An expired renewal or recovery after expiry starts at successful settlement time. A repeat verification cannot extend a second period. Purchased credit balances are untouched; this sprint does not introduce new credit grants or buckets.

## Cancellation and next-period changes

Cancel keeps an ACTIVE paid subscription and current entitlements until currentPeriodEnd, sets cancelAt to that end and cancelledAt to the request time, and records stable history/audit events. A repeated request is a no-op. Undo clears cancellation fields, keeps the same period and plan and creates no payment; repeated undo is also a no-op.

Paid-to-Basic and paid downgrades are persisted next-period requests. The current plan remains effective until its end. Paid target plans are never activated without verified payment. At the boundary an unpaid paid target becomes PAYMENT_REQUIRED, while the old paid subscription expires and Basic applies unless valid higher access exists. Paying the requested target after the boundary marks the change APPLIED and starts its paid period. Basic requires no payment and applies at the boundary.

Same-plan monthly/yearly changes follow the same next-period policy. Current dates and entitlements remain unchanged. Prepayment is deliberately unsupported: an attempt to buy a lower plan or switch interval while the current paid period is valid is rejected with a schedule-and-pay-at-period-end explanation. This avoids collecting money without a safe deferred-fulfillment contract.

Users can cancel a pending change. Successful immediate paid activation/renewal resolves matching due changes or cancels obsolete pending requests. Scheduling cancellation supersedes a pending downgrade; scheduling a next-period change revokes an earlier cancellation, recording both operations.

## Upgrades and payment consistency

Upgrades compare database tier ranks, not prices or code ordering. Basic-to-paid and Student-to-Platinum require verified payment. Failed, abandoned or pending upgrade payments do not alter current paid access. Successful upgrades terminate the previous row, start a fresh target cycle immediately and clear obsolete pending requests.

There is no proration, refund or unused-value credit. The UI explains full target pricing and the new billing cycle. Custom plans remain administrator controlled.

Verification requires a successful provider response, success status, exact reference, expected minor-unit amount/currency and intent/attempt/workspace/plan/interval metadata. Transient verification must also match that identity and money before qualifying for grace. The intent's stable settledAt timestamp prevents fulfillment replay even after a duplicate success moves its public status to REQUIRES_REVIEW. Delayed obsolete successful checkouts that would replace newer paid access are retained for review without changing entitlements. Legacy verification uses the same workspace lock and target safety checks.

Initialization idempotency is scoped to workspace, initiating user, target plan and interval, preventing another workspace's response from leaking through a reused key. Retry is scoped to intent and user. Workspace locks serialize initialization and all lifecycle/payment mutations; settled payment intents and refreshed attempt state protect duplicate callback/webhook/manual-verification paths.

## Grace, reconciliation and effective access

Grace is at most 48 hours from the original paid period end, never now plus 48 hours on every run. It requires an existing subscription checkout for the exact workspace/plan/interval and baseline subscription, a provider-verified PENDING/PROCESSING/ONGOING response, matching positive expected amount/currency, and an attempt created before expiry with valid attempt/intent deadlines at the boundary. A checkout initialization alone, failed payment, unrelated upgrade, cancellation or scheduled next-period change cannot create grace. A known failed renewal during an existing grace period triggers immediate reconciliation and removes that eligibility; a failure during a still-valid paid period leaves access unchanged.

The reconciler runs every 60 seconds by default, with an indexed batch query and one transaction per workspace. Active grace rows are revisited at their fixed deadline, avoiding batch starvation. A failure in one workspace does not roll back other transitions. Workspace row locks make multiple instances/repeated runs safe. The existing reminder scheduler delegates expiry to the shared reconciler; provisioning fallback also uses the same transition logic instead of independently expiring paid rows.

Reminder state remains in SubscriptionRenewalReminder with its existing unique key. Upcoming reminders at 7/3/1/0 days and period-ended notices use workspace locking plus persisted records to prevent duplicate notification creation. Notifications say renewal is manual; cancellation notices say access ends; scheduled paid-target notices state that payment remains required.

Entitlements are resolved against current dates and grants rather than cached past a validity boundary. Valid complimentary/sponsored access retains its existing precedence over the paid baseline. Paid expiry does not create a Basic override when a valid higher grant exists. An underlying Basic billing row may still be provisioned when a baseline subscription response is needed; it does not override the grant.

Fallback never deletes, archives or rewrites research or purchased credits. Sprint 1 capacities continue to block growth only: existing over-quota projects, sources, stored files, reports, references and datasets remain. Ordinary authorized reads and non-capacity edits remain subject to their normal feature gates.

## API and minimal frontend

Existing `/api/v1/workspaces/{workspaceId}/billing` routes are extended with `/undo-cancellation`, `/scheduled-change` GET/POST and `/scheduled-change/cancel` POST. Existing `/initialize` serves upgrades/renewals and `/cancel` schedules cancellation. Subscription GET remains authoritative for effective plan, baseline paid plan, status, interval, manual mode, periods, cancellation/grace, scheduled change, capabilities and server-calculated plan actions. No success-marking API was added.

Workspace authorization precedes lifecycle changes and checkout. By-reference and legacy verification authorization now occurs before provider verification/settlement. Manual verification uses DTOs across controller/service transaction boundaries, so OSIV-disabled requests do not depend on detached payment-intent proxies. Callback/webhook routes retain trusted provider verification. No provider credentials are returned.

BillingPage changes are limited to status, dates, manual-renewal/no-proration wording, cancel/keep/renew actions and a backend-driven next-plan/interval selector. This is not the Sprint 4 dashboard redesign.

## Verification

Final backend full regression: **PASS, 821 tests total / 817 passed / 4 conditionally skipped / 0 failures / 0 errors, across 123 test classes**, in 11:03. All 32 lifecycle integration cases passed, including duplicate webhook and callback/manual verification, callback/webhook races, competing cancellation/reconcilers, settlement racing expiry, late duplicate successes through REQUIRES_REVIEW, IDOR before provider calls, manual HTTP verification without a surrounding persistence context, and immediate loss of grace eligibility after a known failed renewal. Log: `.sprint2-release-backend.log`. Reports were archived to `.local-builds/sprint2-release-reports` before the final clean compile. The four existing marketplace skips require missing local source/report fixtures; they are not counted as passes.

Frontend verification: **PASS**, all 55 files / 303 tests (`.sprint2-frontend-tests-final.log`), typecheck and production build. Lint has **0 errors / 29 existing warnings**. Billing-page tests cover cancellation, undo and scheduling/cancelling a payment-required next plan. The existing jsdom navigation diagnostic and bundle-size advisory remain non-failing diagnostics.

Machine-readable final results: [subscription-sprint2-regression.json](verification/subscription-sprint2-regression.json). The final full Maven test lifecycle recompiles the final source; an additional clean compilation is recorded separately below. No failing or interrupted earlier run is represented as a pass.

Existing IntelliJ Paystack configuration was inspected without exposing values. Both keys have TEST prefixes and mode is TEST; the shell does not inherit IntelliJ environment automatically. Any external runtime imports those existing values into process environment only. No key was changed or copied into source/configuration/reports.

## Remaining Sprint 3 and later work

Promotions, promo codes, coupons, campaign bonuses and enhanced complimentary/credit-bucket lifecycle are not implemented here. Full customer billing UX belongs to Sprint 4; the admin/revenue centre belongs to Sprint 5; production billing hardening and broader end-to-end Paystack acceptance belong to Sprint 6. Recurring charging, proration, refunds, LIVE mode and Institution redesign remain excluded.


## Live acceptance and external payment result

Live HTTP acceptance against a fresh disposable `research_subscription_sprint2_live` database passed cancellation/undo, scheduler-only cancellation fallback, unpaid downgrade fallback, cross-workspace rejection and preservation of project, document/source, report, reference and dataset IDs. The test explicitly waited for the scheduler-created Basic row in PostgreSQL before making a subscription GET, proving that login/read requests are not required for expiry. Fixture paid access was seeded only in this disposable database; it is not represented as a provider payment. See [acceptance evidence](verification/subscription-sprint2-acceptance.json).

A real GHS 50 Student monthly Paystack TEST checkout initialized successfully using the existing IntelliJ TEST keys loaded into the acceptance process environment only. The initialized intent/attempt remained PAYMENT_PENDING/PENDING in TEST mode and the workspace remained FREE/ACTIVE. The hosted checkout was blocked by Cloudflare browser security verification; no bypass or payment-success claim was made. **EXTERNAL PAYSTACK TEST CHECKOUT NOT EXECUTED.** External verified activation and external early renewal are therefore not certified; verified-success activation/renewal are exercised through mocked provider responses and real PostgreSQL settlement tests. The initial `.test` fixture email was rejected by Paystack; the successful initialization used reserved `example.com`. [Paystack's documented test-payment details](https://paystack.com/docs/v2/developer-tools/integration/test-payments) were consulted in preparing the browser attempt.

A scan comparing the configured secret to changed source/configuration/documentation found no occurrence. The acceptance server log and test reports are also checked before delivery. No credentials were replaced, committed, exposed to React or written to application configuration.

## Sprint 2 file manifest

Production Java changes:

- `billing/{BillingController,BillingService,BillingPaymentIntent,PaymentAttemptRepository,PaymentIdempotencyRecord}.java`
- `subscription/{SubscriptionChangeService,FreeSubscriptionProvisioningService,EntitlementService,SubscriptionPlan,WorkspaceSubscription,WorkspaceSubscriptionRepository,WorkspaceSubscriptionHistory,SubscriptionRenewalReminderService}.java`
- New `subscription/{RenewalMode,SubscriptionLifecycleEvent,SubscriptionScheduledChange,SubscriptionScheduledChangeRepository,SubscriptionLifecycleReconciler}.java`
- `src/main/resources/db/migration/V92__subscription_manual_lifecycle.sql`

Frontend: `frontend/src/api/endpoints.ts`, `frontend/src/pages/BillingPage.tsx` and its existing test file.

Tests: new `SubscriptionLifecycleIntegrationTests`; updated `SubscriptionRenewalReminderServiceTest` to verify shared-reconciler delegation rather than the removed duplicate expiry engine (notification/idempotency assertions are covered in the integration tests); existing `SubscriptionUpgradeIntegrationTests` fixture timestamps are normalized to PostgreSQL microsecond precision so refresh/locking does not produce a nanosecond-only mismatch.

Acceptance/documentation: `ops/verify-subscription-sprint2.mjs`, this document and `docs/verification/subscription-sprint2-*.json`. Runtime helpers and logs under `.local-builds`, `.local-acceptance` and root log files are local verification artifacts. Sprint 1 and unrelated Phase 5/6 changes remain preserved.


## Delivery limits

- Paid downgrade/interval-change prepayment is intentionally unsupported. Pay the selected target after the current period ends; without successful payment, Basic applies.
- Hosted Paystack TEST checkout completion, external successful settlement and external early renewal remain unexecuted because browser security verification blocked checkout. Real initialization and unchanged Basic access were confirmed separately. No LIVE payment, proration or refund was performed.
- Remote GitHub CI and production deployment were not executed. No commit or push was made in this sprint.
- Four existing conditional marketplace fixtures were unavailable. The final full suite has no failures or errors.
- Promotions and enhanced grant/credit-bucket administration remain Sprint 3. The customer dashboard, admin/revenue centre and broader production billing acceptance remain later sprints.


Final clean compilation of the delivered source: **PASS**, Java 21 / 1,144 production source files, 51 seconds (`.sprint2-release-clean-compile.log`). `git diff --check` passed. The final existing-secret comparison found no configured Paystack secret in changed files, verification logs or archived test reports. The isolated acceptance backend and disposable PostgreSQL cluster were stopped after verification; their data and reports remain on disk. No research data, production environment or Git history was deleted or reset.
