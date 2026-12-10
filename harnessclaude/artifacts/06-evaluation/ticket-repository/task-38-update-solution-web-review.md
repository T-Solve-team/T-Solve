---
module: ticket-repository
feature: update-solution-web
task: 38
verdict: pass
attempt: 3
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-repository — Task 38: Update Solution on screen — button and Draft editor

## Summary
This is a re-evaluation after the fix. Range reviewed: `2ce98c56..1677a865`. The spec change is 2ce98c56, the code is
1166d77b, and the tests are 2f8093d5 and 1677a865.

**Previous attempt (attempt 2, 2026-12-08, fail):** AC-013.13 was not met for an update assignee (D47) who is neither
the old writer nor a PM. Starting the update makes the old Ticket Unpublished, and AC-008.2 then let only the writer or
a PM read it. The Draft editor's "Reports on previous version" panel and the "Back to Ticket Detail" link therefore got
403. The user chose option (a), a spec change to AC-008.2.

**Resolution:** fixed.
- Spec: AC-008.2 (spec.md:247) now also returns the Ticket Detail to the writer of the Ticket's open new version (D49).
  The Change Log row is dated 2026-12-09 and the approval was re-recorded in `approvals.json`.
- Code: `TicketOpenAccessImpl.mayOpen:50-52` adds `tickets.isOpenVersionWriter(ticket.getId(), accountId)`
  (`TicketRepository.java:73-82`). It uses the same four statuses as D49 and as `hasOpenVersion`. AC-013.3 makes the
  caller who starts the update the Draft's writer, so the assignee can now read the old Ticket and its reports through
  `GET /review/tickets/{replacesTicketId}` (`TicketReviewReadServiceImpl.java:391`).
- Test: `ScopeTicketDetailIT.theWriterOfAnOpenNewVersionReadsTheOldTicketUntilItIsPublished_AC_008_2_BUG_435` checks
  that the updater reads the old Ticket while the new version is DRAFT, PENDING_REVIEW or CHANGES_REQUESTED, and is
  refused once it is PUBLISHED, and that an outsider is refused. A second test checks a REJECTED version. A unit test is
  in `TicketDetailVisibilityTest`. Bug-log row BUG-435 is Fixed.

The frontend has not changed apart from the regenerated API client. The rest of AC-013.13 and AC-013.14 was re-checked
and still holds. Verdict: **pass**.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-013.13: the button rules have not changed (`UpdateSolutionButton.tsx:43-60`). After start, the editor loads the old Ticket's reports, and every D47 actor may now read them: the writer, a PM, or the assignee as the writer of the open version. AC-013.14: Save, Submit and Abandon (with MSG42 confirmation), and Pending review after Submit, have not changed and still pass. |
| Completeness | pass | The assignee path has a backend IT. 25/25 STORY-012/013 criteria have a test. |
| Correctness | pass | CI run 48405875352 (head 1677a865) is green on all jobs: UpdateSolutionApiIT 17, ScopeTicketDetailIT 6, SolutionScopeDetailIT 2, and frontend 4/4 shards. Local runs pass: TicketDraftEditorPage and UpdateSolutionButton (part of 36 tests), typecheck, lint, and backend unit 79 tests. |
| Integration | pass | The generated client was regenerated (`frontend/src/shared/api/generated/*`, `tsolve-api.yaml`) and CI `generate:api` reports no diff. The audit action was renamed to `SOLUTION_VERSION_CHANGE` with `details.step` (AC-013.17, a Task 36/39 concern). The frontend does not read the audit action. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-012 STORY-013` reports `25/25 acceptance criteria have a test`.
```
✓ AC-013.13  TicketDraftEditorPage.test.tsx, UpdateSolutionButton.test.tsx
✓ AC-013.14  TicketDraftEditorPage.test.tsx
```
The assignee path that was missing in attempt 2 is now covered on the backend, where the defect was:
`ScopeTicketDetailIT...AC_008_2_BUG_435`.

## Issues
Blocking: none.

Non-blocking:
1. Test gap (partly carried): no frontend test serves the old Ticket's detail only to the Draft writer. The MSW detail
   handler still does no access check, so the editor tests cannot show a 403 on the panel. The backend IT covers the
   rule.
2. `frontend/src/features/tickets/pages/TicketDraftEditorPage.tsx:93-94`: server field errors use the backend's
   `field_name` (e.g. "rootCause is required"). This only happens on a race (carried from attempt 2, Issue 2).
3. `TicketDraftEditorPage.tsx:288`: `ticket.version ?? 2` invents a version (carried from attempt 2, Issue 3).
4. `TicketDraftEditorPage.test.tsx`: there is still no test for 403 or 409 on Save or Abandon, or for server field
   errors on Submit (carried from attempt 2, Issue 4).
5. `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketReviewReadServiceImpl.java:435-440`: `visibleVersions`
   calls `mayOpen` once per version. Each call runs `findPlacement` again and up to two more queries, so this is N+1 on
   the version chain. Chains are short, so this is minor. The placement could be computed once.

## Assumptions made
- A1: Attempt number. The brief called this attempt 2, after an attempt 1. The file on disk was attempt 2 (attempt 1 was
  the combined PR #453 review), so this file is attempt 3. Open point for the user: confirm the numbering. The verdict is
  pass, so the `blocked` rule for a third failure does not apply.
- A2: AC-008.2 as changed reads "while the ticket has an open new version, to the writer of that new version". This is
  taken to mean that the access ends when the new version is Published or Rejected. The code and the IT do exactly that.
  After Publish the old Ticket is Replaced, and the writer reads the new Published version instead.
- A3: The integration tests were not run locally because there is no Docker. GitHub CI run 48405875352, at the exact
  head 1677a865, is accepted.

## Test Report
See `task-38-update-solution-web-test-report.md`.

## User decision (2026-12-09)
Option (a): change AC-008.2 so the writer of an open newer version may read the Ticket it replaces (spec first, plan skill Change Mode), then fix the read rule with a test for the update assignee. Feature goes to `fixing`.
