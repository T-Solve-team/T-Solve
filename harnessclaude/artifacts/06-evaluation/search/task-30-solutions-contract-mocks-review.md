---
module: search
feature: solutions-contract-mocks
task: 30
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: search — Task 30: Contract and mocks of the Solutions screen

## Summary
Judged against the current code (squash 5d8e0626, PR #439). `frontend/openapi/tsolve-api.yaml` carries the spec's Interface Contracts: `getTickets` gains `projectId`, `scope`, `mine`; `searchTickets` gains `projectId`, `scope`, `mine` and `status` limited to `PUBLISHED | NEEDS_UPDATE`; `TicketSummary` gains `solutionScope`, `helpfulRate`, `ratingCount`; `TicketSearchResult` gains `status`, `solutionScope`, `ratingCount`; new `getSolutionFilterOptions` and `SolutionFilterOptions`; the generated client follows. One mock set (`features/search/mocks/search-data.ts`, 30 Solutions typed with `TicketSummary`) serves the list, the filter options and the search, and `handlers.ts` applies the spec's filters, sort and paging. Tests were verified on CI, not run locally.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-004.1: `getGetTicketsMockHandler` returns the 30 mock Solutions (>= 25), UUID ids, covering every status, source, scope and the fixture Departments; `getGetSolutionFilterOptionsMockHandler` builds sorted distinct Projects and Departments from them. AC-004.2: `matchesCommonFilters` applies `departmentId`, `projectId`, `source`, `status`, `scope`, `mine` (signed-in dev user); `SORT_VALUE` covers the sort keys; `paging` reads a negative page or size as page 0 of 20; `reviewDueDate` is test-checked to exist only for Pending review and Changes requested. AC-004.3: `matchingSearch` keeps only PUBLISHED and NEEDS_UPDATE whose title, excerpt or Solution text contains `q` (case-insensitive) and applies the same filters and paging; the data holds `helpfulRate` null rows and Needs update rows. AC-004.4: the feedback handler test (existing handler) answers 204 / 400 MSG01 / 400 MSG02 / 404. |
| Completeness | pass | 4/4 criteria have a test. Contract matches the spec's `TicketSummary`/`TicketSearchResult` required fields and enums. |
| Correctness | pass | Mock rows are typed from the generated types, so drift fails `typecheck`. The `mine` filter returns nothing when no dev user is signed in rather than everything (fail-closed for the mock). |
| Integration | pass | NFR 4: the screens depend only on the contract; hooks use the generated `useGetTickets`, `useSearchTickets`, `useGetSolutionFilterOptions`. The mock still honours `resolvedFrom`/`resolvedTo`, which the contract keeps. `npm run generate:api` leaves no diff is covered by the PR's CI verify. |

## Traceability
```
  ✓ AC-004.1  frontend/src/features/search/mocks/handlers.test.ts
  ✓ AC-004.2  frontend/src/features/search/mocks/handlers.test.ts
  ✓ AC-004.3  frontend/src/features/search/mocks/handlers.test.ts
  ✓ AC-004.4  frontend/src/features/feedback/mocks/handlers.test.ts
trace search (STORY-004): 4/4 acceptance criteria have a test
```

## Issues
None. Note (Low): the Task text also lists `TicketStatus` `DRAFT`/`NEEDS_UPDATE` and source `UPDATE`; the generated model already has the eight statuses and five sources, which the page tests rely on.

### Assumptions made
- AC-004.2 "`reviewDueDate` only for Pending review and Changes requested" is read as: the mock data holds a value for those statuses and null for every other, which the test asserts over the list.

## Test Report
See `task-30-solutions-contract-mocks-test-report.md`. Tests verified on CI (PR #439 passed; main green at 03ec8469), not run locally.
