# Test Report: platform-console — Task 4: workspace-load-api

**Date:** 2026-12-17
**Commands:** `mvn -B spotless:check verify "-Dtest=vn/tsolve/console/**/*Test,vn/tsolve/identity/session/*Test" "-Dit.test=ConsoleOverviewIT,WorkspaceAccountReaderIT,OperatorAuditIT"` (an area run; the card forbids a local full suite. The full suites run in CI on the PR). Log: scratchpad `kan551-review-area.log`.

## Results
- Unit: Total 153 · Passed 153 · Failed 0 · Skipped 0
- IT: Total 7 · Passed 7 · Failed 0 (ConsoleOverviewIT 1, OperatorAuditIT 5, WorkspaceAccountReaderIT 1)
- Spotless check: pass · Compile: pass · BUILD SUCCESS, 3:47 min
- Task 4 classes: WorkspaceLoadServiceImplTest 12/0, ConsoleWorkspaceControllerTest 7/0, ConsoleRestClientsTest 1/0,
  SessionConfigConsolePathsTest 2/0, WorkspaceAccountReaderIT 1/0

Developer's verify (card): `spotless:check test` 5170 run, 0 fail; ITs WorkspaceAccountReaderIT + OperatorAuditIT 6/0.
It ran on the uncommitted tree at 16:37. The commits at 16:39 hold that tree, and the reviewer's area run above is
later than both.

## Coverage
No coverage command in the backend checks, and the spec sets no threshold. Not measured.

## Acceptance Criteria → Tests
`bun harnessclaude/hooks/sdd.ts trace platform-console STORY-006 STORY-007` → 12/12 acceptance criteria have a test
(STORY-007 rows: AC-007.1–AC-007.10 all ✓; see the review's Traceability).

## Failures
None.

## Notes
- The ERROR lines in the log come from the identity session tests (Redis and database outage cases); they are expected
  output, not failures.
- The outage cases (timeout, 503, one query error, no URL) use MockRestServiceServer; no test runs a really slow
  Prometheus (review Issue 1).
- `WorkspaceLoadIT` from tasks.md is replaced by `WorkspaceAccountReaderIT`. The load service is wired with Spring in
  `ConsoleOverviewIT`.
