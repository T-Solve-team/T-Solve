# Test Report: platform — Task 9b: ops start-up fix (KAN-257, BUG-497..500)

**Date:** 2026-12-16
**Scope:** the uncommitted diff on `fix/KAN-257-platform-ops-startup` (base `cb3cea25`) plus the new `OpsStartupIT.java`.
**Commands run by the reviewer:** `bash infra/tests/ops-script-static.test.sh` · `bun harnessclaude/hooks/sdd.ts trace platform` ·
`bun harnessclaude/hooks/sdd.ts trace platform STORY-013`. Logs outside the repo (session scratchpad: `static.log`, `trace.log`, `trace013.log`).
**Not run (card):** Maven. The developer's verify is the result of record (below). No PR exists yet, so there is no CI result.

## Results
- Static checks: exit 0, 13 s, 22 checks `ok`, last line "KAN-257 ops-script-static: all checks passed". Includes the two new
  checks "BUG_499 the published database port follows DB_PORT" and "BUG_500 the runbook starts garage before the host worker".
- Developer's verify (from the hand-off, not re-run): `mvn spotless:check verify`, BUILD SUCCESS, 09:03, 5108 unit + 31 IT
  (OpsStartupIT, OpsRunnerIT, SecurityConfigIT among them), 0 errors, in a temporary worktree without `.env`. The code files were
  last changed at 20:12 and the bug log at 20:33. The hand-off was written at 21:06. Nothing shows a code change after the run.
- Red before the fix (developer's evidence, checked against the code, not re-run): OpsStartupIT failed first with the BUG-497
  error, then with the BUG-498 error. The static BUG_499/BUG_500 checks failed before their fixes.

## Coverage
Not measured (no coverage target in the spec for this change; Maven not run).

## Acceptance Criteria → Tests
`trace platform STORY-013`: 26/31 criteria have a test. AC-013.1 is now also traced to
`backend/src/test/java/vn/tsolve/platform/seed/OpsStartupIT.java`. AC-013.13 is traced to the static test, WorkspaceRulesTest,
WorkspaceProvisioningIT, WorkspaceProvisioningRulesIT and OpsRunnerIT.
Uncovered: AC-013.27, AC-013.28, AC-013.29, AC-013.30, AC-013.31. These are WP-11 criteria (resend invitation, `hasSignedIn`, Operator
Audit). This diff does not touch them, and they were uncovered before it. They are not in scope.
Module-wide `trace platform`: 140/222 (exit 1 because of the uncovered criteria of other stories. This diff adds no gap).

## Failures
None in the runs above.

## The 151 unit-test context errors with `.env` (main tree)
Read from `backend/target/surefire-reports` (written 20:41–20:43 on 16/12, the developer's main-tree run). Not re-run.
- Root cause in every 16/12 report: Boot's `liquibase` bean → `UnsupportedDataSourcePropertyException: Unable to find suitable
  method for url`. The affected classes are `@SpringBootTest` classes in the default profile (e.g. `AbstractSessionIT` subclasses
  such as RoleChangeTest, WebSessionFilterTest, OperatorSignInTest, and SecurityConfigCsrfOrderTest).
- Mechanism: `application.yml` imports `optional:file:../.env`. The repo's `.env` sets `DB_MIGRATION_USER` and `DB_PORT` (checked
  set/not set only, values not read). `liquibase-owner.yml` turns `DB_MIGRATION_USER` into `spring.liquibase.user`. With a user
  set, `UnsetLiquibaseUser` leaves it alone, and Boot derives a second DataSource from the primary one. That fails, or it
  reaches 5433 and is refused.
- This diff cannot cause them. It changes Liquibase only in `application-ops.yml`, which these tests do not activate. The
  security-config condition holds in every servlet (MockMvc / `@SpringBootTest` MOCK) context. `liquibase-owner.yml` and
  `UnsetLiquibaseUser` were last changed in `1e92a252` (14/12). So the errors predate the diff. They are a test-isolation
  bug (tests read the developer's `.env`) and need a bug-log row.

## Notes
- Slow: OpsStartupIT starts the whole application in a child JVM (timeout 3 min). It uses the shared `PostgresTestBase`
  container, not a new one.
