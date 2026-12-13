# Test Report: dashboard-audit — Task 14: dashboard-formulas-ui

**Date:** 2026-12-13
**Code:** squash `2c7767fc` (PR #517), judged on `main` at `06bf8e0f`. No later commit touches the feature folder.
**Reviewer:** harnessclaude-reviewer subagent (independent)

## Results

| Check | Result | Evidence |
|-------|--------|----------|
| Tests run locally | NOT RUN | User rule: no npm or mvn locally. Tests were verified on CI. |
| PR #517 CI (run 48960339891) | PASS | `gh pr checks 517`: changes, frontend, frontend-checks (format:check, lint, typecheck, build, generate:api diff), frontend-tests 1/4–4/4, backend, backend-tests (unit, it-keycloak-a/b, it-other-a/b), gitleaks and pr-title all pass. infra was skipped. |
| `sdd.ts trace dashboard-audit STORY-005 STORY-008` | FAIL | 21/22. AC-005.11 has no test under the module's paths. |

## Tests in the range (Task 14 files)

- `components/DashboardFigures.test.tsx` (new) has one test each for AC-005.8, AC-008.1, AC-008.2, AC-008.3,
  AC-008.4, AC-008.5, AC-008.6, AC-008.7, AC-008.8, AC-008.9 and AC-008.11. I checked the assertions against
  `DashboardFigures.tsx`, `IssueAssistSection.tsx`, `TimeSavedSection.tsx`, `RateFigure.tsx`, `FormulaList.tsx`
  and `catalog.ts`, and they match. The formula texts are found only after the test opens the `Collapse` panels.
- `mocks/handlers.test.ts`: the new AC-008.10 test covers every group, NOT_ENOUGH_DATA (ITNET), a failed run (IT)
  and no run (HR). The AC-005.10 tests were updated to `knowledgeGaps` and `chatbot`.
- `pages/KnowledgeDashboardPage.test.tsx`: AC-005.1 now checks the section heading order of variant C from one
  request. The two AC-005.11 tests were **removed**.
- `components/OutcomesSection.test.tsx`: fixture gains `needsUpdate`; the "Pending review" assertion moved out
  (now in `SolutionStatusSection`, covered by AC-008.3).
- Deleted: `components/GapsSection.test.tsx` (AC-005.6, AC-005.8, AC-005.11) and
  `components/SuggestionsSection.test.tsx` (AC-005.6, AC-005.8). The sections they tested are gone. The tests of
  AC-005.6 and AC-005.8 remain in other files. **AC-005.11 is left with no test.**

## Coverage
CI did not publish a coverage number. Every AC-008 criterion has a test. Missing: AC-005.11.
