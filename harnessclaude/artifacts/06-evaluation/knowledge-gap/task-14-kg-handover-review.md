---
module: knowledge-gap
feature: kg-handover
task: 14
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 14: Move Knowledge gaps on a Project Manager hand-over

Final module evaluation (KAN-552) on current `origin/main` (69b25102), worktree `kan-552-eval`. Judged against
`harnessclaude/artifacts/03-modules/knowledge-gap/spec.md` only; earlier verdicts were not copied.

## Summary
`GapHandoverServiceImpl.handOver` (`:55-108`) orders recipients by full name, else email, then id; takes the Department from `findProjects(recipient)`; moves nothing while the previous PM manages another Project of that Department; moves the open topics under a write lock keeping due dates and publishes one assigned event per topic with `handover:<prev>:<time>`; a replay finds no topic of the previous PM; failure rolls back and the listener logs one ERROR with the Project id.

Verdict: **pass** — every in-scope criterion has a passing test, and there is no Critical or High finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-008.1 to AC-008.6 met. |
| Completeness | pass | All criteria tested. |
| Correctness | pass | All tests pass. |
| Integration | pass | identity delivers the event after its commit, outside a transaction (`identity/service/impl/ProjectHandoverServiceImpl.java:96-103`). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-001 … STORY-010` → 73/74 (the 74th, AC-010.1, has tests outside the trace paths, see Task 16). Lines for this task:

```
✓ AC-008.1  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapHandoverServiceImplTest.java
✓ AC-008.2  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapHandoverServiceImplTest.java, backend/src/test/java/vn/tsolve/integration/KnowledgeGapNotifierTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapHandoverIT.java
✓ AC-008.3  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapHandoverServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapHandoverIT.java
✓ AC-008.4  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapHandoverServiceImplTest.java
✓ AC-008.5  backend/src/test/java/vn/tsolve/knowledgegap/GapHandoverIT.java
✓ AC-008.6  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapHandoverServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapHandoverIT.java
```

## Issues
1. Info — `GapHandoverListener.java:194` uses `@EventListener`, not `@TransactionalEventListener(AFTER_COMMIT)` as Interface Contracts says ("listened to after commit"). Correct today because identity publishes after commit outside any transaction; if identity ever publishes inside its transaction, moves would run before identity commits. Consider a comment or AFTER_COMMIT with `fallbackExecution = true`. Not blocking.

## Assumptions made
- Tasks 21, 22 and 24 (kg-web-live, kg-adapter-identity, kg-adapter-wiki-links) are blocked on identity / wiki and out of scope. Their effects (assignee search and eligibility use the fail-closed stand-ins, Wiki-page closes answer `MSG_NEW_KG_3`, Department names fall back to the PM's membership names) are deferred and do not fail this task.
- A criterion whose test is outside the module's trace paths but names the AC and passes counts as tested (AC-010.1).

## Test Report
See `task-14-kg-handover-test-report.md`. Task tests: GapHandoverServiceImplTest (7), GapHandoverIT (4) — all passed.
