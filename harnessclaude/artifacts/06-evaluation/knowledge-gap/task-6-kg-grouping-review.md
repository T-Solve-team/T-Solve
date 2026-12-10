---
module: knowledge-gap
feature: kg-grouping
task: 6
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 6: Group signals into topics on the worker

Range: `40965b6c..2a7f9ea6` (PR #489), backend only (6 main files, 4 test files), branch `feat/KAN-552-knowledge-gap-grouping`.

## Summary
The grouping matches STORY-002 and the design section "Topic grouping". Advisory lock first, signal loaded after the lock,
nearest topic by `<=>` with the `created_at, id` tie-break, `>= joinSimilarity - 1e-9`, count +1, `GREATEST` last-signal time,
`avg(vector)` centre over the topic's signals (after the signal is linked), new topic from the signal otherwise. The handler
rethrows a cause-free exception after the transactional proxy has rolled back. I re-ran the changed tests and spotless; all
pass. No CRITICAL finding. Verdict: MERGE (pass), with low or informational items.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | See "Spec compliance" below. |
| Completeness | pass | All Task 6 files exist; the closed-topic reopen rule is left to Task 12 as the task says (join only). |
| Correctness | pass | Spotless clean; unit 12/12; `GapGroupingIT` 9/9 (reviewer run, 70 s total). |
| Integration | pass | Handler type is `GapJobQueue.GROUP_JOB_TYPE`; no outer transaction in `TenantJobRequestHandler.run`, so the rollback in `group()` happens before the handler catches; `SqlExceptionHelper` logging is OFF in `application.yml:58`. |

## Spec compliance (Stage 1)

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-002.1 same Department or No Department, open and closed | PASS | `GapGroupingRepository.java:32` `IS NOT DISTINCT FROM`, no status filter; IT `comparesOnlySameDepartment…_AC_002_1` |
| 2 | AC-002.2 join at >= threshold, count, last time, mean centre | PASS | `GapGroupingServiceImpl.java:54-62`; `GapGroupingRepository.java:67-73`; IT exact 0.8 joins, 0.6 does not, mean (3,2), 50-signal scale case |
| 3 | AC-002.3 new open topic, centre = vector, count 1, no assignee, title | PASS | `createTopicFromSignal` (status OPEN, count 1, assignee absent); title per design (119 + "…"), see judgment call 1 |
| 4 | AC-002.4 tie, created first | PASS | `ORDER BY centre <=> vector, created_at, id`; IT tie test with (4,3) and (4,-3) |
| 5 | AC-002.5 grouped or missing, no change, no error | PASS | `GapGroupingServiceImpl.java:45-52`; unit and IT |
| 6 | AC-002.6 rollback, ungrouped, retry | PASS | IT trigger fails the signal update after the topic insert; topic count 0, signal ungrouped, retry succeeds |
| 7 | AC-002.7 one grouping at a time per Workspace | PASS | `pg_advisory_xact_lock` is the first statement; IT proves the second thread waits (`pg_locks … NOT granted`) and ends with one topic of 2 signals |
| 8 | AC-002.8 property 0 to 1 | PASS (earlier task) | `KnowledgeGapPropertiesTest` |
| 9 | AC-002.9 ungrouped signal counted nowhere | PASS | count is `+1` on join only; centre averages `WHERE topic_id`; IT `neverCountsUngrouped…` |

## Checks asked for

- **Cosine and threshold.** `1 - (t.centre <=> s.vector)` is the pgvector similarity; `getSimilarity()` is a `double`; compared
  `>= joinSimilarity - 1e-9`. Integer fixtures give exactly 0.8 and 0.6. A zero vector gives NaN: `NaN >= x` is false and NaN
  sorts last in `ORDER BY`, so such a signal opens its own topic. Correct.
- **Concurrency.** The lock key is constant; each Workspace has its own database, so it is per Workspace (K1). The signal is read
  after the lock under READ COMMITTED, so a second job sees the first job's committed topic, and the `topic_id IS NULL` guard in
  `assignSignalToTopic` plus the `!= 1` check make a double grouping fail loudly instead of silently. The topic `UPDATE` takes the
  row lock REST commands need. No lost centre update: the centre is recomputed from rows, not incremented.
- **Centre, count, last time.** `assignSignalToTopic` runs (and flushes) before `updateTopicAfterJoin`, so `avg(vector)` includes the
  new signal. `GREATEST` keeps the latest `occurredAt` when an older signal joins. `signal.getOccurredAt()` is read from the detached
  entity after `clearAutomatically`; that is safe (plain field).
- **Department / scope.** Same Department or both null only. No cross-Department join (IT with 3 Departments plus No Department).
- **Idempotency.** A retry after commit finds `topic_id` set and returns; a retry after rollback groups normally (IT).
- **Sanitised exception.** `KnowledgeGapGroupingException(signalId, cause)` builds the message from the id and the cause's simple
  class, `super(message, null)`; the handler catches `RuntimeException` after the `@Transactional` proxy rolled back, logs the
  same message at WARN with no throwable, and rethrows. IT reads JobRunr's stored `FailedState` (message, stack trace, raw JSON) and
  finds neither the question nor the SQL error text. A unit test shows a nested cause chain is dropped.
- **No question text in logs.** The service never logs; the handler logs only the sanitised message. The unit test asserts the WARN
  event has no throwable proxy.
- **Title.** `GapTitle` trims (`strip`), counts code points, cuts to 119 + "…" (120 in all), never splits a surrogate pair
  (emoji at positions 119 and 120 tested). Blank text cannot reach it: `GapSignalServiceImpl.java:87-89` rejects it at record time.
- **AGENTS.md.** Constructor injection, no Lombok, `@Transactional` on the impl, native SQL only for pgvector and the advisory lock,
  `*Test` without Docker, `*IT` for the database, test names end with the AC id (`…_Edge40_AC_002_2`, `…_Edge39_AC_002_6`).
  Spotless passes.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-002`: 9/9 acceptance criteria have a test (AC-002.1 to AC-002.9).

## Issues
CRITICAL: none.

Informational (do not block):
1. **Low.** `KnowledgeGapGroupingException.java:15-17` — a public `(String message)` constructor nothing calls. It lets a caller put
   arbitrary text into the one exception whose purpose is to carry none, and it has no test. Fix: delete it.
2. **Low.** `GapGroupingServiceImpl.java:66` — `created_at` of a new topic comes from the application `Clock`, and AC-002.4 ties break
   on `created_at`. With several worker nodes, clock skew can order two topics wrongly (the `id` fallback is random). Fix: accept
   (ties on equal similarity are rare) or insert `now()` from the database; if kept, say so in the session log.
3. **Info.** `GapGroupingService.java:9` — the 1e-9 epsilon is proven only for the integer fixtures. pgvector accumulates the dot
   product in `float`, so a real pair whose exact cosine is the threshold may miss by about 1e-7. The design decided 1e-9; no AC
   requires more. Fix: none now; revisit only if exact-threshold pairs matter in practice.
4. **Info.** `GapGroupingServiceImplTest.java:150-151` — the "no question text in a log" assertion is vacuous (the service never
   logs). It does no harm; the handler test carries the real check.
5. **Info.** `GapGroupingIT` takes about 44 s (retry waits up to 45 s + 75 s) and depends on JobRunr's retry timing; no flake seen in
   one run. `harnessclaude/artifacts/05-implementation/knowledge-gap/` has no session log for Task 6 (nor for Tasks 1-5).
   `KnowledgeGapGroupingException` extends `RuntimeException` rather than a `common/exception` base (AGENTS.md module exception
   rule); acceptable because it is a job failure, never an HTTP error.

## Assumptions made / judgment calls
1. **Title length.** Spec AC-002.3 says "cut to 120 characters with '…' added"; design.md ("Decided in planning, builder check") and
   Task 6 read it as 119 code points + "…" = 120, to fit `VARCHAR(120)` and AC-007.1. The code follows the design. The spec wording
   is still ambiguous; the safest fix is a one-line spec clarification ("cut so that the title, with the '…', is 120 characters").
2. **Status.** Proposed: `kg-grouping` -> `passing`. The card did not ask the reviewer to change it.

## Test Report
See `task-6-kg-grouping-test-report.md`.
