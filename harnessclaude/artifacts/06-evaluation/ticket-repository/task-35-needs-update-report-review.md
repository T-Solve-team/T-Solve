---
module: ticket-repository
feature: needs-update-report
task: 35
verdict: fail
attempt: 3
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-repository — Task 35: Report outdated or wrong, and Needs update on Ticket Detail

## Summary
Attempts 1–2 were the combined review of Tasks 35–36 on PR #451
(`task-35-36-needs-update-pr451-review.md`, attempt 2 pass, head f14b4b76). This attempt 3 reviews the code as it is on
`main` (HEAD dbcbe841; squash fca2755b, later ticket-review #454/#455/#457 and notification #458). It judges the code
against the current approved spec. Commit 9a4c0194 changed that spec after the PR #451 review: AC-008.1 is now
scope-aware, and AC-012.1, AC-012.3 and AC-012.5 depend on it.

Verdict: **fail**. The report endpoint has its own copy of the Ticket Detail access rule, which checks the Department
only. Under the current AC-008.1 (DEPARTMENT, COMPANY or PROJECT scope) it refuses people who may open a COMPANY Ticket
and accepts people who may not open a PROJECT Ticket. Planned Task 39 changes only `TicketReviewReadServiceImpl.detail`
and `visibleVersions`, so it would not fix this. Everything else in the task meets the spec. This is attempt 3, so the
feature goes to `blocked` and needs a human decision (see "Assumptions made").

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | AC-012.1 / AC-012.3 (403 part): access is `canAccessDepartment` only (Issue 1). AC-012.2, AC-012.3 (400/404/409), AC-012.4, AC-012.6, AC-012.7, AC-012.8 and AC-009.1 are met. |
| Completeness | fail | `TicketReportApiIT` has no Solution-scope case (no COMPANY or PROJECT Ticket), so the AC-012.1 and AC-012.3 tests do not check the current criterion. |
| Correctness | pass | CI is green on main for the backend (76cb9ee6) and the frontend (f7cc16cc) and on PR #451. The suites were not re-run locally (see the test report). |
| Integration | pass (with notes) | ticket-review's signals call `moveToNeedsUpdate` (PUBLISHED only, system decision). Still right is implemented again in `TicketDecisionServiceImpl.stillRight`, through `TicketTransitions` with one STILL_RIGHT decision per Ticket, which meets AC-012.4. Notification #458 listens to `TicketsNeedUpdateEvent` after commit. Notes 3–5. |

### Stage 1 — spec compliance

| AC | Status | Evidence |
|----|--------|----------|
| AC-012.1 | MISSING (scope) | `TicketReportServiceImpl.java:70-81`: one transaction for the report, the move and the NEEDS_UPDATE decision, and 201 from the controller. The "may open (AC-008.1)" check is Department-only. |
| AC-012.2 | PASS | `:144-155` strips the reason and counts code points; `acceptsStrippedAndCodePointReasonsUpToLimit_AC_012_2`. |
| AC-012.3 | MISSING (scope) for 403; PASS for 404 and 409 | Order is 404 → access → 409 (`:63-84`). The 403 condition uses the old rule. |
| AC-012.4 | PASS | `moveToNeedsUpdate` / `stillRight` go through `TicketTransitions.move` with one decision per Ticket; `TicketReportServiceTest`. |
| AC-012.5 | PASS for reports; scope deferred to Task 39 | `TicketReviewReadServiceImpl.java:386-399` returns `reports` (name, time, reason). Department-only access is part of Task 39's planned change. |
| AC-012.6 | PASS | `NeedsUpdateWarning.tsx` shows the literal heading and the reports; `NeedsUpdateWarning.test.tsx`. |
| AC-012.7 | PASS | `ReportOutdatedButton.tsx`: shown only for PUBLISHED; on error it shows `showMessage(error.code)` and the detail query is invalidated in `onSettled`. |
| AC-012.8 | PASS | `TicketTransitions.java:37-39`, one event per move; `TicketStatusAssistTest`. |
| AC-009.1 | PASS | `TicketDecisionServiceImpl.java:274-277` accepts NEEDS_UPDATE; `unpublishAcceptsNeedsUpdateTicket_AC_009_1`. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-009 STORY-012 STORY-013`:
`35/35 acceptance criteria have a test`. Rows for this task: AC-009.1 (TicketPublicationTest, TicketPublicationIT,
TicketReportApiIT), AC-012.1–012.3 and AC-012.5 (TicketReportApiIT), AC-012.4 (TicketReportServiceTest), AC-012.6
(NeedsUpdateWarning.test.tsx), AC-012.7 (ReportOutdatedButton.test.tsx), AC-012.8 (TicketStatusAssistTest).
The trace has a test name for every criterion, but the tests named AC-012.1 and AC-012.3 check the pre-9a4c0194 rule only.

## Issues

### Blocking
1. **[CRITICAL] `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketReportServiceImpl.java:70-81`**: the report's
   access check is a private copy of the old Ticket Detail rule. It allows a Published or Needs update Ticket to anyone
   with `scopeAccess.canAccessDepartment(account, ticket's Department)`. The current AC-012.1 / AC-012.3 say "may open
   (AC-008.1)", which now depends on the Solution scope:
   - COMPANY Ticket (set by ticket-review's approval, #455): a Resolver of another Department may open it but gets 403
     on report. AC-012.1 is not met.
   - PROJECT Ticket (Jira issue with a security level): a Resolver of the Department who is not in the Project may not
     open it, but can report it. That moves it to Needs update with their reason, and the reason is then shown and sent
     to its PMs. This is an authorization defect on a confidential Ticket, and AC-012.3 is not met.

   The design (`04-plans/ticket-repository/design.md:639-641`) says the report checks access "with the same rule as
   `reads.detail`". The inline copy breaks that. Task 39 (`iteration-1/tasks.md:694-707`, U1) moves only detail and
   `visibleVersions` to `TicketOpenAccess.mayOpen`, so the report would still use the old rule.

   Fix: call the shared rule (`TicketOpenAccess.mayOpen(accountId, ticket)` once Task 39 adds it, or `reads.detail`'s
   rule now) instead of `:70-81`, keeping the access check before the status check. Add `TicketReportServiceImpl` to
   Task 39's file list, or fix it in this task. Add ITs to `TicketReportApiIT`: COMPANY Ticket reported by another
   Department's Resolver → 201; PROJECT Ticket reported by a Department Resolver outside the Project → 403 MSG08 with no
   change.

### Non-blocking
2. `backend/src/main/java/vn/tsolve/ticket/repository/TicketReportRepository.java:22`: when there is no full name, the
   reporter label falls back to the email and then to the raw account id. Everyone who can open the Ticket sees it
   (carried from attempt 1).
3. `TicketReportServiceImpl.java:120-142`: `confirmStillRight` has no caller. ticket-review implements the same step in
   `TicketDecisionServiceImpl.java:241-264`, which also counts the reason in UTF-16 units (`:244`). There are two
   copies of one AC-012.4 step; delete one.
4. `backend/src/main/java/vn/tsolve/ticket/service/impl/NeedsUpdateNoticesImpl.java:34-36`: when a Ticket returns to
   Needs update after an abandon or a Rejected version, no new NEEDS_UPDATE decision is stored. The notification (#458)
   then repeats the newest old report reason. Check this against the notification spec.
5. Test gap (carried): AC-012.8 is not asserted on the report path itself. It is covered only through `TicketTransitions`.
6. `ReportOutdatedButton.tsx` and `NeedsUpdateWarning.tsx` render nothing while loading or on error. This is
   acceptable because `ReviewTicketDetail` shows those states (carried).

## Assumptions made
- A1: The current spec (after 9a4c0194) is the contract. Parts of the AC-008.1 rewording that the plan already assigns
  to pending Task 39 (Ticket Detail access, which covers the scope part of AC-012.5) count as Task 39's scope and are not
  a failure here. The report's access check is not in Task 39, so it counts against Task 35.
- A2 (open judgment call for the user): the user may decide to fold Issue 1 into Task 39 by adding
  `TicketReportServiceImpl` and the report ITs to its file list, and then set this feature to `passing`. Until then the
  verdict is fail, and attempt 3 means `blocked`.
- A3: CI on main and on the PRs is accepted as the test evidence, because this machine has no mvn, java, node or npm.

## Test Report
See `task-35-needs-update-report-test-report.md`. The suites were not re-run locally. GitHub CI is green: PR #451 (all
backend and frontend jobs), main 76cb9ee6 (unit plus 4 IT shards; this is the current backend code) and main f7cc16cc
(frontend checks and 4 test shards; the frontend has not changed since).

## User decision (2026-12-09)
Not blocked: the feature goes to `fixing`. The report endpoint's access check (`TicketReportServiceImpl.java:70-81`) moves to `TicketOpenAccess.mayOpen` as part of an extended Task 39, with COMPANY (201) and PROJECT-outsider (403) cases in `TicketReportApiIT`. Task 35 is re-evaluated after that lands.
