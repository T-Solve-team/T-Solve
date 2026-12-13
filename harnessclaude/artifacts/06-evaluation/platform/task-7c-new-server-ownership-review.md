---
module: platform
feature: new-server-ownership
task: 7c
verdict: pass
attempt: 2
date: 2026-12-10
reviewer: tsolve-code-reviewer (Opus, high)
iteration: 1
---

# Review: platform — Task 7c: new-server-ownership (KAN-255, PR #508)

This is the per-feature record for `sdd.ts audit`. The full review of PR #508 (Tasks 7a–7d) is
`task-7-provisioning-core-review.md` (attempt 2, pass). Read that file for the evidence.

## Summary
The owner role owns `DB_NAME`; `DB_USER` reads and writes, and `dev` runs as the owner. Attempt 1 failed this feature's
configuration on C1: 25 IT errors from `application-dev.yml`, `liquibase-owner.yml` + `UnsetLiquibaseUser`, and the new
ownership of the shared test database. The fix closes C1:
- `dev` falls back to `DB_USER`.
- `UnsetLiquibaseUser` is registered in main `META-INF/spring.factories`, so slices get it too.
- The test-only `SharedDatabaseOwnerInitializer` gives contexts on `APP_DB` the owner role.

The two side effects are acceptable, and neither one changes staging or production. The main review, section "The two
side effects", gives the reasons.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-001.26, AC-001.28 (runtime user cannot write `tenant_identity`), AC-001.32, AC-001.33: `DataPlaneRolesIT` 8/8 (local, 5d1d99ab) |
| Completeness | pass | Every criterion in the Covers list has a test |
| Correctness | pass | The C1 classes pass in CI run 48584996656. `it-keycloak-a` fails only on BUG-438 (image build, 429); its 3 classes pass locally (32/32) |
| Integration | pass | `dev` is never active in staging (`SPRING_PROFILES_ACTIVE: ""` / `worker`). The initializer does what the old `@Component` did |

## Traceability
AC-001.26, .28, .32, .33 are ✓ (DataPlaneRolesIT, WorkspaceProvisioningIT, TenantBootstrapCliIT). The ✗ entries are outside this PR.

## Issues
None blocking. Informational: BUG-464 has no test named with its id. The existing ITs that were red in CI serve as its
regression check (user's call). `SharedDatabaseOwnerInitializer` switches any future Spring IT on `APP_DB` to the owner role.

## Test Report
See `task-7-provisioning-core-test-report.md`.
