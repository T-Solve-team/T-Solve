---
module: tracker
feature: jira-issue-assign
task: 26
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 26: Read an Issue's state and set its assignee

Range: `97100753..8b2c3bb5` (PR #484), backend only (`JiraClient`, `TicketTrackerClient`, `TrackerIssueState`,
`JiraClientIssueStateTest`).

## Summary
`issueState`, `assign` and `selfAccountId` are correct for Jira Cloud v3 and go through the existing `http(account)`
and `call(...)` paths (gateway URL, Bearer, `Accept`, status-only exceptions). Nothing is logged. No Critical or High
finding; four Low findings. Verdict: pass (MERGE).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-021.1 state read (null assignee, JSM `service_desk`), assignee PUT `{"accountId":...}` (204). AC-021.5 403/400 -> `JiraRejectedException(status)`, 5xx/429/timeout -> `JiraUnavailableException`. |
| Completeness | pass | Task 26 files and tests all present. Manifest scopes need no change (below). AC-021.2/3/4 are Tasks 27+. |
| Correctness | pass | 27 new tests, 112 Jira client tests, 0 failures; `spotless:check` exit 0. |
| Integration | pass | Interface matches design "Jira client additions"; `findComment`/`comments` now share `selfAccountId(RestClient)`. |

## Checks asked for
- Paths and payloads: `GET /rest/api/3/issue/{key}?fields=status,priority,assignee,reporter,project`; status category
  from `status.statusCategory.key` (new / indeterminate / done); `project.projectTypeKey` is present in the issue's
  project object; `PUT .../assignee` with `{"accountId": ...}` is the v3 form. Null `priority`/`assignee` handled by
  `optionalText`. Correct.
- Gateway, Bearer, timeouts: reuses `http(account)` (gateway + cloudId regex, `setBearerAuth`); timeouts come from the
  injected builder, unchanged. The client has no retry of its own (retries are the job's, design failure table).
- Error mapping: 401/403/404/400 -> Rejected(status), 429/5xx/timeout/unreadable body -> Unavailable(0 or status). The
  status is kept, so Task 27 can tell 400 (not assignable) from 403, and Task 32 can tell 401 (OD7).
- Logging: none added; exceptions carry the status only, no cause (tests assert `hasNoCause` and no body text).
- Existing behaviour: `findComment` and `comments` unchanged except Low 2.
- Manifest (`jira-app/TSolve_JiraApp/manifest.yml`): `read:jira-work`, `write:jira-work` cover assignee, issue link,
  transitions and issue-property writes; `read:jira-user` covers `/myself`. No jira-app change needed. The Assign
  permission itself is a Jira project permission of the app, not a scope.
- Test names end with AC ids and follow AGENTS.md (`<behavior>_AC_021_1_AC_012_9`).

## Traceability
```
✓ AC-021.1  JiraClientIssueStateTest
✗ AC-021.2, AC-021.3, AC-021.4  no test yet (Tasks 27, 28, 30)
✓ AC-021.5  JiraClientIssueStateTest
✓ AC-021.6, AC-021.7  (AC-021.7 includes JiraClientIssueStateTest)
```
The uncovered criteria are outside Task 26.

## Issues (none blocks)
1. Low — `backend/src/main/java/vn/tsolve/tracker/client/JiraClient.java:305` `assign`: `Map.of("accountId",
   jiraAccountId)` throws `NullPointerException` outside `call(...)` for a null id, and a blank id goes to Jira. Fix:
   reject null/blank before the call, or state the non-blank precondition on the interface; Task 27 already maps "no
   Jira account" before calling.
2. Low — `JiraClient.java:~324` `selfAccountId(RestClient)`: now uses `requiredString`, which also rejects a
   non-textual `accountId` (before: `requiredText` accepted `12`). Jira ids are strings, so no real effect, but
   `findComment` and `comments` changed slightly and no test covers the old case.
3. Low — `JiraClientIssueStateTest.java` (the `reportsIssueStateAndSelfAccountIdRefusalsAsRejectedWithoutBody` test):
   `issueState` is tested for 401/403/404 only; the design failure table lists 400. Same code path; add 400 to the
   `@ValueSource`.
4. Low (process) — no session log `artifacts/05-implementation/tracker/task-26-jira-issue-assign.md`, and
   `progress.json` shows `jira-issue-assign` as `in-progress`, not `evaluating`. Add the log with the verify result.
   Proposed status after this review: `passing` (not changed here).

## Test Report
Commands: `mvn -o test -Dtest='JiraClient*Test'` -> JiraClientIssueStateTest 27, JiraClientTest 79, JiraClientRolesTest
3, JiraClientProjectSearchTest 3 = 112, 0 failures, 0 skipped. `mvn spotless:check` pass. Full verify not re-run: the
change is confined to the client and its tests. Report: `task-26-jira-issue-assign-test-report.md`.
