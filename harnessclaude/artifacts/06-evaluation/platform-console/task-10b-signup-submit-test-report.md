# Test Report: platform-console — Task 10b: signup-submit

**Date:** 2026-12-21
**State:** uncommitted worktree `T-Solve-wt-KAN-592`, branch `feat/KAN-592-platform-console-signup-submit`, base `fa3271b31`
**Commands (from `backend/`):**
`mvn -Dit.test=SignupSubmitIT,SignupHoldRaceIT -Dtest=SignupLogPrivacyTest,SignupCodeServiceImplTest,ConsoleOverviewServiceImplTest -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false verify`
(compiles main and the whole test tree, runs the targeted tests, then `spotless:check`) · `bun harnessclaude/hooks/sdd.ts trace platform-console STORY-002`

The full backend suite was not run locally (CLAUDE.local.md §3); it runs in GitHub CI on the PR.

## Results
- Unit (surefire): Tests run: 23, Failures: 0, Errors: 0, Skipped: 0
  - `SignupLogPrivacyTest` 4 (not run by the developer because the test tree did not compile then), `SignupCodeServiceImplTest` 17, `ConsoleOverviewServiceImplTest` 2 (both touch the changed repositories / config)
- Integration (failsafe): Tests run: 11, Failures: 0, Errors: 0, Skipped: 0
  - `SignupHoldRaceIT` 4 (15.7 s, 5 race rounds each), `SignupSubmitIT` 7 (5.3 s)
- Compile: main and test tree pass (the QA cast fix at `SignupHoldRaceIT:284` is in place) · `spotless:check`: pass
- BUILD SUCCESS, 46 s, exit 0. Log: `C:\Users\ADMIN\AppData\Local\Temp\claude\s\362233276386\scratchpad\kan592-review-tests.log`
- No `Unhandled exception` or `duplicate key` line in the log: the index-path cases are answered as 409 problems, not 500s.

Developer's verify (from the card): `mvn spotless:check` exit 0; `SignupSubmitIT,SignupHoldRaceIT,SignupSiteCheckIT,SignupCodeIT` 21 tests, 0 failures. `SignupSiteCheckIT` and `SignupCodeIT` were not re-run here; the only change after that run is the test-only cast that QA applied and re-ran.

## Coverage
No coverage run (targeted tests only). The spec sets no coverage threshold.

## Acceptance Criteria → Tests
```
  ✓ AC-002.1  CompanyPage.test.tsx, suggestSiteName.test.ts
  ✓ AC-002.2  CompanyPage.test.tsx, SignupSiteCheckIT.java
  ✓ AC-002.3  CompanyPage.test.tsx, SiteNameSuggesterTest.java, SignupSiteCheckIT.java, SignupSubmitIT.java
  ✓ AC-002.4  CompanyPage.test.tsx, SignupSiteCheckIT.java, SignupRateLimiterIT.java
  ✓ AC-002.5  CompanyPage.test.tsx, SignupSubmitIT.java
  ✓ AC-002.6  CompanyPage.test.tsx
  ✓ AC-002.7  CompanyPage.test.tsx, SignupSubmitIT.java
  ✓ AC-002.8  SignupHoldRaceIT.java, SignupSubmitIT.java
  ✓ AC-002.9  CompanyPage.test.tsx, SignupHoldRaceIT.java, SignupSubmitIT.java
  ✓ AC-002.10  CompanyPage.test.tsx, SignupHoldRaceIT.java, SignupSubmitIT.java
  ✓ AC-002.11  SignupHoldRaceIT.java, SignupSubmitIT.java
  ✓ AC-002.12  CompanyPage.test.tsx, SignupSubmitIT.java
  ✓ AC-002.13  CompanyPage.test.tsx, LinkPage.test.tsx
  ! ids in tests but not in the spec: AC-013.13
trace platform-console (STORY-002): 13/13 acceptance criteria have a test
```
(`AC-013.13` predates this task.)

## Failures
None.

## Notes
- No flaky behaviour seen: the race loops (5 rounds x 4 tests) passed on this run, the developer's 3 runs and QA's re-run.
- No skipped tests; no test over 5 s on its own.
- Not covered by any test (known limits from the QA plan): a Workspace created between the catalog check and commit; Operator approve against a same-email replace (Task 13); outbox failure after commit; the bare `POST /api/v1/signups` through the real security chain (see review finding 4).
