---
module: wiki
feature: wiki-confluence-sync
task: 27
verdict: pass
attempt: 2
date: 2026-12-19
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: wiki — Task 27: Synchronisation job and Sync now

## Summary
Attempt 2 reviews the BUG-531 fix `default@871d37d9` (range `7835f4c9~2..871d37d9`) against STORY-009, mainly AC-009.5, AC-009.6 and AC-009.15.

The attempt-1 CRITICAL is resolved:
- `unlink` now takes the link row (`lockBySpaceId`, PESSIMISTIC_WRITE) before the Space row (`lockActiveSpace`, `FOR UPDATE OF s`).
- A sync's write phase uses the same order. It locks the link row (`lockById`), and its `wiki_document` inserts then take the Space row `FOR KEY SHARE` through the foreign key.
- Possible outcomes:
  - The unlink arrives during the write phase. It waits on the link row, then deletes the pages that were just committed.
  - The unlink commits first. `write` finds no link and stores nothing; `fail` and the claim also find no row.
- In both cases the Space ends with no document and no link (AC-009.15).

The bug log entry corrects the attempt-1 mechanism. The old code did not leave pages behind. It deadlocked, because the run's insert waits on the Space row that the unlink already held `FOR UPDATE`. The fix covers both readings.

`replaceCredential` now writes under the link-row lock. This also resolves attempt-1 issue 3 (a stale `sync_state` being overwritten).

The fix adds no new deadlock (lock-order analysis below). Verdict: pass.

### Lock-order analysis (every path that takes the link row or the Space row `FOR UPDATE`)
| Path | Locks, in order | Cycle with sync or unlink? |
|------|-----------------|----------------------------|
| Sync claim `links.start` (handler:94-95) | link row (UPDATE), short tx | No. Holds no Space lock |
| Sync `write` (handler:137-211) | link row, then Space `FOR KEY SHARE` (FK on insert) | Same order as unlink |
| Sync `fail` (handler:222) | link row only | No |
| `unlink` (service:131-142) | link row, then Space `FOR UPDATE`, then deletes documents | Same order as write |
| `replaceCredential` (service:122-126) | link row only | No |
| `link` (service:92-97) | Space `FOR UPDATE`, then inserts the link | No: needs no existing link, so no sync or unlink holds a link row for that Space. A concurrent unlink makes `requireLinkable` throw 409 |
| `queue`/`reserve`/`release` (service:166-183) | link row (UPDATE), short tx | No Space lock |
| `WikiFolderServiceImpl:136`, `WikiUploadServiceImpl:161` | Space `FOR UPDATE`; `isConfluenceLinked` is a plain read | No. They never wait on the link row, so a waiting sync or unlink only queues behind them |
| `UserCreationRepository:57`, `UserRoleUpdateRepository:68` | Space rows `FOR UPDATE ORDER BY space_id` | No. They never touch the link row |

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-009.15 holds for an unlink during the read phase and during the write phase. AC-009.5/AC-009.6 are unchanged: reservation and claim are untouched, and `replaceCredential` no longer overwrites `sync_state` |
| Completeness | pass | Every AC owned by Task 27 has a named test. The new IT names BUG-531 and AC-009.15 |
| Correctness | pass | Targeted suites green, twice (Test Report). No new deadlock found |
| Integration | pass | No interface change. One repository method was added (`lockBySpaceId`) |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace wiki STORY-009`: 21/22.
- Every AC owned by Task 27 is covered: AC-009.5 to AC-009.11, AC-009.14, AC-009.15 and AC-009.16.
- AC-009.15: WikiConfluenceControllerTest, WikiConfluenceServiceImplTest, WikiConfluenceSyncIT (now with `anUnlinkDuringTheWritePhaseLeavesNoPageBehind_BUG_531_AC_009_15`).
- AC-009.21 has no test under the module paths. Task 27 does not own it (see Assumptions).

## Issues
No blocking issue.

Informational (does not block):
1. `backend/src/test/java/vn/tsolve/wiki/WikiConfluenceSyncIT.java:396-402`: the new IT takes about 6 s in both of my runs (5.998 s, 5.94 s). The other tests take about 0.3 s. So the `pg_stat_activity WHERE wait_event_type = 'Lock'` poll most likely never sees the unlink waiting, and the 5 s fallback releases the write phase.
   - The interleaving is still exercised: the write phase holds the link row for those 5 s, so the unlink reaches its lock wait.
   - The developer reports in BUG-531 that the IT fails with `deadlock detected` on the old code. That is consistent with this, but I did not verify it myself (I may run only the given command).
   - Fix: poll `SELECT count(*) FROM pg_locks WHERE NOT granted` (or `pg_blocking_pids`) instead, and fail the test if no waiter appears. The test then proves the overlap, and its cost drops from about 6 s to under 1 s (AGENTS.md §8, keep the CI fast).
2. `WikiConfluenceSyncJobHandler.java:108`: carried over from attempt 1, issue 2. An exception in the write transaction leaves the link `RUNNING` with no failure recorded until the stale takeover.
3. Attempt-1 issues 4 to 7 are unchanged: restriction lift not counted, whole space read into memory, binding error names the property, no Active re-check in the job. They remain informational.

## Previous attempt
Attempt 1 (fail):
- Issue 1, CRITICAL, unlink vs write-phase race (AC-009.15): **resolved** by `871d37d9`. The real failure was a deadlock, not leftover pages (BUG-531).
- Issue 3, `replaceCredential` without a lock: **resolved** by the same commit (`lockBySpaceId`).
- Issues 2 and 4 to 7, informational: open, listed above.

## Assumptions made
- AC-009.21's missing trace is not counted against Task 27. It belongs to KAN-499, and the test report says its test is named `AC-002.16` in `audit-filters.test.ts`. Judgment call for the user: it does not block this task, but it must be closed before the module completes.
- Informational issue 1 does not block. The fix itself is correct by lock-order analysis, and the IT does exercise the overlap. The user may require the stronger poll before the merge.
- I did not run the IT against the pre-fix code. The claim that it fails there comes from the bug log.

## Test Report
See `harnessclaude/artifacts/06-evaluation/wiki/task-27-wiki-confluence-sync-test-report.md` (main session full run at `adcf1a7e`, plus the developer's BUG-531 runs).

Run by the reviewer at `871d37d9`, twice, with exit code 0 both times:
`cd backend && mvn -q verify -Dtest=WikiConfluenceServiceImplTest -Dit.test=WikiConfluenceSyncIT`
- WikiConfluenceServiceImplTest: 21/21 passed.
- WikiConfluenceSyncIT: 12/12 passed. The BUG-531 test took 5.998 s and 5.94 s.

Not run: the full `mvn verify` (local rule: it runs on CI) and spotless.
