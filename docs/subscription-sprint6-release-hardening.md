# Subscription Sprint 6 verification continuation

Continued the interrupted release-hardening work on 14 December 2026. The working tree already contained subscription Sprints 1–5 and initial Sprint 6 changes. Existing application and research changes were preserved.

## Notification failure and signed replay coverage

The previous hardening run passed 39 of 40 tests. The concurrent expiry/complimentary-grant test failed because a mocked notification service returned null when renewal reminders needed the saved notification ID. The interrupted retry had already switched that service to a Mockito spy. The continuation retains real notification persistence and documents why the spy is necessary; the settlement rollback test can still inject a notification failure.

Added `SubscriptionReleaseSecurityTests.realSignedWebhookReplayAndCallbackCreditTheWalletOnce`. It signs exact request bytes with a test-only key and exercises the actual HMAC verifier and webhook controller. Two identical signed events followed by a callback must produce exactly one 500-credit purchase ledger entry and one provider verification call. Payment verification responses remain fixture data; this is not a hosted provider acceptance test.

The existing release tests cover amount/currency/identity mismatches, expired quotes, atomic settlement rollback and retry, cross-workspace authorization before provider calls, invalid signatures, untrusted callback success parameters, competing promotion redemptions, and expiry racing complimentary access. Existing lifecycle and promotion suites supply additional callback/webhook and wallet concurrency regressions.

The regression run also exposed a stale successful-upgrade fixture in `SubscriptionLifecycleIntegrationTests`: it advanced the clock by two days after creating a quote with a 24-hour lifetime. Changed that fixture to advance two hours, preserving its assertions about the new paid period and clearing cancellation. The release suite separately verifies that expired subscription and credit-pack quotes enter review without granting access or credits. Production expiry handling was preserved.

## Verification environment

- Java and javac: installed Adoptium 21; the shell's default `JAVA_HOME` still points to Java 17, so commands select Java 21 explicitly.
- Maven: existing offline cache at `C:\Users\Admin\.m2\repository`.
- Integration database: disposable local `research_subscription_sprint6_test`, PostgreSQL port 5546, user `phase6`.
- Migration databases: newly created `research_subscription_sprint6_fresh_resumed` and `research_subscription_sprint6_upgrade_resumed`. No existing database is dropped or cleaned.
- Initial sandbox compilation failed with `AccessDeniedException` while javac closed the cached Kotlin reflect JAR. Host execution was approved and used for verification.

## Results

| Suite | Tests | Result |
|---|---:|---|
| PaystackBoundaryHardeningTest | 15 | PASS |
| PaystackClientVerificationTest | 2 | PASS |
| SubscriptionLifecycleIntegrationTests | 32 | PASS after correcting the stale quote-lifetime fixture |
| SubscriptionPromotionCreditIntegrationTests | 41 | PASS |
| SubscriptionReleaseSecurityTests | 23 | PASS |
| SubscriptionMigrationAcceptanceTest | 2 | PASS |
| Frontend billing/admin billing/payment result (6 files) | 69 | PASS |

All 115 selected backend tests passed across the final suite runs, with no skipped tests. Java 21 main and test compilation passed. Fresh migration and the V90-to-V93 upgrade both validated through V93; the upgrade retained the fixture's workspace, Student paid subscription, successful payment, purchased credits, and promotional credits. `git diff --check` passed. These are targeted regression results, not a full application test run.

Machine-readable evidence: [subscription-sprint6-continuation.json](verification/subscription-sprint6-continuation.json). Logs: `.sprint6-resumed-backend.log`, `.sprint6-resumed-lifecycle-migrations.log`, and `.sprint6-resumed-frontend.log`. Existing deprecation warnings and the frontend jsdom navigation warning did not fail these tests.

## Release limits

Hosted Paystack TEST checkout completion remains unverified, as recorded in the Sprint 4 and Sprint 5 reports. The signed replay test uses local provider fixtures and does not resolve that external acceptance requirement. LIVE payments were not enabled. This continuation does not constitute a full production release sign-off or a large-dataset performance assessment.
