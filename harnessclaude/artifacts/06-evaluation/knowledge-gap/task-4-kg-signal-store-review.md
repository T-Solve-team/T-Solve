---
module: knowledge-gap
feature: kg-signal-store
task: 4
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 4: Store a signal and queue its grouping job

Final module evaluation (KAN-552) on current `origin/main` (69b25102), worktree `kan-552-eval`. Judged against
`harnessclaude/artifacts/03-modules/knowledge-gap/spec.md` only; earlier verdicts were not copied.

## Summary
`GapSignalServiceImpl.record` stores in its own `REQUIRES_NEW` transaction with `INSERT … ON CONFLICT DO NOTHING`, takes the first Department, rejects blank text / bad vectors with one WARN naming kind and Workspace, queues `knowledge-gap.group` only after the insert committed, and logs one ERROR without the exception object on failure (`GapSignalServiceImpl.java:46-82`).

Verdict: **pass** — every in-scope criterion has a passing test, and there is no Critical or High finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-001.3 to AC-001.7, AC-001.9 met. |
| Completeness | pass | All criteria tested. |
| Correctness | pass | All tests pass. |
| Integration | pass | Real `TenantJobService.enqueueFromRequest` on an unbound after-commit thread (GapJobQueueIT). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-001 … STORY-010` → 73/74 (the 74th, AC-010.1, has tests outside the trace paths, see Task 16). Lines for this task:

```
✓ AC-001.3  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapJobQueueTest.java, backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapJobQueueIT.java, backend/src/test/java/vn/tsolve/knowledgegap/GapSignalListenersIT.java, backend/src/test/java/vn/tsolve/knowledgegap/GapSignalStoreIT.java
✓ AC-001.4  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapSignalStoreIT.java
✓ AC-001.5  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapSignalListenersIT.java, backend/src/test/java/vn/tsolve/knowledgegap/GapSignalStoreIT.java, backend/src/test/java/vn/tsolve/knowledgegap/repository/KnowledgeGapSchemaIT.java
✓ AC-001.6  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/repository/GapVectorsTest.java, backend/src/test/java/vn/tsolve/knowledgegap/repository/KnowledgeGapSchemaIT.java
✓ AC-001.7  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapJobQueueTest.java, backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapJobQueueIT.java, backend/src/test/java/vn/tsolve/knowledgegap/GapSignalStoreIT.java
✓ AC-001.9  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapListenersTest.java, backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/repository/KnowledgeGapSchemaIT.java
```

## Issues
1. Low (judgment call) — `GapSignalServiceImpl.java:74-80`: when the insert commits but `enqueueGrouping` fails, the signal stays stored and ungrouped with no later retry, and a re-delivered event is deduplicated (AC-001.5), so it is never grouped (hidden by AC-002.9). This is what AC-001.7 literally allows; a recovery sweep of ungrouped signals is not in the spec. Not blocking; for the PO.

## Assumptions made
- Tasks 21, 22 and 24 (kg-web-live, kg-adapter-identity, kg-adapter-wiki-links) are blocked on identity / wiki and out of scope. Their effects (assignee search and eligibility use the fail-closed stand-ins, Wiki-page closes answer `MSG_NEW_KG_3`, Department names fall back to the PM's membership names) are deferred and do not fail this task.
- A criterion whose test is outside the module's trace paths but names the AC and passes counts as tested (AC-010.1).

## Test Report
See `task-4-kg-signal-store-test-report.md`. Task tests: GapSignalServiceImplTest (11), GapJobQueueTest (3), GapJobQueueIT (2), GapSignalStoreIT (4) — all passed.
