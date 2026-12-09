# Test Report: ticket-repository — Task 35: needs-update-report (attempt 3)

**Date:** 2026-12-09
**Commands:** none run locally. This machine has no `mvn`, `java`, `node` or `npm`. The evidence is GitHub CI:
`gh pr checks 451`, `gh pr checks 457`, `gh pr checks 458`, and `gh run view` for the main pushes 76cb9ee6 and f7cc16cc.
Traceability: `bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-009 STORY-012 STORY-013`.

## Results
- Suites not re-run locally. What CI shows:
  - PR #451 (head 385ec2a7, merged as fca2755b): backend-tests unit, it-keycloak-a/b and it-other-a/b pass;
    frontend-checks (format, lint, typecheck, build, generate:api) and frontend-tests 1–4/4 pass.
  - main 76cb9ee6 (#458, run 48133544020): backend-tests unit and 4 IT shards pass. The frontend jobs were skipped
    because #458 changed no frontend file. `git diff 76cb9ee6 dbcbe841 -- backend frontend` is empty, so this run
    tested the current backend code.
  - main f7cc16cc (#457, run 48127017939): frontend-checks and frontend-tests 1–4/4 pass. `git diff f7cc16cc dbcbe841
    -- frontend` is empty, so this run tested the current frontend code.
- Note: the brief said #458 ran the frontend checks. They were skipped on #458; the frontend evidence is f7cc16cc.
- Typecheck, lint, spotless: pass in CI (frontend-checks, backend job). Not re-run locally.
- Totals and durations per test are not in the `gh` summary. Attempt 2 recorded the targeted counts: TicketReportApiIT 7,
  TicketReportServiceTest 18 and frontend tickets+review 242 tests.

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line / branch | not measured (no local run; CI does not publish coverage) | spec sets none |

## Acceptance Criteria → Tests
```
✓ AC-009.1  TicketPublicationTest, TicketPublicationIT, assist/TicketReportApiIT
✓ AC-012.1  assist/TicketReportApiIT
✓ AC-012.2  assist/TicketReportApiIT
✓ AC-012.3  assist/TicketReportApiIT
✓ AC-012.4  assist/TicketReportServiceTest
✓ AC-012.5  assist/TicketReportApiIT
✓ AC-012.6  NeedsUpdateWarning.test.tsx
✓ AC-012.7  ReportOutdatedButton.test.tsx
✓ AC-012.8  assist/TicketStatusAssistTest
trace ticket-repository (STORY-009, STORY-012, STORY-013): 35/35 acceptance criteria have a test
```

## Failures
None in CI. Gap against the current spec: `TicketReportApiIT` has no COMPANY or PROJECT scope case (0 matches for
`solution_scope`), so AC-012.1 and AC-012.3 are tested only against the old Department rule (review Issue 1).

## Notes
- No flaky or skipped tests are visible in the CI summaries.
- Coverage threshold: the spec sets none. The number was not measured.
