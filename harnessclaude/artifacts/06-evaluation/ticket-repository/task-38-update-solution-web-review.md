---
module: ticket-repository
feature: update-solution-web
task: 38
verdict: fail
attempt: 2
date: 2026-12-08
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: ticket-repository — Task 38: Update Solution on screen — button and Draft editor

## Summary
Attempt 2. Attempt 1 was the combined review of PR #453 (`task-37-38-versions-pr453-review.md`, pass, with N1 "the D47 assignee does not see the button"). Since then #454 added `updateAssigneeId` to Ticket Detail, and the button now admits the assignee (UpdateSolutionButton.tsx:54). That closes N1 but opens a path the code and the spec do not support end to end. Starting the update makes the old Ticket Unpublished (AC-013.3, UpdateSolutionServiceImpl.java:93). Ticket Detail of an Unpublished Ticket is readable only by its writer or a Project Manager (AC-008.2, TicketReviewReadServiceImpl.java:385-390). So an assignee who is neither one opens a Draft editor whose "Reports on previous version" panel gets HTTP 403 and shows an error instead of the reports. AC-013.13 ("open the Draft's editor … and, beside them, the reports of the old Ticket") is therefore not met for one of the three D47 actors, and no test covers that path. The root cause is a conflict inside the spec (AC-013.13 vs AC-008.2), so the fix starts with a spec change. Verdict: fail. Everything else in AC-013.13 and AC-013.14 is met.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | AC-013.13: the button shows only for Needs update and writer, assignee or PM of the Project, and no visible open newer version (UpdateSolutionButton.tsx:43-60). It starts the update, invalidates the ticket queries and opens `/tickets/:draftId/edit`. The editor fills the copied fields (TicketDraftEditorPage.tsx:61-73). For the writer or a PM the old Ticket's reports appear beside the fields (:369, :387-418). For a D47 assignee who is not the old writer or a PM, they do not (Issue 1). AC-013.14: Save stores without the required-section check (only title/description lengths, :178-203). Submit validates Root cause and Resolution steps plus the 10,000-character total, saves, then submits and navigates to Ticket Detail, which now shows Pending review (:205-249). A save failure does not submit. Abandon asks MSG42 first and returns to the old Ticket (:251-281, :372-381). A PM who is not the writer gets a read-only form with Abandon enabled, which matches AC-013.7 and AC-013.10. |
| Completeness | fail | AC-013.13 is only partly met (assignee path). No EXTRA behaviour. |
| Correctness | pass | CI is green on PR #453 and on the later frontend PR #457 (frontend-checks + 4 test shards) and backend PR #458. Not re-run locally; see the test report. Earlier N4 is partly addressed: `TicketDraftEditorPage.test.tsx:236` covers a 409 MSG06 on Submit. |
| Integration | pass | Uses the generated `useStartSolutionUpdate`, `useSaveSolutionUpdateDraft`, `useSubmitSolutionUpdateDraft` and `useAbandonSolutionUpdateDraft`. The route `/tickets/:ticketId/edit` is declared in `routes.ts` with roles TR and PM and has a route-table test. The MSW submit handler now sends `field: 'rootCause'` / `'resolutionSteps'` like the backend (earlier N3 fixed). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-013` (task's criteria):
```
  ✓ AC-013.13  frontend/src/features/tickets/pages/TicketDraftEditorPage.test.tsx, frontend/src/features/tickets/components/UpdateSolutionButton.test.tsx
  ✓ AC-013.14  frontend/src/features/tickets/pages/TicketDraftEditorPage.test.tsx
trace ticket-repository (STORY-013): 17/17 acceptance criteria have a test
```
The tests name both criteria. However, `UpdateSolutionButton.test.tsx:148` checks only that the assignee sees the button. The MSW detail handler does no access check, so the editor tests cannot reveal Issue 1.

## Issues
Blocking:
1. **AC-013.13 not met for the D47 update assignee.** `frontend/src/features/tickets/pages/TicketDraftEditorPage.tsx:369, 387-397` loads the reports through `GET /review/tickets/{replacesTicketId}`. After start the old Ticket is Unpublished (`backend/src/main/java/vn/tsolve/ticket/service/impl/UpdateSolutionServiceImpl.java:93`). `TicketReviewReadServiceImpl.java:385-390` then allows only the old writer or a PM (`canReadReview`), so the assignee gets 403 and the panel shows `ErrorState`. The same 403 hits the "Back to Ticket Detail" link (:293-301). Expected: the assignee who started the update sees the old Ticket's reports beside the fields. Suggested fix: first a spec change through plan Change Mode, choosing one of these:
   - (a) AC-008.2: the writer of an open newer version may also read the Ticket it replaces (recommended: smallest change, and it also fixes the Back link).
   - (b) the Draft's Ticket Detail returns the reports of the Ticket it replaces.

   Then implement the change with a backend IT (the assignee reads the replaced Ticket's reports) and a frontend test where the old-Ticket detail is served only to the Draft writer. Until the spec is decided, the alternative is to stop admitting the assignee in the button, which would break D47.

Non-blocking:
2. `TicketDraftEditorPage.tsx:93-94`: server field errors are shown with the backend's `field_name` (`rootCause`, `resolutionSteps`), so a user would read e.g. "rootCause is required". The client pre-validates the required sections, so this shows only on a race. Fix: map the field to its label (`SOLUTION_SECTIONS`) before calling `msg`.
3. `TicketDraftEditorPage.tsx:288`: `ticket.version ?? 2` invents a version when the field is missing. Fix: show nothing or `ticket.version` only.
4. `TicketDraftEditorPage.test.tsx`: there is still no test for a 403 or 409 on Save or Abandon, or for server field errors on Submit (rest of earlier N4).
5. Earlier N1 (assignee hidden) is fixed at UpdateSolutionButton.tsx:54 with a test at UpdateSolutionButton.test.tsx:148. Earlier N3 is fixed in `mocks/handlers.ts:184-197`.

## Assumptions made
- An update assignee who is neither the old writer nor a PM of the Project is a real case. That is the purpose of the assignment set by ticket-review (D47), so the AC-013.13 gap is treated as blocking rather than accepted. Open judgment call for the user: accept the gap for now and track it, or fix the spec first.
- The conflict is judged to be in the spec (AC-013.13 vs AC-008.2). Per the evaluate rules, a wrong or incomplete spec means verdict fail, with the fix starting as a spec change.
- The suites were not re-run locally. The CI results of PRs #453, #457 and #458 are accepted as evidence, since main has had no code change after #458.

## Test Report
See `task-38-update-solution-web-test-report.md`. CI green on PR #453 (run 48106341594), PR #457 (run 48126099588) and PR #458 (run 48132171286). Trace: 17/17 STORY-013 criteria have a test. The assignee path of AC-013.13 is untested.

## User decision (2026-12-09)
Option (a): change AC-008.2 so the writer of an open newer version may read the Ticket it replaces (spec first, plan skill Change Mode), then fix the read rule with a test for the update assignee. Feature goes to `fixing`.
