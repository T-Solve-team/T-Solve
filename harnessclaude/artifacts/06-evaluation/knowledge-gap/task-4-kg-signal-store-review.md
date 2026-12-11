---
module: knowledge-gap
feature: kg-signal-store
task: 4
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 4: Store a signal and queue its grouping job

Range: `97100753..c2e99bb9` (PR #485), backend only.

## Summary
The code meets AC-001.3 to AC-001.7 and AC-001.9, and edge rows 1, 2, 3, 6 and 38. No CRITICAL finding. There is one
design deviation to settle before Task 5, and a few low findings. Verdict: MERGE (pass).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-001.3 store, commit, then `GapJobQueue.enqueueGrouping` (`GapSignalServiceImpl.java:64-75`). AC-001.4 first Department id (`GapSignalInput.java:21`). AC-001.5 native `ON CONFLICT ON CONSTRAINT uq_knowledge_gap_signal_source DO NOTHING RETURNING` (`KnowledgeGapSignalRepository.java:18`), empty result means no job. AC-001.6 blank text, null/short/long/NaN/Inf vector give one WARN with kind and Workspace id, and no store. AC-001.7 any `RuntimeException` gives one ERROR, never thrown. AC-001.9 no asker field. |
| Completeness | pass | AC-001.1, .2, .8 belong to Task 5 (listeners) and are not claimed here. |
| Correctness | pass | Targeted unit and IT classes re-run by the reviewer: 0 failures (developer reports 14 unit + 11 IT). |
| Integration | pass with notes | `enqueueFromRequest` first, `WebJobQueue` fallback, neither throws and is caught as the ERROR; matches `WikiTrashServiceImpl:115`. Job name `knowledge-gap.group`, payload is the signal id only (verified in `GapJobQueueIT` against the real `TenantJobService`: `TenantJobRequest(workspace, type, signalId)`). See finding 1. |

## Answers to the review questions
- **REQUIRES_NEW and after commit.** The design says `record` is `REQUIRES_NEW` and the job is queued after it returns
  committed. A `TransactionTemplate` with `PROPAGATION_REQUIRES_NEW` is equivalent to the annotation, and it fits: the
  exception is caught inside the method and never leaves it. The queueing runs after `execute` returns, so after the
  commit (`GapSignalStoreIT` proves the row is visible from a second connection when `enqueueFromRequest` runs).
- **Can the signal commit while the caller rolls back?** Yes, if `record` were called inside a live caller
  transaction. That is intended only for the AFTER_COMMIT listeners of Task 5 (AC-001.8 holds because the listener
  never runs on rollback). The Javadoc does not say so (finding 3).
- **Dedupe.** The `ON CONFLICT` target is the named unique constraint over the generated `source_group`; the IT proves
  `CHATBOT_WEB` and `CHATBOT_JIRA_APP` share a group and that the same ref in the `ISSUE` group is kept.
- **Validation.** Text blank, null or whitespace; vector null, wrong length, NaN, infinite. A blank `sourceRef` is also
  rejected (extra, harmless: the column is NOT NULL).
- **No text in logs.** The exception object is never passed to SLF4J, `GapSignalInput.toString` hides text and vector,
  and the tests feed a secret into the exception message and assert it is absent and that there is no throwable proxy.
- **Unbound thread (IT).** `GapJobQueueIT` runs the listener with an empty `TenantContext` (asserted before and
  after), with the real `TenantJobService` and `WorkerJobsDatabase`. It is the test thread, not a new thread, but the
  property that matters (no bound Workspace) is asserted. With two known Workspaces it proves ERROR and no job.
- **backend/AGENTS.md.** Layers, constructor injection, no `ai.client` import (module constant `GapVectors`), tests
  named with the AC id last. Spotless was not re-run by this review; the PR CI covers it.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-001`: 6/9. Covered: AC-001.3, .4, .5, .6, .7, .9. Uncovered:
AC-001.1, .2, .8 — they are Task 5 (`kg-signal-listeners`), out of scope here, not a finding for this task.

## Issues (none blocking)
1. **MEDIUM (design/tasks conflict)** `GapSignalServiceImpl.java:74-76` — `record` queues the job itself, while
   design.md "Signal recording" says the listener queues it after `record` returns, and Task 5 says "call `record`,
   then queue". If Task 5 follows its text, every signal gets two jobs. Fix: decide now. Keeping the queue inside
   `record` is simpler and tested; then amend the Task 5 line (listeners call `record` only) and the design paragraph.
2. **LOW (spec wording)** `GapSignalServiceImpl.java:79-83` — the ERROR adds the exception class name; AC-001.7 says it
   names only the event kind and the Workspace id. The design allows the class, and the tests assert it. Fix: either
   add "and the exception class" to AC-001.7 or drop it.
3. **LOW** `GapSignalService.java:11-18` — the Javadoc does not say that `record` commits independently of any caller
   transaction and is meant for after-commit callers. Fix: add one sentence.
4. **LOW** `GapJobQueue.java:22` — public class; design calls it a package-private helper. Tests in
   `vn.tsolve.knowledgegap` need it public. Fix: leave and note it, or move the ITs into `service/impl`.
5. **LOW** `GapJobQueueIT.java:65` — the success test calls `GapJobQueue` directly from its listener instead of
   `record`; only the failure test goes through `record`. Fix: optional, drive the success path through `record`
   with a real repository.

## Test Report
See `task-4-kg-signal-store-test-report.md`.
