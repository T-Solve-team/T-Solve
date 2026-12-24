---
module: import-ticket-list
feature: ai-fill-limit-until-job-ends
task: 44
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 44: Count an AI fill until its job has ended

## Summary
Commit `6b30d962`, judged at HEAD `548bc9a6` (the later commit changes only `harnessclaude/`). The table `ai_fill_job` holds one row per job that has not ended. A start is refused while such a row exists and has had progress in the last hour. Stopping and starting again can no longer fill the worker, which closes issue 1 of the Task 42 review. AC-018.17 and AC-018.18 hold as reworded. Four Low findings remain; none breaks a criterion. **Verdict pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `AiFillServiceImpl.start` (`:82-99`), `rejectUnlessEarlierJobsEnded` (`:162-175`), `AiFillJobHandler.execute` (`:71-87`). A rejected start rolls back, so nothing changes. |
| Completeness | pass | Both reworded criteria and the new text of `MSG_NEW_IMPORT_2` are done. Two paths lack a committed test (issue 3). |
| Correctness | pass | All tests of the task pass. Four mutations in a copy were each noticed. The one failure in the full run is BUG-492 (platform, open). |
| Integration | pass | Contract, generated client and message catalog agree with the spec. The table follows AC-001.20 and AC-001.23, and `ConventionGuardIT` passes. |

## How a job can end, and what happens to its row

| Case | Row | Checked by |
|---|---|---|
| All rows done, error in `ai` or in storing | removed in `finally` | committed tests |
| Stop, or preview confirmed, finished, deleted or replaced, during a row | stays until the job returns, then removed | `AiFillIT` (Stop, delete); the other cases also leave no running preview for the run id |
| Stop before pick-up | stays until the job is delivered, then removed | probe |
| Delivered again after a crash | the run is stopped, the row removed | probe |
| The job cannot be queued | removed together with the stop of the run | committed test, probe |
| Daily cleanup stops a queued run | stays until the job is delivered | probe |
| Crash before the job is queued, worker down, Workspace suspended, row cannot be removed | goes idle; the first start after 1 hour removes it | code; idle removal by `AiFillIT` |

## Locking and persistence
- **Start against a job that stores a row:** the job locks its preview and then touches its row. The start locks the same preview before it reads the idle time. In a probe the start waited, saw the new progress and answered 409; the run went on.
- **Start against a job that removes its row:** the start waits for the delete, finds no row and goes on (probe).
- **Deadlock:** none found. Only a start holds the advisory lock and only a start locks a second preview. A job holds its row either after its preview or alone, so nobody waits for a preview while holding a row that a start needs.
- **Bulk updates:** they do not clear the persistence context, so the locked preview and its rows stay managed and their changes are written. No `AiFillJob` is loaded, so none can be stale. Each run has its own `run_id`, so a late job cannot remove the row of a newer run.
- **Longest row:** two waits of 5 minutes and two calls with one retry each. The Task 42 review put it at about 14 minutes or somewhat longer, far below 1 hour (call timeouts not measured again). A live job that was picked up in time is not taken for idle.
- **Migration:** a new changeset with a unique `run_id` and a correct rollback. Dropping and creating the table again worked on PostgreSQL, and `053` gives it the policy `tenant_guard`.

## Traceability
`sdd.ts trace import-ticket-list STORY-018` → exit 0, `18/18 acceptance criteria have a test`.

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-018.17 | `AiFillIT`: during the second row, after Stop or after the preview is deleted, a start gets `MSG_NEW_IMPORT_2`; after the job it is accepted. Two starts at once: one accepted. Unit: rejected for a running, stopped or deleted run with nothing saved; row removed after success, stop and error | PASS |
| AC-018.18 | `AiFillIT`: a run no job picked up blocks at 59 minutes; at 61 minutes it is `STOPPED`, has no Drafting row, and the start is accepted. Unit: the idle time is read after the lock | PASS |
| AC-018.1, .2, .8 to .11 | Existing tests pass; the changed code keeps their behaviour. The new WARN line holds only the error class | PASS |
| AC-019.4 | `AiFillBar.test.tsx`, read from the full frontend run | PASS |

## Issues
CRITICAL (blocks pass): none.

Informational (does not block):
1. **[Low] A job that waited long in the queue can be ended while it drafts its first row.** `backend/src/main/java/vn/tsolve/ticket/service/impl/AiFillJobHandler.java:113`. Pick-up sets the time on the preview but not on the job row. Scenario: the worker is busy, a job is picked up after 55 minutes and its first row takes 6 minutes. A start by another Project Manager in the last of those minutes ends that run and is accepted, so two worker threads are held until the first row ends. Reproduced in a probe; the first job then stored nothing. AC-018.18 counts from the start while no row has a result, so the code follows the spec. Fix, if wanted: count from pick-up, which needs a spec change first.
2. **[Low] Runs in progress at the release are not counted.** `backend/src/main/resources/db/changelog/changes/089-ticket-ai-fill-job.sql:6`. The table starts empty. Scenario: the web process is updated while a worker drafts a run; a second start is accepted and two threads are held until the first run ends. In the other direction, an old worker that runs a new job never removes its row, so the Workspace can stay blocked for up to 1 hour. Both happen only around the release. Fix: release while no AI fill runs, or fill the table from `import_preview` rows that are `RUNNING`.
3. **[Low] No committed test covers the removal of the row when a job has nothing to do.** `backend/src/test/java/vn/tsolve/ticket/service/impl/AiFillJobHandlerTest.java:342,352`. Scenario: a later change returns from `execute` before the `finally`; a Stop before pick-up, or a second delivery, would then block the Workspace for up to 1 hour with all tests passing. The code is right today (probe). Fix: assert `verify(jobs).deleteRun(RUN)` in the existing tests of those two cases.
4. **[Low] The daily cleanup still stops a run that was queued just now.** `AiFillServiceImpl.java:139-149`. This is older behaviour with a comment in the code, but it now also leads to `MSG_NEW_IMPORT_2` until the stopped job is delivered. Scenario: a Project Manager starts AI fill seconds before the cleanup while the worker is busy; the run is stopped, and a new start is refused until a worker thread is free. Fix: use the new `ai_fill_job.updated_at` as the start time that the comment asks for.

## Assumptions made
- "No progress for 1 hour" means more than 1 hour, as accepted for Task 42.
- A start on a preview whose own run is `RUNNING` answers MSG06 (AC-018.2), even when that run is idle for an hour. Stop, then Start, is accepted then.
- Issue 1 follows the wording of AC-018.18, so it is not counted as a violation.
- `HttpMetricsLabelIT` (BUG-492, platform) does not count against this task.
- The team DDL `02_tenant.sql` is not in this repository, so the review rule on timestamp columns was not checked against it.

## Test Report
See `task-44-ai-fill-limit-until-job-ends-test-report.md`. Coverage was not measured.
