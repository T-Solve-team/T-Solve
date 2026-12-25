# Test Report: platform-console — Task 7: workspace-actions-screen (attempt 2, PR #631 backend)

**Date:** 2026-12-21
**State tested:** `feat/KAN-551-platform-console-invitation-resend` at 6f3ce74aa (PR head, clean tree)
**Commands (reviewer, targeted only, no full verify):**
- `mvn -q test -Dtest=WorkspaceLoadServiceImplTest -Dsurefire.failIfNoSpecifiedTests=false`
- `mvn verify -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=InvitationResendIT,WorkspaceAccountReaderIT -Dfailsafe.failIfNoSpecifiedTests=false`
- `gh pr checks 631`

## Results
- `WorkspaceLoadServiceImplTest`: 16 run, 0 failed, 0 errors, 0 skipped (3.2 s). This covers the three new 7a tests.
- `InvitationResendIT`: 7 run, 0 failed, 0 errors, 0 skipped (28.8 s).
- `WorkspaceAccountReaderIT`: 4 errors, environment only. The `@SpringBootTest` context needs the local registry
  database: `registryLiquibase: Connection to localhost:5433 refused`. The test that existed before this PR
  (`countsOnlyActiveAccountsOfTheAskedWorkspace_AC_007_2`) failed the same way, and no assertion ran. The file has
  not changed since e249238d5, and CI ran it green on 170c66b62 (card). On this push it runs in the CI `it-other`
  parts.
- Spotless: part of the `mvn verify` above. The failsafe failure came from the context error above, not from
  formatting. The developer reports `spotless:check` exit 0.
- Developer's verify (card): 7a `mvn spotless:check test` 5366 tests, 0 failures. 7b QA `InvitationResendIT` 7/7,
  `WorkspaceActionIT` 12/12, spotless and typecheck exit 0.

## CI (`gh pr checks 631`, at the time of writing)
- pass: changes, gitleaks, pr-title, frontend-checks, frontend-tests 1/4–4/4, backend-tests (unit),
  backend-tests (it-keycloak-b).
- pending: backend-tests (it-keycloak-a), (it-other-a), (it-other-b). infra: skipped.

## Coverage
The spec gives no coverage threshold and no coverage command was run. Every criterion of STORY-009 is covered by a
test (below).

## Acceptance Criteria → Tests
```
  ✓ AC-009.1  frontend/src/features/platform-console/components/ResendInvitationButton.test.tsx, backend/src/test/java/vn/tsolve/console/service/impl/WorkspaceLoadServiceImplTest.java
  ✓ AC-009.2  frontend/src/features/platform-console/components/ResendInvitationButton.test.tsx, backend/src/test/java/vn/tsolve/console/InvitationResendIT.java
  ✓ AC-009.3  frontend/src/features/platform-console/components/ResendInvitationButton.test.tsx, backend/src/test/java/vn/tsolve/console/InvitationResendIT.java
  ! ids in tests but not in the spec: AC-013.13
trace platform-console (STORY-009): 3/3 acceptance criteria have a test
```
AC-010.1 (`INVITATION_RESENT`) and AC-011.5 (CSRF) are covered by `InvitationResendIT` "AC-010.1 audit write fails,
nothing sent" and "edge 4 caller not an operator".

## Failures
### `WorkspaceAccountReaderIT` — all 4 (environment)
- Error: `IllegalStateException: Failed to load ApplicationContext` caused by `registryLiquibase … localhost:5433 refused`.
- Cause: the local registry database container is not running. This is not a code defect.
- Suggested fix: none in the code. Read the result from the CI `it-other` parts.

## Notes
- No flaky or skipped tests. `InvitationResendIT` shares the `WorkspaceActionIT` slice, so it builds no new context.
