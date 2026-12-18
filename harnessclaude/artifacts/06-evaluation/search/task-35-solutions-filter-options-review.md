---
module: search
feature: solutions-filter-options
task: 35
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: search — Task 35: Filter options API

## Summary
Judged the code now on `chore/KAN-503-search-evaluate` (= `main` 03ec8469) against the current spec; code came with PR #462
(squash 8490dd9f). `GET /api/v1/tickets/filter-options` returns the distinct Projects and Departments of the AC-006.1
scope under the chain rule, each sorted by name, with two empty lists for an empty scope. No Critical or High finding.
Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `TicketListServiceImpl.filterOptions` (:88-100) reads `findFilterOptions(TicketListSpecs.latestVisible(scope))`, a `SELECT DISTINCT` of project and department public ids and names (`TicketListRepositoryImpl`), then sorts each list by name and de-duplicates departments (AC-013.1). Project `name` is `jira_project_key` (AC-006.6). Because it reuses `latestVisible`, a COMPANY Solution of another Department brings that Department into the options, and a replaced version contributes nothing (the Department-of-another-version case is tested). An empty scope gives `new SolutionFilterOptionsResponse([], [])` (AC-013.3). |
| Completeness | pass | AC-013.1, 013.2, 013.3 each have a test (trace 3/3). |
| Correctness | pass | `TicketFilterOptionsIT` seeds a Project via COMPANY scope, membership PROJECT scope, own-Department scope, a hidden PROJECT Solution, a deleted Department and an unused Project; the assertion is exact `containsExactly` in name order. CI of PR #462 passed. |
| Integration | pass | `getSolutionFilterOptions` operation id and `SolutionFilterOptions` schema as in the contract; `@PreAuthorize` TICKET_RESOLVER / PROJECT_MANAGER gives 403 MSG08 to others, no session gives 401 (`TicketListControllerTest`, AC-013.2). The endpoint takes no Workspace input. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace search STORY-013` — 3/3 acceptance criteria have a test:
AC-013.1 TicketListControllerTest, TicketFilterOptionsIT · AC-013.2 TicketListControllerTest ·
AC-013.3 TicketListControllerTest, TicketFilterOptionsIT.

## Issues
No blocking issue.
1. Info — sorting is `String.compareTo` (case-sensitive, code-point order), so "alpha" sorts after "Zulu". The spec says
   "sorted by name" only, and the web app shows the order as returned (AC-001.19); Project keys are upper case, so low impact.

## Test Report
See `task-35-solutions-filter-options-test-report.md`. No Docker here; CI evidence used.

## Assumptions made
- "Sorted by name" read as plain string order; the spec names no collation.
