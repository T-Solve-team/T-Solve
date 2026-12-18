---
module: ticket-repository
feature: update-solution-backend
task: 36
verdict: pass
attempt: 3
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-repository — Task 36: Update Solution — start, save, submit, abandon, rejected version

## Summary
Attempts 1–2 were the combined review of Tasks 35–36 on PR #451
(`task-35-36-needs-update-pr451-review.md`; attempt 1 blocked on BUG-433, attempt 2 pass). This attempt 3 reviews the
code on `main` (HEAD dbcbe841) against the current approved spec, including the ticket-review integration that now
calls `onVersionRejected` (#455) and re-publish (#457).

Verdict: **pass**. Start, save, submit, abandon, rejection, Re-publish refusal, the locks and the race handling meet
AC-013.3–013.11 and AC-009.2/009.3. One exception: AC-013.17 was renamed on 2026-12-08 (action
`SOLUTION_VERSION_CHANGE`, key `step`, value `CREATE`), and the code still writes `SOLUTION_UPDATE` / `operation` /
`START`. The plan gives exactly this change to pending Task 39 (`iteration-1/tasks.md:694-707`), so it is recorded here
as an assumption, not a failure.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-013.3–013.11 and AC-009.2/009.3 verified in code (table below). AC-013.17 is met for the old name; the rename is Task 39. |
| Completeness | pass | Every criterion of the task has a test that checks it. AC-013.12–013.16 are Tasks 37–38. |
| Correctness | pass | CI is green on main 76cb9ee6 (backend unit plus 4 IT shards) and on PR #451. Not re-run locally. |
| Integration | pass | `TicketDecisionServiceImpl.decide` (ticket-review #455) calls `onVersionRejected` for REJECTED Tickets of source UPDATE inside its own `@Transactional` method, so the call joins the same transaction (AC-013.8). Re-publish refuses a Ticket with a Published or open newer version (`:282-288`). `stillRight` refuses a Ticket with an open version. |

### Stage 1 — spec compliance

| AC | Status | Evidence |
|----|--------|----------|
| AC-013.3 | PASS | `UpdateSolutionServiceImpl.java:66-97`; `Ticket.newVersion` copies the D48 fields (no Evidence, due date or assignee); the old Ticket goes to Unpublished with an UNPUBLISH decision by the caller. `startsADraftCopying…_AC_013_3`, assignee and PM tests. |
| AC-013.4 | PASS | 404 → D47 403 → 409 (status or open version) under `PESSIMISTIC_WRITE`. Only the `uq_ticket_open_version` violation maps to 409. `UpdateSolutionRaceIT` gives one 201 and one 409. |
| AC-013.5 | PASS | `:99-124`, `Ticket.editDraft` (no required-section check; a blank title keeps the old title). |
| AC-013.6 | PASS | `:126-154`: Root cause and Resolution steps required, 10,000 code points in all, Pending review; the due date uses the same formula as Solution Form (`TicketRepository.setReviewDueDate`); no event. |
| AC-013.7 | PASS | `:156-174`: writer or PM; hard delete; old Ticket Unpublished → Needs update. |
| AC-013.8 | PASS | `:176-193` plus `TicketDecisionServiceImpl.java:136-144`; BUG-433 version numbering `:82`; `startsVersionThreeAfterARejectedVersion_BUG_433_AC_013_8`. |
| AC-013.9 | PASS | Nothing moves on publish; Re-publish refuses (`findIdsWithNewerVersion`); `RepublishReplacedIT`. |
| AC-013.10 | PASS | Save and submit are writer only (`:196-206`); Draft detail is writer or PM (`TicketReviewReadServiceImpl.java:385-391`, a non-Published Ticket). |
| AC-013.11 | PASS | Not a Draft, or a Draft without `replacesTicketId` → 409. |
| AC-013.17 | PASS for the old name; rename deferred to Task 39 | `:232-239`: one entry per step, both ids, no text, but action `SOLUTION_UPDATE`, key `operation`, value `START`. |
| AC-009.2 / 009.3 | PASS | `TicketDecisionServiceImpl.java:282-288`; the whole request is refused. |

### Stage 2 — quality
Lock order: decide and abandon both lock the new version first, then the old Ticket. Start locks the old Ticket and
report locks one Ticket, so these paths cannot deadlock each other. Re-publish reads newer versions after locking the
old Ticket, so a concurrent reject or abandon cannot let it through. Security: every endpoint has a role check
(`@PreAuthorize`) plus a per-Ticket check in the service; parameters are bound; no secrets and no new dependencies in
the diff.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-009 STORY-012 STORY-013`:
`35/35 acceptance criteria have a test`. Rows for this task: AC-009.2 / 009.3 (RepublishReplacedIT, TicketPublicationIT,
TicketPublicationTest), AC-013.3, 013.5–013.7, 013.10, 013.11, 013.17 (UpdateSolutionApiIT), AC-013.4
(UpdateSolutionApiIT, UpdateSolutionRaceIT), AC-013.8 (UpdateSolutionServiceTest, UpdateSolutionApiIT), AC-013.9
(UpdateSolutionServiceTest, RepublishReplacedIT).

## Issues

### Blocking
None.

### Non-blocking
1. `backend/src/main/java/vn/tsolve/ticket/service/impl/UpdateSolutionServiceImpl.java:225-239`: the audit action,
   detail key and step value still use the pre-2026-12-08 names (`SOLUTION_UPDATE`, `operation`, `START`). The current
   AC-013.17 says `SOLUTION_VERSION_CHANGE`, `step`, `CREATE`, and the AC-013.17 tests
   (`UpdateSolutionApiIT.java:428,469`) assert the old names. Task 39 must change both, and add the CHECK constraint
   and the relabel changeset.
2. `UpdateSolutionServiceImpl.java:126-149`: the submit section check is written by hand. The design (line 650) says it
   runs the same `SolutionSections` check as manual entry, so the two can drift.
3. `UpdateSolutionServiceImpl.java:99-112`: save limits only the title and description. The sections have no limit until
   submit, so a Draft can store very large text.
4. `UpdateSolutionServiceImpl.java:170-172`: abandon moves the old Ticket back without a decision row. The spec does not
   require one, but because of it the Needs update notification repeats the old report reason (see the Task 35 review,
   note 4).

## Assumptions made
- A1 (open judgment call for the user): the AC-013.17 rename from Change 2026-12-08 belongs to pending Task 39
  (`scope-aware-ticket-detail`), which plans it with `UpdateSolutionAuditIT`. It is therefore not a Task 36 failure. If
  the user wants Task 36 to carry it, the verdict becomes fail, and attempt 3 means `blocked`.
- A2: CI on main and on the PRs is accepted as the test evidence, because this machine has no mvn, java, node or npm.

## Test Report
See `task-36-update-solution-backend-test-report.md`. The suites were not re-run locally. CI is green on PR #451 (all
jobs) and on main 76cb9ee6 (backend unit plus 4 IT shards; this is the current backend code).
