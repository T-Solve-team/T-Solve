# Test Report: platform — Task 37: console-service

**Date:** 2026-12-23
**Scope:** the tests of the changed files only. The full suites run in CI on the PR, which does not exist yet.

## Results (run by the reviewer)

| Command | Result |
|---|---|
| `mvn test -Dtest='SessionConfigConsolePathsTest,TenantPoolRegistryTest'` | 37 + 7 run, 0 failures, 0 errors |
| `mvn verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ConsoleStartupIT,OpsStartupIT` | 4 + 1 run, 0 failures, 0 errors, BUILD SUCCESS |
| `infra/tests/caddy-hosts.test.sh` (not in CI) | exit 0, "all checks passed" |
| `infra/tests/deploy-docker-config.test.sh` | exit 0, "all checks passed" |
| `infra/tests/data-plane.test.sh --static` | exit 0, "all checks passed" |
| `infra/tests/monitoring-config.test.sh` | exit 0, "all checks passed" |
| `infra/tests/grafana-sso.test.sh` | exit 0, "all checks passed" |

Developer's verify, taken from the card and not re-run: `spotless:check test` 5524 tests, 0 failures.

## Coverage
Not measured: the card asks for no coverage run.

## Acceptance Criteria → Tests
- `trace platform STORY-009`: 8/11 (AC-009.8, AC-009.9, AC-009.10 have no test; not part of Task 37)
- `trace platform-console STORY-008 STORY-009`: 9/9

## Failures
None.

## Notes
- Not run: data-plane full mode (T7), `local-stack`, `ops-script-static`, the full suites.
- Slow: `ConsoleStartupIT` 58 s (two application contexts), `OpsStartupIT` 26 s.
- Only staging can prove: Operator sign-in on `admin.`, a real approve, the suspend and reactivate emails, memory and
  PostgreSQL connections.
