---
module: platform-console
feature: honest-health-api
task: 20
verdict: pass
attempt: 1
date: 2026-12-25
reviewer: Claude Code (tsolve-code-reviewer, for Hiếu)
iteration: 1
---

# Review: platform-console — Task 20: Honest health (KAN-616, PR #811)

Scope: the whole PR, `33534be0..6236ef01` plus the uncommitted Task 20 (17 files). It covers platform-console Tasks 19
and 20, identity Task 67 and platform Task 38. Judged against platform-console STORY-007, identity AC-013.26 and
AC-013.27, platform AC-016.6 and AC-016.7, and the design sections "KAN-614".

## Summary
The code meets the criteria of the four tasks. No Critical or High finding. One Medium finding is a gap between two
criteria, not a deviation from them: a newly connected company can read "Failing" for a short time (Issue 1).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | See "Spec compliance" |
| Completeness | pass | Nothing missing for Tasks 19, 20, 67 and 38; nothing extra. AC-007.13 to AC-007.15 and the new columns of AC-007.1 belong to PR 3 |
| Correctness | pass | Targeted tests 44/44; no Critical finding |
| Integration | pass | Java enums, controller allow-list and contract hold the same values; the "Failing" count reuses the same list |

## Spec compliance

| Criterion | Status | Evidence |
|---|---|---|
| AC-007.1 (tracker name, "—") | PASS | `PrometheusLoadReader.java:146-161` gives no sync time or result when the signal is 0 |
| AC-007.2 | PASS | `PrometheusLoadReader.java:123`, one query for all Workspaces |
| AC-007.3 | PASS | `WorkspaceLoadServiceImpl.java:155-160`; tested at 19 and 20 requests and with the setting at 50; Suspended gets no flag |
| AC-007.4 | PASS | `workspace-load.ts` `reasonText`, hover tests |
| AC-007.5 | PASS | `WorkspaceLoadServiceImpl.java:230-235`, order test with 12 rows |
| AC-007.6 | PASS | `WorkspaceLoadServiceImpl.java:206-211`; "No problem" needs an Active Workspace |
| AC-007.8 | PASS | `WorkspaceLoadServiceImpl.java:188-189` |
| AC-007.11 | PASS | `WorkspaceLoadServiceImpl.java:190-195`; only the three figures of the criterion count |
| AC-007.12 | PASS | `WorkspaceLoadServiceImpl.java:196-198`; shown with "Failing", not counted as "Failing" |
| identity AC-013.26, AC-013.27 | PASS | `JiraConnectionReaderImpl.java:26-34`; both reads always run, a failure throws |
| platform AC-016.6, AC-016.7 | PASS | `WorkspaceGaugeCollector.java:248-255`; label `workspace` only, a failed read drops one series |

**A newly connected company reads "Jira not connected" for up to 15 minutes: the spec allows it.** AC-007.12 follows
the signal, not the live state, and identity AC-013.26 fixes when the signal is refreshed (start-up, then every
`TENANT_METRICS_INTERVAL_MINUTES`, default 15). In the same way a new Workspace reads "Unknown" until its first gauges.

## Traceability
`sdd.ts trace platform-console STORY-007`: 12/15. AC-007.1 to AC-007.12 have tests. AC-007.13, AC-007.14 and AC-007.15
have none; they are Tasks 24 and 25 (PR 3), so they are not a finding here.
`sdd.ts trace` also finds tests for identity AC-013.26 and AC-013.27 and for platform AC-016.6 and AC-016.7.

## Issues

None blocks the PR. Issues 1 to 3 are read from the code, not reproduced.

1. **Medium** · `backend/src/main/java/vn/tsolve/console/service/impl/PrometheusLoadReader.java:133-138` — a newly
   connected company can read "Failing: last synchronisation failed". Before the connection, the users synchronisation
   records FAILED every 15 minutes because there is no token (AC-013.18). If the gauges refresh after the token arrives
   and before the next successful run, the signal is 1 and the last result is that old failure. The row then stays
   "Failing", and is counted, until the next gauge refresh. AC-007.3 read literally asks for this.
   Fix: decide it in the spec first, for example accept it as a known limit, or ignore a failure while no
   synchronisation has succeeded since the connection.
2. **Low** · `backend/src/main/java/vn/tsolve/identity/service/impl/JiraConnectionReaderImpl.java:29` — the collector
   now reads Redis once per Workspace, one after another, and `application.yml:18-21` sets no Redis timeout (the client
   default is 60 s). With Redis down, a run can wait that long per Workspace, and all the gauges keep old values
   until it ends. Fix: set `spring.data.redis.timeout`, in a separate change because it affects the whole backend.
3. **Low** · `backend/src/test/java/vn/tsolve/identity/service/impl/JiraConnectionReaderImplTest.java:39` — the reader
   is tested with mocks only; no test reads a real token store and database through a bound Workspace. If that wiring
   failed, every Active Workspace without another problem would read "Unknown". Fix: extend `JiraSyncRunIT`, or check
   `tsolve_jira_connected` on staging after the deploy.
4. **Low** · `frontend/openapi/tsolve-api.yaml:5849-5850` — the contract does not say that `lastSyncAt` and
   `lastSyncResult` are null for a company that is not connected. Fix: add it to the descriptions.
5. **Low** · `docs/bug-log.md:604-605` — BUG-594 is Fixed but its notes still say "Still open: "No problem" ...", and
   BUG-595 has no Jira key. Fix: close that sentence and add KAN-616 to both rows.

## Security Review

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 0 |

- **Tenant isolation:** the token and the runs are read inside `TenantScope.runIn(workspaceId)`; the token key and its
  decryption use the bound Workspace id, and a token of another site is refused (`WorkspaceJiraServiceAccount`).
- **Personal data:** the gauge holds 0 or 1 and the site name. No email, Account id or token is in a label or a log
  line; a failed read logs the site, the gauge and the exception type.
- **Injection:** the new Prometheus query is a constant; `health` is checked against a fixed list.
- **Secrets:** only made-up values in tests. No dependency changed, so no dependency audit was run.

## Assumptions made
- "Unknown" and "Jira not connected" can show together when a not-connected company also misses a job figure. The spec
  does not say it in words; it follows from reading AC-007.11 and AC-007.12 together, and a test fixes it.

## Test Report
See `task-20-honest-health-api-test-report.md`.
