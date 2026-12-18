---
module: platform-console
feature: workspace-load-api
task: 4
verdict: pass
attempt: 1
date: 2026-12-17
reviewer: tsolve-code-reviewer (KAN-551 PR a)
---

# Review: platform-console — Task 4: Workspace load API

Scope: `b01bbcce..9326b8a3` on `feat/KAN-551-platform-console-monitoring-api` (commits `6b74ca88` test, `9326b8a3`
feat), harness folder left out. Judged against spec STORY-007 and AC-011.1, design Key Decisions, E10 and E18, and the
merged contract (#580, `frontend/openapi/tsolve-api.yaml`).

## Summary
`GET /api/v1/console/workspaces` meets every STORY-007 criterion the backend owns. It follows the merged contract
field for field: every row field is present, nullable load fields are written as `null` (no global NON_NULL), the
sort allow-list equals "row fields except flags and grafanaUrl", and status, health and q are checked as the contract
says. The identity port counts Active Accounts inside `runIn` and is cached for 60 s. No blocking finding. One Medium
finding: the 9 Prometheus queries run one after another, and nothing bounds the total time (see Issue 1).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-007.1–AC-007.6, AC-007.8, AC-007.9 PASS on the backend side; AC-007.7 (refresh) is the screen's (Task 5), the backend gives `refreshSeconds` and `updatedAt` |
| Completeness | pass | No MISSING. EXTRA: `q` over 100 characters → 400, which the contract already allows (`maxLength: 100`) |
| Correctness | pass | Area run green (unit 153/0, IT 7/0, spotless clean); no CRITICAL finding |
| Integration | pass | Contract #580 followed. The metric names match platform's `WorkspaceGaugeCollector`, the `tsolve_ai_calls` counter and `TenantServerRequestObservationConvention`. Identity port `WorkspaceAccountReader` added as "Required from other modules" asks |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-007.1 | PASS | `WorkspaceLoadServiceImpl.java:85-104`; `listsEveryWorkspaceWithCatalogUsersAndLoadColumns_AC_007_1_AC_007_2` checks every column, the AI-call window from midnight in Ho Chi Minh time (`countsAiCallsSinceMidnightInHoChiMinhNotUtc_edge_1`), and sync = the latest run of either kind |
| 2 | AC-007.2 | PASS | `PrometheusLoadReader.java:81-96`, one query per column `by (workspace)` and no site name in any query (test asserts); users through `WorkspaceAccountReader` (`WorkspaceAccountReaderIT`) |
| 3 | AC-007.3 | PASS | `flags(...)`; test covers each reason, values at the limit (not flagged) and the "Suspended gets no flag" case |
| 4 | AC-007.4 | PASS | `WorkspaceFlag.Reason(code, value, limit)`; test asserts value and limit per reason |
| 5 | AC-007.5 | PASS | default Failing, then Heavy, then rpm desc; any column asc/desc with nulls last; test `..._AC_007_5` |
| 6 | AC-007.6 | PASS | OR within a group, AND across groups, and search on company or site name with case ignored; controller 400 on unknown values |
| 7 | AC-007.8 | PASS | timeout, 503, one query error and no URL each give `loadAvailable=false`, null load fields, the catalog columns and users, and no Prometheus text in the body |
| 8 | AC-007.9 | PASS | `grafanaUrl` per row asserted in the AC-007.1 test; the replacement is in `ConsolePropertiesTest` (Task 1) |
| 9 | AC-007.10 | PASS | `grafanaDashboardFor` empty → `null` (row); WARN at start-up in `ConsoleConfig` (Task 1) |
| 10 | AC-011.1 | PASS | `@PreAuthorize(ConsoleAccess.OPERATOR)`, path in `SessionConfig.consolePaths`; 401/403 `MSG08` tested |

Agreed decisions checked: `version: 0` and `adminSignedIn: true` (Tasks 6/7); `lastSyncAt` = latest run of either
sync, FAILED when either kind's latest run failed, no figure → no sync flag; `CONSOLE_PROMETHEUS_URL` commented in
`infra/staging.env.example`.

### Security review (STRIDE, 17/12)

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 1 | 0 |

Spoofing and privilege: Operator only (annotation plus Console list); a Workspace session gets 403. Tampering: status,
health and sort are allow-lists, `q` is limited to 100 characters and matched in memory; no PromQL is built from
request or catalog text. Disclosure: logs hold the exception type and the Workspace id only; the response holds counts,
not Workspace content (AC-011.4). SSRF: the Prometheus URL comes from the environment only. DoS: see Issue 1 (Medium).
No new dependency and no tracked `.env` file. The secret-pattern hits are test fixture values.

## Traceability
```
✓ AC-007.1  WorkspacesPage.test.tsx, workspace-load.test.ts, WorkspaceLoadServiceImplTest.java
✓ AC-007.2  WorkspaceLoadServiceImplTest.java
✓ AC-007.3  WorkspaceLoadServiceImplTest.java
✓ AC-007.4  WorkspacesPage.test.tsx, workspace-load.test.ts, WorkspaceLoadServiceImplTest.java
✓ AC-007.5  WorkspacesPage.test.tsx, WorkspaceLoadServiceImplTest.java
✓ AC-007.6  WorkspacesPage.test.tsx, WorkspaceLoadServiceImplTest.java, ConsoleWorkspaceControllerTest.java
✓ AC-007.7  WorkspacesPage.test.tsx
✓ AC-007.8  WorkspacesPage.test.tsx, WorkspaceLoadServiceImplTest.java
✓ AC-007.9  ConsolePropertiesTest.java
✓ AC-007.10 ConsolePropertiesTest.java
trace platform-console (STORY-006, STORY-007): 12/12 acceptance criteria have a test
```

## Issues

No CRITICAL finding.

Informational (does not block):
1. [Medium] `PrometheusLoadReader.java:68-96` (with `ConsoleRestClients.java:27`): the 9 queries run one after another,
   and the 5 s timeout applies to each one, not to the whole read. A Prometheus that is down or hangs fails the first
   query within 5 s, and the remaining queries are skipped. But a Prometheus that is slow and still answers each query
   in just under 5 s holds the table, and the overview (which runs the same read), for about 45 s. The design's E10
   says "slow → catalog columns still shown". **Does not block the merge:** it needs a Prometheus on the same host
   that is degraded but still answering, the endpoint is Operator-only, and no screen is live yet. Fix it before
   Task 5 ships, or before staging sets `CONSOLE_PROMETHEUS_URL`.
   Smallest fix, about 5 lines in `read()`: run `readAll(now)` with
   `CompletableFuture.supplyAsync(..., virtualThreadExecutor).get(5, SECONDS)` and catch `TimeoutException`, then
   return `Optional.empty()`. That bounds the whole read to 5 s. A test with a fake that sleeps 1 s per query and a
   2 s budget would pin it.
2. [Low] `WorkspaceLoadServiceImpl.java:95`: the users count runs for every row before the health filter, so the
   overview's Failing count also opens every Workspace database when the cache is cold. Fix if needed: compute users
   after filtering, or skip users for the overview.
3. [Low] The PromQL has not run against a live Prometheus. The fake checks the metric names and labels, not the
   query's meaning (for example the `or … * 0` of the error rate). Fix: add a staging check once
   `CONSOLE_PROMETHEUS_URL` is set, or a `promtool` unit test next to `infra/monitoring/rules/tenant-test.yml`.

## Test Report
See `task-4-workspace-load-api-test-report.md`. Area run (reviewer, 17/12, `9326b8a3` plus the Task 3 working tree):
`mvn spotless:check verify -Dtest=vn/tsolve/console/**/*Test,vn/tsolve/identity/session/*Test
-Dit.test=ConsoleOverviewIT,WorkspaceAccountReaderIT,OperatorAuditIT` gave unit `Tests run: 153, Failures: 0`,
IT `Tests run: 7, Failures: 0`, BUILD SUCCESS (3:47). Full suites: CI on the PR (no PR yet).

Proposed status: `workspace-load-api` → `passing` (the card does not allow a status change).
