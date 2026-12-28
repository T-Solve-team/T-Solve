---
module: platform-console
feature: kan-695-console-pages
task: quick-change
verdict: fail
attempt: 1
date: 2026-12-28
reviewer: tsolve-code-reviewer
---

# Review: platform-console — KAN-695 PR 2, Console pages (uncommitted)

## Summary
Styling only; labels and behaviour are unchanged, and the 375 px screenshots match the design. One visual regression to fix
before commit: the figure column headers are no longer right-aligned over their values.

## Criteria
| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | Issue 1 |
| Completeness | pass | Stacked tables, filters, counts, Actions line and column widths as planned from the mockup |
| Correctness | pass | platform-console 99/99 |
| Integration | pass | `shared/ui` untouched; no `.ant-*`, hex colour or new dependency |

## Traceability
`sdd.ts trace platform-console STORY-006 STORY-007 STORY-004 STORY-010`: 39/39 acceptance criteria have a test
(it also lists ids in tests that are not in the spec: AC-001.61, AC-008.4, AC-013.x).

## Issues
1. `frontend/src/features/platform-console/components/WorkspaceTable.module.css:8` — `.figure { text-align: right }`
   loses to antd's `.ant-table-wrapper .ant-table-thead > tr > th { text-align: start }`, so the headers of the figure
   columns (Users, Last sign-in ... Storage) are left-aligned while the values are right-aligned. Before this change
   `align: 'right'` aligned both, and the mockup right-aligns both (`after/workspaces-1366.png`: "Users" starts at the
   left edge of its column, "40" ends at the right). Fix: inside the same media query use
   `th.figure.figure.figure, td.figure`, and check in the browser.

Informational (no change asked):
- Operator Audit at 1366 cuts "Workspace suspended" / "reactivated" with "…" (`pages/AuditPage.tsx:36`, width 160).
  The mockup widths are the accepted design.
- At 1366 without a vertical scrollbar 15 px of "Last sign-in" shows beside the Actions column (the widths assume a
  scrollbar).

## Test Report
See `kan-695-console-pages-test-report.md`.

Fixed after this review: the number column headers are now right-aligned in `WorkspaceTable.module.css`; checked in the browser before the commit.
