# Test Report: wiki - Task 30: Wiki Home restyle (KAN-685)

**Date:** 2026-12-28
**Commands:** `npx vitest run src/features/wiki` · `npx vitest run src/features/wiki/components/TrashTable.test.tsx` · `gh pr checks 902`

## Results
- Local wiki folder: 68 total, 66 passed, 2 failed, 0 skipped, 121 s. TrashTable alone: 3 passed, 2 failed.
- CI on PR #902: frontend-checks, frontend-tests 1/4 to 4/4, frontend, sonar, gitleaks, pr-title pass. Backend tests
  and infra skipped (no backend change).
- Typecheck, lint, format, build, generate:api: developer's verify and CI frontend-checks; not re-run.

## Coverage
Not measured (the spec sets no threshold).

## Acceptance Criteria → Tests
`sdd.ts trace wiki STORY-002`: 28/28 have a test.

## Failures
### `TrashTable.test.tsx` - AC-005.15 (line 266) and AC-005.16 (line 297)
- Error: Unable to find an accessible element with the role "button" and name "Restore" / "Delete permanently".
- Cause: the button's name still starts with "loading"; CI passes the same file 5/5.
- Suggested fix: `findByRole` in both places; log the bug.
