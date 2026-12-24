---
module: tracker
feature: jira-done-events
task: 50
verdict: pass
attempt: 1
date: 2026-12-23
reviewer: harnessclaude-reviewer
iteration: 3
---

# Review: tracker — Task 50: Publish "issue closed" and "issue reopened" for every move into or out of Done

## Summary
Independent evaluation of commit 33fe061a (KAN-587, PR 676) at HEAD 2ed9a1ae against spec.md STORY-019, TR6, TR8 and the Interface Contracts, and triage T5, AC-007.5 and AC-009.6. The code does what the four criteria say, and no consumer of the events or the enum breaks. Four Low findings, none blocking. Verdict: pass.

Tests ran on GitHub CI, not on this machine (local rule). The first CI attempt failed in `it-keycloak-b`; the rerun of that job passed. See Test Report.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `movedIntoDone` (IssueStatusChangesImpl.java:77) publishes `(key, CLOSED_IN_JIRA, null)` with or without a suggestion row and after a failed token expiry (row 127); it writes no outcome or timeline event. `movedOutOfDone` (:102) publishes `(key, false)` after Z days, for an Issue not closed by T-Solve, already REOPENED, or without a row (rows 123, 124). The AC-019.2 path publishes one event, with `wrongSuggestion` from the stored answer |
| Completeness | pass | AC-019.2, 019.3, 019.6 and 019.7 each have a named test; rows 123, 124, 127 and 128 are covered. Row 128 is asserted inside the AC-009.6 test |
| Correctness | pass | All backend CI jobs are green on 2ed9a1ae after one rerun. Events go through `CountdownTransactions.run`, so after-commit listeners fire; publish failures are logged with key and exception class only and never reach the webhook |
| Integration | pass | See the consumer trace below |

### Consumer trace (by reading the code)
- `triage` `IssueStatusListener`: ignores the outcome and sets `is_open` by issue key in a new transaction. Repeating it is harmless, and an unknown key updates no row. This delivers T5 and AC-007.5 for Issues a person closes.
- `ticket` `SolutionUseTrackerListener`: returns unless the outcome is SOLVED_AUTOMATICALLY with a Ticket, so CLOSED_IN_JIRA adds no "Used N times". Its unit test and IT loop over every enum value, the new one included.
- `jiraapp` `IssueUpdatedServiceImpl`: the only caller of both methods. It calls with the Workspace bound, after the status is recorded, and catches failures.
- Other publishers (`IssueAnswerServiceImpl`, `CountdownCloseStep`): unchanged. The second event for the same move is harmless to both listeners.
- No `switch` over `IssueOutcome` exists in main code. The `analytics` queries read the stored outcome, which can never be CLOSED_IN_JIRA.
- `ck_suggestion_outcome` (075-tracker-issue-assist.sql:25) does not list the value, and no code path stores it.
- `IssueAssistOutcome` in `frontend/openapi/tsolve-api.yaml` and the generated client do not list it; the PR changes no frontend file.
- `IssueAssistServiceImpl.outcomeFilter` (:391) answers 400 MSG06 for it (AC-009.6).

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-019`:
```
✓ AC-019.2  IssueStatusChangesImplTest
✓ AC-019.3  IssueStatusChangesImplTest
✓ AC-019.6  IssueStatusChangesImplTest
✓ AC-019.7  IssueStatusChangesImplTest
trace tracker (STORY-019): 4/4 acceptance criteria have a test
```
It also lists ids found in tests but not in the tracker spec: AC-001.72, AC-002.13, AC-002.16, AC-005.11, AC-005.15, AC-010.13, AC-022.5, AC-022.7. None of them belongs to STORY-019.

## Issues
None blocking.

1. **Low, stale order: `IssueStatusChangesImpl.java:136` (`finishReopen`).** If the hand-over of an eligible reopen meets Jira unavailable, "issue reopened" waits for the follow-up job. If a person moves the Issue back into Done before that job runs, CLOSED_IN_JIRA is published first and the late "issue reopened" then marks the Issue open in triage while it is Done in Jira. The late hand-over existed before this task; the wrong triage state is new, because a person's close now publishes. It lasts until the next Done move. Suggested fix: in the follow-up, skip the reopen when Jira shows the Issue in Done.
2. **Low, lost event: `IssueStatusChangesImpl.java:128`.** If the row lookup, the recording or the hand-over fails with anything other than Jira unavailable, "issue reopened" is not published and nothing retries it, so triage keeps the Issue closed. `movedIntoDone` does publish after such a failure. The spec does not cover this case and `neverThrowsIntoTheWebhook_E125` pins the current behaviour for the lookup.
3. **Low, documentation: `IssueOutcome.java:10`.** The comment says the value is never "offered by the API". `IssueAssistSummary.outcome` is typed `IssueOutcome`, so the springdoc document generated from the code would be expected to list CLOSED_IN_JIRA (inferred, not run). The hand-written contract the frontend uses does not.
4. **Low, test gap.** The tracker tests use a mocked publisher, and `IssueEmbeddingRepositoryIT` checks the triage listener with CLOSED_NO_RESPONSE. No test runs CLOSED_IN_JIRA from `movedIntoDone` through to `issue_embedding`. The listener does not read the outcome, so the risk is small.

## Assumptions made
- "Every move" (AC-019.6, AC-019.7) means every move `jira-app` reports. It skips Issues of inactive or unknown Projects, and a move out of Done for an Issue whose Done state T-Solve never recorded (`IssueUpdatedServiceImpl.java:120`). That code is unchanged by this task.
- An eligible reopen may publish later, from the follow-up job, when Jira is unavailable (design row 125). I read AC-019.2 as allowing this.
- CI evidence is accepted in place of a local run, as the dispatcher instructed.

## Test Report
CI run 51116812941 on 2ed9a1ae: attempt 1 failed only in `it-keycloak-b` (and the `backend` gate that depends on it); attempt 2 is green. Unit job: 5501 run, 0 failures; `IssueStatusChangesImplTest` 11/11 and `IssueAssistServiceImplTest` 23/23. Coverage not measured. See `task-50-jira-done-events-test-report.md`.
