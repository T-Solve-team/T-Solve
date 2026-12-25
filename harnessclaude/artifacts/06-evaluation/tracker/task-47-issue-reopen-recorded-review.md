---
module: tracker
feature: issue-reopen-recorded
task: 47
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
iteration: 3
---

# Review: tracker — Task 47: Record a reopen from Jira; expire tokens on Done

## Summary
Independent evaluation of KAN-543 (PR #556, squash commit 99e295df on main) against `artifacts/03-modules/tracker/spec.md`. The edge rows come from `04-plans/tracker/iteration-3/design.md`. I judged from the spec, the diff, the tests and CI only. `IssueStatusChangesImpl`: `movedIntoDone` expires unused answer tokens (TR3). `movedOutOfDone` acts only for an Issue whose outcome is SOLVED_AUTOMATICALLY or CLOSED_NO_RESPONSE and that moved within `tsolve.tracker.reopen-days` (`TRACKER_REOPEN_DAYS`, default 7, in application.yml and .env.example) of `closed_at`. It records REOPENED (dedupe `reopened:<closed_at>`, so a second close gives a new reopen), hands over with outcome REOPENED, and publishes `IssueReopenedEvent(key, wrongSuggestion = answer was SOLVED)` in a transaction, so listeners run after commit. It makes no Jira transition. jira-app's `IssueUpdatedServiceImpl` calls it once per status change in the Workspace and never fails the webhook. A hand-over with Jira unavailable goes to the follow-up job (E125). This meets AC-019.2, 019.3 and 019.6. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-019.2, 019.3 and 019.6 and TR3 hold |
| Completeness | pass | IssueStatusChangesImplTest (9) and 4 new IssueUpdatedServiceImplTest cases (`tellsTheTrackerOfAMoveIntoDone_TR3`, `tellsTheTrackerOfAMoveOutOfDone_AC_019_2`, `tellsTheTrackerNothingForAMoveBetweenOpenStatuses_AC_019_6`, `stillAnswersTheWebhookWhenTheTrackerFails_E125`). jira-app AC-005.x tests stay green |
| Correctness | pass | CI green |
| Integration | pass | `IssueStatusChanges` and `IssueReopenedEvent` shapes as in Interface Contracts. The jira-app module calls the tracker's service interface only |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-019`:
```
trace tracker (STORY-019): 3/3 acceptance criteria have a test
  ✓ AC-019.2  IssueStatusChangesImplTest
  ✓ AC-019.3  IssueStatusChangesImplTest
  ✓ AC-019.6  IssueStatusChangesImplTest
```
Ids in tests but not in the spec (outside these tasks): AC-001.72, AC-002.13, AC-002.16, AC-005.11, AC-010.13, AC-022.5, AC-022.7.

## Issues
None blocking.

- Informational: `backend/src/main/java/vn/tsolve/jiraapp/service/impl/IssueUpdatedServiceImpl.java:120`. A move out of Done is detected only from the status jira-app recorded earlier (`before.recorded()`). Unlike the move into Done (`wasDone(…, change.from())`, line 109), it has no fallback to the event's `from` status, so a reopen is missed when the earlier "into Done" webhook was never recorded. Consider the same fallback.
- Informational: the follow-up drop of `AnswerFollowUpQueue.java:77` (Task 44, Issue 4) also applies to a deferred reopen hand-over.

## Assumptions made
- Test evidence is the CI of PR #556 (the project rule forbids a local Maven build). The code of these files is the same on the evaluated checkout as in 99e295df.
- Coverage: the spec sets no threshold. CI publishes none, so none is reported here. The developer's commit message claims 98% instruction and 100% branch unit coverage of the changed lines; I did not verify this. Open judgment call: is that acceptable without a measured report?
- Task 46 (web answer page) is out of scope. The page parts of AC-017.3 and AC-017.4 ("the answer page SHALL show …") are judged only as far as the API supports them.

## Test Report
CI run 49369981732: every backend job passed (unit 5003/0, IT shards 37 + 31 + 438 + 1067 / 0 failures, spotless clean), and frontend and gitleaks passed. See `task-47-issue-reopen-recorded-test-report.md`.
