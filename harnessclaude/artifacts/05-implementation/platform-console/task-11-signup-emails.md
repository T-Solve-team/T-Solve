# platform-console Task 11 — Sign-up emails (KAN-591)

STORY-003 · Iteration 1 · `feat/KAN-591-platform-console-signup-emails` · `signup-emails` in-progress

## Hand-off (Task 11)
1. `SignupEmails` replaces `SignupCodeEmail`. `SignupCodeServiceImpl.request` calls `queueCode` after the catalog transaction commits. All three methods use `queuePlatform` and return false on queue failure. The single WARN omits the recipient, message contents and exception.
2. Task 10b (KAN-592, PR #633) can call `queueReceived(email, siteName)` after submit commits. Task 13 can call `queueRejected(email, companyName, reason)` after rejection commits and show “The email could not be queued.” on false. Both callers remain open.
3. The rejection link carries UTF-8 encoded `companyName` and `email` parameters on the base domain's `/signup` page. The current sign-up frontend does not read these parameters. Form refill needs a separate frontend change.
4. Approval uses the platform invitation alone. Failed provisioning sends no email. The helper documents both cases and exposes no methods for them.

## Checks (2026-12-21)
- Before the swap, the new failure test reproduced the exception escaping `request`. After the swap, Java 21 and JUnit Platform ran `SignupEmailsTest` and `SignupCodeServiceImplTest` against locally cached dependencies. All 22 tests passed.
- `mvn spotless:apply` scoped to the four Java files and `mvn spotless:check` passed. `mvn -q test -Dtest='SignupEmailsTest,SignupCodeServiceImpl*'` stopped before compilation because Maven could not write the missing jsoup 1.24.1 dependency to its cache.
- `SignupEmailOutboxIT` compiled. Docker was down, so the real outbox and committed-row checks await CI.
- `bun harnessclaude/hooks/sdd.ts trace platform-console STORY-003` reported 3/5 (exit 1). Tests cover AC-003.1, AC-003.3 and AC-003.4. AC-003.2 and AC-003.5 have only the class Javadoc in this task. Trace also flagged AC-013.13 elsewhere in the module's tests.
