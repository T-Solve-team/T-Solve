# Test Report: platform — Task 32: workspace-gauges

**Date:** 2026-12-07
**Code:** `feat/KAN-523-platform-tenant-metrics` at 1d821d69 (PR #424); clean worktree, equal to the pushed branch.
**Commands:** developer verify `mvn spotless:check test` (card) · reviewer `mvn -q verify -Dit.test=…,WorkspaceGaugeCollectorIT …` (see Task 31 report) · `gh pr checks 424` · `bun harnessclaude/hooks/sdd.ts trace platform STORY-016` · a scratch `PrometheusMeterRegistry` render of the gauge names (Micrometer 1.13.6, outside the repo)

## Results
- Developer verify (card): unit 3646/0; `WorkspaceGaugeCollectorIT` 11/11; `registry-db.test.sh` all checks passed.
- Reviewer, local: `WorkspaceGaugeCollectorIT` errored in `@BeforeAll` (`Could not find a valid Docker environment`,
  Docker Desktop not running) — environment, not code.
- CI (run 47827062989 on 1d821d69): it-other-a pass with `WorkspaceGaugeCollectorIT` 11 run, 0 failures, 0 errors
  (6.3 s); other IT shards pass; `backend-tests (unit)` fail on Maven Central HTTP 429 before compiling (re-run).
- Scratch render: `tsolve_workspace_info{status="ACTIVE",workspace="bluefin"} 1`,
  `tsolve_workspace_database_bytes{workspace="bluefin"} 42.0`, `tsolve_workspace_jobs_failed_24h{workspace="bluefin"} 1.0`
  — the Prometheus names match the Interface Contracts.

## Coverage
Not measured (no coverage command; the spec sets no threshold).

## Acceptance Criteria → Tests
```
✓ AC-016.4  WorkspaceGaugeCollectorIT.java
✓ AC-016.5  infra/tests/registry-db.test.sh, WorkspaceGaugeCollectorIT.java
✓ AC-016.6  WorkspaceGaugeCollectorIT.java
✓ AC-016.7  MetricsLabelPolicyIT.java, WorkspaceGaugeCollectorIT.java
trace platform (STORY-016): 8/15 acceptance criteria have a test
```

## Failures
### CI `backend-tests (unit)` — job setup
- Error: `… spring-boot-starter-parent:pom:3.3.5 … HTTP Status: 429`
- Cause: Maven Central rate limit; nothing compiled or ran.
- Suggested fix: `gh run rerun 47827062989 --failed`.

## Notes
- Not tested: the production `JobCountReader` constructor (the ITs pass a `DataSource`), and a role that existed
  before this PR receiving the grant on a re-run of `registry-db-init.sh` (S3 re-runs after a run that already granted).
- The jobs test sets the JVM zone to Asia/Ho_Chi_Minh and seeds `updatedat` in UTC; JobRunr 8.6.0 also writes UTC
  (`Dialect.setTimestamp` with a UTC `Calendar`), so the window is right in production too.
