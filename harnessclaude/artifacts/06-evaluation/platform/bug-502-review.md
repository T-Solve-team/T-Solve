---
module: platform
feature: bug-502-data-plane-roles-isolation
task: 0
verdict: pass
attempt: 1
date: 2026-12-17
reviewer: harnessclaude-reviewer
---

# Review: platform — BUG-502 (KAN-552, PR #589)

## Summary
Test-only quick change. `DataPlaneRolesIT` AC-001.32 no longer demands zero owner-role memberships; it allows only
memberships in Workspace runtime roles. The check does not weaken AC-001.32, the name pattern matches the
provisioner, and the bug-log row is complete. Verdict: pass, with two informational notes.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-001.32 (spec.md:148) requires the Workspace runtime user, the catalog user and the Jobs user to be neither superuser nor BYPASSRLS and not to own policy tables. The loop over `SERVICE_USERS` is unchanged: canLogin, superUser, bypassRls, createDb, createRole, replication, and memberCount 0 (1 for the registry user with `pg_read_all_stats`). The owner-role attribute checks are unchanged. Only the owner membership count changed. The spec does not mention owner memberships, so this was a stricter test-side extension. |
| Completeness | pass | Any membership of the owner outside a Workspace runtime role still fails, for example a grant of `pg_read_all_data`, a superuser, or a role without a same-named database owned by the owner. The filter also requires the member role to be plain LOGIN (no SUPERUSER, BYPASSRLS, CREATEDB, CREATEROLE or REPLICATION). That is a new check on the runtime roles (isolation layer 3). |
| Correctness | pass | Ran `mvn verify -Dtest=none -Dit.test=OpsStartupIT,DataPlaneRolesIT -Dfailsafe.runOrder=reversealphabetical`. Failsafe ran `OpsStartupIT` first (1 test, 0 failures), then `DataPlaneRolesIT` (8 tests, 0 failures). BUILD SUCCESS. This is the order that failed before. |
| Integration | pass | Production code is unchanged. The fix matches `TenantDatabaseProvisioner.createDatabase` (`tenantdb/TenantDatabaseProvisioner.java:62`). |

## Name pattern check
`databaseName()` returns `dbPrefix + uuid-without-dashes`, which is 32 lowercase hex characters. The prefix passes
`[A-Za-z0-9_]+`. The test pattern `[a-z][a-z0-9_]*_[0-9a-f]{32}` matches the real prefixes: the default
`tsolve_local_ws_` (application.yml:117), `tsolve_startup_ws_` (OpsStartupIT:93) and the `OpsRunnerIT` PREFIX. It
also matches the role name because the database and role names are identical. The pattern is slightly narrower than
the provisioner in two ways:
- It requires an underscore before the hex. A prefix without a trailing underscore, or one with an uppercase letter
  or a leading digit, would not match. Nothing uses such a prefix.
- The pattern does not pin the prefix. The extra checks (plain LOGIN, same-named database owned by the owner) make a
  non-Workspace role unlikely to pass.

## Bug-log row (docs/bug-log.md:517, BUG-502)
Checked against the steps at the top of the file.
- Next id, row added at the bottom (step 1).
- Where, severity, repro, expected vs actual and the Jira key are filled (step 2).
- Found by uses the "Claude (…)" form like the neighbouring rows. Owner is a person by full name (step 3).
- Test named with the bug id (`..._BUG_502`) (step 4).
- Status `Fixed`, Fixed in `#589` and Test are set in the same PR (step 5). It is not set to `Closed`, which is
  correct.
- No existing row was touched (step 6).

## Other order-dependence in the class
- Memberships of the four service users are asserted per user (0, or 1 for the registry user). Workspace runtime
  roles are granted only to the owner, so Workspaces left behind by other ITs do not affect them.
- The other tests read named databases and roles (`pg_database WHERE datname = ?`, `pg_roles` by name). Nothing
  counts or lists all databases or roles, so none depends on leftover Workspaces.
- Informational: `OpsStartupIT` leaves its Workspace behind. Cleaning it up in an `@AfterAll` would remove the root
  cause for other tests. It is not needed for this fix.

## Traceability
`sdd.ts trace platform STORY-001`: AC-001.32 is covered (✓) by LocalDatabaseUsersTest, DataPlaneRolesIT,
WorkspaceProvisioningIT, TenantBootstrapCliIT and ConventionGuardIT.

## Issues
No blocking issues.
1. Informational: `DataPlaneRolesIT.java:40` — the pattern needs `_` before the hex, which is narrower than
   `requireIdentifier` allows. Fix: use `[A-Za-z0-9_]+[0-9a-f]{32}` if the prefix rules ever loosen, or leave it.
2. Informational: `OpsStartupIT` — leaves its `tsolve_startup_ws_<hex>` Workspace behind. Fix: drop it in a teardown.

## Test Report
Command: `D:/apache-maven-3.9.9/bin/mvn.cmd verify -Dtest=none -Dit.test=OpsStartupIT,DataPlaneRolesIT -Dfailsafe.runOrder=reversealphabetical -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false`
from `backend/`. Result: OpsStartupIT 1/1, DataPlaneRolesIT 8/8, BUILD SUCCESS (37 s). I did not re-run the full
175-IT platform run that the fixer reported.
