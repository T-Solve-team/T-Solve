# Test Report: triage — Task 15: Restricted sources (KAN-538)

- Code under review: squash commit `d6b7775c` on `main` (PR #576, head `34a9c082`).
- Evidence: GitHub Actions run 50500499314. Nothing was run locally (project rule: CI is the test evidence).
- Date: 2026-12-22

## CI jobs

| Job | Result | Tests |
|-----|--------|-------|
| backend-tests (unit) | pass | 5225 run, 0 failures; `SuggestionGeneratorTest` 39, `IssueAssistServiceImplTest` 23, `AutomaticCommentPosterImplTest` 10 |
| backend-tests (it-other-b) | pass | 1231 run, 0 failures; `IssueAssistQueryIT` 6, `SuggestionResultRepositoryIT` 40 |
| backend-tests (it-other-a) | pass | 509 run, 0 failures |
| backend-tests (it-keycloak-a, it-keycloak-b) | pass | counts not read |
| gitleaks, pr-title | pass | |
| frontend-checks, frontend-tests, infra | skipped | no change there |

## Feature tests

- `SuggestionGeneratorTest`: the three `AC_005_15_…` tests (prompt and sources, dismissable duplicate, restricted best Ticket)
- `IssueAssistServiceImplTest`: `hidesTheSolutionBuiltFromARestrictedTicketFromTheReporter_AC_009_12_BUG_486`, `showsTheRestrictedSolutionToAResolverAndAProjectManagerOfTheProject_AC_009_12`
- `IssueAssistQueryIT`: `findsARestrictedTicketAmongTheSources_AC_009_12`
- `AutomaticCommentPosterImplTest`, `SuggestionResultRepositoryIT`: the BUG-527 tests

## Coverage

CI publishes no coverage report. The tests above cover both outcomes of each new condition.
