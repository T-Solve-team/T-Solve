---
module: dashboard-audit
feature: dashboard-read-model
task: 13
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: harnessclaude-reviewer (independent subagent)
iteration: 1
currentIteration: 1
---

# Review: dashboard-audit — Task 13: dashboard-read-model

## Summary

Located through squash `2c7767fc` (PR #517, merged; head `768c1a65`). Only the STORY-007 files are judged:
changeset `080-dashboard-read-model.sql`, `DashboardReadModelRepository`, `DashboardReadModelServiceImpl`,
`DashboardReadModelJob`, `DashboardReadModelSchedule`, the `TrackerIssueHistory` port and its stand-in in
`DashboardPorts`, and the tests `DashboardReadModelJobTest` and `DashboardReadModelIT`. Judged against the spec
(STORY-007, AC-007.1–AC-007.10), not the design. Per the dispatcher's rule, no tests were run locally; evidence is
the code, the tests, `sdd.ts trace` and GitHub CI run 48960339891 (every check passed).

The job is a JobRunr recurring dispatch (`0 23 * * *`, Asia/Ho_Chi_Minh) that enqueues one `Refresh` per Active
Workspace; each `Refresh` checks the Workspace is still Active and runs `refresh()` in its tenant. Jira is read
before the write transaction (no outbound call inside it). The write transaction locks `dashboard_job_run`, drops a
stale run that a newer run overtook, upserts Issues of the Projects that read cleanly, records one run row per
Project and one whole-run row, and only when every Project succeeded publishes the Issues and counts the Chatbot
days. A whole-run failure rolls the transaction back, records a failed run in a separate transaction, and throws a
sanitized `IllegalStateException`, so JobRunr retries (`retries = 2`).

Every criterion is met. The open points below are spec judgment calls, not defects.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-007.1: `DashboardReadModelSchedule.register` (line 27) schedules nightly; `recordRun` stores `started_at` and `succeeded`. AC-007.2: `since()` (ServiceImpl 66-76) uses the start of the Project's latest successful run (`findActiveProjects`, Repository 26-27); `storeIssues` upserts on `issue_key` (Repository 63-69). AC-007.3: no stored Issue → earlier of today−366 days and firstEnabledAt−3 months. AC-007.4: `snapshot()` (ServiceImpl 95-101). AC-007.5: loop `first..today−2` exclusive (ServiceImpl 118-126) counts through today−3 in the Workspace zone; first run starts at today−30. AC-007.6: `countChatbotDay` SQL (Repository 86-117): ANSWERED/NO_SOURCE answers, `bool_or(rating='HELPFUL')`, no Issue by the linked account in `(last_question, last_question+72h]`, left join so an unlinked asker counts as no Issue; `jira_account_links.account_id` is unique (changeset 059), so the join cannot duplicate a conversation. AC-007.7: department from `app_user` at counting time; `on conflict do nothing` plus the watermark count a day once; a day with no conversation stores a `(day, null, 0, 0)` row so the watermark moves; Jira App answers have no `chat_message`, so they never join. AC-007.8: a failed Project keeps its rows, gets a `false` run row, and its cursor stays at its last success; whole-run failure rolls back and rethrows. AC-007.9: only the job's repository writes the three tables (grep: writers only in `DashboardReadModelRepository`); columns hold keys, ids, times and counts only; logs carry Project key, HTTP status, outcome and count. AC-007.10: `DashboardReadModelJob.run` (line 30) checks `isWorkspaceActive` before entering the tenant; the dispatch uses `activeWorkspaceIds`. |
| Completeness | pass | All ten criteria implemented; the stand-in `TrackerIssueHistory` throws, so without a tracker implementation every run is recorded failed, as the spec's "Required from other modules" table says. |
| Correctness | pass | CI run 48960339891: backend unit, it-other-a/b (where `DashboardReadModelIT` runs, on the shared `TwoTenantDatabases` container), it-keycloak-a/b, frontend checks and tests, gitleaks, pr-title all pass. Tests cover success, re-read of a reopened Issue, backfill start, resolved-time rules, day window and watermark, deflection window boundary (Issue at exactly +72 h is not deflected), Department at counting time, Jira App answers, partial Project failure with recovery on the third run, whole-run rollback, sanitized logs, the stand-in, and Suspended skip. |
| Integration | pass | `DashboardRepository` reads only the `published_*` columns (line 315-320), `max(day)` as `countedThrough` (line 332) and the whole-run rows (`project_id is null`) for freshness (line 350-352), so the dashboard shows the last complete refresh (AC-006.13, AC-006.16, AC-008.6). The changeset follows the tenant-table convention (UUID `<table>_id`, no `workspace_id`); the convention guard passed in CI. Job beans are conditional on `tsolve.worker.enabled`, like the other worker jobs. |

## Traceability

```
  ✓ AC-007.1  backend/src/test/java/vn/tsolve/analytics/DashboardReadModelJobTest.java
  ✓ AC-007.2  backend/src/test/java/vn/tsolve/analytics/DashboardReadModelJobTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReadModelIT.java
  ✓ AC-007.3  backend/src/test/java/vn/tsolve/analytics/DashboardReadModelJobTest.java
  ✓ AC-007.4  backend/src/test/java/vn/tsolve/analytics/DashboardReadModelJobTest.java
  ✓ AC-007.5  backend/src/test/java/vn/tsolve/analytics/DashboardReadModelJobTest.java
  ✓ AC-007.6  backend/src/test/java/vn/tsolve/analytics/DashboardReadModelIT.java
  ✓ AC-007.7  backend/src/test/java/vn/tsolve/analytics/DashboardReadModelJobTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReadModelIT.java
  ✓ AC-007.8  backend/src/test/java/vn/tsolve/analytics/DashboardReadModelJobTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReadModelIT.java
  ✓ AC-007.9  backend/src/test/java/vn/tsolve/analytics/DashboardReadModelJobTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReadModelIT.java
  ✓ AC-007.10  backend/src/test/java/vn/tsolve/analytics/DashboardReadModelJobTest.java
trace dashboard-audit (STORY-007): 10/10 acceptance criteria have a test
```

## Issues

No blocking issue.

Non-blocking observations:

1. `DashboardReadModelServiceImpl.java:113-127` counts Chatbot days only when every Project read cleanly. AC-007.5
   says "WHEN the job runs, THE job SHALL count each day" with no condition. The code's reason (a failed Project may
   hide the Issue that disproves deflection, and AC-007.7 freezes a day once counted) agrees with AC-008.6 / DA12 (a
   failed run keeps the earlier figures). The days are caught up at the next fully successful run, so none is
   skipped. See judgment call J1.
2. `DashboardReadModelServiceImpl.java:67` uses the previous-success cursor only when the Project already has stored
   Issues. A Project that never had an Issue is read again from today−366 days every night. This follows AC-007.3
   literally ("WHEN a Project has no stored Issue yet"); cost only, no wrong figure.
3. `DashboardReadModelServiceImpl.java:105-107`: a run overtaken by a newer run records no run row at all. Rare
   (needs two runs of one Workspace at once); AC-007.1 is otherwise met.
4. `harnessclaude/progress.json` shows `dashboard-read-model` as `in-progress`, not `evaluating`. Per the dispatcher's
   instruction the reviewer did not change it; the main session must move it (`in-progress` → `evaluating` →
   `passing`) with `sdd.ts feature`.

## Assumptions made

- J1 (PO decision): skipping the Chatbot day count on a run with any failed Project is read as consistent with
  AC-008.6 / DA12 rather than a breach of AC-007.5. Consequence the PO should know: while the tracker port is the
  failing stand-in (today, in production), no run succeeds, so no deflection day is ever counted. When the tracker
  port arrives, the first count starts from today−30. Conversations are deleted after 30 days (DA9), so the history
  before that is lost for good. Also, after a long run of failed nights, catching up may count days whose
  conversations were already deleted, so those days would show too few. The spec should say whether a failed run
  counts days anyway, or how far back a catch-up may go.
- J2: "first question" and "last question" of a conversation (AC-007.5, AC-007.6) are taken as the first and last
  message with an `ANSWERED` or `NO_SOURCE` answer; a GREETING/OFF_TOPIC/INJECTION message does not move either.
- J3: a day is counted 3 days after it ends, while the conversation may still go on. A later question can therefore
  fall outside the stored `last_question`. This follows DA9 ("once 3 days have passed").
- J4: "the worker SHALL retry it as other tenant jobs" (AC-007.8) is met by JobRunr's retry with `retries = 2`.
  Other tenant jobs use `retries = 0` (JOB-02, tracker countdown) or the JobRunr default, so there is no single
  house value to match.
- J5: the Issue "created within 3 days after the conversation's last question" is read as
  `last_question < created_at <= last_question + 72 hours` (exclusive start, inclusive end).
- Code judged as on `main` after the squash; no tests run locally (dispatcher rule); CI is the test evidence.

## Test Report

See `harnessclaude/artifacts/06-evaluation/dashboard-audit/task-13-dashboard-read-model-test-report.md`. CI run
48960339891 on PR #517: every check passed (infra skipped, no infra change). Trace 10/10.
