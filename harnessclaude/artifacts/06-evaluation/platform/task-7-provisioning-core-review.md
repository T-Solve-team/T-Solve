---
module: platform
feature: provisioning-core
task: 7
verdict: pass
attempt: 2
date: 2026-12-10
reviewer: tsolve-code-reviewer (Opus, high)
iteration: 1
---

# Review: platform — Task 7 (7a–7d, KAN-255, PR #508): provisioning-core, provisioning-rules, new-server-ownership, new-server-bootstrap

Attempt 2 is a re-check of the fixes in `89ba4e94..5d1d99ab` (11 files, +231/−39) against the attempt-1 findings
C1, C2, I1, I2 and I3. The rest of the PR is not reviewed again (card scope). The attempt-1 Stage 1 table still holds:
every criterion in the Covers lists of Tasks 7a–7d is met and has a test that checks it.

## Summary
Both critical findings are closed. C2: compensation now deletes the Registry rows first, then evicts the pool, calls
Keycloak `remove` and drops the database. It tries every step and adds each undo failure as suppressed to the "failed at
step N" exception. Two new ITs pin the order and the all-steps behaviour, and they would fail on the old code. C1: the
25 IT errors are gone. On 5d1d99ab, `it-other-a`, `it-other-b`, `it-keycloak-b` and `unit` pass. The only red part is
`it-keycloak-a`, and its 3 errors come from the fake-google image build hitting Maven Central HTTP 429 (BUG-438, not this
code). I re-ran those 3 classes locally: 32 run, 0 failures. I2 and I3 are closed. I1's test (A20) is added; its
secondary "misleading message on an empty state" point is still open and informational. **Verdict: pass.** Before merge,
re-run the failed CI job so the `backend` check is green.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-013.6, AC-013.16 and AC-013.23 now also hold when an undo step fails (C2 closed). AC-001.28 / edge 123: the CLI refuses another id before any migration (I2 closed) |
| Completeness | pass | No MISSING criterion within 7a–7d. EXTRA: the adopt script refuses a third `DB_NAME` owner. It now has a test (A20) |
| Correctness | pass | Targeted local runs green. CI green except `it-keycloak-a`, which fails on an image pull (BUG-438) and passes locally |
| Integration | pass with notes | Unchanged since attempt 1. The new `spring.factories` initializer and the `dev` fallback do not change staging or production (see below) |

## Attempt-1 findings

| Id | State | Evidence |
|----|-------|----------|
| C1 CI red from the owner-role config | **closed** | `application-dev.yml:5-6` falls back to `DB_USER`. `UnsetLiquibaseUser` is an `ApplicationContextInitializer` in main `META-INF/spring.factories`. `SharedDatabaseOwnerInitializer` (test `spring.factories`) gives contexts on `APP_DB` the owner role. CI run 48584996656: TwoInstanceCallbackIT 22, IssueAssistContextIT 2, GapGroupingIT 10, GapSignalListenersIT 5, GapSignalStoreIT 4, KnowledgeGapSchemaIT 5, NeedsUpdateSignalIT 5, KeycloakSignInEndToEndIT 7, all with 0 errors |
| C2 compensation stops at the first failing undo | **closed** | `WorkspaceProvisioningService.java:165-182` matches the card decision (Registry, pool, `remove` if step ≥ 5, drop; every step tried). `:136-148`: undo failures are suppressed on the step exception, and also on the lost-race refusal. Tests: `failingSignInRemovalLeavesNothingBehind_…_BUG_439` (no row, no email claim, no DB, no role, pool evicted; order recorded at `remove`: row gone, pool gone, DB still there), `everyUndoStepIsTriedWhenEarlierOnesFail_…_BUG_439`, `undoFailureIsSuppressedOnTheStepFailure_…_BUG_439` |
| I1 third `DB_NAME` owner refusal untested | **closed** (one point open) | `registry-adopt.test.sh` A20: exit 1, message, no CLI call, no changelog, no Registry row (developer: all checks passed; I did not re-run it). Still open: when `db_state`'s psql fails, `state` is empty and the script still prints "is not owned by DB_MIGRATION_USER" (`registry-adopt-workspace.sh:195-214`). Informational |
| I2 CLI migrates before checking identity | **closed** | `TenantBootstrapCli.java:127-132` reads `tenant_identity` first; without the table, it still migrates (card decision). `anotherIdentityIsRefusedBeforeAnyMigration_…_BUG_440` compares the whole `databasechangelog`, which the runAlways changeset rewrites on every run, so the check is a real one |
| I3 bug-log "Fixed in" empty | **closed** | BUG-414 and BUG-434 show `#508`. BUG-439/440/441 were added with `#508` |
| I4, I5, I6 | unchanged, informational | See attempt 1. I6: all four features are still `pending` |

## The two side effects of the C1 fix (card question)

**(a) Tests on the shared app database query as the owner. Acceptable; no isolation or grant test lost its meaning.**
- `SharedDatabaseOwnerInitializer` acts only on a context built by `SpringApplication` whose `DB_NAME` is `APP_DB`. Today
  that is only `IssueAssistContextIT` (`@DynamicPropertySource` `DB_NAME = APP_DB`). `RegistryChangelogIT:429` also names
  `APP_DB`, but it uses `ApplicationContextRunner`, which does not load `spring.factories` initializers. Its context is
  the routing case, which uses the Registry's user, not `spring.datasource.username`. Every other Spring IT uses
  `DB_NAME=unused`, its own container (`KeycloakItStack`, `TwoInstanceCallbackIT`) or its own database (`TwoWorkspaceDatabases`).
- `IssueAssistContextIT` checks bean wiring and port defaults. It asserts no grant and no guard. Before PR #508,
  `APP_USER` owned `APP_DB`, so this context already ran as the table owner and skipped the guard. Nothing changed.
- Every test of the guard and the grants runs over plain JDBC or on its own database: `RowGuardIT`, `ConventionGuardIT`
  (`TenantGuardDatabase`), `TenantRoutingIT` (`TwoWorkspaceDatabases`), `KnowledgeGapSchemaIT` (`TwoTenantDatabases`),
  `DataPlaneRolesIT`, `WorkspaceProvisioningIT` and `TenantBootstrapCliIT`. The initializer reaches none of them.
- Residual risk (informational): a future Spring IT on `APP_DB` that wants the runtime user's view is switched to the
  owner without any warning. The Javadoc says so. A new test of that kind should use its own database.

**(b) `dev` without `DB_MIGRATION_USER` falls back to `DB_USER`. Acceptable; it cannot reach staging or production.**
- Only `application-dev.yml` changes. Staging runs the backend with `SPRING_PROFILES_ACTIVE: ""` and the worker with
  `worker` (`infra/compose.staging.yml:232,280`). The Dockerfile takes the profile from the environment. No compose file
  or script activates `dev`. The local `docker-compose.yml` requires `DB_MIGRATION_USER` (`:?`).
- The developer says it "shows no rows instead of failing at login". From reading the code (not run), it fails louder
  than that. Without `DB_MIGRATION_USER` the Liquibase user is null, so Boot's Liquibase runs on the primary DataSource
  as `DB_USER`. The runAlways changeset `053-platform-tenant-guard-policies` runs on every start and needs table
  ownership (`ALTER TABLE … ENABLE ROW LEVEL SECURITY`, `DROP/CREATE POLICY`). So start-up stops with "must be owner of
  table". An empty but present `DB_MIGRATION_USER=` (as in `.env.example`) does not take the fallback; login then fails.
- `UnsetLiquibaseUser` keeps the same `postProcessAfterInitialization` as the old `@Component`. Only how it is registered
  changed, and neither version had a profile condition. Staging sets `DB_MIGRATION_USER` through the env file
  (`staging.env.example:69`), so the post-processor does nothing there. With routing on, Boot's `liquibase` bean is
  replaced by the startup migrator anyway (`RegistryChangelogIT` edge 72). The main `spring.factories` adds only this
  initializer. Staging and production behaviour is unchanged.

## Traceability
```
bun harnessclaude/hooks/sdd.ts trace platform STORY-001 STORY-013
trace platform (STORY-001, STORY-013): 41/52 acceptance criteria have a test
✗ AC-001.34 (known, later task)
✗ AC-013.7, .8, .9, .10, .12, .27, .28, .29, .30, .31 (Tasks 9 and 28 — not in this PR)
! ids in tests but not in the spec: AC-005.11 (WorkspaceCatalogImplTest, KAN-520, not this PR)
```
Same as attempt 1. Every criterion in the Covers lists of Tasks 7a–7d has a test.

## Issues

### CRITICAL (blocks pass)
None.

### Informational (does not block)
1. **CI `it-keycloak-a` red on an image build** (run 48584996656: `OpsRealmImportIT`, `KeycloakThemeIT`,
   `KeycloakFailurePlacementIT`, `ContainerFetchException` "mvn -q -B -f /src/pom.xml package returned 1" after Maven Central 429).
   BUG-438. They pass locally on 5d1d99ab (32 run, 0 failures). Fix: `gh run rerun 48584996656 --failed` before merge.
   C1 named KeycloakThemeIT and KeycloakFailurePlacementIT, so their green CI result is still pending.
2. **`infra/scripts/registry-adopt-workspace.sh:195-214`**: an empty `state` (psql failed) still gives "is not owned by
   DB_MIGRATION_USER". Fix: check `[[ -n "$db_owner" ]]` first and say "could not read the state of DB_NAME" (I1 rest).
3. **`docs/bug-log.md` BUG-441**: the test column lists existing ITs and no test named with `BUG_441`. The CLAUDE.md
   rule asks for one. The ITs that were red in CI run 48571924734 do act as its regression check. Fix: accept this as an
   exception, or rename or add one small test. User's call.
4. **`backend/src/test/java/vn/tsolve/support/SharedDatabaseOwnerInitializer.java:18`**: a Spring IT on `APP_DB` is moved
   to the owner without warning (see (a)). No action now.
5. I4, I5, I6 from attempt 1 are unchanged.

## Security Review — platform (Task 7, fix range) — 2026-12-10

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 (no `pom.xml` change) |
| Code | 0 | 0 | 0 | 1 (I5, unchanged) |
| STRIDE | 0 | 0 | 0 | 0 |

- The STRIDE Medium of attempt 1 (C2: a half-created Workspace stays visible) is closed. The Registry row is deleted
  before any slower undo step. A test shows that the row is already gone when `remove` runs.
- Elevation of privilege: the test owner initializer exists only in `src/test`, and the `dev` fallback only in the `dev`
  profile. Neither one changes a runtime role or a grant. The guard and AC-001.28 are unchanged; `DataPlaneRolesIT`
  passes (8/8).
- Information disclosure: undo failures are now suppressed on the thrown exception, where before they replaced it.
  They come from a delete by id, a pool evict, Keycloak `remove(id)` and a drop by id. None of them carries the email.
  The step error from step 4 on is still `withoutMessage`. gitleaks passes.

## Assumptions made
- The `it-keycloak-a` failure is BUG-438 (runner, 429), not this code: the log shows the image build failing after
  429s, and the same classes pass locally on the same commit. I do not count it against the verdict. A green CI re-run
  is still needed before merge.
- I did not re-run `registry-adopt.test.sh` (A20). I take the developer's "all checks passed" on 5d1d99ab. The diff of
  the test is consistent with it.
- (b) The "fails at Liquibase" outcome comes from reading the code. I did not run it.

## Test Report
See `task-7-provisioning-core-test-report.md`. Reviewer, on 5d1d99ab: TenantBootstrapCliTest 16/16. WorkspaceProvisioningIT 20,
TenantBootstrapCliIT 7, IssueAssistContextIT 2, GapSignalStoreIT 4 and DataPlaneRolesIT 8 give 41/41, BUILD SUCCESS.
KeycloakThemeIT, KeycloakFailurePlacementIT and OpsRealmImportIT give 32/32, BUILD SUCCESS. PR #508 CI (run 48584996656):
unit, it-other-a, it-other-b and it-keycloak-b pass, and so do infra, frontend, gitleaks and pr-title. it-keycloak-a
fails (3 image-build errors, BUG-438), so the `backend` aggregate fails.
