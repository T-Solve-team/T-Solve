---
module: identity
feature: jira-sync-request-run
task: 62
verdict: pass
attempt: 1
date: 2026-12-14
reviewer: tsolve-code-reviewer
iteration: 2
---

# Review: identity — Task 62: jira-sync-request-run

## Summary
`JiraSync.requestRun()` is implemented by `JiraSyncServiceImpl` through the same `reserveAndOffer` path as "Sync now". `JiraSyncRunRepository.reserve()` now returns the run id. No Critical or High finding. Range: `origin/main..HEAD` (77eca958), worktree kan-552-id62.

## Criteria
| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-015.9: returns the id of the queued run, or of the run already queued or running |
| Completeness | pass | Single code path (`queueRun` calls `requestRun`), commit before offer, id returned on offer failure, retry bounded at 3 |
| Correctness | pass | JiraSyncRunIT 16/16, JiraSyncControllerTest 3/3, JiraSyncServiceImplTest 2/2 re-run by the reviewer, exit 0 |
| Integration | pass | Controller and OpenAPI untouched (still 202 with no body, `@PreAuthorize` Admin, AC-013.22 guard); one bean implements `JiraSyncService` and `JiraSync` |

## Stage 1 — spec compliance
| Criterion | Status | Evidence |
|-----------|--------|----------|
| AC-015.9 id of the queued run | PASS | `requestRunQueuesOneRunAndReturnsItsId` |
| AC-015.9 id of the run already queued or running | PASS | `requestRunReturnsTheQueuedOrRunningRunId` (second call while QUEUED, third from inside a RUNNING run; one row, one enqueue) |
| "Exactly as AC-013.2" (one path, no second run) | PASS | `JiraSyncServiceImpl.java:49-56`; `concurrentRequestRunAndSyncNowShareOneRunId_AC_015_9_AC_013_2` (2 x requestRun + Sync now at once: 1 row, 1 enqueue) |
| Reservation committed before the offer | PASS | `JiraSyncServiceImpl.java:66` own `transactions.execute`; offer in a second transaction |
| Id returned when the offer fails | PASS | `requestRunReturnsTheIdWhenTheOfferFails` (run stays QUEUED, enqueued=false, the recurring tick offers it) |
| Bound Workspace only | PASS | `requestRunUsesOnlyTheBoundWorkspace`; unit test `requestRunThrowsWhenNoWorkspaceIsBound` |
| AC-013.2 / AC-013.22 unchanged | PASS | `JiraSyncController` not in the diff; the 3 controller tests and the 13 earlier JiraSyncRunIT tests are unchanged and green |

## Concurrency analysis (READ COMMITTED)
`reserve()` (`JiraSyncRunRepository.java:38-56`): (1) `INSERT ... ON CONFLICT ((true)) WHERE status IN (...) DO NOTHING RETURNING id`; (2) if no row, a new `SELECT` of the in-flight row; (3) if that is empty, retry, at most 3 times.
- A concurrent uncommitted in-flight insert makes statement (1) wait on the unique index, then do nothing once it commits. Statement (2) is a fresh snapshot under READ COMMITTED and sees that row. Correct.
- If the other transaction rolls back, (1) inserts. Correct.
- The window between (1) and (2) in which the in-flight run finishes is handled by the loop; `requestRunInsertsAgainWhenTheInFlightRunFinishes` forces that interleaving through a second connection and checks a new id, and that the exhausted path throws after 6 queries (3 attempts x 2).
- At most one in-flight row exists (the partial unique index), so the unordered `SELECT` returns 0 or 1 row; `queryForList` returns a list, so there is no empty-result exception.
- The returned id is that of a committed row: a run found in (2) is committed by definition; a run inserted in (1) is committed when `transactions.execute` returns.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace identity STORY-015` (in this worktree): 8/10. AC-015.9 covered by JiraSyncServiceImplTest and JiraSyncRunIT. AC-015.8 (Task 61) and AC-015.10 (Task 63) are uncovered here by design.

## Issues
No Critical or High.

Informational:
- Low — `JiraSyncServiceImpl.java:66` — `Objects.requireNonNull(transactions.execute(...))` can only fail if `reserve()` returned null, which it cannot; a harmless guard for the `execute` signature.
- Low — `JiraSyncRunRepository.java:38` — the 3-attempt bound is a design choice, not a spec requirement (the design.md note about that was reworded in this diff). Acceptable; the exhausted path (`IllegalStateException`) is tested.
- Low — `JiraSyncServiceImplTest.java:41-48` — verifies `requestRun()` on a spy; it works only because `queueRun` calls `this.requestRun()`. Brittle if `queueRun` is later routed through a proxy.
- Note — `queueRecurringRun()` still discards the id; correct, nothing needs it.
- Note — the design.md edit is identical in the Task 61 branch and merges cleanly.

## Test Report
Run by the reviewer: `mvn -B verify -Dit.test=JiraSyncRunIT -Dtest=JiraSyncControllerTest,JiraSyncServiceImplTest` in `backend/`: JiraSyncRunIT 16/16, JiraSyncControllerTest 3/3, JiraSyncServiceImplTest 2/2, exit 0. Details: `task-62-jira-sync-request-run-test-report.md`. Full `verify` not re-run: the main session reports it green with spotless applied, and the tree is clean at 77eca958.
