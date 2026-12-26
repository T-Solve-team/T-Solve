---
module: platform-console
feature: company-setup-api
task: 25
verdict: pass
attempt: 1
date: 2026-12-26
reviewer: Claude Code (tsolve-code-reviewer, for Hiếu)
iteration: 1
---

# Review: platform-console — Tasks 24, 25: Company setup, sign-ins and AI calls (KAN-618)

Scope: the uncommitted worktree against `13f83c20`, tree `7f5eeaf3`. It covers the features `company-setup-screen` (24),
`company-setup-api` (25), identity `sign-in-activity-port` (68), platform `company-creation-date` (39) and the BUG-662
fix. Judged against the criteria these tasks name and the design sections "KAN-614".

## Summary
The code meets the criteria, with one narrow gap in AC-007.14 that the approved design accepts (Issue 2). No Critical,
High or Medium finding, three Low ones. **Before the commit:** update the BUG-662 row (Issue 1). The browser check and
the full suites in CI are still to come.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | See "Spec compliance" |
| Completeness | pass | Nothing missing; the only extra is the BUG-662 fix, planned for this PR in its row |
| Correctness | pass | Targeted tests: backend 108/108, frontend 53/53. Full suites not run |
| Integration | pass | Java record, contract, generated client and mocks hold the same fields and stage values |

## Spec compliance

| Criterion | Status | Evidence |
|---|---|---|
| AC-007.1 | PASS | `WorkspaceTable.tsx`: Setup after Grafana, "Last sign-in" and "Signed in 7 days" after Users; "120, 3 failed", "120" without failures, "—" without a figure |
| AC-007.2 | PASS | AI calls, signal and synchronisation from Prometheus; sign-ins, Admin sign-in and creation time from the ports, so they stay when Prometheus is down |
| AC-007.5 | PASS | `SORT_COLUMNS` has the three new columns; empty values last both ways |
| AC-007.13 | PASS | Latest step wins, only `sync="users"` counts, whole days (23 h 59 min = 0 days), "Set up" without days, sorted in step order |
| AC-007.14 | PASS, see Issue 2 | Unknown when the Admin read fails, Prometheus is down, the signal or the creation time is missing |
| AC-007.15 | PASS | A failed read gives null in both fields, is not cached, and the row stays |
| AC-011.4 | PASS | The row's exact field list is tested; a time and a count only, and the email reads are never called |
| identity AC-001.85 | PASS | One aggregate query, every status, `>=` the moment; two real tenant databases tested |
| identity AC-001.86 | PASS | Throws for an unreadable Workspace; no email, name or Account id in the whole cause chain |
| platform AC-004.30 | PASS | `created_at` is in the one column list that every summary query uses; `linkJiraSite` tested too |

## The points of the card

| Point | Judgement |
|---|---|
| Label names in the PromQL | They match the code: `tsolve_ai_calls` has `workspace` and `status` with only `success` and `failure` (`OllamaHttp.java`); the synchronisation gauges have `sync` = `users` or `projects`, and no series without a success (`WorkspaceGaugeCollector.java`). `tenant-load.json` uses the same names. Not run on a stack |
| Not connected, but the people synchronisation worked = `SET_UP` | Follows "the latest step done"; tested |
| Suspended Workspace | The collector and the sign-in read cover Suspended Workspaces, so the stage is real, not always "Unknown" |
| BUG-662 without a test | Accepted by decision. By calculation the columns need 1050 px and a 1512 px window leaves about 1212 px (sider 252, padding 48). The browser check must confirm it |

## Traceability
`sdd.ts trace platform-console STORY-007 STORY-011`: 26/26. AC-001.85, AC-001.86 and AC-004.30 have tests.

## Issues

None blocks the verdict. Issue 1 is due before the commit.

1. **Low, before the commit** · `docs/bug-log.md:674` — `SignupsPage.tsx` holds the BUG-662 fix, but the row still says
   `Open` with Fixed in and Test empty. The project rule wants the row updated in the commit of the fix.
   Fix: set the status, write in Test and Notes that a browser check replaces the test by decision, and add the PR number
   once the PR exists. Set `Fixed` only after the browser check.
2. **Low** · `WorkspaceLoadServiceImpl.java:139`, `PrometheusLoadReader.java:123` — when the collector fails to read only
   the people synchronisation, it drops that series and keeps the Jira signal. A company that is set up then reads
   "Jira connected · 40 days" until the next good collector run, where AC-007.14 asks for "Unknown". It is rare: both
   reads use the same table, one after the other. The design chose this ("no success series means the first
   synchronisation has not worked yet"). Read from the code, not reproduced.
   Fix: accept it and say so in AC-007.14, or publish a value that tells "never worked" from "not read".
3. **Low** · `PrometheusLoadReader.java:125` — every status other than `failure`, also a missing one, is stored as
   successful, and `put` keeps only the last one. The design says `status="success"`. Correct today, because only two
   values exist; a third one would give a wrong number without an error.
   Fix: take `success` and `failure` by name and ignore the rest.

## Security Review

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 0 |

- **Access:** no new endpoint; `GET /api/v1/console/workspaces` keeps its Operator check.
- **Tenant isolation:** `signInActivity` binds the asked Workspace through `TenantScope.runIn`; `open-in-view` is off, so
  no database session outlives the binding. The caches are keyed by Workspace id. The test reads A, B, then A again.
- **Personal data:** the port returns a time and a count. In a company with one user the time is that person's last
  sign-in; the spec accepts this (AC-007.1, AC-011.4).
- **Logs:** Workspace id and exception type only; tested with an email in the exception message.
- **Injection:** the JPQL takes `since` as a parameter; the PromQL holds only a number computed by the server.
- No dependency changed, so no dependency audit was run. The skill's own diff was empty (it reads the main checkout), so
  its method was applied by hand to the worktree diff, without its sub-agents.

## Assumptions made
- "Latest step done" does not need the earlier steps: Jira connected without an Admin sign-in reads "Jira connected".
- An "AI calls today" sort uses the successful calls only; the spec does not name a rule.
- For the browser check, also look at the Actions column (now 180 px) while "Approve" is loading: the spinner makes the
  button wider. Not measured.

## Proposed status
`passing` for the four features, after Issue 1 and the browser check. Not changed by this review.

## Test Report
See `task-25-company-setup-api-test-report.md`.
