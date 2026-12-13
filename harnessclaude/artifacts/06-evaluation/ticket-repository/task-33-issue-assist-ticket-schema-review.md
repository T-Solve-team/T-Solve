---
module: ticket-repository
feature: issue-assist-ticket-schema
task: 33
verdict: pass
attempt: 2
date: 2026-12-08
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-repository — Task 33: Schema and state machine for scope, versions and Needs update

Code: squash commit `6174ef76` (PR #449, `6174ef76^..6174ef76`), reviewed as it is on `main` at `dbcbe841`. Judged
against the current approved spec (`03-modules/ticket-repository/spec.md`, including the 2026-12-08 change).
Stories: STORY-005, STORY-010, STORY-011, STORY-013 (this task's part: AC-005.1, AC-010.6, AC-011.1, AC-012.8 event,
AC-013.1, AC-013.2).

## Previous attempts
- **Attempt 1 (fail):** Issue 1 BLOCKING — the Ticket List backend whitelist (`TicketListServiceImpl` `SOURCES` /
  `STATUSES`) did not accept UPDATE, DRAFT, NEEDS_UPDATE, while the Source / Status dropdowns offered them (400 on the
  real API). Non-blocking: 2 Needs update Ticket Detail readable only by writer / PM; 3 dashboard coverage will count
  Drafts and superseded versions; 4 scope labels duplicated in `ReviewTicketContent.tsx`; 5 spec D52 names the column
  `scope`, code `solution_scope`.
- An "Attempt 2" note appended to the attempt-1 file inside PR #449 (re-review of `dd7cb1a5`) said pass. This file
  replaces it as the formal attempt 2, re-checked on `main`.

## Summary
Attempt-1 Issue 1 is fixed on `main`: `TicketListServiceImpl.java:24-27` accepts UPDATE and NEEDS_UPDATE and still
refuses DRAFT (D44), and `TicketListFilters.tsx:30-36` drops DRAFT from the Status dropdown, so every offered option is
accepted by the API. The state machine equals AC-005.1 exactly, changeset 071 meets AC-010.6, AC-011.1 and AC-013.1,
the "taken" check counts every version and the status reader takes the highest version (AC-013.2, T6). Every criterion
of the task has a named test, and CI is green on the code now on `main`. Remaining findings do not block.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `TicketStatus.java:20-30` ALLOWED map = AC-005.1 (Draft→Pending review only; Published→Unpublished/Needs update; Needs update→Published/Unpublished; Unpublished→Published/Needs update; Rejected final). `TicketTransitions.java:27-42` rejects a mixed batch with MSG06 before changing any (AC-005.3) and publishes one `TicketsNeedUpdateEvent` with all ids (AC-012.8). `071-ticket-issue-assist.sql`: `solution_scope` NOT NULL DEFAULT 'DEPARTMENT' + CHECK (AC-011.1); `version` DEFAULT 1, `replaces_ticket_id`, `uq_ticket_ticket_id_version` (AC-013.1); `ck_ticket_decision` adds NEEDS_UPDATE, STILL_RIGHT (AC-010.6). `TicketRepository.findExistingTicketIds` (any version) and `findStatusByTicketId` (max version) (AC-013.2, T6) |
| Completeness | pass | All Task 33 files present (changeset number 071 instead of the planned 060 — next free at merge). Ticket List whitelist fixed (attempt-1 Issue 1) with `TicketListServiceImplTest.acceptsTheNeedsUpdateStatusAndTheUpdateSource…` and a DRAFT row in `invalidQueries` |
| Correctness | pass | Not re-run locally (no mvn/java/node here). CI green: PR #449 (full backend unit + 4 IT shards, frontend checks + 4 test shards), PR #458 (backend, same backend code as `main`), PR #457 (frontend, same frontend code as `main`). No CRITICAL finding |
| Integration | pass | `insertSolutionFormTicket` keeps "one Ticket per issue key" with `not exists` + `on conflict (source_ticket_id, version)`; Solution Form resubmit / rejection readers filter by source; review queue, expired list and feedback readers include UPDATE (later PRs). Downstream modules (ticket-review, notification, chatbot) built on these enums are merged and green |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-005.1 | PASS | `TicketStatus.java:20-30`; `TicketStatusAssistTest` (draft…, needsUpdateTransitions…), `TicketStatusTest` |
| 2 | AC-010.6 | PASS | 071 `ck_ticket_decision`; `TicketIssueAssistMigrationIT.acceptsNewDecisionValues…_AC_010_6` |
| 3 | AC-011.1 | PASS | 071 `solution_scope`; `TicketIssueAssistMigrationIT.existingRowsDefaultToDepartmentScope…` |
| 4 | AC-012.8 (event part) | PASS | `TicketTransitions.java:39-40`; `TicketStatusAssistTest.movingToNeedsUpdatePublishesOneEvent…`, `mixedBatch…` |
| 5 | AC-013.1 | PASS | 071; `TicketIssueAssistMigrationIT` (multiple versions, open-version index, Draft CHECK, rollback) |
| 6 | AC-013.2 | PASS | `TicketRepository.java` `findExistingTicketIds`, `findStatusByTicketId`; `TicketIdTakenIT` (3 tests) |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-005 STORY-010 STORY-011 STORY-013`:
`35/35 acceptance criteria have a test`. Task 33's criteria: AC-005.1 (TicketStatusAssistTest, TicketStatusTest,
SolutionDraftServiceImplTest), AC-010.6 (TicketDecisionMigrationIT, TicketIssueAssistMigrationIT), AC-011.1 and
AC-013.1 (TicketIssueAssistMigrationIT), AC-013.2 (TicketIdTakenIT). The trace also reports ids in tests that are not in
this spec (AC-005.7/9/11/12, AC-015.x, AC-016.1, AC-017.x) — they belong to other modules' specs or later tasks; no
uncovered criterion.

## Issues
No blocking issue.

Non-blocking:
1. `frontend/src/features/tickets/pages/TicketListPage.tsx:31` — `oneOf(TicketStatus, …)` accepts `status=DRAFT` from
   a hand-edited link, which the backend answers with 400 (the dropdown no longer offers it). Fix: exclude DRAFT in the
   page's parse too, as BUG-061 did for other link values, so the link falls back to "All statuses".
2. `frontend/src/features/tickets/pages/TicketListPage.test.tsx:263-280` — the "offers … statuses" test does not
   assert that "Needs update" is offered or that "Draft" is absent, so the attempt-1 fix has no frontend regression
   test. Fix: add both assertions (and "Update" in Source).
3. `backend/src/main/java/vn/tsolve/analytics/service/impl/DashboardServiceImpl.java:106-120` (attempt-1 Issue 3,
   unchanged) — coverage "all tickets" counts Drafts and superseded versions. Settle in dashboard-audit.
4. `frontend/src/features/review/components/ReviewTicketContent.tsx:10-14` repeats the labels of
   `frontend/src/features/tickets/components/SolutionScopeTag.tsx:4-8` (attempt-1 Issue 4, unchanged).
5. Spec D52 (`spec.md:105`) still names the column `scope`; the code uses `solution_scope` (attempt-1 Issue 5). Align
   the spec text.
6. `backend/src/main/java/vn/tsolve/common/audit/AuditAction.java:18` and 071 use `SOLUTION_UPDATE`; current AC-013.17
   names `SOLUTION_VERSION_CHANGE`. Planned as Task 39 (changeset U6), so not a Task 33 defect.

Attempt-1 Issue 2 is resolved: `TicketReviewReadServiceImpl.java:387-391` treats NEEDS_UPDATE as Published for read.

## Assumptions made
- The audit-action rename (AC-013.17 → `SOLUTION_VERSION_CHANGE`) is judged as Task 39's scope, not Task 33's, because
  the 2026-12-08 spec change planned it there. The user may want it flagged against Task 33 instead.
- Test evidence is GitHub CI, not a local run (no mvn/java/node on this machine), as the dispatcher directed; the user has not
  confirmed that CI evidence is enough. Coverage numbers were not collected; the spec sets no coverage threshold.

## Test Report
See `task-33-issue-assist-ticket-schema-test-report.md`. Suites not re-run locally; CI evidence: PR #449 run
48075545672 all backend and frontend jobs pass; PR #458 run 48132171286 backend unit + 4 IT shards pass; PR #457 run
48126099588 frontend checks + 4 test shards pass; no backend/frontend change on `main` after PR #458
(`git diff --stat 76cb9ee6 HEAD -- backend frontend` empty).
