---
module: platform-console
feature: console-overview
task: 3
verdict: pass
attempt: 1
date: 2026-12-17
reviewer: tsolve-code-reviewer (KAN-551 PR a)
---

# Review: platform-console — Task 3: Overview counts

Scope: the working tree on top of `9326b8a3`, which is not committed yet. Modified: `ConsoleCatalogConfig`,
`SessionConfig`, `SessionConfigConsolePathsTest`. New: `ConsoleOverviewController`, `ConsoleOverview`,
`WorkspaceSignupRepository`, `ConsoleOverviewService(Impl)`, and 3 test files. Judged against spec STORY-006 and
AC-011.1 and the merged contract (#580).

## Summary
`GET /api/v1/console/overview` returns Active and Suspended from `WorkspaceCatalog.countByStatus()`, which always
holds both keys, so unboxing is safe. `pendingSignups` comes from a bound-parameter count on `workspace_signup`, and
`failing` from the Task 4 load list with health FAILING. `failing` is `null`, and still written, when the load is
unavailable or the list throws, and the answer stays 200. This matches the contract (`failing: [integer, null]`,
required) and the agreed decision. No blocking finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-006.1: the backend gives the 4 counts. Opening each count's filtered list is the screen's work (Task 5, `OverviewPage.test.tsx`). AC-006.2: `failing` is null and the catalog counts stay |
| Completeness | pass | No MISSING, no EXTRA |
| Correctness | pass | Area run green; no CRITICAL finding |
| Integration | pass | Contract `ConsoleOverview` followed; the path is added to identity's Console list (AC-011.1) and tested |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-006.1 | PASS | `ConsoleOverviewServiceImpl.java:36-43`; `countsActiveSuspendedFailingAndWaitingSignups_AC_006_1`. The IT on a real catalog counts only PENDING_APPROVAL out of 6 Sign-up statuses, and 2 Active and 1 Suspended Workspaces |
| 2 | AC-006.2 | PASS | `failing()` at `:46-54`; unit test (unavailable, and the list throws); controller test that `failing` is present as `null`; IT with an unreachable Prometheus (`127.0.0.1:1`) |
| 3 | AC-011.1 | PASS | `@PreAuthorize(ConsoleAccess.OPERATOR)`; `ConsoleOverviewControllerTest.servesOnlyAnOperatorSession_AC_011_1` (401, 403 `MSG08`); `SessionConfigConsolePathsTest.letsAnOperatorSessionReadTheOverview_AC_011_1` |

The Failing count's meaning rests on Task 4's health filter: FAILING excludes Heavy-only and Suspended Workspaces,
which `combinesStatusHealthAndSearchFilters_AC_007_6` and `givesASuspendedWorkspaceNoFlag_AC_007_3` prove.

### Security review (STRIDE, 17/12)
No Critical, High or Medium finding of its own. The endpoint is Operator-only and GET only, takes no request input, and
returns 4 counts. The SQL status is a bound parameter, and the log holds the exception type only. It inherits Task 4's
Medium (slow Prometheus, below).

## Traceability
```
✓ AC-006.1  OverviewPage.test.tsx, ConsoleOverviewServiceImplTest.java, ConsoleOverviewIT.java
✓ AC-006.2  OverviewPage.test.tsx, ConsoleOverviewServiceImplTest.java, ConsoleOverviewControllerTest.java, ConsoleOverviewIT.java
trace platform-console (STORY-006, STORY-007): 12/12 acceptance criteria have a test
```

## Issues

No CRITICAL finding.

Informational (does not block):
1. [Medium, from Task 4] `ConsoleOverviewServiceImpl.java:48`: the overview runs the full load read, so a Prometheus
   that is slow but still answering holds the Console home for about 45 s. Fix it once, in
   `PrometheusLoadReader.read()` (Task 4 review, Issue 1). The overview needs no change of its own.
2. [Low] `ConsoleOverviewServiceImpl.java:48`: counting Failing also counts users for every Workspace, through the
   60 s cache (Task 4 review, Issue 2).
3. [Process] Task 3 is not committed. Commit it, as proposed in the session log, before the PR. The branch is also
   one commit behind `origin/main` (`e928a616`, docs only); rebase or merge before opening the PR.

## Test Report
See `task-3-console-overview-test-report.md`. Area run (reviewer, 17/12): unit `Tests run: 153, Failures: 0`,
IT `Tests run: 7, Failures: 0`, spotless clean, BUILD SUCCESS. Full suites: CI on the PR (no PR yet).

Proposed status: `console-overview` → `passing` once committed (the card does not allow a status change).
