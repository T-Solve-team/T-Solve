# Test Report: triage — Task 14: Project filter options (KAN-580)

- Code under review: squash commit `9457e389` on `main` (PR #616, head `b780f0f1`).
- Evidence: GitHub Actions run 50331367844. Nothing was run locally (project rule: CI is the test evidence).
- Date: 2026-12-22

## CI jobs

| Job | Result | Tests |
|-----|--------|-------|
| backend-tests (unit) | pass | 5221 run, 0 failures; `SuggestionResultControllerTest` 10, `SuggestionResultServiceImplTest` 16 |
| backend-tests (it-other-b) | pass | 1040 run, 0 failures; `ManagedProjectRepositoryIT` 5 |
| backend-tests (it-other-a) | pass | 504 run, 0 failures |
| backend-tests (it-keycloak-a, it-keycloak-b) | pass | counts not read |
| frontend-tests (1/4) | pass | `TriageHistoryPage.test.tsx` 32, triage `mocks/handlers.test.ts` 9 |
| frontend-tests (2/4, 3/4, 4/4), frontend-checks | pass | counts not read |
| gitleaks, pr-title | pass | |
| infra | skipped | no infra change |

## Feature tests

- `SuggestionResultControllerTest`: `AC_003_7_routesProjectsToTheOptionsListInsteadOfIssueDetail`, `AC_003_7_requiresASessionForProjectOptions`, `AC_003_7_requiresProjectManagerForProjectOptions`
- `SuggestionResultServiceImplTest`: `AC_003_7_returnsManagedProjectsByKeyWithPublicIds`, `AC_003_7_returnsEmptyOptionsWhenNoProjectsAreManaged`
- `TriageHistoryPage.test.tsx`: the three `AC-001.3` option tests, one of them for BUG-321

## Coverage

CI publishes no coverage report. The case of BUG-545 (an offered Project missing from the session) has no test.
