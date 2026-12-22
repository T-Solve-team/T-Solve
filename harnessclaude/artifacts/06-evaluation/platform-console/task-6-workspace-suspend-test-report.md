# Test Report: platform-console — Task 6/7 (PR #625)

**Date:** 2026-12-19
**Commands:** `mvn -q -o test -Dtest=ConsoleProvisioningConfigTest,EmailOutboxDispatchHandlerTest,EmailOutboxServiceImplTest,OutboxOnlyConfigurationTest,WorkspaceLoadServiceImplTest,ConsoleWorkspaceControllerTest`

## Results
- Quick unit tests: exit 0 (quiet mode, no counts printed). Full suites and Docker ITs not run locally; CI ran them on the PR.

## Acceptance Criteria → Tests
`sdd.ts trace platform-console STORY-008`: 6/6 criteria have a test. STORY-009 backend: no IT (InvitationResendIT missing).

## Notes
BUG-523 (RegistryChangelogIT.migrationCreatesExpectedRegistrySchema) and BUG-524 (ConsoleProvisioningConfigTest.workspaceProvisioningServiceIsUnavailableWhenTenantPoolRegistryIsNotRouted) have regression tests; bug-log rows show PR #625.
