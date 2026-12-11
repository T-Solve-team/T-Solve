---
module: search
feature: solutions-search
task: 32
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: search — Task 32: Search mode of the Solutions screen

## Summary
Judged against the current code (squash 5d8e0626, PR #439). With a non-blank trimmed `q` in the URL, `SolutionsPage` calls `useTicketSearch` and shows `SearchResultList` in place of the table; without one the search hook is disabled (`enabled: params.q !== ''`) and the table list is enabled instead. The same `SolutionFilters` element sits at the same tree position in both modes, so the Search input is not remounted and keeps focus. Every filter is sent to the search; Status offers only All, Published, Needs update with a query; adding a query drops another `status` from the URL and resets the page; clearing the query returns to the table from page 1 with the same filters. Cards carry the Solution scope, `"N% helpful (count)"` with a thumbs-up only when `helpfulRate` is not null, `Resolved —` for a null `resolvedAt`, and for `NEEDS_UPDATE` the tag and the line "This Solution may be outdated or wrong". `SearchPage` is gone. Tests were verified on CI, not run locally.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-002.1/002.2 mode switch by `hasQuery`; AC-002.3 `onSearch` ignores blank text unless the source is the clear icon, sends the trimmed text, page 0 and size 20 (`page: list.page - 1`, `PAGE_SIZE`); AC-002.4 `maxLength` 200 and the spec placeholder; AC-002.5 `status` limited with `SearchTicketsStatus`, `handleFilterChange('q')` deletes a non-search status; AC-002.6 `list.setFilter` resets to page 1; AC-002.7/002.8/002.15/002.17 `SearchResultCard`; AC-002.9 "Total N items", 20 per page; AC-002.10 URL state, `q` capped at 200 on read; AC-002.11-002.13 loading, MSG04, error with `refetch`; AC-002.14 plain text; AC-002.16 focus kept, removal of `q` shows the table from page 1. |
| Completeness | pass | 17/17 criteria of STORY-002 have a test. |
| Correctness | pass | `helpfulRate` 0 shows "0% helpful" (check is `!== null`); an invalid `status` in a shared link is not sent. A blank/whitespace `q` never reaches the API. Excerpt and title render as React text. |
| Integration | pass | Uses the generated `searchTickets` client with the new parameters; no Workspace is sent (requirement 4). |

## Traceability
```
  ✓ AC-002.1  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.2  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.3  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.4  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.5  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.6  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.7  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.8  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.9  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.10  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.11  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.12  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.13  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.14  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.15  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.16  frontend/src/features/search/pages/SolutionsPage.test.tsx
  ✓ AC-002.17  frontend/src/features/search/pages/SolutionsPage.test.tsx
trace search (STORY-002): 17/17 acceptance criteria have a test
```

## Issues
None blocking.
- Note (Low): opening a link that has both `q` and a non-search `status` (for example `DRAFT`) keeps `status=DRAFT` in the URL while the filter shows "All statuses" and the API gets no status; only adding a query through the box removes it, as AC-002.5 words it. Harmless.

### Assumptions made
- AC-002.7's "thumbs-up icon" is judged present when `LikeOutlined` renders beside the rate (aria-hidden).

## Test Report
See `task-32-solutions-search-test-report.md`. Tests verified on CI (PR #439 passed; main green at 03ec8469), not run locally.
