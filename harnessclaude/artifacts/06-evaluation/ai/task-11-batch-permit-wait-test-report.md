# Test Report: ai — Task 11: batch-permit-wait

**Attempt:** 1 · **Date:** 2026-12-15 · **Code:** HEAD `f3dbfba5`

## Run by the reviewer
`mvn verify` with the listed classes (spotless:check included): exit 0, 302/302 unit tests and 28/28 integration tests, BUILD SUCCESS (`rv43-mvn.log`).

| Check | Exit | Result |
|---|---|---|
| `OllamaHttpTest` · `OllamaLlmClientTest` · `OllamaEmbeddingClientTest` | 0 | 19/19 · 8/8 · 5/5 |
| `DraftBatchTest` · `SensitiveDataScannerImplTest` · `SolutionAiServiceImplTest` | 0 | 10/10 · 23/23 · 60/60 |
| `sdd.ts trace ai STORY-003 STORY-009` | 0 | 18/18 criteria have a test |

## Checks in a copy outside the repository
- **Short wait put back in `postInBatch`:** `OllamaHttpTest.batchCallWaitsForASlot` fails, as it should (`rv43-mut-unit.log`).
- **Interrupt probe:** a batch call waiting for a slot was interrupted after 0.3 s. It failed, and the next four calls failed in 0 ms (`rv43-probe.log`).
- **Slot model** (`rv43/probe/Starve.java`): 2 slots, 20-second batch calls, short calls that wait 1 second, all scaled down 20 times. It models the semaphore only, not the application.

| Batches | Short calls served, old batch wait | Short calls served, 5-minute wait | Batch calls refused, old → new |
|---|---|---|---|
| 1 | 150/150 | 150/150 | 0 → 0 |
| 2 | 12/150 | 12/150 | 0 → 0 |
| 3 | 4/150 | 0/150 | 210 → 0 |
| 4 | 4/150 | 0/150 | 437 → 0 |

## Read from logs, not run again
`git diff 9cf30c7b HEAD -- backend` is empty, so the backend log applies to HEAD `f3dbfba5`. The commits after `1f8bd780` change no frontend file.

| Run | Exit | Result |
|---|---|---|
| Full backend `mvn verify` on `9cf30c7b` (`v42-mvn.log`, `v42-result.log`) | **1** | Unit 4940/4940. Integration 1549 run, **1 failure**: `HttpMetricsLabelIT.labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1` (BUG-492, open, platform) |

## Coverage
Not measured. The spec sets no threshold.

Logs are in `/tmp/claude-1000/s/163608254688/scratchpad/`.
