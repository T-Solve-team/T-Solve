# Test Report: platform — Quick change BUG-431 (KAN-562): label `api.` requests with the Workspace their service binds

**Date:** 2026-12-07 · **Attempt:** 1
**State tested:** worktree `T-Solve-wt-KAN-562`, branch `fix/KAN-562-platform-api-workspace-label`, uncommitted on
origin/main 68ad117a (7 files, the same list as the developer's hand-off).
**Commands (reviewer, targeted only, per the card), in `backend/`:**
`mvn -B -q -Dspotless.check.skip=true -Dtest=TenantServerRequestObservationConventionTest,JiraAppTokenServiceImplTest,TenantMetricsTest,ThreadLocalTenantContextTest,PlatformTenantScopeTest,WebSessionFilterTenantContextTest test` ·
`mvn -B -q spotless:check` · `bun harnessclaude/hooks/sdd.ts trace platform STORY-016`

## Results
- Reviewer, targeted: Total 43 · Passed 43 · Failed 0 · Skipped 0 · exit 0
  - TenantServerRequestObservationConventionTest 4 · JiraAppTokenServiceImplTest 15 · TenantMetricsTest 5 ·
    ThreadLocalTenantContextTest 11 · PlatformTenantScopeTest 4 · WebSessionFilterTenantContextTest 4
- Spotless: pass (exit 0)
- Developer's verify (from the card, run on this same state; the report timestamps 23:18–23:26 are later than the last
  source edit at 23:17): `mvn spotless:check` exit 0. `mvn verify -Dit.test=HttpMetricsLabelIT,MetricsLabelPolicyIT`
  BUILD SUCCESS, 3654 unit tests and 6 ITs, 0 failures. The failsafe reports show HttpMetricsLabelIT and
  MetricsLabelPolicyIT at 23:26:06.
- CI: no PR yet. The full backend suite runs on the PR (`gh pr checks <n>`).

## Coverage
Not measured: the spec sets no threshold, and the card asks for targeted tests only.

## Acceptance Criteria → Tests
```
✓ AC-016.1  TenantMetricsTest, TenantServerRequestObservationConventionTest, HttpMetricsLabelIT
✓ AC-016.2  TenantMetricsTest
✓ AC-016.3  HttpMetricsLabelIT
✓ AC-016.4  WorkspaceGaugeCollectorIT
✓ AC-016.5  infra/tests/registry-db.test.sh, WorkspaceGaugeCollectorIT
✓ AC-016.6  WorkspaceGaugeCollectorTest, WorkspaceGaugeCollectorIT
✓ AC-016.7  TenantServerRequestObservationConventionTest, MetricsLabelPolicyIT, WorkspaceGaugeCollectorIT
✓ AC-016.8  infra/tests/caddy-hosts.test.sh
✗ AC-016.9 … AC-016.15  no test under this module's paths (Grafana / alerts, other KAN-523 tasks; not in this change)
trace platform (STORY-016): 8/15 acceptance criteria have a test
```
BUG-431 tests: `TenantServerRequestObservationConventionTest` (4, BUG-431),
`JiraAppTokenServiceImplTest.labelsTheAppTokenRequestWithItsWorkspace_BUG_431_AC_016_1`,
`HttpMetricsLabelIT.labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1`. The developer reports that all three
fail with the fix reverted. I did not re-check that, because the card allows no code edits.

## Failures
None.

## Notes
- No flaky, skipped or slow tests in the targeted run. The slowest class is ThreadLocalTenantContextTest at 2.3 s.
- Logs (outside the repo): `C:\Users\ADMIN\AppData\Local\Temp\claude\s\547108962101\scratchpad\kan562-unit.log`,
  `...\kan562-spotless.log`.
