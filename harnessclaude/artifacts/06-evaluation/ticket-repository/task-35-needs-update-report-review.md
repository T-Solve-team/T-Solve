---
module: ticket-repository
feature: needs-update-report
task: 35
verdict: pass
attempt: 4
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-repository — Task 35: Report outdated or wrong, and Needs update on Ticket Detail

## Summary
This is a re-evaluation after the fix. Range reviewed: `2ce98c56..1677a865` on branch
`feat/KAN-514-ticket-repository-scope-aware-ticket-detail`. The code fix is in 1166d77b and the test fixes are in
2f8093d5 and 1677a865.

**Previous attempt (attempt 3, 2026-12-09, fail):** CRITICAL. `TicketReportServiceImpl.java:70-81` had its own
Department-only copy of the Ticket Detail rule. A COMPANY Ticket gave 403 to a Resolver of another Department, and a
Resolver of the Department who was outside the Project could report a PROJECT Ticket. The user decided not to block the
feature and to fix it in an extended Task 39.

**Resolution:** fixed. `report` now calls the shared rule `TicketOpenAccess.mayOpen` (`TicketReportServiceImpl.java:70`).
The check still runs after the 404 lookup and before the status check (409). The controller no longer passes the
manager flag. `TicketOpenAccessImpl.mayOpen` applies AC-008.1 by scope: DEPARTMENT uses `canAccessDepartment`, COMPANY
uses an ACTIVE Ticket Resolver or Project Manager, and PROJECT uses `ProjectRoles`. It applies AC-008.2 to other
statuses and AC-008.3 when the placement is missing or inactive. Ticket Detail uses the same rule, which covers the scope
part of AC-012.5. New tests: `TicketReportApiIT` COMPANY → 201 and PROJECT outsider → 403 MSG08 with no change (the
default caller is a Resolver of the same Department, a member of another Project only), and `TicketReportServiceTest`
for the access-before-status order. Bug-log row BUG-434 is Fixed and names these tests.

Every Task 35 criterion was re-checked. Verdict: **pass**.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-012.1 and AC-012.3 use the AC-008.1 rule (Issue 1 of attempt 3 is closed). AC-012.2, AC-012.4, AC-012.6–012.8 and AC-009.1 have not changed since attempt 3 and are still met. AC-012.5: the Needs update detail uses `mayOpen` and returns the reports. |
| Completeness | pass | `TicketReportApiIT` now has Solution-scope cases. 25/25 STORY-012/013 criteria have a test. |
| Correctness | pass | CI run 48405875352 (head 1677a865) is green on all jobs: backend unit 4060 tests, 4 IT shards (TicketReportApiIT 10, ScopeTicketDetailIT 6) and the frontend checks with 4 shards. Local runs pass: backend unit 79 tests, spotless, and frontend 36 tests, typecheck and lint. |
| Integration | pass | `TicketReportService.report` lost its `manager` parameter. Its only caller is `TicketReportController`. ticket-review signals still use `moveToNeedsUpdate`, which has not changed. |

### Stage 1 — spec compliance

| AC | Status | Evidence |
|----|--------|----------|
| AC-012.1 | PASS | `TicketReportServiceImpl.java:63-82`: one transaction and `mayOpen`. `reportsACompanyScopeTicketFromAnotherDepartment_AC_012_1_AC_008_1_BUG_434` |
| AC-012.2 | PASS | Not changed: `validatedReason` strips the reason and counts code points |
| AC-012.3 | PASS | Order is 404 → `mayOpen` (403) → status (409). `refusesAProjectScopeTicketToADepartmentResolverOutsideTheProject_AC_012_3_AC_008_1_BUG_434` and `reportUsesTheTicketOpenRuleBeforeTheStatus_AC_012_1_AC_012_3_BUG_434` |
| AC-012.4 | PASS | Not changed (`TicketTransitions.move`, one decision per Ticket) |
| AC-012.5 | PASS | `TicketReviewReadServiceImpl.java:391` uses `mayOpen`, so NEEDS_UPDATE follows the Published rule. Reports at `:397-399` |
| AC-012.6 / 012.7 | PASS | Frontend not changed. `NeedsUpdateWarning.test.tsx` and `ReportOutdatedButton.test.tsx` pass locally |
| AC-012.8 | PASS | Not changed (`TicketTransitions`) |
| AC-009.1 | PASS | Not changed |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-012 STORY-013` reports `25/25 acceptance criteria have a test`.
```
✓ AC-012.1  TicketReportServiceTest.java, TicketReportApiIT.java
✓ AC-012.2  TicketReportApiIT.java
✓ AC-012.3  TicketReportServiceTest.java, TicketReportApiIT.java
✓ AC-012.4  TicketReportServiceTest.java
✓ AC-012.5  TicketReportApiIT.java
✓ AC-012.6  NeedsUpdateWarning.test.tsx
✓ AC-012.7  ReportOutdatedButton.test.tsx
✓ AC-012.8  TicketStatusAssistTest.java
```
AC-009.1 was traced in attempt 3 (TicketPublicationTest, TicketPublicationIT, TicketReportApiIT) and has not changed.

## Issues
Blocking: none.

Non-blocking:
1. `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketReportServiceImpl.java:113`: `confirmStillRight` still has
   no caller in `src/main`. ticket-review has its own copy in `TicketDecisionServiceImpl`. Delete one of them (carried
   from attempt 3, Issue 3).
2. `backend/src/main/java/vn/tsolve/ticket/repository/TicketRepository.java:468`: `holdsTicketRole` delegates to
   `isEligibleUpdateAssigneeAccount`. The behaviour is right (ACTIVE account with TR or PM), but the COMPANY access rule
   now depends on a query named for D47. A later change to assignee eligibility would silently change who may open
   COMPANY Tickets. Give it its own query or a shared base name.
3. These are carried from attempt 3: the reporter label falls back to the email or id
   (`TicketReportRepository.java:22`); the abandon or Rejected return to Needs update repeats an old reason in the
   notification (`NeedsUpdateNotices`); AC-012.8 is asserted only through `TicketTransitions`.

## Assumptions made
- A1: Attempt number. The brief called this attempt 2, after an attempt 1. The file on disk was attempt 3 (it continued
  the combined PR #451 review, attempts 1–2), and the user decided on 2026-12-09 not to block it. This file is therefore
  attempt 4. Open point for the user: confirm the numbering. The verdict is pass, so the 3-attempt limit does not apply.
- A2: The integration tests were not run locally because there is no Docker. GitHub CI run 48405875352, at the exact
  head 1677a865, is accepted as the IT evidence.
- A3: Same as attempt 3: Task 39 (scope-aware Ticket Detail) carries the AC-008.1 change. Task 35 is judged on the
  report path and on AC-012.5 using that rule.

## Test Report
See `task-35-needs-update-report-test-report.md`.

## User decision (2026-12-09)
Not blocked: the feature goes to `fixing`. The report endpoint's access check (`TicketReportServiceImpl.java:70-81`) moves to `TicketOpenAccess.mayOpen` as part of an extended Task 39, with COMPANY (201) and PROJECT-outsider (403) cases in `TicketReportApiIT`. Task 35 is re-evaluated after that lands.
