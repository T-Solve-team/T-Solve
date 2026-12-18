---
module: platform
feature: workspace-gauges
task: 32
verdict: pass
attempt: 1
date: 2026-12-07
reviewer: tsolve-code-reviewer (Opus, high)
iteration: 2  # currentIteration: 2
---

# Review: platform — Task 32: Workspace gauges (info, database and storage size, jobs waiting and failed)

PR #424, branch `feat/KAN-523-platform-tenant-metrics`, range `origin/main...1d821d69` (this task: ddaad714 tests,
1d821d69 code). Judged from spec AC-016.4 – AC-016.7, the Interface Contracts metrics table, design "Workspace gauges",
D2, D3, edge rows #105 – #108, the diff and the tests. `RegistryRepository.databaseSize(dbName)` (outside the card's
scope, accepted by the user) is reviewed like the rest.

## Summary

`WorkspaceGaugeCollector` (web process only: `@Profile("!worker")`, and only with a Registry URL and a storage
endpoint) reads every Registry row and publishes five `MultiGauge`s rebuilt with `overwrite=true`, so a removed row
and a failed reading both drop out; each reading is isolated, and its failure logs the site name, the gauge name and
the exception class only. Database size: a parameterised `SELECT pg_database_size(?)` on the Registry pool, enabled
by `GRANT pg_read_all_stats` in both bootstrap scripts. Object bytes: paged `ListObjectsV2` sum under
`<workspaceId>/`. Jobs: `jobrunr_jobs` rows whose `jobasjson` contains the id, `ENQUEUED` and `FAILED` in the last 24 h,
compared in UTC — correct, JobRunr 8.6.0 binds timestamps with a UTC `Calendar` (`Dialect.setTimestamp`). I rendered
the three gauge kinds through a real `PrometheusMeterRegistry` (Micrometer 1.13.6): the names come out as
`tsolve_workspace_info`, `tsolve_workspace_database_bytes`, `tsolve_workspace_jobs_failed_24h`, matching the
contract.

The card's questions:
- **`pg_read_all_stats`:** in `10-tsolve-dbs.sh` (fresh volume) and unconditionally in `registry-db-init.sh`
  (existing volume, also for a role that exists); `registry-db.test.sh` S2 checks membership and S4 checks the two
  end states are equal; `ConventionGuardIT` still checks the Registry user is neither superuser nor `BYPASSRLS`. The
  role also lets the Registry user read `pg_stat_activity.query` of every session on the server, i.e. the SQL text of
  other Workspaces' sessions. The new query is parameterised; the risk is accepted by D3 (finding 4 has the
  narrower option and the missing deploy step).
- **Logs and tags:** `WorkspaceGaugeCollector.java:377,413-417` log site, gauge and `getSimpleName()` only; tags are
  `workspace` (site name) and `status` on `info`. Tests assert no JDBC URL, password or Garage key in the output.
- **`JobCountReader`:** the production `@Autowired` constructor is never built by a test, and it opens a connection
  per reading (finding 2). The collector's conditions and the SpEL bean-name schedule work and are tested by
  `measuresAtStartUpThenEveryIntervalInTheWebProcessOnly…` (start-up run, 15 by default, 5, empty, 0 refused, worker
  profile has no collector); the SpEL name breaks loudly at start-up if the class moves, which is acceptable.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-016.4 info = 1 per Workspace with status, Suspended keeps its gauges (edge 108), deleted row gone (edge 126); AC-016.5 database bytes ≈ `pg_database_size` as superuser, object bytes exact and refreshed, jobs waiting/failed per Workspace with an older failure and other states excluded, interval rules; AC-016.6 database, Garage and Jobs database failures each drop only their own gauge, log the site and gauge with no secret, and the database gauge returns at the next good reading; AC-016.7 only `workspace` (+ `status` on info), no UUID or `@` |
| Completeness | pass | All four criteria implemented; edge 107 (a job naming two Workspaces counts for each) accepted and tested |
| Correctness | pass | CI shard it-other-a on 1d821d69: `WorkspaceGaugeCollectorIT` 11/11; developer: `registry-db.test.sh` all passed, unit 3646/0; unit shard of CI failed on Maven Central HTTP 429 (re-run); no CRITICAL finding |
| Integration | pass | Metric names and labels match the Interface Contracts table; `RegistryRepository.databaseSize` and `ObjectFileStorage.prefixBytes` are additive public methods inside `platform` |

## Traceability

```
✓ AC-016.4  WorkspaceGaugeCollectorIT.java
✓ AC-016.5  infra/tests/registry-db.test.sh, WorkspaceGaugeCollectorIT.java
✓ AC-016.6  WorkspaceGaugeCollectorIT.java
✓ AC-016.7  MetricsLabelPolicyIT.java, WorkspaceGaugeCollectorIT.java
trace platform (STORY-016): 8/15 acceptance criteria have a test (AC-016.9 – .15 belong to later tasks)
```

Stage 1: AC-016.4 PASS, AC-016.5 PASS, AC-016.6 PASS, AC-016.7 PASS. No MISSING. EXTRA: `MetricsIntervalProperties`
refuses 0 or less at start-up (edge 125) — consistent with `.env.example` "at least 1"; fine.

## Issues

No CRITICAL finding. Informational, ranked:

1. **Medium** — `backend/src/main/java/vn/tsolve/platform/metrics/WorkspaceGaugeCollector.java:69-79` with
   `JobCountReader.java:237` and `ObjectFileStorage.java:461-467` — the run uses Spring Boot's default scheduler
   (one thread; `spring.task.scheduling.pool.size` is not set) shared with `SessionExpiryPublisher` (every minute),
   `EmbeddingCatchUpJob`, `PreviewCleanupJob` and `ConversationRetentionJob`, and its I/O has no upper bound:
   `DriverManager.getConnection` with pgjdbc's default `socketTimeout=0`, and an S3 client with no `apiCallTimeout`
   (30 s socket timeout × retries, per Workspace). Failure: the Jobs database accepts the connection but stalls (disk
   full, lock), or Garage hangs — the gauge run blocks for minutes or forever and the session-expiry sweep and the
   other jobs stop with it. Fix: give the collector its own single-thread scheduler or executor, set
   `connectTimeout`/`socketTimeout` on the Jobs URL (or use a pooled data source with `connection-timeout`), and an
   `apiCallTimeout` for the listing.
2. **Low** — `backend/src/main/java/vn/tsolve/platform/metrics/JobCountReader.java:30-38` — the production
   constructor (property keys `tsolve.worker.jdbc-url/username/password`) is never exercised: the ITs replace the
   bean. A renamed key would silently drop every job gauge (a WARN per Workspace per run). It also opens a fresh
   authenticated connection per reading (2 × Workspaces per run) while `JobRunrRuntime.jobsDataSource()` already
   holds a Hikari pool with a short connection timeout. Fix: take `ObjectProvider<JobRunrRuntime>` and use its pool
   when present (fallback as now), and add one wiring test that builds the bean from the properties against
   `PostgresTestBase`'s Jobs database.
3. **Low** — `backend/src/main/java/vn/tsolve/platform/metrics/WorkspaceGaugeCollector.java:326` — the collector exists
   only when the storage endpoint is set, so without Garage configured no `info`, database or job gauge is published,
   although AC-016.4 asks for `info` for every Workspace and AC-016.6 keeps the other gauges when one source fails.
   Staging has storage, so no effect there. Fix: depend on `ObjectProvider<ObjectFileStorage>` and skip only the
   storage gauge when absent.
4. **Low** — `infra/scripts/registry-db-init.sh:2-8` and `infra/README.md:76-80` — both still say "run it once"; the
   staging volume already ran it, so the grant reaches staging only if someone re-runs it, and nothing says so.
   Workspace databases with `CONNECT` revoked from `PUBLIC` (as the test fixtures do) then lose their size gauge.
   Fix: a README line "re-run after KAN-523 for the `pg_read_all_stats` grant" (and in the PR's deploy notes). On the
   exposure: a narrower alternative to `pg_read_all_stats` is a `SECURITY DEFINER` function owned by the superuser
   that returns `pg_database_size` for a name listed in `tenant_workspace` — only if the user wants to revisit D3.
5. **Info** — `WorkspaceGaugeCollector.java:387` reads `findAllConnections()`, which loads each row's encrypted
   database password every run; only `workspace_id`, `site_name`, `status`, `db_name` are needed. A narrower query
   keeps credentials out of this code path. `infra/staging.env.example` does not list
   `TENANT_METRICS_INTERVAL_MINUTES` (optional, default 15). Test ids edge 122, 124, 125, 126 are not in design.md's
   Edge Cases table.

## Security review (STRIDE, this task)

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 1 |
| STRIDE | 0 | 0 | 1 | 0 |

Tampering: all new SQL is parameterised (`pg_database_size(?)`, `strpos(jobasjson, ?)`); the condition fragments in
`JobCountReader.count` are constants. Information disclosure: logs carry site, gauge and class name only, tests check
for passwords, keys and JDBC URLs; `pg_read_all_stats` widens what the Registry user can read (finding 4, accepted by
D3). Denial of service: finding 1. Elevation: the Registry user stays neither superuser nor `BYPASSRLS`.

## Test Report

See `task-32-workspace-gauges-test-report.md`. CI it-other-a on 1d821d69: `WorkspaceGaugeCollectorIT` 11/11. Local
Docker was not running, so the ITs could not be re-run here; the CI shard is the fresh evidence.

## Status after the fix (PR #424)

Findings 1–5 are fixed in the PR's last commit (0765899e). Findings 6 and 7 are left open.

