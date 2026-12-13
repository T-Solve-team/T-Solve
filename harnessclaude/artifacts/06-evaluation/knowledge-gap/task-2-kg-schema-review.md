---
module: knowledge-gap
feature: kg-schema
task: 2
verdict: pass
attempt: 3
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 2: Schema, entities, repositories and settings

Final module evaluation (KAN-552) on current `origin/main` (69b25102), worktree `kan-552-eval`. Judged against
`harnessclaude/artifacts/03-modules/knowledge-gap/spec.md` only; earlier verdicts were not copied.

## Summary
Tables `knowledge_gap_topic` and `knowledge_gap_signal` exist in both tenant databases with the columns, checks and the `(source_group, source_ref)` unique key of Interface Contracts; no asker column. Settings bind with the defaults 0.8 / 3 / 14 and refuse invalid values at start-up.

Verdict: **pass** — every in-scope criterion has a passing test, and there is no Critical or High finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Schema and settings as Interface Contracts, AC-002.8, AC-006.6. |
| Completeness | pass | All four criteria tested. |
| Correctness | pass | All tests pass. |
| Integration | pass | Liquibase tenant changelog runs in every IT context (69 ITs). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-001 … STORY-010` → 73/74 (the 74th, AC-010.1, has tests outside the trace paths, see Task 16). Lines for this task:

```
✓ AC-001.5  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapSignalListenersIT.java, backend/src/test/java/vn/tsolve/knowledgegap/GapSignalStoreIT.java, backend/src/test/java/vn/tsolve/knowledgegap/repository/KnowledgeGapSchemaIT.java
✓ AC-001.9  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapListenersTest.java, backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/knowledgegap/repository/KnowledgeGapSchemaIT.java
✓ AC-002.8  backend/src/test/java/vn/tsolve/knowledgegap/config/KnowledgeGapPropertiesTest.java
✓ AC-006.6  backend/src/test/java/vn/tsolve/knowledgegap/config/KnowledgeGapPropertiesTest.java
```

## Issues
None. No Critical, High or Medium finding.

## Assumptions made
- Tasks 21, 22 and 24 (kg-web-live, kg-adapter-identity, kg-adapter-wiki-links) are blocked on identity / wiki and out of scope. Their effects (assignee search and eligibility use the fail-closed stand-ins, Wiki-page closes answer `MSG_NEW_KG_3`, Department names fall back to the PM's membership names) are deferred and do not fail this task.
- A criterion whose test is outside the module's trace paths but names the AC and passes counts as tested (AC-010.1).

## Test Report
See `task-2-kg-schema-test-report.md`. Task tests: KnowledgeGapSchemaIT (5), KnowledgeGapPropertiesTest (16), GapVectorsTest (3) — all passed.
