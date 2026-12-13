---
module: knowledge-gap
feature: kg-contract
task: 1
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 1: OpenAPI contract for the Knowledge gap endpoints

Final module evaluation (KAN-552) on current `origin/main` (69b25102), worktree `kan-552-eval`. Judged against
`harnessclaude/artifacts/03-modules/knowledge-gap/spec.md` only; earlier verdicts were not copied.

## Summary
Re-check of the contract on current main. The seven paths, operationIds, request/response schemas and status codes match Interface Contracts. Both findings of attempt 1 are fixed: the list description now states the AC-003.4 order (`frontend/openapi/tsolve-api.yaml:3972-3973`, "signal count of the last 30 days (highest first), then last signal time (newest first), then id") and says a `size` above 100 is read as 100, not refused. The generated client is in sync (`generate:api` no diff). A contract task owns no acceptance criterion of its own; the criteria it serves (STORY-003/004/005/007) are covered by the backend and screen tests below.

Verdict: **pass** — every in-scope criterion has a passing test, and there is no Critical or High finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Paths, methods, operationIds, fields and nullability as Interface Contracts. |
| Completeness | pass | Attempt-1 Issue 1 (ordering text) and Issue 2 (size cap text) fixed. |
| Correctness | pass | generate:api no diff; typecheck, lint, format pass. |
| Integration | pass | Generated client used by the screen tests (83 passing). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-001 … STORY-010` → 73/74 (the 74th, AC-010.1, has tests outside the trace paths, see Task 16). Lines for this task:

```
No acceptance criterion belongs to this task (a contract task); see the traceability of Tasks 7 to 20.
```

## Issues
1. Low (carried, optional) — `frontend/openapi/tsolve-api.yaml` `departmentId` stays a free string; the backend enforces UUID-or-`none` with 400 MSG06 (`GapListQuery.java:50-56`, `KnowledgeGapController.java:42-43` documents the pattern for springdoc). No action required.

## Assumptions made
- Tasks 21, 22 and 24 (kg-web-live, kg-adapter-identity, kg-adapter-wiki-links) are blocked on identity / wiki and out of scope. Their effects (assignee search and eligibility use the fail-closed stand-ins, Wiki-page closes answer `MSG_NEW_KG_3`, Department names fall back to the PM's membership names) are deferred and do not fail this task.
- A criterion whose test is outside the module's trace paths but names the AC and passes counts as tested (AC-010.1).

## Test Report
See `task-1-kg-contract-test-report.md`. Task tests: `npm run generate:api` (no diff), `npm run typecheck`, `npm run lint`, `npm run format:check` — all passed.
