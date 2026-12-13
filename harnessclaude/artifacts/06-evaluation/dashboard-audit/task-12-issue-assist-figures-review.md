---
module: dashboard-audit
feature: issue-assist-figures
task: 12
verdict: fail
attempt: 1
date: 2026-12-13
reviewer: harnessclaude-reviewer (subagent)
iteration: 1
---

# Review: dashboard-audit — Task 12: issue-assist-figures

## Summary

Range `2c7767fc^..2c7767fc` (squash of PR #517, KAN-549). Only the Task 12 files were judged:
`DashboardServiceImpl`, `DashboardIssueAssist`, `DashboardPorts`, `DashboardRepository`, `KnowledgeDashboardResponse`,
`WorkingTime`, the four `service/port` interfaces, and their tests (`DashboardIssueAssistTest`, `DashboardReuseGapsIT`,
`DashboardControllerTest`, `DashboardServiceImplTest`, plus the dashboard reads in `DashboardReadModelIT`). No later
commit on `main` touches `backend/src/{main,test}/java/vn/tsolve/analytics` (`git log 2c7767fc..HEAD` is empty for
those paths), so the reviewed code is what runs on `main` now.

Most of STORY-006 behaves as written: `Rate.of` gives a null value at denominator 0; the four outcome rates share
one denominator; MTTR, baseline, reduction and hours saved follow DA7/DA8 (Working hours, CLOSED_NO_RESPONSE left
out, 10-Issue minimum, per-Project baseline for hours saved); deflection is counted only through `countedThrough`
and by Department; `projectId` does not apply to deflection or open topics; nightly figures are null before the
first successful run. Every port call goes through `DashboardPorts.read`, which turns any failure into a
cause-free `IllegalStateException`. The global handler answers that with 500 MSG06 and no partial body. Trace is
21/21 and PR #517 CI passed every job.

One blocking finding. AC-006.2 says an Issue counts in the period of its Automatic comment, by the comment time.
The query uses `coalesce(countdown_from, commented_at)`. But the tracker moves `countdown_from` later when a paused
countdown resumes (`CountdownServiceImpl:245`, `shiftPendingFrom`). So a paused Issue can move into a later period,
and a closed period's figures change after it ends. The real-DB test never sets `countdown_from`, so this branch is
untested.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | AC-006.2 period filter uses a moving countdown time, not the comment time (Issue 1). The other ACs behave as written (table below). |
| Completeness | pass | `sdd.ts trace dashboard-audit STORY-006`: 21/21 ACs have a test that names them. |
| Correctness | fail | CI is green, but the real-DB test of AC-006.2 (`DashboardReuseGapsIT:187`) seeds only `commented_at`. The `countdown_from` branch, which tracker-written rows use, is never run against PostgreSQL. So the defect in Issue 1 passes CI. |
| Integration | pass with notes | Ports come through `ObjectProvider.getIfAvailable` with stand-ins, as the spec's table says. The real `KnowledgeGapTopicsImpl` is used, and its "empty set = whole Workspace" contract matches the Admin call with `Set.of()`. `SolutionUses` has no implementation, so `resolverUse` is null (AC-006.21). Open point: the Reporter's answer column `suggestion_result.reporter_answer` has no writer in the codebase (see Assumptions, A2). |

### Per acceptance criterion

| AC | Verdict | Evidence |
|----|---------|----------|
| AC-006.1 | pass | `KnowledgeDashboardResponse.Rate.of` (line 59): value null when the denominator is 0; every `issueAssist`/`chatbot` rate is built with it. |
| AC-006.2 | **fail** | `DashboardRepository.java:273-274` filters by `coalesce(countdown_from, commented_at)`; see Issue 1. Scope (projects of the scope, half-open period in the Workspace zone) is correct. |
| AC-006.3 | pass | One CTE, outcome buckets SOLVED_AUTOMATICALLY / CLOSED_NO_RESPONSE / HANDED_TO_PERSON+REOPENED / WAITING_FOR_REPORTER over `total`; IT `groupsCurrentOutcomesIncludingReopenedAndWaiting_AC_006_3`. Minor: a row with outcome `NO_SUGGESTION` and a comment time would sit in `total` but in no bucket (Issue 2, non-blocking). |
| AC-006.4 | pass | Numerator `reporter_answer = 'YES'` and not REOPENED; denominator YES/NO; CLOSED_NO_RESPONSE in neither (DA4). IT gives 1/3. Data-source caveat in A2. |
| AC-006.5 | pass | `findAssistCoverage`: by `created_at`, SIMPLE ÷ all except COMPLEX+ASSIST_OFF; IT `readsTriageClassificationByRecordedTimeAndLeavesOutAssistOff_AC_006_5`. |
| AC-006.6 | pass | `AssistSettings` stand-in empty, so the default is `TriageProperties.minSimilarity()` (`SUGGESTION_MIN_SIMILARITY`). Changes are filtered to `[start, end)` and sorted oldest first. The history stand-in gives no change. |
| AC-006.7 | pass | `measure` skips CLOSED_NO_RESPONSE; `WorkingTime.between` per workday window; one-decimal rounding; null when none. Unit test covers a weekend. |
| AC-006.8 | pass | Baseline window `[firstEnabledAt − 3 months (Workspace zone), firstEnabledAt)`; pooled over Projects with a baseline. |
| AC-006.9 | pass | `< 10` → no baseline; empty map → NOT_ENOUGH_DATA, null baseline, reduction and hours saved. |
| AC-006.10 | pass | `comparable` uses only Projects with a baseline; may be negative; null when either count is 0. |
| AC-006.11 | pass | Σ per Project `solved × that Project's baseline mean`, rounded to one decimal. |
| AC-006.12 | pass | `resolvedIssues`, `baselineIssues`, `projectsWithoutBaseline` returned. |
| AC-006.13 | pass | `chatbot()` caps the last day at `countedThrough`, Department filter only, `projectId` ignored. The real-DB query is exercised in `DashboardReadModelIT:148,164-170`, for one Department, another Department and the whole Workspace (`null`). |
| AC-006.14 | pass | `countStatus(statuses, "NEEDS_UPDATE")`; IT `countsCurrentNeedsUpdateRegardlessOfTheTicketsCreationDate_AC_006_14`. |
| AC-006.15 | pass | Department public ids of the scope (empty set = whole Workspace per the port's contract); null when no `KnowledgeGapTopics` bean. |
| AC-006.16 | pass | `findFreshness` over whole-run rows (`project_id is null`); real-DB coverage in `DashboardReadModelIT`. |
| AC-006.17 | pass | `hasRun` false → no resolved/baseline reads, `countedThrough` null, deflection `Rate(0,0)` (value null), NOT_ENOUGH_DATA. |
| AC-006.18 | pass | Same `DashboardScope`/`DashboardPeriod`; `@Transactional(readOnly = true)`; no writes. |
| AC-006.19 | pass | `DashboardPorts.read` (line 107) rethrows any `RuntimeException` as `IllegalStateException("A dashboard data source failed")` without cause or payload. This applies to schedule, settings, history, open topics and solution uses. Unit test with an `AccessDeniedException` port; controller test gives 500, `code` MSG06 and no `issueAssist`. Repository failures reach the generic `Exception` handler, which also answers 500 MSG06. |
| AC-006.20 | pass | HANDED_TO_PERSON/REOPENED with `best_ticket_id`, resolved in the period (read model), same Ticket only. |
| AC-006.21 | pass | No `SolutionUses` implementation exists, so the stand-in returns `null` and `resolverUse` is null. |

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

1. **[blocking] AC-006.2: the period filter follows a moving countdown time, not the Automatic comment time.**
   - Where: `backend/src/main/java/vn/tsolve/analytics/repository/DashboardRepository.java:273-274`
     (`coalesce(countdown_from, commented_at) >= :start` / `< :end`).
   - Expected (spec AC-006.2, DA3): the Issue counts in the period of its Automatic comment, by the comment time in
     the Workspace's time zone. That time never changes.
   - Actual: the tracker first sets `countdown_from` to the COMMENTED event time
     (`IssueAssistRecorderImpl:97`). When a countdown pause clears, it shifts every PENDING row's `countdown_from`
     later by the paused working time (`CountdownServiceImpl:245` → `SuggestionResultRepository.shiftPendingFrom`).
     `CountdownStopCheck:210` says so: "a resumed pause moves `countdown_from` later". The query prefers
     `countdown_from`, so after a resume an Issue can leave its comment period. Example: comment Mon 30 Nov 16:00
     +07, pause 16:30–Tue 10:00, so `countdown_from` becomes 1 Dec 09:30. A November figure already reported then
     loses that Issue, and December gains it. This is the "numbers cannot be inflated" property the story asks for.
   - Test gap: `DashboardReuseGapsIT:187` (`countsAutomaticCommentsAtCommentTimeAndInTheProjectScope_AC_006_2`) and
     its `insertSuggestion` helper (lines 351-352) write only `commented_at`. `countdown_from` stays NULL, so the
     branch that tracker-written rows take is never run against PostgreSQL.
   - Suggested fix: filter by a fixed comment time. Options:
     (a) the first `issue_assist_event` of type `COMMENTED` for the row (`min(occurred_at)`; append-only, never
     shifted), falling back to `commented_at` for rows that have no event;
     (b) at least swap the order to `coalesce(commented_at, countdown_from)`. This is only enough if the tracker sets
     `commented_at` for every Automatic comment. Today only the MSG80 path (`markCommented`) sets it, so (a) is the
     safe fix.
     Add an IT that seeds a row whose `countdown_from` is shifted into the next period, with its COMMENTED event in
     this period. Assert that the row counts in the comment's period only.

2. **[minor, non-blocking] AC-006.3: the four numerators may not add up if a `NO_SUGGESTION` row has a comment time.**
   `DashboardRepository.java:265-275`: the CTE does not exclude `outcome = 'NO_SUGGESTION'`. Such a row would count
   in `total` but in none of the four buckets. The tracker should not post an Automatic comment for NO_SUGGESTION,
   so this is a guard only. Suggested: add `and outcome is distinct from 'NO_SUGGESTION'` to the CTE.

3. **[minor, non-blocking] Real-DB coverage of `findResolvedIssues`' join.** `DashboardReadModelIT:189,202` checks
   only `projectId`. The left join to `suggestion_result` (`outcome`, `best_ticket_id`, which AC-006.7 and AC-006.20
   need) is covered only by mocks. Suggested: one IT that seeds a CLOSED_NO_RESPONSE row and a row with a
   `best_ticket_id`, then asserts both fields.

### Assumptions made

- A1. AC-006.2's "comment time" means the time the Automatic comment was posted. It does not mean the start of the
  countdown, which the tracker may shift. Issue 1 rests on this reading. If the PO meant the countdown start, the
  spec must say so and Issue 1 falls away.
- A2. **Open judgment call (integration / PO or tracker owner).** AC-006.4 reads the Reporter's answer from
  `suggestion_result.reporter_answer`. Nothing in `backend/` or `jira-app/` writes that column
  (`SuggestionResult` javadoc: "`reporter_answer` is not mapped yet"). The tracker's timeline has an `ANSWERED`
  event type, but no code records it yet. So in production the accuracy is 0 ÷ 0 until a module writes the answer.
  The spec names "the Reporter's answer" in the tracker's suggestion result (TR8) as the source, so I did not fail
  this task for it. Someone must decide which field is the source of truth: `reporter_answer` or the `ANSWERED`
  event. That decision may need a tracker change.
- A3. With an Admin and `projectId` but no `departmentId`, deflection and open topics are counted for the whole
  Workspace. I took "`projectId` SHALL not apply" (AC-006.13, AC-006.15) to mean this.
- A4. Correctness evidence is code reading, the trace and PR #517 CI (run 48960339891). Tests were not run locally,
  as the dispatcher instructed.

## Test Report

See `task-12-issue-assist-figures-test-report.md`. PR #517 CI run 48960339891: `backend-tests` (unit, it-other-a,
it-other-b, it-keycloak-a, it-keycloak-b), `frontend-checks`, `frontend-tests` 1–4/4, `gitleaks` and `pr-title` all
passed; `infra` skipped. Trace STORY-006: 21/21. No local run, by instruction.
