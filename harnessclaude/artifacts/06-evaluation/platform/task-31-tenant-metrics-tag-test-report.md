# Test Report: platform — Task 31: tenant-metrics-tag

**Date:** 2026-12-07
**Code:** `feat/KAN-523-platform-tenant-metrics` at 1d821d69 (PR #424); clean worktree, equal to the pushed branch.
**Commands:** developer verify `mvn spotless:check test` (card) · reviewer `mvn -q verify -Dit.test=HttpMetricsLabelIT,MetricsLabelPolicyIT,WorkspaceGaugeCollectorIT -Dtest=TenantMetricsTest -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` · `gh pr checks 424` · `bun harnessclaude/hooks/sdd.ts trace platform STORY-016`

## Results
- Developer verify (card, same code before a rebase onto 5 `harnessclaude/`-only commits): spotless pass; unit
  3646 run, 0 failures; `HttpMetricsLabelIT` 4/4; `MetricsLabelPolicyIT` 1/1; `caddy-hosts.test.sh` all checks passed.
- Reviewer, local: `TenantMetricsTest` 4 run, 0 failures, 0 errors (surefire report). The ITs errored before any test
  ran: `Could not find a valid Docker environment` (Docker Desktop not running) — environment, not code.
- CI (`gh pr checks 424`, run 47827062989 on 1d821d69): it-other-a pass (`MetricsLabelPolicyIT` 1/1,
  `HttpMetricsLabelIT` 4/4, shard 361/0), it-other-b pass, it-keycloak-a pass, it-keycloak-b pass, frontend pass,
  gitleaks pass, pr-title pass; **backend-tests (unit) fail** and the `backend` summary fail: `Non-resolvable parent
  POM … spring-boot-starter-parent:pom:3.3.5 … HTTP Status: 429` from Maven Central — no test ran; re-run the job.
- Typecheck/compile: pass (the IT shards compiled and ran). Lint: spotless pass (developer).

## Coverage
Not measured (no coverage command in the card; the spec sets no threshold).

## Acceptance Criteria → Tests
```
✓ AC-016.1  TenantMetricsTest.java, HttpMetricsLabelIT.java
✓ AC-016.2  TenantMetricsTest.java
✓ AC-016.3  HttpMetricsLabelIT.java
✓ AC-016.7  MetricsLabelPolicyIT.java, WorkspaceGaugeCollectorIT.java
✓ AC-016.8  infra/tests/caddy-hosts.test.sh
(AC-016.4 – .6: Task 32; AC-016.9 – .15: later tasks)
trace platform (STORY-016): 8/15 acceptance criteria have a test
```

## Failures
### CI `backend-tests (unit)` — job setup
- Error: `Could not transfer artifact org.springframework.boot:spring-boot-starter-parent:pom:3.3.5 … HTTP Status: 429`
- Cause: Maven Central rate limit on the runner; the build never compiled.
- Suggested fix: re-run the failed job (`gh run rerun 47827062989 --failed`).

## Notes
- No flaky or skipped test seen. `MetricsLabelPolicyIT` took 3.4 s in CI including its own Spring context.
- `caddy-hosts.test.sh` and `registry-db.test.sh` need Docker; not re-run by the reviewer (developer result stands).
