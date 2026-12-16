# Test Report: identity — Task 14a: first-admin-creator

**Date:** 2026-12-16
**Commands:** `mvn -q -Dtest='AccountFirstAdminCreatorTest,AccountFirstAdminCreatorOpsProfileTest' test` (reviewer) · `gh pr checks 577` (CI full suites) · `bun harnessclaude/hooks/sdd.ts trace identity STORY-010`

## Results
- Reviewer re-run: AccountFirstAdminCreatorTest 11 passed, AccountFirstAdminCreatorOpsProfileTest 1 passed, 0 failed, 0 skipped (~13 s test time). Exit 0.
- CI on PR #577 (head cd3d450d): backend, unit, it-other-a, it-other-b, it-keycloak-a and it-keycloak-b all pass. it-keycloak-b failed twice on a Maven Central 429 while building the fake-google image and passed on re-run. That was an infrastructure failure, not a test failure. frontend, gitleaks and pr-title pass.
- Developer verify, as reported on the card and not re-run: `mvn spotless:check test` 5072 tests, 0 failures. ITs AccountFirstAdminCreatorIT and AccountRepositoryIT 23/23.
- The local surefire report `AccountFirstAdminCreatorIT.txt` (09:20, 3 failures and 3 errors) is stale from the red phase. The failsafe report at 09:24 shows 8/8 passing.

## Coverage
No coverage command was run. The spec gives no threshold.

## Acceptance Criteria → Tests
AC-010.1 to AC-010.8 are all covered (✓). See the Traceability section of the review. No criterion is uncovered.

## Failures
None. The AC-010.4 gap (weak email check) is a review finding with no failing test, because no test case exercises it.

## Notes
- The AC-010.6 test (`verify(never()).claimEmail`) and the AC-010.8 test (pinning) cannot go red. Both were accepted by Q4 and Q6.
- The AC-010.2 trigger test fails without `@Transactional`, so it proves the criterion.
