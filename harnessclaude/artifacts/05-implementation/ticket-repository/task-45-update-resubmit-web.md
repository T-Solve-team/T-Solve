# Task 45: "Edit and resubmit" on Ticket Detail

**Module:** ticket-repository
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

---

## Session 2026-12-18

### Working on: update-resubmit-web (KAN-585)
- Ticket Detail had the comment (`lastReviewComment`) but not the Project Manager's name. Added
  `lastReviewerName` to `ReviewTicketDetail` in `frontend/openapi/tsolve-api.yaml` (optional, nullable), then the
  backend: `TicketDecisionRepository.findNewestDeciderName` (full name, else email, else the stored name of the
  newest REJECTED or CHANGES_REQUESTED decision), filled in `TicketReviewReadServiceImpl.detail` only when the
  comment is returned. Test `TicketVersionsDetailIT` (AC-013.18).
- Text: user decision 18/12 — reuse the Jira App banner MSG64 on the web ("Changes requested by {manager_name}:
  "{comment}". Update the solution and resubmit."). Added to `src/shared/messages/catalog.ts` as `inline`;
  `catalog.test.ts` keeps it out of the "no Jira App message" check (`ON_WEB_TOO`) and checks its Report3 text.
  This touches `src/shared/`: the PR needs the FE Lead's review (frontend hard rule 10).
- `ResubmitVersionButton` on Ticket Detail, for the writer of a source Update ticket in Changes requested: MSG64
  and "Edit and resubmit", which opens `/tickets/:ticketId/edit`. Helpers `isSentBackVersion` and
  `changesRequestedText` live in `features/tickets/sent-back-version.ts` (react-refresh lint).
- `TicketDraftEditorPage` opens such a version too (a Solution Form ticket in Changes requested still goes to Ticket
  Detail): MSG64 above the Solution sections, no Abandon, Save also checks Root cause and Resolution steps
  (AC-013.5 as re-approved). A 409 on Submit shows MSG06 and keeps the form; success shows MSG66 and Ticket Detail
  (AC-013.19).
- Not done from the task text: no new MSW fixture for the dev mocks; the tests use their own handlers.
- Commit: default@10576ce4.
- Frontend: `format:check`, `lint`, `typecheck` and `build` passed; `test`: 2066 run, 1 failure (`catalog.test.ts`
  AC-006.7, which did not list MSG64), fixed and `src/shared/messages` re-run: 249 passed. `generate:api` matches the
  committed generated files.
- Backend `FILE_STORAGE_ENDPOINT= mvn -Dapi.version=1.44 verify`: unit 5032 passed; IT 1618, 1 failure — BUG-514
  (`HttpMetricsLabelIT`, platform), as in Task 44. Spotless passed.
- `sdd.ts trace ticket-repository STORY-013`: 19/19.

### Blockers
none

### Next up
ticket-review Task 32 (update-version-email-no-jira)
