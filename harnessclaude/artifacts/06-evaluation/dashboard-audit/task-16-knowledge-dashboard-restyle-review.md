---
module: dashboard-audit
feature: knowledge-dashboard-restyle
task: 16
verdict: pass
attempt: 2
date: 2026-12-28
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: dashboard-audit — Task 16: knowledge-dashboard-restyle (KAN-683, quick change)

## Summary
Attempt 2 passes: the three findings of attempt 1 are fixed and there is no new blocking finding.

## Fixes checked

| # | Finding of attempt 1 | Result | Evidence |
|---|----------------------|--------|----------|
| 1 | "Show data" table cut at 375 px | fixed | `ColumnChart.tsx` passes `scrollX={440}` and `ellipsis: false` on the series columns (honoured by `DataTable`); dates are whole in `after-data-open-375.png`; test BUG-704; bug-log row. |
| 2 | Filters 180 px wide at 375 px | fixed | `DashboardFilters.module.css` stretches the wrapper up to 575 px; full width in `after-data-375.png`. No test (jsdom has no layout). |
| 3 | MSG04 set as a large figure | fixed | `TimeSavedSection.tsx` keeps plain text when `hoursSaved` is null; `DashboardFigures.test.tsx` checks it. |

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | STORY-005 and STORY-008 behaviour unchanged by the diff. |
| Completeness | pass | Findings 1 and 2 closed. |
| Correctness | pass | 37 tests passed; no critical code finding. |
| Integration | pass | No contract, route or kit change. |

## Traceability
`trace dashboard-audit (STORY-005, STORY-008): 23/23 acceptance criteria have a test`
(also: ids in tests but not in the spec: AC-024.11).

## Issues
Blocking: none.

Informational: the BUG-702/703/704 rows still need the PR number in "Fixed in" when the PR is opened.

Accepted by the card, not findings: the threshold table scrolls inside its card at 375 px; card padding and the
two-line header title come from `shared/ui` and the app shell; the series headers of "Show data" wrap between words.

## History
Attempt 1 (2026-12-28): fail. (1) `ColumnChart.tsx:88` "Show data" table had no `scrollX`;
(2) `DashboardFilters.module.css:1` filters not full width at 375 px; (3) `TimeSavedSection.tsx:42` MSG04 set as a
40 px figure (informational).

## Test Report
See `task-16-knowledge-dashboard-restyle-test-report.md`. No feature status changed (quick change; the card asks none).
