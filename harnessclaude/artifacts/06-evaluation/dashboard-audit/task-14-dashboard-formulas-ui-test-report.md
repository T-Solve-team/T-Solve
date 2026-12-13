# Test Report: dashboard-audit — Task 14: dashboard-formulas-ui

**Attempt:** 2
**Date:** 2026-12-13
**Code:** fix range `dfa6dd17..c5f154e5`, squash `55f26f17` (PR #539). The full feature folder was judged on the
current checkout.
**Reviewer:** harnessclaude-reviewer (subagent)

## Results

| Check | Result | Evidence |
|-------|--------|----------|
| Tests run locally | NOT RUN | User rule: no npm or mvn locally. Tests were verified on CI. |
| PR #539 CI (run 49086123406) | PASS | All checks passed: frontend-checks (format:check, lint, typecheck, build), frontend-tests 1/4–4/4 and the backend jobs. |
| `sdd.ts trace dashboard-audit STORY-005 STORY-008` | PASS | 22/22 acceptance criteria have a test. |

## Tests in the range (Task 14 files)

- `pages/KnowledgeDashboardPage.test.tsx`: 3 new AC-005.11 tests.
  - A Department and a Project are chosen: "Figures count the whole Department." appears in both the `region`
    "Knowledge gaps" and the `region` "Chatbot".
  - Only a Project is chosen (Admin): "Figures count the whole Workspace." appears in both sections.
  - No Project is chosen: no scope note appears in either section.
- `components/DashboardFigures.test.tsx`: the AC-008.2 test was rewritten for the reworded criterion.
  - It checks each rate's `n ÷ d` inside the rate's named group.
  - It checks the Issue counts in the "Time saved" card.
  - For each of the 3 cards, it checks one closed `Formulas` toggle, which opens on click.
  - It checks that each card has one `<dl>` with exactly the catalog texts of the card's figures.

## Coverage
CI did not publish a coverage number. Every criterion of STORY-005 and STORY-008 has a test.
