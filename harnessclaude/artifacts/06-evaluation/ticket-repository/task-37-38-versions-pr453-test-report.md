# Test Report: ticket-repository — Tasks 37-38 (PR #453)

**Date:** 2026-12-08
**Commands:** `npx vitest run src/features/tickets src/shared/lib/wordDiff.test.ts src/app/router src/features/review` · `npm run lint` · `npm run format:check` · `npm run generate:api` (then `git status`)

## Results
- Frontend: Test files 37, Tests 393, Passed 393, Failed 0.
- Lint: pass (0 errors, 1 old warning in TicketListFilters.tsx). Format: pass. generate:api: no diff.
- Typecheck and build: not re-run here (the card says typecheck is clean).
- Backend: NOT re-run here, `mvn` is not installed on this machine. The card reports 260 unit tests and 52 ITs passing; `TicketVersionsDetailIT` has 4 tests (chain, filtered chain, own Unpublished vs another user's Draft, rejected is not a replacement). CI runs the full suite.

## Acceptance Criteria -> Tests
All of AC-013.12 to AC-013.16 are covered (see the review's Traceability).

## Failures
None.

## Notes
- jsdom prints "getComputedStyle with pseudo-elements not implemented" noise; no failures.
- Gaps: see N4 (no error-path test for Save, Submit or Abandon).
