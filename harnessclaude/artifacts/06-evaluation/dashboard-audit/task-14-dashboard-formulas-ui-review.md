---
module: dashboard-audit
feature: dashboard-formulas-ui
task: 14
verdict: fail
attempt: 1
date: 2026-12-13
reviewer: harnessclaude-reviewer subagent (independent)
iteration: 1
---

# Review: dashboard-audit — Task 14: dashboard-formulas-ui

## Summary
Code range: squash `2c7767fc` (PR #517). Judged on `main` at `06bf8e0f`. No later commit touches
`frontend/src/features/knowledge-dashboard`. Only the Task 14 files were reviewed: `features/knowledge-dashboard/**`,
including the formula catalog and messages in `catalog.ts`.

The STORY-008 screen matches the spec contract. Every criterion from AC-008.1 to AC-008.11 has a test named with its
id. PR #517 CI run 48960339891 passed. The verdict is **fail** for one reason. The change deleted the only tests of
AC-005.11 and added no replacement: two page tests and one `GapsSection` test. The code still has the behaviour.
`sdd.ts trace` now reports AC-005.11 with no test: 21/22. Under the evaluate rules, a criterion with no test is a
fail.

There is also one spec-versus-design conflict that needs a PO decision (Issue 2). AC-008.2 says the formula text is
"beside every rate". The code puts the formula texts in a closed `Collapse` under each card. This follows the
user's choice of variant C on 2026-12-11, but the spec was not reworded to match.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-008.1–008.11 checked against the code. Issue Assist card: the four outcomes are one stacked bar with `n ÷ d` per legend item, plus accuracy, coverage, Resolver use and the threshold table with its changes. Time saved card: hours saved is the headline, with baseline and current MTTR bars and their Issue counts. A negative reduction reads "N% increase" (AC-008.9). NOT_ENOUGH_DATA shows MSG_NEW_DASHBOARD_1 and the "No baseline" Project list (AC-008.4). `lastSuccessAt` null shows MSG_NEW_DASHBOARD_4 in Time saved and Chatbot (AC-008.7). `lastRunFailed` shows a warning `Alert` with MSG_NEW_DASHBOARD_3 and keeps the figures (AC-008.6). A null rate or a null `openTopics` shows MSG04, with no parts and no formula (AC-008.8, AC-008.11). The AC-005.11 scope note is still rendered (`DashboardFigures.tsx:36,57,86`; the page computes it at `KnowledgeDashboardPage.tsx:45-47`). |
| Completeness | fail | AC-005.11 has no test (Issue 1). The formula placement differs from the wording of AC-008.2 and Requirement 10 (Issue 2, PO decision). |
| Correctness | pass | CI passed: frontend-checks (format, lint, typecheck, build, generate:api) and frontend-tests 1-4/4. The tests assert real values, for example `8 ÷ 20`, `30% faster`, `25% increase`, the formatted times and the absence of `0 ÷ 0`. The catalog texts match the spec's "Formulas" table and "Messages" table word for word. |
| Integration | pass | The page uses the generated `KnowledgeDashboard` types (`issueAssist`, `chatbot`, `knowledgeGaps`, `freshness`, `outcomes.needsUpdate`) from the regenerated client. The MSW handler answers all the new groups. It covers NOT_ENOUGH_DATA (ITNET Project), a failed run (IT Department) and no run (HR Department) (AC-008.10). The old `gaps` and `suggestions` sections are removed together with the contract groups they read. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace dashboard-audit STORY-005 STORY-008`:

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
  ✗ AC-005.11  no test under this module's paths
  ✓ AC-008.1 … AC-008.9, AC-008.11  components/DashboardFigures.test.tsx
  ✓ AC-008.10  mocks/handlers.test.ts
trace dashboard-audit (STORY-005, STORY-008): 21/22 acceptance criteria have a test
```

(All paths are under `frontend/src/features/knowledge-dashboard/`.)

## Issues

1. **AC-005.11 tests deleted with no replacement (MISSING, blocking).**
   - The change deleted `pages/KnowledgeDashboardPage.test.tsx` "AC-005.11 explains the Department scope of gaps
     when a Project is selected" and "…the Workspace scope… when an Admin chooses only a Project".
   - It also deleted `components/GapsSection.test.tsx` "AC-005.11 keeps the scope note when the section is empty".
   - The fixture `components/DashboardFigures.test.tsx:57` passes `projectScope: 'Department'`, but no test asserts
     the note.
   - The reworded AC-005.11 asks for the note in both the Knowledge gaps section and the Chatbot section. No test
     checks either section.
   - Expected: at least one test named `AC-005.11` asserts "Figures count the whole Department." inside
     `region "Knowledge gaps"` and `region "Chatbot"` when a Project is chosen in a Department. A second test
     asserts "Figures count the whole Workspace." when only a Project is chosen. A third asserts that the note is
     absent when no Project is chosen.
   - Actual: no test.
   - Fix: restore the two page tests at the end of `pages/KnowledgeDashboardPage.test.tsx`, scoped with
     `within(screen.getByRole('region', { name }))` for both sections. Optionally add a `DashboardFigures` unit
     test for the empty-section case. The behaviour already exists in `DashboardFigures.tsx:57` and
     `DashboardFigures.tsx:86`.

2. **The formula text is not beside its rate (spec gap; PO decision before attempt 2).**
   - `components/FormulaList.tsx:7-27` renders every formula of a card in one closed antd `Collapse`.
   - It is used at `components/IssueAssistSection.tsx:119` (7 rates in one list), at
     `components/TimeSavedSection.tsx:120` and at `components/DashboardFigures.tsx:76`.
   - Expected, per AC-008.2 and Requirement 10: the formula text is shown "beside every rate", next to its
     numerator ÷ denominator.
   - Actual: `n ÷ d` is always shown beside each rate, which meets that part of AC-008.2. The formula text is
     hidden until the user opens the card's "Formulas" panel, and it is listed away from its number.
   - The test (`DashboardFigures.test.tsx:124,138`) has to click open the panels before it can find the texts.
   - This layout is the user's choice of variant C on 2026-12-11, recorded in Task 14 and in
     `assets/dashboard-audit/issue-assist-figures-variants.html`. The spec (06/12) was not changed to match.
   - Fix, one of the following:
     - (a) Recommended: reword AC-008.2 and Requirement 10 through plan Change Mode. Suggested text: "the formula
       texts in a collapsible list under each card, with numerator ÷ denominator always beside the rate". The
       code stays as it is.
     - (b) Keep the spec and show each formula inline with its figure, for example as secondary text or a
       tooltip/popover on each `RateFigure` and legend item.

## Assumptions made
- Formula placement (Issue 2). I could not ask the user. I counted the always-visible numerator ÷ denominator as
  meeting the "parts" half of AC-008.2. I counted the collapsed list as not meeting "formula text beside every
  rate". This is open for the PO. On its own it would not decide the verdict. Issue 1 decides it.
- The heading "What Issue Assist did" counts as the "Issue Assist" section of AC-005.1.
- AC-008.2 asks for "the number of Issues they count" beside hours saved and MTTR reduction. The code shows the
  counts only when every Project of the scope has a baseline (`TimeSavedSection.tsx:42,61,103`). With a partial
  baseline, the response has no field for the pooled Issue counts behind those two figures (DA8). Hiding the count
  is safer than showing the whole-scope count. I accept this as a gap in the contract, not a code bug. Spec gap: if
  the PO wants those counts, the contract needs, for example, `baselineScopeResolvedIssues` and
  `baselineScopeSolvedAutomatically`.
- The global freshness `Alert` and the per-card note both show MSG_NEW_DASHBOARD_2. I treat that as meeting
  AC-008.5 ("beside MTTR and the Chatbot deflection").
- Tests were not run locally (user rule). PR #517 CI counts as test evidence.
- `progress.json` lists `dashboard-formulas-ui` as `in-progress`, not `evaluating`. The dispatcher told me not to
  change `progress.json`, so I did not set `fixing`. The main session owns that change.

## Test Report
See `task-14-dashboard-formulas-ui-test-report.md`. PR #517 CI run 48960339891 passed every check
(frontend-checks, frontend-tests 1-4/4, backend, gitleaks, pr-title; infra skipped). Trace: 21/22, AC-005.11
missing.
