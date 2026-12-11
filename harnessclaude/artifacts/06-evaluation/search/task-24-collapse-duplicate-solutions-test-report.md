# Test Report: search — Task 24: collapse-duplicate-solutions

Date: 2026-12-09 · attempt 1 · iteration 1 (currentIteration 2)

## Scope
No Maven or Testcontainers run (no Docker here, as the brief says). Evidence: PR #343 CI passed; main CI is green at 03ec8469.

## Tests that cover the task
- `backend/src/test/java/vn/tsolve/search/query/repository/TicketRankingRepositoryIT.java`
  - `showsOneTicketPerSolutionAndCountsIt_AC_007_1_BUG_372`
  - `keywordFallbackShowsOneTicketPerSolution_AC_007_2_BUG_372`

I read both against the SQL and checked the expected rows by hand: the semantic test expects 3 distinct Solutions (BEST and TIED collapse, BEST first by the lower id on a tie); the keyword test expects 5 (BEST and TIED collapse, TIED first by `ticket_id DESC`). Both match the code.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace search STORY-007 STORY-009`: 13/14. The one miss is AC-007.5, which the task does not cover (trace sees another module's spec with the same id).

## Gaps
Only `root_cause` is varied in the duplicate tests (see the review, issue 1).
