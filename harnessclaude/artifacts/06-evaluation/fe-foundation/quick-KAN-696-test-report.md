# Test Report: fe-foundation — KAN-696, PR #919

**Date:** 2026-12-29 · **Commit:** a2f543b2e
**Commands:** `gh pr checks 919` and the CI job logs · `npx vitest run <files> --maxWorkers=2` · `sdd.ts trace`

## Results

| Run | Files | Tests |
|-----|-------|-------|
| CI, the full frontend suite (4 shards) | 196: 194 passed, 2 failed | 1,727: 1,725 passed, 2 failed |
| Reviewer, targeted | 30: 27 passed, 3 failed | 273: 270 passed, 3 failed |
| Reviewer, the two CI failures alone | 2 failed | 17: 15 passed, 2 failed |
| Reviewer, `JiraMappingPage.test.tsx` alone | 1 failed | 7: 6 passed, 1 failed |
| Developer (from the card) | 30 | 310 passed, 3 failed; re-run 50 passed, 2 failed |

CI jobs: `frontend-checks`, `gitleaks`, `sonar`, `pr-title` and `backend` pass; `frontend-tests (2/4)`, `frontend-tests (4/4)` and so
`frontend` fail; `backend-tests` and `infra` skipped. The reviewer ran no local full suite, lint, typecheck or build.

Targeted files: `src/shared/ui`, `src/app/router`, the platform-console pages, `src/features/issue-answer`, Space Settings, Jira
mapping, User status, Review History, Knowledge Dashboard, `src/test/guidelines.test.ts`.

## Coverage
Not measured: the card asks for targeted tests only.

## Acceptance Criteria → Tests
See Traceability in `quick-KAN-696-review.md`. No gap comes from this PR.

## Failures
### `console-tables.test.tsx` — shows the whole Operator Audit at 1366 px (BUG-759)
- Error: `expected 1130 to be less than or equal to 1071`
- Cause: this PR widened Action from 160 to 220 px (BUG-812). In Chrome the table is 1,130 px in a 1,086 px area.
- Suggested fix: Action 180 and 20 px less elsewhere (total 1,070).

### `ConsoleLoginPage.test.tsx` — AC-011.8 stays on the page for a refusal that is not 401
- Error: `expected [ <span …(1)></span> ] to have a length of 2 but got 1`
- Cause: BUG-803 joins the two error boxes of Console Workspaces into one; the test still expects two.
- Suggested fix: expect one.

### `JiraMappingPage.test.tsx` — queuesSyncNowAndRefreshesStatus_AC_013_2 (local only)
- Error: no button named "Sync now"
- Cause: known BUG-763 (fails on a developer machine, also on `main`). Passes in CI (7 of 7). Not counted against this PR.

## Browser measurements (headless Chrome, 1366 × 768, mocks)
- The dev server on port 5196 belonged to another worker; it was only read from.
- Focus after Escape returned to the opening button in 4 of 4 dialogs tried.
- "T-Solve Console" at 24 px stays on one line inside the 224 px sider (ends at 205 px).
- Not checked: 375 px, screen readers.
