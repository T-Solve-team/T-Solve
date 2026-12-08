---
module: ticket-repository
feature: issue-assist-ticket-schema
task: 33
verdict: fail
attempt: 1
date: 2026-12-08
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-repository — Task 33: Schema and state machine for scope, versions and Needs update

PR T-Solve-team/T-Solve#449, range `origin/main...HEAD`. Tasks 33 and 34 are reviewed together; the Task 34 file points here.

## Summary
Changeset 071, the state machine (AC-005.1 matches exactly), `TicketsNeedUpdateEvent` and the T6 / AC-013.2 lookups are correct.
One regression blocks the merge: the new enum values reach the Ticket List screen, whose backend rejects them (Issue 1).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-005.1 table equals `TicketStatus.ALLOWED`; event only on to=NEEDS_UPDATE, with all ids; a mixed batch changes none (AC-005.3) |
| Completeness | pass | All Task 33 files present; changeset number 071 is free on main (last is 070); rollback block complete and tested |
| Correctness | fail | Backend not re-run (no mvn in this environment; tree clean, no commit after the developer's run of 1,200 ITs). Frontend subset: 263 tests pass (two files hit a 10 s hook timeout under load and passed on re-run). Issue 1 has no test |
| Integration | fail | Issue 1 blocks; Issues 2-5 do not |

### Changeset 071 checks
- Existing rows: every earlier status and source value is inside the new CHECK lists (the code only ever wrote those); VARCHAR(20) holds CHANGES_REQUESTED and NEEDS_UPDATE. `ck_ticket_required_sections` holds for old rows (the columns were NOT NULL).
- Partial unique index: `replaces_ticket_id` is NULL on all old rows, so it builds; the open set equals D49.
- `uq_ticket_ticket_id` (made in 003, column renamed in 008) is the name dropped; the new unique is (source_ticket_id, version). The one `on conflict (source_ticket_id)` in code was updated; `insertSolutionFormTicket` adds `not exists`, so any version still blocks a new Solution Form ticket.
- `ck_ticket_decision` and `ck_audit_log_entry_action` names match 038 and 034; the audit list keeps every earlier value.
- Rollback runs in reverse order. It fails only when Drafts, extra versions or new values exist, which is normal. `rollsBackAndReappliesCleanly` covers it. The run-always changeset re-creates the tenant-guard policy for `ticket_report`.
- Highest-version lookup `findStatusByTicketId` and the any-version `findExistingTicketIds` (CSV, Jira pull, Finish, manual) match T6 and AC-013.2. The Solution Form resubmit / rejection readers filter `source = SOLUTION_FORM`, which only version 1 has.

## Traceability
`sdd.ts trace ticket-repository STORY-005 STORY-011 STORY-013` shows a test for AC-005.1 (TicketStatusTest, TicketStatusAssistTest), AC-011.1..011.6, AC-012.8 (TicketStatusAssistTest), AC-013.1 (TicketIssueAssistMigrationIT) and AC-013.2 (TicketIdTakenIT). No Task 33/34 criterion is uncovered.

## Issues
1. BLOCKING — `backend/src/main/java/vn/tsolve/search/list/service/impl/TicketListServiceImpl.java:24-26` and `frontend/src/features/tickets/components/TicketListFilters.tsx:25-32`: the Source and Status dropdowns are built from the generated enums, so they now offer "Update", "Draft" and "Needs update"; the backend whitelists `SOURCES` and `STATUSES` lack them, so choosing one returns 400 (`InvalidListQueryException`) on the real API. The tickets mock (ticket-data.ts, rows 29-30) and its tests hide it. Fix: add UPDATE, DRAFT and NEEDS_UPDATE to the two sets (the list's visibility rules already limit non-Published tickets to the writer and Project Managers) and add an IT per value; or keep the dropdowns to the old values until the Solutions-screen task replaces them.
2. Non-blocking — `TicketReviewReadServiceImpl.java:242`: a NEEDS_UPDATE ticket is readable only by its writer and Project Managers, not by the Department readers who could read it as Published. AC-012.5 is Task 36; make sure it changes `canRead`.
3. Non-blocking — `DashboardServiceImpl.java:106-120`: coverage "all tickets" will count Drafts and superseded versions once they exist; settle it in the analytics spec before Tasks 37-38.
4. Non-blocking — `ReviewTicketContent.tsx:11-15` repeats the labels of `SolutionScopeTag.tsx:4-8`; keep one source (for example `shared/lib/labels.ts`).
5. Info — spec D52 names the column `scope`; code uses `solution_scope` because `scope` is already a Solution section. Correct; align the spec text.

## Test Report
See task-33-issue-assist-ticket-schema-test-report.md.

## Attempt 2

Verdict: pass (attempt 2). Re-review of commit dd7cb1a5.

- Issue 1 resolved: `TicketListServiceImpl` whitelists NEEDS_UPDATE and UPDATE and still rejects DRAFT (D44, commented). `TicketListFilters.tsx` filters DRAFT out of the Status dropdown, so every offered option is accepted by the API.
- Tests: `TicketListServiceImplTest` adds an accepting test (UPDATE + NEEDS_UPDATE) and a DRAFT case in `invalidQueries`; the diff matches.
- Verified by me: frontend `src/features/tickets`, 5 files, 71 tests pass. Backend not re-run (no mvn here); relying on the developer's 34-test result. The change is a two-set whitelist edit.
- Issues 2-5 remain non-blocking and unchanged.
