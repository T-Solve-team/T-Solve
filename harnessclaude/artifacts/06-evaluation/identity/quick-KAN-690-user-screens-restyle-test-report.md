# Test Report: identity — KAN-690: restyle the user screens and My Profile (PR #911)

**Date:** 2026-12-28
**Commands:** `npx vitest run src/features/users src/features/my-profile` · `gh pr checks 911`

## Results
- Local, targeted (head 1cdbc8e37): 14 files, 179 tests · Passed: 178 · Failed: 1 · Duration: 136 s
- CI on 1cdbc8e37: `frontend-checks`, `frontend-tests` 1/4 to 4/4, `frontend`, `backend`, `changes`, `gitleaks`,
  `pr-title` and `sonar` pass; `backend-tests` and `infra` skipped (no backend or infra change).
- Format, lint, typecheck, build and generate:api: not re-run here. The developer reported them passing on b3ac51393,
  before `main` was merged in.

## Coverage
Not measured; the change is styling.

## Acceptance Criteria → Tests
`sdd.ts trace identity STORY-003 STORY-004 STORY-005 STORY-006 STORY-012 STORY-013 STORY-014`: 113/115. AC-004.9 and
AC-004.14 are reported as ambiguous (the workspace spec has the same ids), not as untested.

## Failures
### `src/features/users/pages/JiraMappingPage.test.tsx` — queuesSyncNowAndRefreshesStatus_AC_013_2
- Error: `Unable to find an accessible element with the role "button" and name "Sync now"` (line 232)
- Cause: BUG-763, not this PR. The same test fails the same way on unchanged `main` (6adfd1f36) on this machine, and
  passes in CI on this PR.
- Suggested fix: with BUG-763.

## Notes
- The tests for BUG-760 to 762 check the switch that turns each fix on (`data-label`, no ellipsis class, no vertical
  flex), because jsdom has no layout. I did not run them with the fixes reverted. The layout itself was checked in
  headless Chrome at 1366, 768 and 375 px (see the review).
