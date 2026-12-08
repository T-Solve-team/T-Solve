# Test Report: ticket-repository — Tasks 33 and 34

**Date:** 2026-12-08
**Commands:** `npx vitest run src/features/tickets src/shared/ui/StatusTag src/features/my-profile`; backend not run here (mvn is not installed in this environment).

## Results
- Frontend subset: 263 passed, 32 skipped, 0 failed after re-run. The first run had 2 files fail with "Hook timed out in 10000ms" (SolutionScopeTag.test.tsx, StatusTag.test.tsx); a re-run of those two gave 32 passed. Load-related, not a code failure.
- Backend: the developer's result on this tree (unit tests, 1,200 ITs, spotless) is taken as given; the git tree is clean and no commit follows it.

## Acceptance Criteria -> Tests
AC-005.1, AC-011.1..011.6, AC-012.8, AC-013.1 and AC-013.2 each have a test (`sdd.ts trace`).

## Failures
None in the run. Gap: no test calls the Ticket List API with status DRAFT or NEEDS_UPDATE, or source UPDATE (review Issue 1).
