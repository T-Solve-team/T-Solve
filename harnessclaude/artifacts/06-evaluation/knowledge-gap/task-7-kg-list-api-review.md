---
module: knowledge-gap
feature: kg-list-api
task: 7
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 7: Scope, list and Departments endpoints

Final module evaluation (KAN-552) on current `origin/main` (69b25102), worktree `kan-552-eval`. Judged against
`harnessclaude/artifacts/03-modules/knowledge-gap/spec.md` only; earlier verdicts were not copied.

## Summary
Re-check on current main. Attempt-1 findings are fixed: assignee names now come from one `AccountDirectory.findByIds` batch (no N+1), `KnowledgeGapListIT` has 12 cases incl. `departmentId=<uuid>` inside and outside scope, KM+PM and `status=CLOSED&departmentId=none`, and the `@Schema(REQUIRED, nullable)` markers are present. The scope predicate (`KnowledgeGapTopicRepository.java:20-33`) is KM, or assignee, or Department of a managed Project; filters AND; order `count(last 30 days) desc, lastSignalAt desc, id`; `size` > 100 read as 100; bad parameters → 400 MSG06 (`GapListQuery.java`).

Verdict: **pass** — every in-scope criterion has a passing test, and there is no Critical or High finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-003.1 to AC-003.4, AC-003.6, AC-003.7, AC-003.8, AC-003.10 met. |
| Completeness | pass | All criteria tested. |
| Correctness | pass | All tests pass. |
| Integration | pass | Response matches `KnowledgeGap` / `KnowledgeGapPage` / `KnowledgeGapDepartment`. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-001 … STORY-010` → 73/74 (the 74th, AC-010.1, has tests outside the trace paths, see Task 16). Lines for this task:

```
✓ AC-003.1  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapPortsTest.java, backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapQueryServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/controller/KnowledgeGapControllerTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapPortsBootIT.java
✓ AC-003.2  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapQueryServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapListIT.java
✓ AC-003.3  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapQueryServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapListIT.java
✓ AC-003.4  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapQueryServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/controller/KnowledgeGapControllerTest.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapListIT.java
✓ AC-003.6  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapPortsTest.java, backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapDetailTest.java, backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapQueryServiceImplTest.java
✓ AC-003.7  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapQueryServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/controller/KnowledgeGapControllerTest.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapListIT.java
✓ AC-003.8  frontend/src/features/knowledge-gap/mocks/handlers.test.ts, backend/src/test/java/vn/tsolve/knowledgegap/controller/KnowledgeGapControllerTest.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapDetailIT.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapListIT.java
✓ AC-003.10  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapQueryServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/controller/KnowledgeGapControllerTest.java
```

## Issues
1. Low (carried from attempt 1, no action requested) — `KnowledgeGapTopicRepository.java:76-86`: the boolean-flag predicate aggregates every topic in scope per request; fine for expected volume.

## Assumptions made
- Tasks 21, 22 and 24 (kg-web-live, kg-adapter-identity, kg-adapter-wiki-links) are blocked on identity / wiki and out of scope. Their effects (assignee search and eligibility use the fail-closed stand-ins, Wiki-page closes answer `MSG_NEW_KG_3`, Department names fall back to the PM's membership names) are deferred and do not fail this task.
- A criterion whose test is outside the module's trace paths but names the AC and passes counts as tested (AC-010.1).

## Test Report
See `task-7-kg-list-api-test-report.md`. Task tests: KnowledgeGapQueryServiceImplTest (23), KnowledgeGapControllerTest (39, shared), KnowledgeGapListIT (12) — all passed.
