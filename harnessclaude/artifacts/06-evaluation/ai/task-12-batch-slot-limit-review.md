---
module: ai
feature: batch-slot-limit
task: 12
verdict: pass
attempt: 1
date: 2026-12-22
reviewer: Claude Code (inline review, for Anh Tran Hai)
iteration: 2
---

# Review: ai — Task 12: Batches leave one slot free

## Summary
Code merged in PR #551 (`b92e0c9c`), judged on `main` at `b990c283`; the `ai` code and tests have not changed in between. Calls of batches hold at most `AI_MAX_CONCURRENT` − 1 slots (at least 1), so another call still gets a slot while AI fill runs. The second sentence of AC-009.8 (2026-12-19) holds. **Verdict pass.** This also covers what KAN-571 asked for.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `OllamaHttp.postInBatch` takes a permit of `batchSlots` (`max(1, maxConcurrent - 1)`) before a slot. Both waits share one deadline of `AI_BATCH_PERMIT_WAIT`. No permit in time gives `AiUnavailableException` without a call to Ollama. |
| Completeness | pass | The draft and the scan of a batch both go through `chatInBatch`, the only caller of `postInBatch`. No new setting is needed. |
| Correctness | pass | The `ai` tests pass in CI. Both permits are released in `finally`, each only when it was taken, so a failed or interrupted call leaks none. |
| Integration | pass | No interface changed. Plain `post` calls, embeddings included, do not take the batch permit and keep `AI_PERMIT_WAIT`. |

## Traceability
`sdd.ts trace ai STORY-009 STORY-003` → exit 0, `18/18 acceptance criteria have a test`.

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-009.8 (batch limit) | `OllamaHttpTest.AC_009_8_BUG_526_batchesLeaveOneSlotForOtherCalls`: 2 slots, two batch calls started; a plain call with a 200 ms wait succeeds while the second batch call still waits, and all three calls reach Ollama | PASS |
| AC-009.8 (batch wait) | `OllamaHttpTest` edges 46 and 47: with 1 slot, a batch call outlives the short wait, or fails without a request | PASS |
| AC-003.5 | `OllamaHttpTest` edge 3: with both slots taken by plain calls, a third fails after the short wait | PASS |

## Issues
CRITICAL (blocks pass): none.

Informational (does not block):
1. **[Low] With the default of 2 slots, all batches of one worker share one slot.** `backend/src/main/java/vn/tsolve/ai/client/OllamaHttp.java:93`. When many Workspaces run AI fill at once on a slow AI server, a batch call can wait more than 5 minutes and its row becomes `FAILED`. This is the trade-off KAN-571 names. Raise `AI_MAX_CONCURRENT` if it is seen on staging.
2. **[Low] With `AI_MAX_CONCURRENT=1`, a batch can hold the only slot.** AC-009.8 allows this ("at least 1").

Issues 2 and 3 of the Task 11 review (interrupted batch, no check against the 1 hour limit) are outside this task and stay open.

## Assumptions made
- The review was done inline from the spec, the code and the CI logs, by a session that did not write the code.
- That the new test fails without the limit was concluded from reading it, not by running a changed copy: the second batch call would take the second slot for 1.5 s, and the plain call gives up after 200 ms.

## Test Report
See `task-12-batch-slot-limit-test-report.md`. Coverage was not measured.
