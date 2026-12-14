---
module: knowledge-gap
feature: kg-web-shell
task: 16
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 16: Web — feature shell, route, menu, messages and mocks

Final module evaluation (KAN-552) on current `origin/main` (69b25102), worktree `kan-552-eval`. Judged against
`harnessclaude/artifacts/03-modules/knowledge-gap/spec.md` only; earlier verdicts were not copied.

## Summary
Menu entry "Knowledge gaps" for PM, TR and KM opening `/knowledge-gaps`, routes for list and detail, `MSG_NEW_KG_1..4` in the catalog, and MSW handlers with two Departments, a No Department topic, closed and reopened topics and the STORY-003..007 errors.

Verdict: **pass** — every in-scope criterion has a passing test, and there is no Critical or High finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-010.1, AC-010.10 met. |
| Completeness | pass | Both criteria tested (AC-010.1 outside the module trace paths, see Issue 1). |
| Correctness | pass | All tests pass. |
| Integration | pass | Handlers use the generated client types. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-001 … STORY-010` → 73/74 (the 74th, AC-010.1, has tests outside the trace paths, see Task 16). Lines for this task:

```
✗ AC-010.1  no test under this module's paths (backend/src/main/java/vn/tsolve/knowledgegap/**, backend/src/test/java/vn/tsolve/knowledgegap/**, frontend/src/features/knowledge-gap/**, backend/src/main/resources/db/changelog/**, frontend/openapi/tsolve-api.yaml, frontend/src/shared/api/generated/**, backend/src/main/java/vn/tsolve/integration/KnowledgeGap*.java, backend/src/test/java/vn/tsolve/integration/KnowledgeGap*.java, docs/bug-log.md) — tests elsewhere? add their folder to paths mentions it
✓ AC-010.10  frontend/src/features/knowledge-gap/mocks/handlers.test.ts
```

## Issues
1. Low (traceability tooling) — `sdd.ts trace` reports AC-010.1 as having no test because its tests are in `frontend/src/app/layout/menu-config.test.ts:80,121`, outside the module's trace paths. The tests exist, name the AC and pass, so this is not a MISSING finding. Fix: add `frontend/src/app/layout/menu-config.test.ts` to the module's trace paths.

## Assumptions made
- Tasks 21, 22 and 24 (kg-web-live, kg-adapter-identity, kg-adapter-wiki-links) are blocked on identity / wiki and out of scope. Their effects (assignee search and eligibility use the fail-closed stand-ins, Wiki-page closes answer `MSG_NEW_KG_3`, Department names fall back to the PM's membership names) are deferred and do not fail this task.
- A criterion whose test is outside the module's trace paths but names the AC and passes counts as tested (AC-010.1).

## Test Report
See `task-16-kg-web-shell-test-report.md`. Task tests: mocks/handlers.test.ts (8), src/app/layout/menu-config.test.ts (AC-010.1 cases at :80 and :121), src/app/router tests, src/shared/messages/catalog.test.ts — all passed.
