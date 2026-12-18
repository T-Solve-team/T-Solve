---
module: knowledge-gap
feature: kg-reopen
task: 12
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 12: Reopen a closed Knowledge gap

Final module evaluation (KAN-552) on current `origin/main` (69b25102), worktree `kan-552-eval`. Judged against
`harnessclaude/artifacts/03-modules/knowledge-gap/spec.md` only; earlier verdicts were not copied.

## Summary
`GapGroupingServiceImpl.reopenIfNeeded` (`:97-131`) runs on a join into a closed topic, reads the newest `reopenSignals` signals after `closed_at`, and reopens when newest − oldest ≤ `reopenDays`; link → previous link; an Active assignee is kept with the due date cleared and a reopened event, else unassigned with no event.

Verdict: **pass** — every in-scope criterion has a passing test, and there is no Critical or High finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-006.1 to AC-006.5 met. |
| Completeness | pass | All criteria tested. |
| Correctness | pass | All tests pass. |
| Integration | pass | Notification row through the bridge (GapReopenIT). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-001 … STORY-010` → 73/74 (the 74th, AC-010.1, has tests outside the trace paths, see Task 16). Lines for this task:

```
✓ AC-006.1  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapReopenRuleTest.java
✓ AC-006.2  backend/src/test/java/vn/tsolve/integration/KnowledgeGapNotifierTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapReopenIT.java, backend/src/test/java/vn/tsolve/knowledgegap/KnowledgeGapNotifyIT.java
✓ AC-006.3  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapReopenRuleTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapReopenIT.java
✓ AC-006.4  backend/src/test/java/vn/tsolve/knowledgegap/service/impl/GapReopenRuleTest.java
✓ AC-006.5  backend/src/test/java/vn/tsolve/integration/KnowledgeGapNotifierTest.java, backend/src/test/java/vn/tsolve/knowledgegap/GapReopenIT.java
```

## Issues
None. No Critical, High or Medium finding.

## Assumptions made
- Tasks 21, 22 and 24 (kg-web-live, kg-adapter-identity, kg-adapter-wiki-links) are blocked on identity / wiki and out of scope. Their effects (assignee search and eligibility use the fail-closed stand-ins, Wiki-page closes answer `MSG_NEW_KG_3`, Department names fall back to the PM's membership names) are deferred and do not fail this task.
- A criterion whose test is outside the module's trace paths but names the AC and passes counts as tested (AC-010.1).

## Test Report
See `task-12-kg-reopen-test-report.md`. Task tests: GapReopenRuleTest (10), GapReopenIT (5) — all passed.
