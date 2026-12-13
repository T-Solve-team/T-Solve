---
module: knowledge-gap
feature: kg-grouping
task: 6
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 6: Group signals into topics on the worker

Final module evaluation (KAN-552) on current `origin/main` (69b25102), worktree `kan-552-eval`. Judged against
`harnessclaude/artifacts/03-modules/knowledge-gap/spec.md` only; earlier verdicts were not copied.

## Summary
Grouping takes a per-Workspace `pg_advisory_xact_lock` (AC-002.7), skips grouped or missing signals, finds the nearest topic of the same Department (or No Department) open or closed with `ORDER BY distance, created_at` (AC-002.1, AC-002.4), joins at ≥ threshold (1e-9 tolerance) with count+1, `GREATEST` last signal time and `avg(vector)` centre (AC-002.2), else creates a topic with the 119-code-point + "…" title (AC-002.3). The job handler rethrows a sanitised exception with no cause, so no text reaches JobRunr (AC-002.6).

Verdict: **pass** — every in-scope criterion has a passing test, and there is no Critical or High finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-002.1 to AC-002.7, AC-002.9 met (`GapGroupingServiceImpl.java:62-95`, `GapGroupingRepository.java`). |
| Completeness | pass | All criteria tested; AC-002.8 is under Task 2. |
| Correctness | pass | All tests pass, incl. concurrent groupings and exactly 0.8. |
| Integration | pass | Real JobRunr + pgvector in two Workspaces. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-001 … STORY-010` → 73/74 (the 74th, AC-010.1, has tests outside the trace paths, see Task 16). Lines for this task:

```
✓ AC-002.1  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapGroupJobHandlerTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapGroupingIT.java
✓ AC-002.2  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapGroupingServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapGroupingIT.java
✓ AC-002.3  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapGroupingServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapTitleTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapGroupingIT.java
✓ AC-002.4  backend/src/test/java/vn/tsolve/knowledgegap/GapGroupingIT.java
✓ AC-002.5  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapGroupingServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapGroupingIT.java
✓ AC-002.6  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapGroupingServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapGroupJobHandlerTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapGroupingIT.java
✓ AC-002.7  backend/src/test/java/vn/tsolve/knowledgegap/GapGroupingIT.java
✓ AC-002.9  backend/src/test/java/vn/tsolve/knowledgegap/GapGroupingIT.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapDetailIT.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapListIT.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapTopicsIT.java
```

## Issues
None. No Critical, High or Medium finding.

## Assumptions made
- Tasks 21, 22 and 24 (kg-web-live, kg-adapter-identity, kg-adapter-wiki-links) are blocked on identity / wiki and out of scope. Their effects (assignee search and eligibility use the fail-closed stand-ins, Wiki-page closes answer `MSG_NEW_KG_3`, Department names fall back to the PM's membership names) are deferred and do not fail this task.
- A criterion whose test is outside the module's trace paths but names the AC and passes counts as tested (AC-010.1).

## Test Report
See `task-6-kg-grouping-test-report.md`. Task tests: GapTitleTest (4), GapGroupingServiceImplTest (5), GapGroupJobHandlerTest (3), GapGroupingIT (10) — all passed.
