---
module: identity
feature: jira-sync-finished-event
task: 63
verdict: pass
attempt: 1
date: 2026-12-14
reviewer: tsolve-code-reviewer
iteration: 2
---

# Review: identity — Task 63: Publish JiraSyncFinished after a succeeded run

Range: `b1fc6232` (one commit on top of Task 62, `77eca958`). Files: `JiraSyncJobHandler.java`, `JiraSyncRunIT.java`, `JiraSyncJobHandlerTest.java` (new).

## Summary
The handler change is small and matches AC-015.10 and Task 63. The success transaction now returns `true` only when `lockAttempt` held and `succeed` ran. The event is published after `TransactionTemplate.execute` has returned, so the commit is done and no transaction is open. The publication has its own `try/catch (RuntimeException)` that logs only the class name, so a listener failure cannot reach `fail(...)`. No Critical findings. Three informational notes.

## Stage 1 — Spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-015.10 event after commit of a SUCCEEDED run | PASS | `JiraSyncJobHandler.run`: `succeeded` set by the success tx, `publishFinished` after it; IT `publishesJiraSyncFinishedOnceAfterTheSucceededRunCommits_AC_015_10` reads status `SUCCEEDED` from a new connection inside the listener and asserts `transactionActive=false` |
| 2 | AC-015.10 none for FAILED | PASS | `publishesNothingForAFailedJiraRead` (429 and missing token), `publishesNothingWhenReconciliationRollsBack`; both also assert `project_sync_outcome` is empty and `TrackerProjectService` untouched |
| 3 | No event when claim or lockAttempt is false | PASS | `publishesNothingWhenTheClaimOrAttemptLockIsLost` covers both branches (`verifyNoInteractions(events)`) |
| 4 | Listener exception leaves run SUCCEEDED | PASS | `keepsTheRunSucceededWhenAListenerThrows`: `fail` never called, one WARN with class name only, no "Jira sync failed", no ids, no stack trace |
| 5 | Bound workspaceId | PASS | `scope.currentWorkspaceId()` read first in `execute`; `publishesTheEventOfEachWorkspaceWithItsOwnId` runs ACME and BETA concurrently with a latch and checks each event and the listener's bound workspace |
| 6 | AC-013.1 / AC-013.2 runs (scheduled and Sync now) | PASS | `publishesAfterScheduledAndSyncNowRuns_AC_015_10_AC_013_1_AC_013_2` |
| 7 | Edge I2-13 warning-only run, zero changes | PASS | first IT, second run (`LAST_ADMIN_REMOVED_FROM_JIRA`, all counts 0) |
| 8 | Edge I2-18 ITs that run the job do not reach Jira | PASS | `JiraSyncRunIT` has `@MockBean TrackerProjectService` returning `found(List.of())`. `JiraUserReconciliationIT` and `ProjectHandoverIT` call the reconciler directly (no handler), so they publish nothing and need no mock; the main session ran both green |

Test names match the task list exactly.

## Criteria
| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Rows 1-7. `succeeded` is only set when the tx returns true. If the commit itself throws, the `RuntimeException` branch runs `fail(...)` and nothing is published. |
| Completeness | pass | Every Task 63 bullet and test is present. |
| Correctness | pass | Main-session runs green (see test report). I could not re-run: Maven is not on this machine's PATH (see test report). |
| Integration | pass | The consumer `ProjectSyncListener` is unchanged. The real listener runs in `JiraSyncRunIT` and writes `project_sync_outcome` per workspace. `JiraSyncFinished` is unchanged. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace identity STORY-015`:
```
✓ AC-015.1..AC-015.7, AC-015.9, AC-015.10
✗ AC-015.8  no test under this module's paths
trace identity (STORY-015): 9/10 acceptance criteria have a test
```
AC-015.8 belongs to Task 61 (`assignable-accounts-read`), not to this task; its test file is not in this stack. AC-015.10 has `JiraSyncJobHandlerTest` and `JiraSyncRunIT`. Task 63's verification line lists AC-015.8 too, so it goes green when Task 61 lands.

## Issues
No CRITICAL findings. Informational, ranked:

1. `backend/src/main/java/vn/tsolve/identity/service/impl/JiraSyncJobHandler.java:57,79` — the event is published inside `runs.withExecutionLock`, so `ProjectSyncListener` (a synchronous Jira `listProjects()` read plus its own writes) runs while the dedicated lock session connection and the advisory lock are held. Acceptable: the design accepts it, the lock session already stays held across the Jira user read, and it keeps the one-event-per-run guarantee. Cost is one extra pooled connection held for the listener's duration. Fix (optional): note it in the class Javadoc; move the publish out of the lock only if pool pressure shows up.
2. `backend/src/test/java/vn/tsolve/identity/JiraSyncRunIT.java:~910` — `preferRoutingTestContext` looks up the bean definition `"threadLocalTenantContext"` by name. It breaks on a rename (`NoSuchBeanDefinitionException` at context start). Fix: look up by type, or rely on a `@Primary` bean only.
3. `backend/src/test/java/vn/tsolve/identity/service/impl/JiraSyncJobHandlerTest.java` (claim/lock test) — the second half reuses the same mocks after `verifyNoInteractions`, so one test covers two cases. It is correct but clearer as two tests. A timed-out Jira read is not tested separately; it takes the same `JiraDirectoryUnavailableException` path as the 429.

Edge I2-17 (process dies between commit and publish) is documented as accepted in the design and is not handled in code. That is as designed.

## Test Report
See `task-63-jira-sync-finished-event-test-report.md`.
