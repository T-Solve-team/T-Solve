---
module: ticket-repository
feature: needs-update-report + update-solution-backend
task: 35-36
verdict: pass
attempt: 2
date: 2026-12-08
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-repository — Tasks 35 and 36 (PR #451, KAN-545)

## Summary
Attempt 1 (head c750a31f) was BLOCK: after a version is Rejected, the replaced Ticket could not be updated again (Issue 1).
Attempt 2 (head f14b4b76) fixes it; see "Attempt 2" at the end. PR verdict: MERGE.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-012.1-012.3, 013.3-013.7, 013.10, 013.11, 013.17, 009.1, 009.2 verified in code. D50 retry after a Rejected version now works (attempt 2). |
| Completeness | pass | AC-013.12-013.16 belong to later tasks. `onVersionRejected` has no caller until ticket-review (planned). |
| Correctness | pass | Attempt 1: targeted backend (112) and frontend (242) tests green; attempt 2 adds ITs for BUG-433, the Draft guard and the reason length. |
| Integration | pass | operationIds are all new (`reportTicketOutdated`, `startSolutionUpdate`, `saveSolutionUpdateDraft`, `submitSolutionUpdateDraft`, `abandonSolutionUpdateDraft`); no existing id renamed; generated client follows the yaml. |

## Traceability
`sdd.ts trace ticket-repository STORY-012 STORY-013`: 20/25 covered. AC-013.12 to AC-013.16 have no test (later tasks, outside Tasks 35-36). AC-009.1 and AC-009.2 are covered (TicketReportApiIT, RepublishReplacedIT).

## Issues (attempt 1)

### Blocking
1. `UpdateSolutionServiceImpl.java:238` + `Ticket.newVersion` (`t.version = old.version + 1`) + `071-ticket-issue-assist.sql:29` (`UNIQUE (source_ticket_id, version)`).
   When a new version is Rejected, D50 / AC-013.8 return the old Ticket (v1) to Needs update, but the Rejected row (v2, same Ticket ID) stays.
   A second Update Solution computes v2 again, violates the unique constraint, and the `DataIntegrityViolationException` handler turns it into 409 MSG06.
   The Ticket then stays in Needs update for good: it can only be unpublished. (Abandon is fine: hard delete.)
   Fix: next version = `max(version)` over all Tickets with that Ticket ID, read under the old Ticket's lock; add an IT (start, reject, start again gives v3). Keep the 409 mapping only for the open-version index.

### Non-blocking
2. `TicketReportServiceImpl.java:149` — the 1,000 check runs on the untrimmed UTF-16 length (and `@Size(max = 1000)` on the DTO the same). Space-padded 1,000 characters are refused; an emoji counts twice. Fix: strip first, count code points, align the DTO.
3. `UpdateSolutionServiceImpl.java:346` — `writableDraft` (save, submit) does not require `replacesTicketId != null`, while abandon does. Fix: same guard, or note that a Draft only comes from start.
4. `TicketReportRepository.java:24` — reporter label falls back to email, then the raw account id, shown to everyone who can open the Ticket. Prefer full name or a neutral label.
5. Test gaps: AC-013.10 "asks for it" (Draft detail by a stranger) not tested in the new ITs; AC-012.8 event not asserted on the report path.
6. `ReportOutdatedButton.tsx`, `NeedsUpdateWarning.tsx` render nothing while loading or on error and re-use the detail query. Acceptable since `ReviewTicketDetail` shows those states; literal button and heading text are fixed by AC-012.6/012.7. Frontend otherwise follows AGENTS.md (shared/ui `FormModal`/`FormField`, `rules.*`, `showMessage(error.code)`, strict TS, no feature-boundary break).

## PR-body decisions (spec silent)
| Decision | Verdict |
|----------|---------|
| Save/submit/abandon answer 204; non-writer gets 403 before the status check | Accept (AC-013.10/013.11; same 403-before-409 order as report). |
| Save keeps the title when blank; 200/10,000 checks on save, 10,000 total on submit | Accept (AC-013.5/013.6). |
| Submit sets `review_due_date` itself | Accept: formula equals the existing queries (`review_range`, default 3). Queue pickup stays with KAN-547. |
| Components on `TicketDetailPage` | Accept (`review` cannot import `tickets`). |

## Checks that passed
- Report: Resolver or Project Manager; access (AC-008.1) checked before status (no status leak); Published only; pessimistic lock so two reporters get 201 and 409; one `TicketsNeedUpdateEvent` per move; report, move and decision in one transaction.
- Start: writer, update assignee or Project Manager of the Project (D47); status and open-version check under lock; race falls to the T2 index as 409.
- Save/submit: writer only; Draft only; submit publishes nothing; audit `SOLUTION_UPDATE` with operation and both ids, no text.
- Abandon: writer or Project Manager, hard delete, old Ticket back to Needs update.
- Re-publish refuses a Ticket with a Published or open newer version in one 409; Unpublish takes Needs update.
- Security pass: server-side role checks on every endpoint, bound parameters only, no secrets, no new dependencies.

## Test Report
See `task-35-36-needs-update-pr451-test-report.md`. Backend targeted 112 passed; frontend tickets+review 242 passed. Full suites left to PR CI.

## Attempt 2 (HEAD f14b4b76)

Verdict: pass (MERGE)

| Attempt-1 item | Result |
|----------------|--------|
| 1 BLOCK, version reuse after Rejected (BUG-433) | Fixed: `nextVersion = max(old.version, findMaxVersionByTicketId) + 1`, computed after the old Ticket's lock; `Ticket.newVersion` takes the version. IT `startsVersionThreeAfterARejectedVersion_BUG_433_AC_013_8` covers start, reject, start again gives v3. The 409 mapping applies only when the cause names `uq_ticket_open_version`; other integrity errors are rethrown. |
| 2 report reason length | Fixed: strip first, count code points; DTO `@Size` removed, so the service is the single check. `acceptsStrippedAndCodePointReasonsUpToLimit_AC_012_2` covers padded 1,000 and emoji 1,000 / 1,001. |
| 3 `writableDraft` guard | Fixed: a Draft without `replacesTicketId` gives 409 MSG06 on save and submit; `refusesSaveAndSubmitOnADraftWithoutAReplacedTicket_AC_013_11`. |
| 4, 5, 6 | Unchanged, non-blocking. |

Bug log: BUG-433 row present, status Fixed, test named with the bug id, per the steps at the top of the log.

Verification: I read the full diff. I could not re-run Maven (no `mvn` or `mvnw` in this shell), so the developer's result (346 unit + 33 targeted ITs pass) is not confirmed by me; PR CI is the authority.
