# Test Report: platform — Task 37: console-service

**Date:** 2026-12-23
**Scope:** attempt 2, head `92599f34`: the tests of the four fixed files. The full suites ran in CI on PR #688.

## Results of attempt 2 (run by the reviewer)

| Command | Result |
|---|---|
| `infra/tests/deploy-docker-config.test.sh` | exit 0, "deploy script: all checks passed" |
| `infra/tests/ops-script-static.test.sh` | exit 0, "KAN-257 ops-script-static: all checks passed" |
| `infra/tests/data-plane.test.sh --static` | exit 0, "KAN-249 data-plane (static): all checks passed" |
| `infra/tests/caddy-hosts.test.sh` (not in CI) | exit 0, "caddy-hosts: all checks passed" |
| Lines 41-45 and 138-145 of `deploy.sh` with a stub whose `config --services` fails | exit 1, "FAILED at step 'list compose services'", no `up` |

CI on `92599f34` (`gh pr checks 688`): backend unit and the four IT jobs, backend, infra, frontend, gitleaks, sonar and
pr-title pass. `frontend-checks` and `frontend-tests` skipped (no frontend change).

## Results of attempt 1 (code unchanged since, not re-run)

| Command | Result |
|---|---|
| `mvn test -Dtest='SessionConfigConsolePathsTest,TenantPoolRegistryTest'` | 37 + 7 run, 0 failures, 0 errors |
| `mvn verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=ConsoleStartupIT,OpsStartupIT` | 4 + 1 run, 0 failures, 0 errors, BUILD SUCCESS |
| `infra/tests/monitoring-config.test.sh` | exit 0, "all checks passed" |
| `infra/tests/grafana-sso.test.sh` | exit 0, "all checks passed" |

## Coverage
Not measured: the card asks for no coverage run.

## Acceptance Criteria → Tests
- `trace platform STORY-009`: 8/11 (AC-009.8, AC-009.9, AC-009.10 have no test; not part of Task 37)
- `trace platform-console STORY-008 STORY-009`: 9/9

## Failures
None.

## Notes
- Not run: data-plane full mode (T7), `local-stack`.
- The runbook and README commands were read, not run: they need the VPS.
- Only staging can prove: Operator sign-in on `admin.`, a real approve, the suspend and reactivate emails, memory and
  PostgreSQL connections.
