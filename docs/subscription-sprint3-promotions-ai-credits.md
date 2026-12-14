# Subscription Sprint 3: promotions, complimentary access and AI credits

## Pre-flight and scope

The existing Sprint 1 and Sprint 2 working tree was preserved. Git status, diff statistics and the last 15 commits were inspected; both prior sprint documents exist. Java 21 pre-flight compilation passed (`.sprint3-preflight-compile.log`). V92 was the highest local Flyway migration; this sprint adds V93 without changing historical migrations.

Existing architecture inspected: AiCreditWallet/Bucket/LedgerEntry/LedgerType/Pack/Purchase/Rate, AiCreditPurchaseService/Meter/Reservation/Service, WorkspaceAiCreditController, AdminAiCreditController, UsageLedgerEntry and AI_GENERATION_CREDIT, included-credit entitlements, BillingService/Controller/PaymentIntent/Attempt, trusted Paystack verification, ComplimentaryAccessGrant/Service/status/scope/types, EntitlementService/overrides and Sprint 2 lifecycle reconciliation. Existing provider accounting in conversation, RAG, image analysis and generated images was inspected. The AI artifact-proposal path is also brought under the same reservation/meter/reconciliation contract.

No second wallet or usage ledger was introduced. Full customer/admin dashboard redesigns remain Sprints 4/5.

## Migration and preserved balances

`V93__promotions_credit_lots_and_reservations.sql` adds campaign eligibility relations, redemptions, promotional lots, durable AI holds, immutable payment snapshot columns, ledger source/category/window columns, deduplicated usage notices and grant-linked entitlement overrides. Required types/statuses, positive limits, valid dates, non-negative lot balances, safe unique normalized codes and idempotency keys are constrained in PostgreSQL. Indexes support eligibility, reservation-cap counting, holds and expiration.

Existing positive promotional wallet balances become LEGACY_PROMOTIONAL lots with no expiry, preserving their original amount. Purchased balances are untouched. Existing wallet aggregate columns remain for compatibility; new promotional grants/consumption/expiration update lots and the aggregate in one transaction. A late legacy balance increase is represented as an additional non-expiring legacy lot instead of disappearing. Deployment should drain older application writers before switching to the new lot-aware binary; mixed-version mutation of aggregate promotional balances is not certified.

## Included allowance and reset timestamp

Included credits remain a derived allowance, not an increasing wallet balance: current finite entitlement minus scaled AI_GENERATION_CREDIT usage in the authoritative allowance window. Basic is 50, Student 650 and Platinum 2,500. No public plan receives unlimited provider AI. A malformed unlimited included-credit override is not interpreted as unlimited provider access.

Basic uses calendar months. Paid monthly and annual subscriptions use monthly windows anchored to the original subscription start. Calendar arithmetic preserves the original month-end anchor instead of drifting permanently after February. Exact boundary equality starts the new window. Early renewal can extend paid validity across several months without suppressing monthly AI resets. Annual Student gets 650 each monthly sub-window, not 7,800 immediately.

Unused included allowance does not roll over. Balance responses retain existing fields and add `included.resetAt` plus `included.reserved`. Reset time is an exact server timestamp; no decreasing days-remaining value is persisted. Active reservations reduce spendable remaining/totalAvailable while `used` counts actual reconciled included usage only. In paid-payment grace, no fresh allowance is manufactured simply because the paid period ended.

## Promotional lots, expiry and purchased credits

Each promotional lot preserves workspace, source type/ID, campaign ID, original/remaining amount, startsAt, expiresAt, status, creator, createdAt and unique idempotency key. A fixed campaign expiry or duration-from-redemption can be configured. Legacy and explicitly non-expiring lots retain no invented expiry.

Expired lots stop contributing to spendable balance immediately based on server time, independently of scheduler timing. Maintenance marks them EXPIRED and records unused amounts with the existing EXPIRY ledger type. Expiration never converts promotional credit to purchased credit or creates a negative balance.

A reservation can fund a provider operation that finishes after the lot expires. Only its reserved portion is held for that operation; unreserved credit expires immediately. Completion consumes actual usage, and unused held credit then expires with another auditable ledger entry. Promotional benefits whose snapshotted absolute expiry has already passed at successful settlement are granted and expired auditably rather than silently extending the campaign expiry.

Purchased credits are non-expiring. They survive allowance reset, cancellation, downgrade and Basic fallback. Administrative additions to the purchased bucket are recorded as ADMIN_GRANT, never disguised as a customer purchase. Promotional admin grants support an optional expiry. Invalid bucket values, non-positive amounts and missing reasons are rejected.

## Consumption, concurrency and reconciliation

Included allowance and promotional lots compete by earliest expiry; non-expiring purchased credits are last. Non-expiring legacy promotional lots remain ahead of purchased credit. No permanent bucket order incorrectly spends an included month before a promotional lot expiring sooner.

The existing AiCreditReservation wrapper now carries a durable hold ID, while retaining its old constructor. Holds persist source allocations, allowance boundaries, estimates, actual reconciliation, request ID and completion state. Wallet creation and mutations serialize on the workspace row before the existing wallet lock, preventing both duplicate first wallets and concurrent included-allowance overspending. Other active holds are subtracted per source/window. Release and reconciliation are idempotent; completed request IDs cannot be charged twice.

A request crossing a reset is attributed to its reserved included window. Actual use consumes reserved sources first, releases unused reservation and may consume additional unreserved balance if actual cost exceeds the estimate. Any additional included allowance drawn after a reset is charged to the new window; the original reservation is still charged to its original window. Balances never become negative. If provider-reported actual usage exceeds both its estimate and all remaining spendable credit, the uncovered amount is retained as UNCOVERED_PROVIDER_USAGE/ADJUSTMENT in the existing ledger rather than silently deleting it or overdrawing another request's reserved funds. This preserves the existing capped-wallet policy; provider token limits and reservation estimates remain operational controls. Durable holds survive restart; operator recovery of a truly orphaned provider operation is a later hardening concern, not automatic forgiveness or expiry of purchased credits.

Only provider-backed operations use this contract. Conversation/Copilot, RAG/report/literature generation, image operations and AI artifact proposals are metered from actual provider token/modality usage. Deterministic statistics, revisions, readiness, traceability, reference formatting, template scoring and local report compilation receive no new credit charge. Exhaustion blocks provider operations, not ordinary authorized research access.

## Usage visibility and notices

The existing credit ledger now records INCLUDED consumption alongside PROMOTIONAL/PURCHASED consumption, with allowance boundaries and usage categories. The scaled UsageLedgerEntry remains the authority for deriving included usage; the credit ledger provides its audit/display detail. Summary aggregation excludes mirrored included entries from legacy totals so it does not count the same usage twice.

`GET /workspaces/{workspaceId}/ai-credits/usage` returns server period/reset timestamps, total used and categories derived from actual AiRequest task types: COPILOT, RAG_QUERY, LITERATURE_SYNTHESIS, QUALITATIVE_AI and REPORT_GENERATION; unsupported/historical unclassified operations remain OTHER. No artificial category totals are fabricated.

Persisted threshold keys prevent repeated 50/80/95/100-percent notices for the same allowance period. The 100-percent notice explains that non-AI features remain available and top-ups can fund further AI use. Existing notification preferences/delivery mechanisms are reused.

## Campaigns and eligibility

PromotionCampaign supports PERCENTAGE_DISCOUNT, FIXED_AMOUNT_DISCOUNT, BONUS_AI_CREDITS, PLAN_ACCESS and FREE_TRIAL, with DRAFT/SCHEDULED/ACTIVE/PAUSED/ENDED/DISABLED business states. It stores purchase type (DIRECT, SUBSCRIPTION or AI_CREDIT_PACK), dates, money/bonus values, eligible plan IDs and intervals, workspace first-customer/first-paid-subscription rules, redemption caps, non-stacking policy and administration provenance.

Codes are trimmed, uppercased, safe-character validated and case-insensitively unique in PostgreSQL. Used campaign codes are immutable. There is no hard-delete API; campaigns can be paused, ended or disabled. Commercial edits affect future reservations, not stored payment terms. Limits cannot be reduced below currently committed/reserved global usage.

Eligibility checks status and dates, plan, interval, purchase type, currency, prior legitimate paid history and global/per-workspace caps. First-customer rules are workspace scoped; complimentary access does not fabricate prior paid revenue. A maximum of one promotion is associated with a payment intent. No stacking or callback-supplied promo changes are supported.

Validation returns a safe preview with base/discount/final amount, bonus and eligibility message. Initialization recalculates from authoritative current plan-interval prices or active pack prices. BigDecimal money uses explicit HALF_UP rounding to two decimal places. Fixed discounts are capped at the base; zero-payable checkouts are rejected and must instead use access/trial/direct benefits. No fake successful Paystack transaction is created.

## Pricing contract and snapshots

Student monthly begins at the configured GHS 50; 20 percent yields discount 10.00 and payable 40.00. Student annual remains 500; Platinum remains 150/1,500. Public subscription checkout rejects non-zero historical processing/AI surcharges instead of silently charging a price that differs from Sprint 1's configured commercial price. The existing calculator is retained, including explicit custom configuration for other callers; no hidden fee is introduced.

BillingPaymentIntent stores campaign ID, code/name/type/value snapshots, baseAmountBeforeDiscount, discountAmount, amountAfterDiscount and bonus snapshot. The normalized redemption also stores immutable JSON benefit/expiry/eligibility terms. Provider verification uses the stored expected payable amount and existing identity/currency/metadata checks. Campaign edits cannot recalculate an old intent's discount. Pack credit quantity/name and actual discounted purchase price remain snapshotted in AiCreditPurchase.

## Redemption capacity and abandoned checkout

All capacity decisions lock the campaign row inside the same transaction as reservation/redeeming. Workspace mutations acquire the workspace lock first. Counts include committed redemptions and unexpired RESERVED rows, so concurrent checkouts/direct redemptions cannot exceed global or per-workspace limits.

A checkout reserves a slot for up to 30 minutes, bounded by campaign end and intent expiry. Known payment failure releases it; expiration logically frees capacity even if maintenance has not yet updated the status. Retry must reacquire an eligible slot without changing the original financial quote. Direct grants reserve and redeem atomically with the benefit.

A trusted late successful payment after its reservation expired is retained as a real payment requiring review; it does not exceed the cap, grant extra credits or silently fulfill an expired promotional quote. REQUIRES_REVIEW is visible in payment/redemption records and requires operational follow-up; automatic refunds are not implemented. This is explicit protection against an old hosted checkout completing after a limited slot has been released.

## Top-ups and payment replay

The existing active-pack -> AiCreditPurchase -> BillingPaymentIntent -> PaymentAttempt -> trusted verification -> fulfillment path is preserved. Initialization creates no credits. Workspace/user/pack/promotion-scoped initialization keys prevent duplicate checkouts. Trusted settlement must supply SUCCESS, providerVerifiedAt, settledAt and the correct linked purchase before fulfillment.

The existing workspace/intent locking and settledAt replay guard remain. Purchase status and PURCHASE ledger idempotency prevent duplicate grants on manual verify, repeated callbacks/webhooks or races. Bonus lots use redemption-specific idempotency keys. Callback query parameters cannot introduce a new promotion after checkout.

`GET /workspaces/{workspaceId}/billing/ai-credit-purchases` exposes immutable pack/credit/price/currency/date information with safe payment status, TEST environment and reference. Pack prices remain administrator configured; no new permanent margin/price defaults were guessed.

## Complimentary-access foundation

Existing SYSTEM_ADMIN routes under `/admin/complimentary-access` are reused for create/schedule/list/detail/revoke, with optional status/type filters and expanded reason/actor/revocation fields. Fetch graphs avoid detached plan proxies with OSIV disabled. Revocation is idempotent. All existing access types remain.

Workspace plan grants and user-scoped grants for the user's owned workspaces take effect from startsAt and stop at expiresAt/revokedAt without restart. Plan-grant precedence is preserved; among grants the higher configured tier takes precedence. Paid expiry does not override valid sponsored/complimentary access. Trials create PROMOTIONAL ComplimentaryAccessGrant rows, never paid subscription revenue, and expiry reveals valid paid/other grant/Basic access.

FEATURE_OVERRIDE/QUOTA_OVERRIDE grants require an explicit workspace and override definitions. Overrides are linked to their grant, visible through entitlement listing, and revoked/expired with it. Unlimited included provider-AI overrides are rejected. User-scoped feature overrides are not silently spread across unrelated workspaces.

## APIs and minimal frontend

New member/owner routes: workspace promotion validation, direct redemption with Idempotency-Key, redemption history, usage summary and pack-purchase history. Existing subscription initialization and pack purchase accept an optional promotionCode; both remain server authoritative.

SYSTEM_ADMIN routes under `/admin/billing/promotions` create/read/update campaigns and change status; `/admin/billing/promotion-redemptions` exposes audit records. Existing pack/admin-grant and complimentary APIs remain. Workspace membership/admin checks precede reads, checkout or redemption. Cross-workspace IDs are rejected; no client payment-success endpoint was added.

BillingPage changes are functional only: promotion preview/redemption, passing codes to eligible checkout, exact server reset date, usage breakdown and correct debit display. Existing top-up buttons now send pack codes consistently in BillingPage, research assistant and analysis upsells. No Sprint 4/5 dashboard redesign was undertaken.

## Verification and Paystack TEST

Full regression and live acceptance results are recorded in `docs/verification/subscription-sprint3-regression.json` and `docs/verification/subscription-sprint3-acceptance.json`. PostgreSQL tests cover reset/no rollover, annual monthly windows, persistent purchased balances, consumption ordering, independent expiry, release/replay, reset-spanning holds, thresholds/categories, immutable discounts, eligibility/caps, slot expiry, trials/grants, top-ups and concurrency. The former mock-only wallet assertions are moved into these database-backed scenarios; pure calendar/validation unit checks remain.

The completed continuation run produced 125 fresh Surefire XML reports: 860 tests, 856 passed, four conditional marketplace skips, zero failures and zero errors. This includes 37 promotion/credit integration tests and two Paystack HTTP-adapter tests. Java 21 compiled 1,152 main and 130 test source files into a fresh isolated build directory. The PowerShell wrapper exited with an error while handling Mockito's native stderr warning with `ErrorActionPreference=Stop`; the console log is incomplete and a Maven success exit code was not captured. The full XML report set, including the final workspace tests, is the regression evidence.

The earlier full run exhausted local PostgreSQL connections. The successful test run used `-Dspring.datasource.hikari.maximum-pool-size=3` and `-Dspring.test.context.cache.maxSize=4`, keeping cached test contexts bounded. These are test-run settings, not production configuration changes. Run Maven with Java 21 and the existing test-database environment variables; avoid PowerShell `Stop` handling of native warning output when capturing logs.

Frontend verification completed with all 306 tests passing across 55 files, successful typecheck and production build, and zero lint errors (29 warnings). The separate clean Java compilation also passed. No source changes were required during this continuation; earlier Sprint 1/2 and unrelated working-tree changes remain preserved.

Existing IntelliJ Paystack keys and TEST mode were checked by presence/prefix only, without printing their values. The acceptance runtime imports those existing keys into process environment only. No keys are copied into application configuration, React, reports or Git. External checkout outcomes are recorded separately from mocked verified-success settlement.

Live initialization succeeded for a GHS 20 configurable credit pack and a GHS 40 discounted Student subscription. The hosted checkout browser encountered a provider security-verification challenge, so both flows are **EXTERNAL PAYSTACK TEST CHECKOUT NOT EXECUTED** for completed payment/settlement. Subsequent authenticated verification and callback calls successfully retrieved the real provider status `abandoned`; both attempts became FAILED, with no purchased-credit grant, paid subscription activation or settled payment. The acceptance workspace retained its separately labeled 900-credit administrative fixture grant.

These real verification calls exposed a Spring Boot 4 Jackson 3 HTTP-converter mismatch with the existing Jackson 2 metadata DTO. PaystackClient now decodes the verification response using the existing application ObjectMapper, accepts additional provider fields and fails closed with a safe 502 message for unreadable responses. Two HTTP-response tests cover nested metadata and malformed JSON without echoing provider payloads.

Reproducible loopback acceptance is in `ops/verify-subscription-sprint3.mjs`; safe machine-readable results are in `docs/verification/subscription-sprint3-acceptance.json`. TEST provider keys remain in the existing IntelliJ configuration and process environment only.

## Sprint 3 file manifest

Paths are relative to the repository root. Earlier uncommitted Sprint 1/2 and unrelated research-feature changes remain preserved.

| Area | Files added or extended |
| --- | --- |
| Schema | `src/main/resources/db/migration/V93__promotions_credit_lots_and_reservations.sql` |
| Promotions | `src/main/java/com/researchassistant/billing/promotion/{PromotionCampaign,PromotionCampaignRepository,PromotionController,PromotionService,PromotionCreditMaintenance,PromotionType,PromotionStatus,PromotionPurchaseType}.java` |
| Payment integration | `billing/{BillingService,BillingController,BillingPaymentIntent,PaystackClient}.java`, `billing/dto/BillingDtos.java` |
| Existing AI wallet | `billing/aicredit/service/{AiCreditService,AiCreditReservation,AiCreditPurchaseService}.java`, `billing/aicredit/entity/{AiCreditBucket,AiCreditLedgerEntry}.java` |
| AI APIs and DTOs | `billing/aicredit/controller/{WorkspaceAiCreditController,AdminAiCreditController}.java`, `billing/aicredit/dto/{AiCreditBalanceResponse,AdminGrantAiCreditsRequest,BuyAiCreditPackRequest}.java` |
| Complimentary entitlements | `subscription/{ComplimentaryAccessService,ComplimentaryAccessGrantRepository,EntitlementService,EntitlementOverride,EntitlementOverrideRepository}.java`, `admin/AdminController.java` |
| Audit/provider metering | `audit/AuditEventType.java`, `collaboration/service/ArtifactCollaborationService.java` |
| Minimal frontend | `frontend/src/api/endpoints.ts`, `frontend/src/types/api.ts`, `frontend/src/pages/{BillingPage,BillingPage.test,AiAnalysisPages,ResearchAssistantPage}.tsx` |
| Tests | `src/test/java/com/researchassistant/subscription/SubscriptionPromotionCreditIntegrationTests.java`, `src/test/java/com/researchassistant/billing/PaystackClientVerificationTest.java`, `src/test/java/com/researchassistant/billing/aicredit/service/AiCreditServiceTest.java` |
| Acceptance/docs | `ops/verify-subscription-sprint3.mjs`, this document and `docs/verification/subscription-sprint3-*.json` |

Backend abbreviated paths above begin with `src/main/java/com/researchassistant/`.

## Remaining work and operational limits

Sprint 4 owns the polished user billing/usage/countdown/purchase-history dashboard. Sprint 5 owns the full admin promotion/subscription/revenue centre. Sprint 6 owns broader end-to-end billing acceptance and production deployment hardening.

Purchased credits do not expire. Promotional lots expire only according to their grant terms; legacy credits do not silently expire. Automatic refunds, recurring LIVE billing and arbitrary promotion scripting are not implemented. Late successful expired promotional quotes need operational review. Orphaned provider holds need controlled recovery; rolling deployment must not mix old aggregate-only promotional writers with lot-aware writers. No user research is deleted by credit reset, promotion/grant expiry or subscription fallback.
