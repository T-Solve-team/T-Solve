---
module: ai
feature: batch-permit-wait
task: 11
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: ai — Task 11: A batch waits for a free slot

## Summary
Commit `8b689209`, judged at HEAD `f3dbfba5`. Both AI calls of `draftBatch`, the draft and the scan, wait up to `AI_BATCH_PERMIT_WAIT` (default 5 minutes). Every other call still waits `AI_PERMIT_WAIT`. AC-009.8 and AC-003.5 hold. **Verdict pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `OllamaHttp.postInBatch` differs from `post` only in the wait. No slot in time gives `AiUnavailableException` without a call to Ollama: a draft becomes `FAILED`, a scan falls back to the patterns. |
| Completeness | pass | Draft, scan, success after a wait and failure after the wait are tested. The setting is in `.env.example` and `infra/staging.env.example`. |
| Correctness | pass | All tests run pass. With the short wait put back in a copy, the waiting test fails. |
| Integration | pass | `OllamaLlmClient` and `SensitiveDataScannerImpl` are the only implementations in `src/main`, and both override the new default methods. |

## Who uses the longer wait
`chatInBatch` is called only by `draftBatch` and `scanInBatch`; `scanInBatch` only by `draftBatch`; `draftBatch` only by `AiFillJobHandler`. The chatbot, AI check, triage, Wiki classification, rewrite, draft on resolve, the single scan and embeddings keep the short wait. No user request waits 5 minutes. The job calls AI outside a transaction, so a waiting call holds a worker thread but no transaction.

With the defaults one row takes about 14 minutes at most (retries add a little), well below the 1 hour after which a run counts as stalled.

## Traceability
`sdd.ts trace ai STORY-003 STORY-009` → exit 0, `18/18 acceptance criteria have a test`.

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-009.8 | `OllamaHttpTest` edges 46 and 47: a batch call outlives the short wait and succeeds, or fails without a request. `OllamaLlmClientTest`: the same through `chatInBatch`. `DraftBatchTest.AC_009_8…`: never the short calls. `SensitiveDataScannerImplTest.AC_009_8…`: the batch scan uses the batch call | PASS |
| AC-003.5 | `OllamaHttpTest` edge 3: a third call fails after the short wait without a request; edge 46 checks a normal call beside a batch | PASS |

## Issues
CRITICAL (blocks pass): none.

Informational (does not block):
1. **[Low] With three or more batches in one worker, short calls practically never get a slot.** `backend/src/main/java/vn/tsolve/ai/client/OllamaHttp.java:129`. Batch calls now queue ahead of short ones. Scenario: three Workspaces run AI fill on the shared worker with 2 slots; Issue suggestions and Wiki indexing there are refused after 1 second. A model of the semaphore gave 0 of 150 short calls a slot with three batches, against 4 of 150 with the old wait. With two batches both gave 12 of 150, and with one batch 150 of 150. So the old wait was nearly as bad, and the change adds little. User requests run in the web process, which has its own slots. Fix if it matters: let batches use at most `AI_MAX_CONCURRENT - 1` slots.
2. **[Low] A worker shutdown during the wait fails the rest of the batch at once.** `OllamaHttp.java:142-144` with `SolutionAiServiceImpl.java:184-198`. JobRunr interrupts jobs that do not end in time. The interrupt mark stays set, so each later call fails at once. A probe interrupted a waiting call: it failed, and the next four failed in 0 ms. Scenario: a deployment during AI fill. While the database still answers, the remaining rows can be marked "AI could not draft" instead of losing their Drafting mark (`import-ticket-list` AC-018.10). The Project Manager can start them again. The flaw is older than this task, but the long wait makes it more likely to be hit there. The storing part was not reproduced. Fix: end the batch when the thread is interrupted.
3. **[Low] Nothing checks the setting against the 1 hour limit of `import-ticket-list` AC-018.18.** `OllamaHttp.java:62`. Scenario: `AI_BATCH_PERMIT_WAIT=30m`. A busy row can take over an hour, and a start then ends a live run. Fix: name the limit in `.env.example`.

Stop now takes effect after the wait at the latest; what that means for worker threads is issue 1 of the `import-ticket-list` Task 42 review.

## Assumptions made
- The 5 minutes apply to each call, so one row can wait twice, for its draft and for its scan.
- Issue 1 is accepted by AC-003.5 and AC-009.8 as written; the user may want a reserved slot.
- The failing `HttpMetricsLabelIT` (BUG-492, platform) does not count against this task.

## Test Report
See `task-11-batch-permit-wait-test-report.md`. Coverage was not measured.
