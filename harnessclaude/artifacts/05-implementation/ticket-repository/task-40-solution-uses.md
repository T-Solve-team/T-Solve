# Task 40: Solution uses — record, read, count, gap link

**Module:** ticket-repository
**Assignee:** Codex
**Status:** evaluating
**Code commit:** default@0a57c441
**Iteration:** 1

---

## Session 2026-12-10

### Working on `solution-uses`

- STORY-014 covers AC-014.1, AC-014.2, and AC-014.4 through AC-014.7 in this task. Task 41 owns AC-014.3 and depends on the tracker's issue-closed event.
- U1–U3 use `TicketOpenAccess`, accept the Ticket UUID or `public_id`, and atomically replace the issue's use with a PostgreSQL upsert. The recorder checks status before scope. `SolutionUses.forIssues` returns Resolver uses with public Ticket IDs.
- The 10/12 decision puts knowledge-gap's existing `GapSolutionLinks` port on `SolutionUseServiceImpl`. The port returns a title only for a Published Ticket the account may open.
- U5 counts all uses of the opened Ticket, including rows with a null account. The OpenAPI field is a required nonnegative integer and the web app shows `Used N times` for zero and nonzero counts. Mock Ticket Details carry the field, including new Drafts that start at zero.
- Changeset 074 adds the use table and the Ticket index, and rolls back by dropping the table. Changeset 077 already covers the audit action rename.
- The six database scenarios share a single `SolutionUseIT` class and use `TwoTenantDatabases`. Its Resolver is deactivated in `@AfterAll` because tenant A is shared with other ITs.

### Files

- The backend Ticket module changes cover `SolutionUseRecorder.java`, `SolutionUses.java`, `SolutionUse.java`, `SolutionUseServiceImpl.java`, `SolutionUseEntry.java`, `SolutionUseRepository.java`, `SolutionNotUsableException.java`, `TicketReviewReadServiceImpl.java`, `TicketReviewView.java`, and `TicketReviewMapper.java`.
- The migration adds `074-ticket-solution-use.sql` and registers it in `db.changelog-master.xml`.
- The backend tests are `SolutionUseServiceTest.java`, `SolutionUseIT.java`, `TicketDetailVisibilityTest.java`, and `TicketReviewTextTest.java`.
- The frontend contract and view changes cover `openapi/tsolve-api.yaml`, `ReviewTicketDetail.tsx`, `ReviewTicketDetail.test.tsx`, and the generated `model/reviewTicketDetail.ts` and `review/review.msw.ts`.
- The frontend fixture updates cover `review/mocks/data.ts`, `tickets/mocks/handlers.ts`, `tickets/mocks/ticket-data.ts`, `TicketDetailPage.test.tsx`, `TicketDraftEditorPage.test.tsx`, `UpdateSolutionButton.test.tsx`, `VersionCompare.test.tsx`, and `GiveFeedbackButton.test.tsx`.

### Verification

- Before implementation, `mvn -o test -Dtest=SolutionUseServiceTest -Dsurefire.failIfNoSpecifiedTests=false` initially found missing feature types. With the ports and service signatures in place, the 20 unit cases ran and failed on missing behavior. `npm test -- src/features/review/components/ReviewTicketDetail.test.tsx -t AC-014.5` failed on both missing labels before the UI change.
- `mvn -o -B -ntp spotless:apply spotless:check test-compile test -Dtest=SolutionUseServiceTest,TicketDetailVisibilityTest,TicketReviewTextTest,TicketOpenAccessTest,TicketReportServiceTest,UpdateSolutionServiceTest,TicketStatusAssistTest,SolutionScopeTicketTest -Dsurefire.failIfNoSpecifiedTests=false` passed. All ITs compiled and 110 unit tests passed with zero failures or errors. IT execution was outside the requested local checks.
- `npm run generate:api` passed and produced identical output on rerun. `npm run format:check`, `npm run lint`, `npm run typecheck`, and `npm run build` passed. The build reported a chunk-size warning.
- `npm test -- --maxWorkers=1` with `ReviewTicketDetail.test.tsx`, review `handlers.test.ts`, `TicketDetailPage.test.tsx`, `TicketDraftEditorPage.test.tsx`, `UpdateSolutionButton.test.tsx`, `VersionCompare.test.tsx`, and `GiveFeedbackButton.test.tsx` passed all 108 tests. The first run alongside the other checks passed 105 tests and hit three wait or test timeouts. The single-worker rerun used the same assertions.
- `bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-014` reports 6/7. All six in-scope criteria are covered. The command exits 1 for Task 41's AC-014.3 and reports that existing matches from ticket-review are ambiguous.
- `git diff --check` passed.

### Open questions

None.
