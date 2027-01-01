---
module: platform-console
feature: attempt-read-api
task: 28
verdict: pass
attempt: 2
date: 2027-01-01
reviewer: Claude Code (tsolve-code-reviewer, for Hiếu)
iteration: 1
---

# Review: platform-console — Tasks 26, 27, 28 and platform Task 41: Creation progress and errors (KAN-726)

Scope of attempt 2: the fixes only, `b77dc918d..ecc4e56d7` on PR #946. Attempt 1 judged the rest at `b77dc918d`. The
features are `progress-screen` (26), `attempt-record-api` (27), `attempt-read-api` (28) and platform
`provisioning-progress-report` (41). AC-013.11, AC-013.12 and platform AC-013.37 belong to KAN-727.

## Summary
All eight findings of attempt 1 are fixed, each with a test or an existing guard that covers it. The fixes cause no
regression that I could find, and CI is green. Two Low findings are new; neither blocks the merge.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `KEYCLOAK_NO_ANSWER` and `DATABASE_WRITE` are now reported from the real classes. Two Low findings below |
| Completeness | pass | Every criterion in scope has code and a test; nothing extra |
| Correctness | pass | All 17 CI checks pass on `ecc4e56d7` |
| Integration | pass | CI job `infra` passes; the seed reset names both new tables |

## Findings of attempt 1

| # | Bug | Status | Evidence |
|---|---|---|---|
| 1 Critical | BUG-833 | Fixed | `infra/compose.staging.yml:43`; the KAN-563 check of `service-env.test.sh` passes |
| 2 Critical | BUG-834 | Fixed | `run-seed.sh:130` and `:174`. The new check fails with the old script and passes with the new one. The same `TRUNCATE` list succeeded on PostgreSQL 16 in attempt 1 |
| 3 Critical | BUG-835 | Fixed | `KeycloakAdminClient.java:313` passes the cause; the test uses the real client and a closed port |
| 4 Medium | BUG-836 | Fixed | `SignupsPage.tsx`: invalidation in `onSettled` and `key={progressOf.signupId}` |
| 5 Medium | BUG-837 | Fixed as decided | The mocks record an attempt on approve only |
| 6 Low | BUG-838 | Fixed | `ProvisioningLock.java:82` throws `DataAccessResourceFailureException` |
| 7 Low | BUG-839 | Fixed | `SignupsPage.tsx:302` passes the error only when there is no data; a failed page change still shows the error state |
| 8 Low | BUG-840 | Fixed as decided | `SignupProgressDrawer.tsx:33`; three cases tested |

## Side effects checked
- **Changed exception types:** no caller catches `IllegalStateException` from the lock or the Keycloak client. The sign-in
  provisioner, `WorkspaceProvisioningService`, `OpsRunner` and `SeedRunner` catch `RuntimeException` or their own types.
- **Disclosure:** the new cause does not reach a log or an answer. `withoutMessage` strips it from the main failure, and
  the callers log only class names, also for the suppressed undo failures.
- **Bug ids:** BUG-833 to BUG-840 are free on `origin/main`, which ends at BUG-832. The branch merges into it without
  conflict.

## Traceability
- `sdd.ts trace platform-console STORY-013`: 11/13 (AC-013.11 and AC-013.12 are KAN-727).
- `sdd.ts trace platform STORY-013`: 36/37 (AC-013.37 is KAN-727).

## Issues

### Critical, Medium
None.

### Low (do not block)
1. **`frontend/src/features/platform-console/components/SignupProgressDrawer.tsx:108` — a creation that has just started
   can read "Not finished".** The word comes from the list row, which still says PENDING_APPROVAL until the next poll. An
   Operator who presses Approve and opens Progress at once sees "Not finished" for up to one interval (3 s by default),
   although the Sign-up is PROVISIONING. Found by reading, not run.
   Fix: in `SignupsPage.tsx`, also treat the Sign-up as being created while its own approve is pending.
2. **`frontend/src/features/platform-console/pages/SignupsPage.tsx:302` — a lasting outage is silent.** When every poll
   fails, the rows and "Step: …" stay as they were, with no sign that they are old. This follows from the fix that attempt
   1 proposed; that fix was right for one failed poll. Found by reading, not run.
   Fix: keep the rows and show a small "could not refresh" notice with Retry while `list.isError`.

## Notes
- If the end of an attempt could not be saved (AC-013.4) and the Sign-up is approved again, the old attempt and the new
  one both read "Running" while the second creation runs. The decided rule says this literally, so it is not counted as a
  finding. Limiting "Running" to the newest attempt would avoid it.
- The two accepted readings of the spec (AC-013.5 after a 409, 500 or network error; the seed reset against AC-013.3) and
  the "Running" / "Not finished" rule are not in `spec.md` yet.
- The two Low findings are not in `docs/bug-log.md`.

## Assumptions made
None beyond the decisions on the card.

## Proposed status
`passing` for `progress-screen`, `attempt-record-api`, `attempt-read-api` and platform `provisioning-progress-report`. The
card does not ask for a status change, so none was made. All four still read `pending` in `progress.json`.

## Test Report
See `task-28-attempt-read-api-test-report.md`.
