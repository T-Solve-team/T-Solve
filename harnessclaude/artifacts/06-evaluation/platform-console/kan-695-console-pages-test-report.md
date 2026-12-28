# Test Report: platform-console — KAN-695 PR 2, Console pages

**Date:** 2026-12-28
**Commands:** `npx vitest run src/features/platform-console` (in `frontend/`)

## Results
- Files: 11 passed · Tests: 99 passed, 0 failed · Duration: 148 s
- Format, lint, typecheck, build, generate:api: developer's verify on the uncommitted state (not re-run): clean;
  lint 0 errors, 1 old warning (my-tickets).
- Full suites: CI on the PR (no PR yet).

## Coverage
Not run (no threshold in the card).

## Acceptance Criteria → Tests
`sdd.ts trace platform-console STORY-006 STORY-007 STORY-004 STORY-010`: 39/39 have a test.

## Failures
None.

## Notes
- jsdom has no layout: `console-tables.test.tsx` checks classes, widths and CSS text, so it cannot catch the header
  alignment in review issue 1.
- An earlier developer run timed out in BUG-753's test and in a setup hook of `audit-filters.test.ts`; not seen here.
