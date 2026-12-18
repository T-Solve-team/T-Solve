---
module: tracker
feature: countdown-schedule
task: 32
verdict: pass
attempt: 3
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 32: Countdown schedule, working time and pause

## Summary
This is the final independent evaluation of iteration 2 (KAN-544) against the current code (origin/main 69b25102). It includes the later fixes #525 and #528–#534. The earlier per-PR verdicts were not copied: I re-read the code against spec.md and re-ran the tests. Re-checked after #528 and the attempt-2 fixes (FOR UPDATE resume, projections, claim conditions). The schedule, pause and shift logic meet AC-018.3, AC-018.6 and AC-018.7. Verdict: pass, with one Medium finding to schedule.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `CountdownServiceImpl.tick` (CountdownServiceImpl.java:118-140): with no WorkingHours bean it does nothing. A Suspended Workspace, or no Jira account / a 401, sets the pause marker. Resume shifts the running rows once, by `between(paused_since, now)` under a row lock (lines 221-257). PENDING rows become REMINDER_DUE only while AutoClose is on. Due rows are taken oldest first, at most 50, within the 10-minute budget, each claimed conditionally for 12 minutes; each row has its own try/catch |
| Completeness | pass | Rows 86, 89, 90, 91, 92, 106 and 107 are tested. CountdownPauseListener and its test do not exist because platform KAN-240 has not landed (deferred, external dependency). The `isSuspended()` backstop covers AC-018.6 until then |
| Correctness | pass | Every test of this task passes on the current code (see the test report); spotless is clean |
| Integration | pass | No WorkingHours or WorkspaceSuspension bean exists in main code yet (workspace Task 18), so the tick currently does nothing in production by design (deferred, external dependency) |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-018 STORY-020 STORY-021`: **18/18 acceptance criteria have a test**. Spurious ids found in tests but not in the spec: AC-001.72, AC-002.13, AC-002.16, AC-010.13 (outside these tasks).

This task:
```
✓ AC-018.3  CountdownServiceImplTest, IssueAssistPortsTest, IssueAssistContextIT, SuggestionResultRepositoryIT
✓ AC-018.6  CountdownServiceImplTest, SuggestionResultRepositoryIT
✓ AC-018.7  CountdownServiceImplTest, IssueAssistPortsTest
```

## Issues
320

## Assumptions made
- Finding 1 is rated Medium and not blocking because the design prescribes the release and no AutoCloseSettings bean exists yet. **Open judgment call for the user:** fix it now (design change) or before project-integration ships AutoClose settings.

## Test Report
Full tracker run on origin/main 69b25102: surefire 586/586 and failsafe 586/586 pass, spotless:check clean, IssueAssistNotificationBridgeTest 9/9. Details are in the test report. See `task-32-countdown-schedule-test-report.md`.
