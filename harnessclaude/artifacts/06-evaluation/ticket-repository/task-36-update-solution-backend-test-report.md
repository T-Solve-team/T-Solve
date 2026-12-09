# Test Report: ticket-repository — Task 36: update-solution-backend (attempt 3)

**Date:** 2026-12-09
**Commands:** none run locally. This machine has no `mvn`, `java`, `node` or `npm`. The evidence is GitHub CI:
`gh pr checks 451`, `gh pr checks 458`, and `gh run view 48133544020` (main 76cb9ee6).
Traceability: `bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-009 STORY-012 STORY-013`.

## Results
- Suites not re-run locally. What CI shows:
  - PR #451 (head 385ec2a7, merged as fca2755b): backend-tests unit, it-keycloak-a/b and it-other-a/b pass; frontend
    checks and tests pass (`generate:api` leaves no diff).
  - main 76cb9ee6 (run 48133544020): backend-tests unit plus 4 IT shards pass, with the ticket-review integration
    (#454, #455, #457) and #458 in place. `git diff 76cb9ee6 dbcbe841 -- backend frontend` is empty.
- Typecheck, lint, spotless: pass in CI. Not re-run locally.
- Attempt 2 recorded the targeted counts: UpdateSolutionApiIT 15 (plus the BUG-433 and guard ITs), UpdateSolutionRaceIT
  1, UpdateSolutionServiceTest 3 and RepublishReplacedIT 7.

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line / branch | not measured (no local run; CI does not publish coverage) | spec sets none |

## Acceptance Criteria → Tests
```
✓ AC-009.2  TicketPublicationActions.test.tsx, TicketPublicationTest, TicketPublicationIT, assist/RepublishReplacedIT
✓ AC-009.3  TicketPublicationTest, TicketReviewTextTest, TicketPublicationIT, assist/RepublishReplacedIT
✓ AC-013.3  assist/UpdateSolutionApiIT
✓ AC-013.4  assist/UpdateSolutionRaceIT, assist/UpdateSolutionApiIT
✓ AC-013.5  assist/UpdateSolutionApiIT
✓ AC-013.6  assist/UpdateSolutionApiIT
✓ AC-013.7  assist/UpdateSolutionApiIT
✓ AC-013.8  assist/UpdateSolutionServiceTest, assist/UpdateSolutionApiIT
✓ AC-013.9  assist/UpdateSolutionServiceTest, assist/RepublishReplacedIT
✓ AC-013.10 assist/UpdateSolutionApiIT
✓ AC-013.11 assist/UpdateSolutionApiIT
✓ AC-013.17 assist/UpdateSolutionApiIT
trace ticket-repository (STORY-009, STORY-012, STORY-013): 35/35 acceptance criteria have a test
```

## Failures
None in CI. Note: the AC-013.17 tests (`UpdateSolutionApiIT.java:428,469`) assert action `SOLUTION_UPDATE`. The
current spec says `SOLUTION_VERSION_CHANGE` with `step`; Task 39 is planned to change both the code and these tests.

## Notes
- No flaky or skipped tests are visible in the CI summaries. Attempt 2 noted that RepublishReplacedIT takes about 48 s
  because of the container start.
