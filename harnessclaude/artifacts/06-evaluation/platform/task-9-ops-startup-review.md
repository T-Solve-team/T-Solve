---
module: platform
feature: ops-script
task: 9b
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: platform — Task 9b: ops start-up fix (KAN-257, BUG-497..500)

## Summary
Scope: the uncommitted diff on `fix/KAN-257-platform-ops-startup` over `cb3cea25` (9 files, +38 −4) plus the new
`backend/src/test/java/vn/tsolve/platform/seed/OpsStartupIT.java`. This is a quick change against AC-013.1 (the `ops` profile must
start so that `create`, `suspend` and `reactivate` can run). No criterion changes.

- BUG-497: `application-ops.yml` sets `spring.liquibase.enabled: false`. `TenantStartupMigrator` removes Boot's `liquibase`
  bean only for `!dev & !worker & !ops`, so in `ops` the bean stayed on the routing DataSource and failed. The worker already
  disables it the same way. The Registry Liquibase (`registryLiquibase`, which runs in every profile except `worker`) and
  `TenantMigratorConfig` (which reads `spring.liquibase.change-log`) are unaffected. A new Workspace database is still migrated
  by `create`.
- BUG-498: `@ConditionalOnWebApplication(SERVLET)` is added to `SecurityConfig`, `JiraAppSecurityConfig`, `SignupSecurityConfig`
  and `AuthSecurityConfig`. Each one defines only `SecurityFilterChain` beans.
- BUG-499: `compose.host-dev.yml` publishes `127.0.0.1:${DB_PORT:-5432}`. It still binds to loopback only. The containers keep
  the internal 5432 (`docker-compose.yml:94,96`), and an empty `DB_PORT=` (`.env.example`) falls back to 5432.
- BUG-500: the README worker step starts `garage garage-init` first.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-013.1: OpsStartupIT starts `TSolveApplication` with `create` in the `ops` profile, in a child JVM. It uses main classes and dependencies only (`test-classes` filtered out), environment variables only (parent environment cleared except PATH/SYSTEMROOT/TEMP/TMP/HOME), and a working directory with no `.env`. It asserts exit 0 and `Workspace created: http://startup.localhost` (`OpsRunner.java:83`). This matches the image's `java -jar` + env start-up (`backend/Dockerfile:37`). It would have failed before the fix: `DB_MIGRATION_USER` is set, so `liquibase-owner.yml` sets the Liquibase user and Boot derives a DataSource from the routing one (BUG-497). `web-application-type: none` gives no `HttpSecurity` (BUG-498). The developer reports both reds in that order. |
| Completeness | pass | All four reported defects are fixed. Each has a bug-log row and a test named with its id (Java IT for 497/498, static checks for 499/500). Nothing EXTRA. |
| Correctness | pass | Static checks: 22 ok, exit 0. Developer's verify: BUILD SUCCESS, 5108 unit + 31 IT, 0 errors (without `.env`). No CRITICAL finding. |
| Integration | pass | Web-serving profiles are unchanged. Only `ops.yml` and `rag-eval.yml` set `web-application-type: none`, and no compose file or env sets `SPRING_MAIN_WEB_APPLICATION_TYPE`. So default, `dev`, `identity-mock` and `worker` (servlet on 8090) still build all four chains. All 52 test classes that load these configs are `@WebMvcTest` (servlet context), so the condition holds there. `MethodSecurityConfig` is a component-scanned `@Configuration`, so `@PreAuthorize` stays on in every profile even though the `@Import` on `SecurityConfig` is now skipped in `ops`. |

### Security review (auth configs touched)
No findings (Secrets 0 · Dependencies n/a · Code 0 · STRIDE 0).
- The condition can only drop the chains in a process that has no HTTP server, so nothing is exposed. In a servlet app all four
  chains are built as before, with the same `@Order`.
- No secret in the diff. `OpsStartupIT.KEY` is an all-`A` test key. The DB port stays on `127.0.0.1`. `.env` was not read (only
  whether two keys are set).

## Traceability
`bun harnessclaude/hooks/sdd.ts trace platform STORY-013` → 26/31.
- ✓ AC-013.1: ops-script-static.test.sh, WorkspaceProvisioningIT, OpsRunnerIT, **OpsStartupIT**
- ✓ AC-013.13: ops-script-static.test.sh, WorkspaceRulesTest, WorkspaceProvisioningIT, WorkspaceProvisioningRulesIT, OpsRunnerIT
- ✗ AC-013.27–AC-013.31: WP-11 criteria that this change does not touch. They were uncovered before it and are not in this change's scope.

## Issues
No CRITICAL issue.

Informational (does not block):
1. `docs/bug-log.md` (end) — the 151 unit-test context errors with `.env` present are a real bug that predates this diff
   (tests import `../.env`, `DB_MIGRATION_USER` sets `spring.liquibase.user`, Boot's derived Liquibase DataSource fails with
   "Unable to find suitable method for url" or 5433 refused). They are not logged. The CLAUDE.md rule is "log every bug, even
   one you do not fix now".
   Fix: add a row (owner to fix later, e.g. tests ignore `.env` or clear `spring.liquibase.user`).
2. `backend/src/main/resources/application-rag-eval.yml:4-5` — the comment "Leave the unused servlet security beans
   uninitialized" no longer explains `lazy-initialization: true`, because the chains are not defined at all in a non-web context now.
   Fix: none needed now. Update or drop the comment when rag-eval is next touched.
3. `OpsStartupIT.java:37-39` — the child classpath still carries the test-scope jars (Testcontainers, Mockito, spring-boot-test),
   which the image does not have. A test-only auto-configuration could hide a production start-up failure.
   Fix: none needed now. Consider starting from the packaged jar if this ever diverges.

### Assumptions made
- Feature status: unchanged (the card does not ask). Proposed: keep it. Note: `progress.json` shows `ops-script` as `pending`,
  although the 9b review attempt 2 passed. The orchestrator should look at that.
- The developer's red-before-fix runs are taken as evidence together with the code reading above. The reviewer did not revert
  the fix (no code edits, no Maven per card).

## Test Report
See `task-9-ops-startup-test-report.md`. In short: static checks 22/22 ok (exit 0, 13 s). Developer's `spotless:check verify`
BUILD SUCCESS, 5108 unit + 31 IT, 0 errors. No PR yet, so no CI result. The full suites run in CI once the PR is opened.
