---
module: tracker
feature: issue-handover
task: 27
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 27: Hand an Issue to a Resolver

## Summary
This is the final independent evaluation of iteration 2 (KAN-544) against the current code (origin/main 69b25102). It includes the later fixes #525 and #528–#534. The earlier per-PR verdicts were not copied: I re-read the code against spec.md and re-ran the tests. The hand-over follows AC-021.1, AC-021.2 and AC-021.5 with OD2, OD3 and OD4. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `IssueHandoverImpl.handOver` (IssueHandoverImpl.java:99-211) keeps the current assignee and tells the linked Resolver. Otherwise it assigns the default Resolver through ResolverJiraAccounts and tells them. Otherwise it leaves the Issue unassigned and tells every Resolver, or tells the PMs ISSUE_ACTION_FAILED when there is none (row 73). A refusal or a missing Jira id keeps the Resolver, records ACTION_FAILED with the reason and tells the PMs (row 71). A 503 on the read rethrows with nothing recorded (row 72). It never runs in a transaction |
| Completeness | pass | Rows 69–73 and 'outcome null keeps it' are tested |
| Correctness | pass | Every test of this task passes on the current code (see the test report); spotless is clean |
| Integration | pass | Called by the stop check (Task 33) and the close step (Task 35); notifications go through IssueAssistNotifier |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-018 STORY-020 STORY-021`: **18/18 acceptance criteria have a test**. Spurious ids found in tests but not in the spec: AC-001.72, AC-002.13, AC-002.16, AC-010.13 (outside these tasks).

This task:
```
✓ AC-021.1 / AC-021.2 / AC-021.5 / AC-021.7  IssueHandoverImplTest
```

## Issues
270

## Assumptions made
- An assignee with no T-Solve link (row 70) is kept and nobody is told; the timeline gets reason ASSIGNEE_NOT_IN_TSOLVE. I read AC-021.1 'tell the Resolver' as void when the Resolver is not a T-Solve account.

## Test Report
Full tracker run on origin/main 69b25102: surefire 586/586 and failsafe 586/586 pass, spotless:check clean, IssueAssistNotificationBridgeTest 9/9. Details are in the test report. See `task-27-issue-handover-test-report.md`.
