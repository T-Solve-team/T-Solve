# Test Report: search — Task 25: list-review-due-date

Date: 2026-12-09 · attempt 1 · iteration 1 (currentIteration 2)

## Scope
No Maven or Testcontainers run (no Docker here, as the brief says). Evidence: PR #342 CI passed; main CI is green at 03ec8469.

## Tests that cover the task
- `TicketSummaryMapperTest.mapsTheReviewDueDateToItsStartInVietnam_AC_006_7_BUG_401`
- `TicketListServiceImplTest.sortsByReviewDueDateThenId_AC_006_7_BUG_401` and the parameterised sort-order cases
- `TicketListRepositoryIT.returnsAndSortsTheReviewDueDateOnlyWhileInReview_AC_006_7_BUG_401`

I read each test against the code and checked the expected values by hand (the +07:00 offset gives `T17:00:00Z` of the previous day).

## Traceability
`bun harnessclaude/hooks/sdd.ts trace search STORY-006`: 14/14 acceptance criteria have a test.

## Gaps
No database test of the `desc` sort direction (see the review, issue 1).
