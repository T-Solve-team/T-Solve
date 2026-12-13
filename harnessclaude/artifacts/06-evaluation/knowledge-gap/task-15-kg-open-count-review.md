---
module: knowledge-gap
feature: kg-open-count
task: 15
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 15: Open Knowledge gap count for the Dashboard

Final module evaluation (KAN-552) on current `origin/main` (69b25102), worktree `kan-552-eval`. Judged against
`harnessclaude/artifacts/03-modules/knowledge-gap/spec.md` only; earlier verdicts were not copied.

## Summary
`KnowledgeGapTopicsImpl.openCount` counts open topics of the given Departments, the whole Workspace for an empty set (No Department included), throws `IllegalArgumentException` for null and the tenant exception when unbound, and checks no access.

Verdict: **pass** — every in-scope criterion has a passing test, and there is no Critical or High finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-009.1 to AC-009.4 met. |
| Completeness | pass | All criteria tested. |
| Correctness | pass | All tests pass, two Workspaces. |
| Integration | pass | Interface as spec (`long openCount(Set<UUID>)`). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-001 … STORY-010` → 73/74 (the 74th, AC-010.1, has tests outside the trace paths, see Task 16). Lines for this task:

```
✓ AC-009.1  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapTopicsImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapTopicsIT.java
✓ AC-009.2  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapTopicsImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapTopicsIT.java
✓ AC-009.3  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapTopicsImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapTopicsIT.java
✓ AC-009.4  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/KnowledgeGapTopicsImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapTopicsIT.java
```

## Issues
None. No Critical, High or Medium finding.

## Assumptions made
- Tasks 21, 22 and 24 (kg-web-live, kg-adapter-identity, kg-adapter-wiki-links) are blocked on identity / wiki and out of scope. Their effects (assignee search and eligibility use the fail-closed stand-ins, Wiki-page closes answer `MSG_NEW_KG_3`, Department names fall back to the PM's membership names) are deferred and do not fail this task.
- A criterion whose test is outside the module's trace paths but names the AC and passes counts as tested (AC-010.1).

## Test Report
See `task-15-kg-open-count-test-report.md`. Task tests: KnowledgeGapTopicsImplTest (5), KnowledgeGapTopicsIT (4) — all passed.
