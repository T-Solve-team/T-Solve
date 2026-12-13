# Test Report: platform — Task 7 (7a–7d, KAN-255, PR #508): provisioning-core, provisioning-rules, new-server-ownership, new-server-bootstrap

**Date:** 2026-12-10 (attempt 2)
**State tested:** `feat/KAN-255-platform-provisioning` at 5d1d99ab (tree clean except these two review files; the same
commit is pushed and is the PR head)
**Commands (reviewer, targeted only, per card):**
- `mvn -B -ntp verify -Dtest=TenantBootstrapCliTest -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dit.test=WorkspaceProvisioningIT,TenantBootstrapCliIT,IssueAssistContextIT,GapSignalStoreIT,DataPlaneRolesIT`
- Re-run of the classes that failed in CI: `mvn -B -ntp verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dit.test=KeycloakThemeIT,KeycloakFailurePlacementIT,OpsRealmImportIT`
- Trace: `bun harnessclaude/hooks/sdd.ts trace platform STORY-001 STORY-013`
- CI: `gh pr checks 508`, `gh run view 48584996656 --job <id> --log[-failed]`

## Results
- Unit: TenantBootstrapCliTest 16 run, 0 failures.
- ITs: WorkspaceProvisioningIT 20 (18 + 2 new BUG-439), TenantBootstrapCliIT 7 (6 + 1 new BUG-440), IssueAssistContextIT 2,
  GapSignalStoreIT 4, DataPlaneRolesIT 8. Total 41 run, 0 failures, BUILD SUCCESS.
- Re-run: KeycloakFailurePlacementIT 6, KeycloakThemeIT 3, OpsRealmImportIT 23. Total 32 run, 0 failures, BUILD SUCCESS.
- **PR #508 CI (run 48584996656, on 5d1d99ab):** `backend-tests (unit)` pass, `it-other-a` pass (436 run), `it-other-b` pass
  (945 run), `it-keycloak-b` pass (31 run), `it-keycloak-a` **fail** (8 run, 3 errors), `backend` aggregate fail. infra,
  frontend, gitleaks and pr-title pass. The frontend jobs were skipped (no frontend change).
- Developer's verify (card, on 5d1d99ab content): `mvn spotless:check test` 4418 run, 0 failures; 12 IT classes 96 run,
  0 failures; `registry-adopt.test.sh` all checks passed. I did not re-run it.

## Coverage
Not measured (targeted runs only). The spec gives no coverage threshold.

## Acceptance Criteria → Tests
`trace platform (STORY-001, STORY-013): 41/52 acceptance criteria have a test`. This is unchanged from attempt 1:
✗ AC-001.34 (a later task) and AC-013.7–.10, .12, .27–.31 (Tasks 9 and 28) are outside this PR. Warning: `AC-005.11`
(WorkspaceCatalogImplTest, not this PR). The new tests name AC-013.6, .16, .23 and AC-001.28 / edge 123 with the bug ids
BUG-439 and BUG-440.

## Failures

### CI `it-keycloak-a` — `OpsRealmImportIT`, `KeycloakThemeIT`, `KeycloakFailurePlacementIT`
- Error: `ContainerFetchException: Can't get Docker image` ← `DockerClientException: Could not build image: The command
  '/bin/sh -c mvn -q -B -f /src/pom.xml package' returned a non-zero code: 1`. Before it the log shows Maven Central
  `HTTP Status: 429`.
- Cause: BUG-438 (fake-google image build rate-limited on the runner), not this code. The same three classes pass
  locally on 5d1d99ab.
- Suggested fix: `gh run rerun 48584996656 --failed`. Merge only on a green `backend` check.

## Notes
- The 25 C1 errors of attempt 1 are gone in CI. TwoInstanceCallbackIT (22), IssueAssistContextIT (2), GapGroupingIT (10),
  GapSignalListenersIT (5), GapSignalStoreIT (4), KnowledgeGapSchemaIT (5) and NeedsUpdateSignalIT (5) pass, and so does
  KeycloakSignInEndToEndIT (7).
- Slow: WorkspaceProvisioningIT 43 s, TenantBootstrapCliIT 26 s, KeycloakFailurePlacementIT 80 s, OpsRealmImportIT 48 s
  (locally).
