---
module: import-ticket-list
feature: ai-fill-workspace-limit
task: 42
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 42: One AI fill per Workspace

## Summary
Commit `9cf30c7b`, judged at HEAD `f3dbfba5`. A start takes a transaction advisory lock, then the lock of its own preview, then checks the other running AI fills. Two starts at the same time cannot both pass, and no lock cycle was found. AC-018.17, AC-018.18 and AC-019.4 hold. One Medium weakness remains: a stopped run can still hold a worker thread (issue 1). **Verdict pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `AiFillServiceImpl.start` (`:76-92`) and `endStalledOrReject` (`:149-165`). A rejected start rolls back, so nothing changes. |
| Completeness | pass | Each new criterion has a test that checks it. |
| Correctness | pass | All tests run pass. With the advisory lock removed in a copy, the unit order test and the two-starts integration test fail. |
| Integration | pass | The contract text, the generated client and the message catalog match the spec. Errors use the existing 409 path. |

## Locking, checked by reading every user of the preview lock
- **Visibility:** the advisory lock is a statement of its own, so the next query takes a new snapshot (READ COMMITTED). PostgreSQL makes a commit visible before it frees the lock, so the second start sees the first run.
- **Deadlock:** only `start` takes the advisory lock, and only `start` locks a second preview. The job, Stop, Confirm, Finish, publish, Remove and Fill solution lock one preview and then its rows. A new upload or pull deletes only the owner's one open preview. The daily cleanup uses one transaction per preview. Nothing that holds a preview lock waits for a start, except for the row of that same start.
- **Run that ends meanwhile:** the other run is read again under its lock. If it ended, or its preview is gone, the start goes on.
- **A stalled job that wakes up:** it finds its run `STOPPED` and stores nothing.
- **Per Workspace:** each Workspace has its own database, so both the query and the lock cover exactly one Workspace, for every owner and Project. No other code uses the lock key (502, 18).
- **Queue:** the job is still queued only after the commit.

## Traceability
`sdd.ts trace import-ticket-list STORY-018 STORY-019` → exit 0, `27/27 acceptance criteria have a test`.

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-018.17 | `AiFillServiceImplTest`: rejected for a queued run and for progress now or exactly 1 hour ago, nothing changed; lock order; a run that just ended does not block. `AiFillIT.ofTwoStartsAtTheSameTimeOnlyOneIsAccepted`: the second start waits for the first commit, then gets `MSG_NEW_IMPORT_2` | PASS |
| AC-018.18 | `AiFillServiceImplTest.startEndsAnotherRunWithoutProgressForAnHour`: run `STOPPED`, no Drafting mark left, start accepted. `AiFillIT.aStartEndsAStalledRunOfAnotherPreview` | PASS |
| AC-019.4 | `AiFillBar.test.tsx:151`: the new message is shown; `:138`: a rejected start reads the Summary again | PASS |

## Issues
CRITICAL (blocks pass): none.

Informational (does not block):
1. **[Medium] A stopped run keeps its worker thread, so Stop and Start again can still fill the worker.** `backend/src/main/java/vn/tsolve/ticket/service/impl/AiFillServiceImpl.java:102,153`. The limit counts `RUNNING` runs. Stop sets `STOPPED` at once, but the job goes on until the current row has its draft and its scan. Since ai Task 11 that can take about 14 minutes when AI is busy (two waits of 5 minutes and two calls of about 1 minute, or longer with retries). Scenario: a Project Manager clicks AI fill, Stop, AI fill, Stop four times within one row. Four jobs then hold the 4 worker threads (`TSOLVE_WORKER_COUNT`), and Jira sync, Wiki indexing and Issue suggestions wait until those rows end. The spec limits only `RUNNING` runs, so this is no violation, but its change log names held worker threads as the reason for the limit. Read from the code, not reproduced. Fix: give AI fill a limited share of the worker, or keep the Workspace blocked until the stopped job has ended. Both need a spec decision.
2. **[Low] A run that no job picked up blocks the Workspace until Stop or the daily cleanup.** `AiFillServiceImpl.java:158`. Scenario: the worker is down; one Project Manager starts AI fill and leaves. Every other Project Manager gets `MSG_NEW_IMPORT_2` and cannot stop that run. AC-018.18 covers only runs that were picked up, and the design chose this.
3. **[Low] The limit is not shared between Workspaces.** Four Workspaces with one run each still hold all 4 threads of the shared worker. The spec asks only for a limit per Workspace.

## Assumptions made
- AC-018.17 limits `RUNNING` runs only, so a stopped job that finishes its row does not count (issue 1).
- "No progress for 1 hour" means more than 1 hour; at exactly 1 hour the run still blocks.
- A start on a preview that is itself running answers MSG06 (AC-018.2) before the Workspace check.
- The failing `HttpMetricsLabelIT` (BUG-492, platform) does not count against this task.

## Test Report
See `task-42-ai-fill-workspace-limit-test-report.md`. Coverage was not measured.
