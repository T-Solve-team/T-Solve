---
module: ticket-review
feature: review-needs-update-api
task: 28
verdict: fail
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: ticket-review — Task 28: review-needs-update-api

## Summary
Independent review of AC-018.1 to AC-018.7 at `main` `f6fcd12c` (PR #454, KAN-548). The backend adds `GET /api/v1/needs-update-tickets` and `/{ticketId}/assignees`, `POST /api/v1/reviews/assign-update` and `/still-right`, the Review History mapping of NEEDS_UPDATE and STILL_RIGHT (actor "T-Solve" without a user), and changeset 072. Six of the seven criteria are implemented and tested. **AC-018.2 is not met as written:** the audit entry for an assignment is stored with action `ASSIGN_UPDATE`, while the spec (AC-018.2, dashboard-audit AC-002.17) names it `UPDATE_ASSIGNED`. The IT asserts the wrong name, so it passes. Targeted tests: 46 integration tests (25 + 21), 0 failures. One High finding (logged as BUG-461), one Medium and two Low. **Verdict: fail (attempt 1).** The earlier combined review (`task-27-28-needs-update-backend-review.md`) passed this task; it did not compare the action name with the spec text, which was fixed to `UPDATE_ASSIGNED` on 8 December after the plan used `ASSIGN_UPDATE`. The fix is small and is listed in Issues.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | AC-018.1: the list uses the signed-in Workspace, the managed Projects and the Department filter, and returns every field of the criterion (`TicketReviewReadServiceImpl.java:241-268,288-318`), oldest entry first by default. AC-018.2: the assignee is stored and replaced (`TicketDecisionServiceImpl.java:207-233`), **but the audit action is `ASSIGN_UPDATE`** (`:232`, `AuditAction.java:19`). AC-018.3: the order is 404, 403, 409, then 400 for an assignee outside D-R6 (`:207-228`). AC-018.4: one transaction, `transitions.move(PUBLISHED)` and one STILL_RIGHT decision per Ticket with the caller and the stripped reason (`:237-262`). AC-018.5: any Ticket not in Needs update, or with an open new version, gives 409 for the whole batch before any change. AC-018.6: History maps both decisions and the filter accepts them (`TicketDecisionRepository.java:22`). AC-018.7: `@PreAuthorize` on the controllers and `validateScope` against the managed Projects. |
| Completeness | fail | AC-018.2 lacks the named audit action. The OpenAPI text (`frontend/openapi/tsolve-api.yaml:1978`) repeats `ASSIGN_UPDATE`, and changesets 072, 077 and 079 keep `ASSIGN_UPDATE` in `ck_audit_log_entry_action`. Everything else in the task's file list is present; the OpenAPI is first and the generated client has no diff. |
| Correctness | pass (tests), fail (one test asserts the wrong value) | 46/46 pass; `NeedsUpdateApiIT.java:445,460,510` assert `AuditAction.ASSIGN_UPDATE`, so the suite cannot see the mismatch. |
| Integration | pass | `TicketOpenAccess.mayOpen` decides who can be assigned (D-R6); `UpdateAssignedEvent` is published for notification N2. Review History reads the new decisions without changing the older rows. The audit action also matters to dashboard-audit AC-002.17, which lists `UPDATE_ASSIGNED` with the label "Update assigned"; the audit screen cannot filter on a name it does not know. |

### Stage 1 — Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-018.1 | PASS | `NeedsUpdateApiIT.listsManagedNeedsUpdateTicketsWithSignalsAssigneeOpenVersionAndFilters_AC_018_1`, `supportsEveryListSortAndPaging_AC_018_1` (8 cases), `refusesInvalidListSortAndPagingWithMsg06_AC_018_1` (6 cases) |
| 2 | AC-018.2 | **MISSING** (action name) | `listsEligibleAssigneesAssignsReplacesAuditsAndExposesOnDetail_AC_018_2` checks the audit call with `ASSIGN_UPDATE`; spec: `UPDATE_ASSIGNED` |
| 3 | AC-018.3 | PASS | `refusesEveryDisallowedAssigneeAndChecksOrder_AC_018_3_E16`, `serialisesAssignRacingStillRight_AC_018_3_E17`, `refusesAnAssigneeWhoMayNotOpenAProjectScopeTicket_AC_018_3_BUG_436`, `assignsACompanyScopeTicketToAResolverOfAnotherDepartment_AC_018_2_BUG_436` |
| 4 | AC-018.4 | PASS | `confirmsStillRightAtomicallyStoresDecisionsPublishesAndValidatesReason_AC_018_4_E19` |
| 5 | AC-018.5 | PASS | `refusesStillRightWhenAnyTicketNotNeedsUpdateOrHasOpenVersion_AC_018_5_E18` |
| 6 | AC-018.6 | PASS | `ReviewHistoryApiIT.returnsNeedsUpdateAndStillRightIncludingSystemActorAndImportedTicket_AC_018_6_E20` |
| 7 | AC-018.7 | PASS | `enforcesWorkspaceAndManagedProjectScopeOnStillRightAndList_AC_018_7_E15`, `deniesAnonymousCallersOnAllEndpoints_AC_018_7_E15`, `deniesNonProjectManagerCallersOnAllEndpoints_AC_018_7_E15` |

## Traceability
```
  ✓ AC-018.1  frontend/src/features/review/pages/NeedsUpdateTab.test.tsx, backend/src/test/java/vn/tsolve/review/NeedsUpdateApiIT.java
  ✓ AC-018.2  backend/src/test/java/vn/tsolve/review/NeedsUpdateApiIT.java
  ✓ AC-018.3  backend/src/test/java/vn/tsolve/review/NeedsUpdateApiIT.java
  ✓ AC-018.4  backend/src/test/java/vn/tsolve/review/NeedsUpdateApiIT.java
  ✓ AC-018.5  backend/src/test/java/vn/tsolve/review/NeedsUpdateApiIT.java
  ✓ AC-018.6  backend/src/test/java/vn/tsolve/review/ReviewHistoryApiIT.java
  ✓ AC-018.7  backend/src/test/java/vn/tsolve/review/NeedsUpdateApiIT.java
  ✓ AC-018.8  frontend/src/features/review/pages/NeedsUpdateTab.test.tsx
  ✓ AC-018.9  frontend/src/features/review/pages/NeedsUpdateTab.test.tsx, frontend/src/features/review/components/AssignUpdateModal.test.tsx
  ✓ AC-018.10  frontend/src/features/review/pages/NeedsUpdateTab.test.tsx, frontend/src/features/review/components/AssignUpdateModal.test.tsx
trace ticket-review (STORY-018): 10/10 acceptance criteria have a test
```
This task covers AC-018.1 to AC-018.7 (AC-018.8 to AC-018.10 are Task 29). A test that names AC-018.2 exists but checks the value the spec does not name, so the criterion counts as MISSING.

## Issues

1. **HIGH (AC-018.2, logged as BUG-461): the audit action is `ASSIGN_UPDATE`, the spec says `UPDATE_ASSIGNED`.** `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketDecisionServiceImpl.java:232`, `backend/src/main/java/vn/tsolve/common/audit/AuditAction.java:19`, `backend/src/main/resources/db/changelog/changes/072-review-audit-assign-update.sql:9` (kept in 077 and 079), `frontend/openapi/tsolve-api.yaml:1978`, `NeedsUpdateApiIT.java:445,460,510`.
   - Expected: one audit entry with action `UPDATE_ASSIGNED`, target type `TICKET`, the caller and the assignee (AC-018.2; dashboard-audit AC-002.17, label "Update assigned").
   - Actual: action `ASSIGN_UPDATE`.
   - Fix (test first): change the IT to `UPDATE_ASSIGNED`; rename the enum value; add a changeset that replaces `ck_audit_log_entry_action` with `UPDATE_ASSIGNED` and updates the existing `ASSIGN_UPDATE` rows; change the OpenAPI text; regenerate. If the team prefers the old name, the two specs change first (user decision), and then this finding closes.
2. **MEDIUM (performance): the list reads every Needs update Ticket of the managed Projects, asks triage for the wrong-mark count of each one, and only then sorts and pages in memory.** `TicketReviewReadServiceImpl.java:259-266` (`findNeedsUpdateTickets`, `.map(needsUpdateItem…)`, `.sorted`, `.skip`, `.limit`) and `:302` (`wrongMarkCount.applyAsInt` per row). A Project Manager with several hundred Tickets in Needs update triggers several hundred triage queries per page view. Fix: sort and page on the stored columns (or on the cheap fields first), then call `wrongMarkCount` for the 20 rows of the page only. The Expired list uses the same in-memory pattern, so this is consistent with the module but worse here because of the per-row call.
3. **LOW (N+1, known): the assignee picker checks `mayOpen` once per eligible account** (`TicketReviewReadServiceImpl.java:271-286`, with its own `ponytail:` note) and `assignUpdate` runs `isActiveResolverOrManager` plus `mayOpen` for one account (`TicketDecisionServiceImpl.java:221-223`). Fine for the expected account counts; the code comment already names the fix.
4. **LOW (consistency): `stillRight` checks the reason length before it strips it** (`TicketDecisionServiceImpl.java:240-243`). A 1,000 character reason with trailing spaces is accepted and a 1,001 character one with trailing spaces is refused, even though the stored text would be shorter. AC-018.4 says "nonblank reason of at most 1,000 characters", so the check is acceptable; use `strip()` first if the team wants the stored length to decide.

Assumptions made (no user available):
- I treated the spec text as the contract (AC-018.2 and dashboard-audit AC-002.17 agree), not the plan text (`ASSIGN_UPDATE`), which is older. A spec change would be the other way to close the finding.
- Security: all five endpoints require the Project Manager role and the managed-Project check; the assignee list exposes e-mail addresses only of accounts in the caller's Workspace who may open the Ticket; the reason is stored as text and rendered as text in the web app (Task 29, E19).

## Test Report
See `task-28-review-needs-update-api-test-report.md`. Summary: `NeedsUpdateApiIT` 25/25 and `ReviewHistoryApiIT` 21/21 pass; spotless passes. The passing AC-018.2 test asserts the name the spec does not use.
