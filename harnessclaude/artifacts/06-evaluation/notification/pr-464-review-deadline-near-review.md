---
module: notification
feature: pr-464 (review-deadline-near)
task: KAN-557 REVIEW_DEADLINE_NEAR sender in JOB-02 (ticket-review AC-020.4, AC-020.5, D-R8; notification N4)
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
---

# Review: notification, PR #464 (KAN-557), review deadline notice from JOB-02

## Summary
MERGE. Expiry commits in its own `@Transactional` bean before the notice step; the notice step catches every RuntimeException itself, so nothing rolls back the expiry or schedules a retry. No blocking finding. Three non-blocking findings and one judgment call (below).

## Criteria
| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-020.4 and AC-020.5 implemented; dedup by `deadline-near:<ticket>:<dueDate>` (unique index recipient/type/target/event_key); PMs from `ProjectRoles.projectManagers`, empty set skipped. |
| Completeness | pass | Property default 1 (blank/unset), invalid value throws at bean construction (API and worker profiles); `.env.example` and `application.yml` updated. |
| Correctness | pass | 5 unit classes (27 tests) and NotificationSenderPortsIT (20 tests) green; `spotless:check` green. |
| Integration | pass | Bridge in `vn.tsolve.integration`; `review` imports no `notification` class (grep); no ArchUnit in the repo, so the boundary is by convention and matches the sibling notifiers. |

## Traceability
`sdd.ts trace ticket-review STORY-020`: AC-020.4 and AC-020.5 covered; AC-020.1 to 020.3 uncovered by path (other PRs, not this task).

## Issues
1. (non-blocking) ReviewExpiryRepository.java:18-35 and NotificationSenderPortsIT: the new query's `d.status = 'ACTIVE'` filter has no test (no inactive Department fixture). Add one ticket under an inactive Department to the IT and assert zero notices.
2. (non-blocking) ReviewExpiryRepository.java:43-56: spotless reformatted `expireOverdue` (unrelated lines in the diff). Harmless; mention it in the PR or revert the churn.
3. (non-blocking) ReviewDeadlineServiceImplTest / IT: the Friday and weekend cases are checked against a mocked repository only; the IT runs on a Wednesday. Acceptable because weekend due dates cannot exist under D-R8; no action required.

## Judgment call: "N working days away" vs "after today and at most N working days ahead"
Not a blocker; a literal deviation that is safe. For the default N=1 the two readings give the same set (a due date is always a working day, so Friday's range ends on Monday). They differ only for N>1: a ticket 1 working day from due is told on its first run under the range, but never under an exact match; the range also recovers a missed night. The once-per-due-date key stops repeats. Recommend: keep the code, and ask the user to confirm with a one-line spec edit ("at most N working days away"). A ticket due today is not told.

## Assumptions made
- The range reading above is accepted pending the user's one-line spec confirmation.
- "Today" uses JOB-02's fixed Asia/Ho_Chi_Minh zone and the Mon-Fri stand-in (pre-existing for expiry; D-R8 asks for the Workspace time zone and WorkingHours, a known follow-up).

## Test Report
Unit: ReviewDeadlineNearNotifierTest 2, ReviewDeadlineNoticeDaysTest 6, ReviewDeadlineServiceImplTest 2, ReviewExpiryJobHandlerTest 12, WorkingDaysTest 5, all pass. `mvn verify -Dit.test=NotificationSenderPortsIT`: 20 pass. `mvn spotless:check`: pass. Full verify not re-run (developer reports 1314 tests green; single commit e7957f25, no later changes).
