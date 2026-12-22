---
module: import-ticket-list
feature: ai-fill-start-stop
task: 36
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 36: Start and stop AI fill; preview response fields

## Summary
Commit `b9033757` (repo `default`), judged as the code stands at HEAD `5c24a6d5`, with `main` (`cc84f99e`) merged in.

Start and stop run in one transaction under the preview lock that Confirm, Fill solution and Remove also take. The job is queued after the commit, and a run that cannot be queued is stopped at once. No critical issue and no High security finding. **Verdict pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Start marks at most 100 eligible rows by row number and answers 202 with RUNNING, 0 and the total (`AiFillServiceImpl.java:74-90`). Stop clears the marks (`:92-102`). |
| Completeness | pass | AC-018.1, AC-018.2, AC-018.3, AC-018.8, AC-018.13 and AC-018.14 have tests that check them. |
| Correctness | pass | Two starts at once: the second waits for the lock, finds RUNNING and gets 409. Opening a row takes the same lock, so it cannot overwrite a draft or a saved Solution (`ImportPreviewServiceImpl.java:73-87`). |
| Integration | pass | `AiFillJobQueue` follows `GapJobQueue`. CSV upload and Jira pull return the new fields through `ImportPreviewResponse.of`. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace import-ticket-list STORY-018 STORY-019` → `24/24 acceptance criteria have a test`. The tests of this task's criteria were opened and read:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-018.1 | `AiFillServiceImplTest:startMarksTheRowsDrafting…`, `startTakesAtMostOneHundredRows`, `theJobIsQueuedWithTheRunId…`; `AiFillIT.theNextRunTakesTheFirstNeedsSolutionRowsByRowNumber`, `startAnswersRunning…`: marks, limit, order, queue after commit | PASS |
| AC-018.2 | `AiFillServiceImplTest`: file with Solutions, manual entry, no eligible row, already RUNNING → MSG06, nothing changed; `ImportControllerTest:424`: 409 | PASS |
| AC-018.3 | `AiFillServiceImplTest`: not the caller's → not found; Project not managed → MSG08, state unchanged; `ImportControllerTest:434`: 403 without the role | PASS |
| AC-018.8 | `AiFillServiceImplTest`: stop clears the marks; not RUNNING → MSG06; `AiFillIT.stopAndDeleteEndTheJobAtItsNextRow` | PASS |
| AC-018.13 | `ImportPreviewServiceImplTest:510`, `AiFillIT.openingAnAiDraftedRowLowersTheNotOpenedCount` | PASS |
| AC-018.14 | `ImportPreviewServiceImplTest:485,510,526`: every field, null and filled | PASS |

## Issues
CRITICAL (blocks pass): none.

Informational (does not block): none beyond the security finding below.

## Security Review
Scope: the two endpoints, the row read, and the queue.

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 1 | 0 |

- **Access:** both endpoints need the Project Manager role (`ImportController.java:43`). The service looks the preview up by id and owner, then checks that the caller still manages the active Project (`AiFillServiceImpl.java:155-162`). Another user's preview answers 404, so ids cannot be probed.
- **Queue:** the job holds only the handler type, the run id and the Workspace id, no ticket text.
- **Secrets and dependencies:** no new dependency and no new setting in this branch. No dependency audit was run.

1. **[MEDIUM][STRIDE: denial of service]** `AiFillServiceImpl.java:76` — the limit is one run per preview, not per user. A Project Manager can keep many Jira Drafts and start AI fill on each. Every run holds one of the 4 worker threads (`TSOLVE_WORKER_COUNT`) for up to 100 rows, each with a draft call and a scan call. Four runs hold all four threads, so Jira sync, Wiki indexing, Issue suggestions and gap grouping wait until a run ends.
   - Fix: allow one running AI fill per user or Workspace, or give AI fill a limited share of the worker. The spec sets only "at most one per preview" (Non-Functional 4), so this needs a spec decision.

## Assumptions made
- "Queue one background job" (AC-018.1) holds when the job is queued just after the commit.
- `GET …/rows/{rowNo}` changes the opened mark because AC-018.13 asks for it.
- The failing `HttpMetricsLabelIT` does not count against this task: it also fails on `origin/main` without these features (see the test report).

## Test Report
See `task-36-ai-fill-start-stop-test-report.md`. Frontend checks all exit 0 (2375/2375 tests). Backend `mvn verify` exits 1 on one test outside this module, `HttpMetricsLabelIT` (BUG-492, open); 4928/4928 unit tests and 1544/1545 integration tests pass.
