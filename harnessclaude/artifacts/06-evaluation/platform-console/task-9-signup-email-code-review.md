---
module: platform-console
feature: signup-email-code
task: 9
verdict: pass
attempt: 1
date: 2026-12-22
reviewer: Claude Code (inline review, for Anh Tran Hai)
iteration: 1
---

# Review: platform-console — Task 9: Sign-up email code, link and MX check

## Summary
Code merged in PR #624 (`76232b8b`), judged on `main` at `b990c283`, so it includes the later changes of KAN-590, KAN-591 and KAN-592 to the same files. The backend does what STORY-001 asks. No Critical finding, no Critical or High security finding, no failing test. **Verdict pass.**

The page halves of STORY-001 (AC-001.13 and the "page SHALL" parts of the others) belong to Task 12 (`signup-screens`) and are not judged here.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Every backend part of STORY-001 is met, see the table below. |
| Completeness | pass | All five endpoints, the limits, the MX check and the cleanup job exist. Every limit and duration is a setting with the default of the spec (`application.yml:91-102`). |
| Correctness | pass | The CI tests pass. A wrong guess is counted in a committed transaction, and the row is locked while a code or link is checked, so parallel guesses cannot pass the limit of 5. |
| Integration | pass | Emails go through `EmailOutboxService.queuePlatform` after the commit. Task 10 uses the verification token through its hash. |

## Traceability
`sdd.ts trace platform-console STORY-001` → exit 0, `16/16 acceptance criteria have a test`.

| AC | Evidence (backend part) | Status |
|---|---|---|
| AC-001.1 | `sendsOnlyHashesToCatalog`, `replacesSendsAndPersistsMxAfterLimit` | PASS |
| AC-001.2 | `sameResponseAcrossDomainStates`: same body for a free, a pending and an existing domain; `request` never reads the Workspace catalog | PASS |
| AC-001.3 | `rejectsMalformedAndMissingEmail` | PASS |
| AC-001.4 | `refusesFreeMailBeforeSending`, `redactsProblemsAndLogs` | PASS |
| AC-001.5 | `SignupRateLimiterIT` (60 s, 5 per hour per email, 10 per hour per IP, on a real Redis), `returnsRetryHeaderAndParams` | PASS |
| AC-001.6 | `correctCodeReturnsSameHmac`, `codeConsumesLinkAndTokenExpires` | PASS |
| AC-001.7 | `fifthWrongLocksBothPaths` on a real database, `wrongCodeFifthTimeLocks` | PASS |
| AC-001.8 | `rejectsInactiveCodesAndMasksLink`, `replacesSendsAndPersistsMxAfterLimit` | PASS |
| AC-001.9 | `linkAndPollShareToken` | PASS |
| AC-001.10 | `rejectsInactiveCodesAndMasksLink`: each reason, with the email masked | PASS |
| AC-001.11 | `linkAndPollShareToken`, `unknownAttemptGivesNoToken` | PASS |
| AC-001.12 | `consumesCodeForExistingSite`, for every Workspace status | PASS |
| AC-001.14 | `matchesOnlyGoogleMxSuffixes`, `dnsFailureWarnsWithoutRefusing`, `returnsBothEmailFlags` | PASS |
| AC-001.15 | `codeConsumesLinkAndTokenExpires`, `removesOnlyInvalidForTwentyFourHours` | PASS |
| AC-001.19 | `checksThirtyPerMinuteIndependentlyOfCode`, `replacesSendsAndPersistsMxAfterLimit` | PASS |

## Security
- **Brute force (E4).** Five wrong tries lock the code and its link. Hashes are compared in constant time.
- **Enumeration (E5).** The answer to a code request does not depend on the domain's state. An existing site is shown only after a correct code.
- **Flooding (E6).** The limits are checked together in one Redis script. The IP is the one the proxy sets: Caddy replaces `X-Forwarded-For` from clients.
- **Privacy (E8).** The code, link token and verification token are stored as hashes, and Redis keys hold a hash of the email. Tests check that logs and error bodies hold no email, code or token.

## Issues
CRITICAL (blocks pass): none.

Informational (does not block):
1. **[Low] The 3 second bound on the MX lookup has no test.** `backend/src/main/java/vn/tsolve/console/service/impl/MxLookup.java:21`. Tests cover a failing lookup, not a slow one. Suggested: a test with a lookup that blocks longer than a short timeout.
2. **[Low] The cleanup job has no `@EnableScheduling` of its own.** `backend/src/main/java/vn/tsolve/console/config/SignupCodeConfig.java:106`. It runs because the search and ticket modules switch scheduling on for the whole application. If both were removed, codes would no longer be deleted, and no test would fail.
3. **[Low] The stored code hash has no salt.** `backend/src/main/java/vn/tsolve/console/service/impl/SignupTokens.java:41`. A person who can read the catalog can recover a 6-digit code by trying all million values. The spec asks for a hash only, and a code lives 10 minutes.
4. **[Low] A mail scanner that opens links uses up the "Verify" link.** This follows from AC-001.9. The browser that asked for the code still moves on by itself (AC-001.11).

## Assumptions made
- The review was done inline from the spec, the code and the CI logs. The code was written by Codex.
- No request was sent to staging, and no real DNS lookup was made.

## Test Report
See `task-9-signup-email-code-test-report.md`. Coverage was not measured.
