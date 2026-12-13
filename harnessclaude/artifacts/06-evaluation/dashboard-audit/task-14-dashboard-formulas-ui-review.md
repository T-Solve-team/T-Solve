---
module: dashboard-audit
feature: dashboard-formulas-ui
task: 14
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer (subagent)
iteration: 1
---

# Review: dashboard-audit — Task 14: dashboard-formulas-ui

## Summary
Fix range: `dfa6dd17..c5f154e5`, on `main` as squash `55f26f17` (PR #539). The full feature folder
`frontend/src/features/knowledge-dashboard/**` was reviewed on the current checkout. No later commit touches it.
The range also changes `DashboardRepository.java` and `DashboardReuseGapsIT.java` (BUG-453, BUG-454). These belong
to Task 12 and are not judged here.

Both attempt-1 issues are resolved:
- Issue 1 (AC-005.11 had no test): **resolved.** Three page tests were added. `sdd.ts trace` now reports 22/22.
- Issue 2 (formula placement): **resolved by the spec change.** AC-008.2, Requirement 10 and DA11 were reworded on
  13/12 and re-approved (`approvals.json`, `approvedAt 2026-12-13T08:07:46Z`). The code already matches the new
  wording, and the AC-008.2 test now checks it.

PR #539 CI run 49086123406 passed every check. The verdict is **pass**.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-008.2 (new wording): `n ÷ d` is always visible inside each rate's `role="group"` (`RateFigure.tsx:8-17`, `IssueAssistSection.tsx:89-104`). The Issue counts sit beside MTTR and baseline MTTR (`TimeSavedSection.tsx:144`) and beside the MTTR reduction (`TimeSavedSection.tsx:100-103`). Each card has exactly one `FormulaList`, a closed antd `Collapse` with a `<dl>` of catalog texts (`FormulaList.tsx:5-27`). It is used in Issue Assist (`IssueAssistSection.tsx:119`), Time saved (`TimeSavedSection.tsx:120`) and Chatbot (`DashboardFigures.tsx:76`). A figure shown as MSG04 is left out of the list, which matches AC-008.8 and AC-008.11 ("no formula parts"). AC-005.11: the page passes `projectScope` only when a Project is chosen. The value is `Department` when a Department is chosen, otherwise `Workspace` (`KnowledgeDashboardPage.tsx:45-47`). The note is rendered in Chatbot (`DashboardFigures.tsx:57`) and in Knowledge gaps (`DashboardFigures.tsx:86`). |
| Completeness | pass | All 22 criteria of STORY-005 and STORY-008 have a test that names them. The spec now matches the chosen layout (variant C). |
| Correctness | pass | CI run 49086123406 passed. The new AC-008.2 test checks each rate's parts inside its named group. For each of the 3 cards it checks: the toggle is `aria-expanded=false`, then `true` after a click; there is exactly one `<dl>`; its `<dd>` count equals the expected keys; and the texts come from `dashboardFormulas` (`DashboardFigures.test.tsx:115-167`). The AC-005.11 tests assert the Department note, the Workspace note and no note, each inside both `region` "Knowledge gaps" and `region` "Chatbot" (`KnowledgeDashboardPage.test.tsx:251-281`). |
| Integration | pass | No change to the contract or the generated client in this range. The page still reads the generated `KnowledgeDashboard` groups. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace dashboard-audit STORY-005 STORY-008` (paths under
`frontend/src/features/knowledge-dashboard/`):

```
  ✓ AC-005.1  pages/KnowledgeDashboardPage.test.tsx
  ✓ AC-005.2  pages/KnowledgeDashboardPage.test.tsx, hooks/useDashboardFilters.test.ts
  ✓ AC-005.3  pages/KnowledgeDashboardPage.test.tsx, hooks/useDashboardFilters.test.ts
  ✓ AC-005.4  pages/KnowledgeDashboardPage.test.tsx, mocks/handlers.test.ts
  ✓ AC-005.5  pages/KnowledgeDashboardPage.test.tsx
  ✓ AC-005.6  components/BarList.test.tsx, CoverageSection.test.tsx, FeedbackSection.test.tsx, OutcomesSection.test.tsx
  ✓ AC-005.7  pages/KnowledgeDashboardPage.test.tsx, mocks/handlers.test.ts
  ✓ AC-005.8  components/CoverageSection.test.tsx, DashboardFigures.test.tsx, FeedbackSection.test.tsx, OutcomesSection.test.tsx
  ✓ AC-005.9  pages/KnowledgeDashboardPage.test.tsx, components/FeedbackSection.test.tsx
  ✓ AC-005.10  mocks/handlers.test.ts
  ✓ AC-005.11  pages/KnowledgeDashboardPage.test.tsx
  ✓ AC-008.1 … AC-008.9, AC-008.11  components/DashboardFigures.test.tsx
  ✓ AC-008.10  mocks/handlers.test.ts
trace dashboard-audit (STORY-005, STORY-008): 22/22 acceptance criteria have a test
```

## Issues
None blocking. Notes, with no fix required:

1. `DashboardFigures.test.tsx:163-165` compares the formula texts with `expect.arrayContaining`. Together with the
   length check at line 162, this rules out extra or missing items. It does not check their order, and the spec
   gives no order.
2. The fix range also changes the backend for Task 12 (BUG-453, BUG-454). Those changes are judged in the Task 12
   review, not here.

## Assumptions made
- "Every rate and figure the card shows" (AC-008.2) is read as the figures that have a value. A figure shown as
  MSG04 has no formula in the list (AC-008.8, AC-008.11). The threshold table is a setting, not a computed figure,
  so it has no formula. Open for the PO if they want every formula listed always.
- The partial-baseline case is carried over from attempt 1. The Issue counts behind hours saved and pooled MTTR are
  hidden there (`TimeSavedSection.tsx:42,61,103`) because the contract has no pooled counts. This is a contract gap,
  not a code bug.
- Tests were not run locally (user rule). PR #539 CI is the test evidence.
- `progress.json` and the feature status were not changed (dispatcher rule). The main session sets `passing`.

## Test Report
See `task-14-dashboard-formulas-ui-test-report.md`. PR #539 CI run 49086123406 passed every check: frontend-checks,
frontend-tests 1-4, and the backend jobs. Trace: 22/22.
