---
module: ticket-repository
feature: versions-and-update-solution-editor
task: 37-38
verdict: pass
attempt: 1
date: 2026-12-08
reviewer: harnessclaude-reviewer
---

# Review: ticket-repository — Tasks 37-38 (PR #453, KAN-545)

## Summary
AC-013.12 to AC-013.16 are implemented and tested. Version chain visibility reuses the Ticket's own read rule per version, so no version leaks. Verdict: pass (MERGE) with non-blocking findings. The backend ITs were not re-run here (no `mvn` on this machine); they rest on the card's result and CI.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-013.12 chain oldest first, filtered per version (TicketReviewReadServiceImpl.visibleVersions). AC-013.13 button for Needs update plus writer or PM, no open newer version. AC-013.14 Save, Submit (save first, then submit), Abandon with MSG42. AC-013.15 list plus word diff. AC-013.16 "Replaced by version N" link, Re-publish hidden. |
| Completeness | pass | D47 assignee not honoured by the button (see N1); PR documents it and defers to KAN-548. |
| Correctness | pass | Frontend: 37 files / 393 tests pass (tickets, wordDiff, router, review); lint 0 errors; format:check clean; `generate:api` leaves no diff. Backend not re-run locally. |
| Integration | pass | OpenAPI additions match the DTO (version, replacesTicketId, replacedByTicketId, versions). Mock handlers mirror the backend (409 MSG06, submit field errors, abandon restores Needs update) except N3. |

## Traceability
`sdd.ts trace ticket-repository STORY-013`, AC-013.12 to .16:
- AC-013.12: TicketVersionsDetailIT.java
- AC-013.13: TicketDraftEditorPage.test.tsx, UpdateSolutionButton.test.tsx
- AC-013.14: TicketDraftEditorPage.test.tsx
- AC-013.15: VersionCompare.test.tsx
- AC-013.16: ReplacedByNotice.test.tsx

## Checks of the focus points
- Visibility: each chain member passes the same rule as the Ticket (Published or Needs update means department access; any other status means its writer or a PM). The lazy `canAccessDepartment` call is correct. `replacedByTicketId` is computed from the already-filtered chain, so it cannot point at a hidden version. A Draft or Rejected version is never "replaced by". An Unpublished successor still counts (lineage).
- Word diff: whitespace-preserving LCS with prefix and suffix trim; above 4M cells it falls back to remove-all/add-all (Uint32Array about 16 MB). A 10,000-character Solution stays at or below the cap, so the cap only bites in extreme cases. Output is rendered as text nodes (del/ins), no HTML injection.
- Button: hidden unless Needs update, writer or PM of that Project, no open newer version. The "hidden draft" case cannot happen: starting an update makes the old Ticket Unpublished, so the button is gone anyway.
- Editor: 403 shows MSG08 and 404 shows MSG04 as EmptyState, loading and error states handled, non-Draft redirects to Detail, non-writer sees a read-only form. Submit saves first, then submits. A save failure does not submit. A submit failure after a successful save keeps the saved Draft. `isSending` guards double clicks.
- Rules: shared/ui kit, MSG catalog, no `any`, route-table entry plus test, feature boundary respected (components live in `tickets`).

## Issues (all non-blocking)
N1. `UpdateSolutionButton.tsx:55` — the D47 assignee (`update_assignee_id`) is not allowed to see the button; Ticket Detail does not return the assignee. The backend does allow the assignee (UpdateSolutionServiceImpl:72). AC-013.13 is only partly met in the UI. Fix: track it in KAN-548 as the PR says, and note it in the spec's open items so the AC is not read as done.
N2. `TicketPublicationActions.tsx:56` — Re-publish is hidden only when `replacedByTicketId` is set. An Unpublished Ticket with an open Draft or Pending review successor still shows Re-publish; the backend answers 409 (AC-009.3). Fix (optional): also hide it when the visible versions hold an open newer version.
N3. `mocks/handlers.ts` submit handler sends `field_name: 'Root cause'`; the backend (UpdateSolutionServiceImpl submit) sends `field_name: "rootCause"` and the field `solution` for MSG02. The editor already pre-validates and maps `solution` to rootCause, so users rarely see it. Fix: align the mock to the backend params, or have the editor show the label from the field name.
N4. `TicketDraftEditorPage.test.tsx` — no test covers a 409 or 403 on Save, Submit or Abandon, or a submit field-error from the server. The code handles them via `handleApiError`; add one test for a 409 MSG06 on Submit.
N5. `TicketRepository.findVersions` — filters on `source_ticket_id` plus `project_id`, which runs on every Ticket Detail. Check that an index covers it; if not, add one in a later changeset.

## Test Report
See `task-37-38-versions-pr453-test-report.md`.
