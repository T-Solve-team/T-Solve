---
module: platform
feature: new-server-bootstrap
task: 7d
verdict: pass
attempt: 2
date: 2026-12-10
reviewer: tsolve-code-reviewer (Opus, high)
iteration: 1
---

# Review: platform — Task 7d: new-server-bootstrap (KAN-255, PR #508)

This is the per-feature record for `sdd.ts audit`. The full review of PR #508 (Tasks 7a–7d) is
`task-7-provisioning-core-review.md` (attempt 2, pass). Read that file for the evidence.

## Summary
`TenantBootstrapCli` migrates a new `DB_NAME`, writes `tenant_identity` and revokes the runtime user's writes. The adopt
script then adds the Registry row (BUG-434). Two attempt-1 findings are closed:
- I2: the CLI now reads `tenant_identity` before it migrates (`TenantBootstrapCli.java:127-132`). A database that holds
  another id is refused without any change. A database without the table still migrates (card decision).
- I1: `registry-adopt.test.sh` A20 covers the third-owner refusal.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-001.28 (row written, then writes revoked; edge 123 refusal before migration), AC-001.32; BUG-434 |
| Completeness | pass | Every criterion in the Covers list has a test; the new one is `anotherIdentityIsRefusedBeforeAnyMigration_AC_001_28_edge_123_BUG_440` |
| Correctness | pass | TenantBootstrapCliIT 7/7 and TenantBootstrapCliTest 16/16 (local, 5d1d99ab). Developer: `registry-adopt.test.sh` all checks passed |
| Integration | pass | The CLI prints only the changeset id to stdout. The script passes secrets as `-e NAME` only (A19, now run last) |

## Traceability
AC-001.28 and AC-001.32 are ✓ (TenantBootstrapCliIT, DataPlaneRolesIT, WorkspaceProvisioningIT). The ✗ entries are outside this PR.

## Issues
None blocking. Informational: `infra/scripts/registry-adopt-workspace.sh:195-214` still prints "is not owned by
DB_MIGRATION_USER" when `db_state` returns nothing (psql failed). Check `db_owner` is not empty first.

## Test Report
See `task-7-provisioning-core-test-report.md`.
