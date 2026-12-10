# Test Report: tracker — Task 31: jira-countdown-client

**Date:** 2026-12-10
**Commands:** `mvn -q -B test -Dtest=JiraClientCountdownTest` (in `backend/`), attempted

## Results
- My run: not executed. `mvn` is not on the PATH of the review shell (exit 127); no log produced.
- Evidence read instead: `backend/target/surefire-reports/vn.tsolve.tracker.client.JiraClientCountdownTest.txt` in the
  worktree: `Tests run: 24, Failures: 0, Errors: 0, Skipped: 0` (file time 19:21, the developer's run).
- Developer's run (card): 276 unit tests incl. JiraClientCountdownTest 24, SuggestionResultRepositoryIT,
  ConventionGuardIT: all pass. Not re-run by me.
- Typecheck/lint: `mvn spotless:check` is part of the developer's `mvn verify`; not re-run.

## Coverage
Not measured; the spec sets no threshold.

## Acceptance Criteria → Tests
```
✗ AC-018.1, 018.2, 018.4, 018.5, 018.7  "ambiguous" with the workspace module (JiraClientCountdownTest names them)
✓ AC-018.3  IssueAssistPortsTest, IssueAssistContextIT
✗ AC-018.6, 018.8  no test (later tasks)
trace tracker (STORY-018): 1/8 acceptance criteria have a test
```

## Failures
None seen.

## Notes
- The test class names every Task 31 test line; see the review's mapping table.
- Tests use a `MockRestServiceServer`: no clock, no sleep, no Docker.
