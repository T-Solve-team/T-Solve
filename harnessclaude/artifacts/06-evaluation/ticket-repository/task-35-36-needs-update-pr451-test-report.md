# Test Report: ticket-repository — Tasks 35-36 (PR #451)

**Date:** 2026-12-08
**Commands:** `npx vitest run src/features/tickets src/features/review` · `mvn -B -ntp test -Dtest=<classes below>` (head c750a31f)

## Results
- Frontend: 24 files, 242 tests passed, 0 failed.
- Backend targeted: 112 tests, 0 failures, 0 errors, 0 skipped, BUILD SUCCESS (TicketReportApiIT 7, TicketReportServiceTest 18, UpdateSolutionApiIT 15, UpdateSolutionRaceIT 1, UpdateSolutionServiceTest 3, RepublishReplacedIT 7, TicketPublicationIT 6, TicketDetailVisibilityTest 23, TicketPublicationTest 18, TicketReviewTextTest 14).
- Typecheck, lint, spotless, full suites: not run here; PR CI runs them.

## Acceptance Criteria -> Tests
20/25 for STORY-012 and STORY-013; AC-013.12 to AC-013.16 have no test (later tasks). AC-009.1 and AC-009.2 covered.

## Notes
- No test starts Update Solution again after a Rejected version (review Issue 1).
- RepublishReplacedIT took 48 s (container start); no flaky results.
