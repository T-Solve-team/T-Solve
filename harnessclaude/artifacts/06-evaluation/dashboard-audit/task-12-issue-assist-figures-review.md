---
module: dashboard-audit
feature: issue-assist-figures
task: 12
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer (subagent)
iteration: 1
---

# Review: dashboard-audit — Task 12: issue-assist-figures

## Summary

Attempt 2. Range `dfa6dd17..c5f154e5` (on `main` as squash `55f26f17`, PR #539). The only Task 12 code change is
`DashboardRepository.findAutomaticComments`, with two new ITs in `DashboardReuseGapsIT`. The spec change in the range
touches STORY-008 only (AC-008.2, Requirement 10, DA11); STORY-006 text is unchanged and the spec is re-approved
(`approvals.json` hash `5abec992…`, 2026-12-13). The current checkout matches `c5f154e5` for the analytics code.

The blocking issue of attempt 1 is fixed. The period filter now reads the first `COMMENTED` event of the
append-only `issue_assist_event` timeline (`min(occurred_at)`), falling back to `suggestion_result.commented_at`. It no
longer reads `countdown_from`, which the tracker shifts after a resumed pause. This matches the user decision of
13/12 recorded in BUG-453 ("comment time" = when the Automatic comment was posted, first `COMMENTED` event). The
NO_SUGGESTION guard (attempt-1 issue 2) is in. Both fixes come with ITs named with the bug ids, and each IT fails on
the old query. The rest of STORY-006 is unchanged since attempt 1, where it passed. Trace 21/21, CI run 49086123406
green.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-006.2 now counts by the fixed comment time (`DashboardRepository.java:272-280`). AC-006.3's four numerators now add up to `total` (`and s.outcome is distinct from 'NO_SUGGESTION'`, line 278). Other ACs unchanged and as judged in attempt 1. |
| Completeness | pass | `sdd.ts trace dashboard-audit STORY-006`: 21/21. |
| Correctness | pass | PR #539 CI run 49086123406 succeeded on every backend and frontend job. The new IT for BUG-453 runs the event branch against PostgreSQL, which attempt 1 found untested. |
| Integration | pass with notes | The lateral subquery uses the tracker's own table and index `idx_issue_assist_event_timeline (suggestion_id, occurred_at, …)`, so the per-row lookup is an index range scan. Open point A2 (no writer of `reporter_answer`) is still open; see Assumptions. |

### Attempt-1 issues

| # | Attempt-1 issue | Status | Evidence |
|---|-----------------|--------|----------|
| 1 | [blocking] AC-006.2 period follows the moving `countdown_from` | Resolved | `DashboardRepository.java:272-280` uses `coalesce(first COMMENTED occurred_at, commented_at)`; `countdown_from` is gone from the filter. IT `countsFirstCommentInItsOriginalPeriodAfterCountdownResumes_AC_006_2_BUG_453` (`DashboardReuseGapsIT.java:206`) shifts `countdown_from` to the next period and asserts the row counts only in the comment period. BUG-453 row: Fixed. |
| 2 | [minor] NO_SUGGESTION row in `total` but no bucket | Resolved | Line 278; IT `excludesNoSuggestionFromAutomaticCommentRates_AC_006_3_BUG_454` (`DashboardReuseGapsIT.java:238`). BUG-454 row: Fixed. |
| 3 | [minor] no real-DB test of `findResolvedIssues`' join to `suggestion_result` (`outcome`, `best_ticket_id`) | Not addressed (non-blocking) | `DashboardReadModelIT` still asserts only `projectId` on `findResolvedIssues`. AC-006.7 and AC-006.20 are covered by mocks. Carried as Issue 1 below. |

## Traceability

```
  ✓ AC-006.1  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.2  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReuseGapsIT.java
  ✓ AC-006.3  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReuseGapsIT.java
  ✓ AC-006.4  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReuseGapsIT.java
  ✓ AC-006.5  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardReuseGapsIT.java
  ✓ AC-006.6  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.7  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.8  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.9  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.10  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.11  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.12  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.13  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.14  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.15  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.16  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.17  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.18  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.19  backend/src/test/java/vn/tsolve/analytics/DashboardControllerTest.java, backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.20  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
  ✓ AC-006.21  backend/src/test/java/vn/tsolve/analytics/DashboardIssueAssistTest.java
trace dashboard-audit (STORY-006): 21/21 acceptance criteria have a test
```

## Issues

No blocking issues.

1. **[minor, non-blocking, carried from attempt 1]** `backend/src/test/java/vn/tsolve/analytics/DashboardReadModelIT.java:188,201`:
   `findResolvedIssues` is checked only for `projectId`. The left join to `suggestion_result` (`outcome`,
   `best_ticket_id`), which AC-006.7 and AC-006.20 depend on, runs against PostgreSQL only through mocks. Suggested:
   one IT that seeds a CLOSED_NO_RESPONSE row and a row with a `best_ticket_id` and asserts both fields.

### Assumptions made

- A1. AC-006.2 "comment time" = the first `COMMENTED` event of the Issue's timeline, else `commented_at`. This is the
  user decision recorded in BUG-453 (13/12). I did not re-ask.
- A2. **Open judgment call, still open (PO or tracker owner).** AC-006.4 reads `suggestion_result.reporter_answer`.
  No code in `backend/` writes it yet (`tracker/entity/SuggestionResult.java:22`: "`reporter_answer` is not mapped
  yet"; `triage/entity/SuggestionResultRecord` only reads it). In production the accuracy stays 0 ÷ 0 until a module
  writes the answer, and `coalesce(outcome, case reporter_answer …)` falls back to WAITING_FOR_REPORTER for rows with
  no outcome. The spec names the Reporter's answer in the tracker result (TR8) as the source, so I did not fail the
  task for it. Someone must choose the source of truth: `reporter_answer` or the `ANSWERED` event.
- A3. With an Admin and `projectId` but no `departmentId`, deflection and open topics cover the whole Workspace
  (AC-006.13, AC-006.15 "`projectId` SHALL not apply"). Same as attempt 1.
- A4. Correctness evidence is code reading, the trace and PR #539 CI (run 49086123406). No local runs, by instruction.

## Test Report

See `task-12-issue-assist-figures-test-report.md`. PR #539 CI run 49086123406: all `backend-tests` (unit,
it-other-a/b, it-keycloak-a/b), `frontend-checks` and `frontend-tests` 1–4/4 passed; `infra` skipped. Trace STORY-006:
21/21.
