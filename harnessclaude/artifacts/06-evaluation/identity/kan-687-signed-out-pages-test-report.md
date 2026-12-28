# Test Report: identity — KAN-687 signed-out pages

**Date:** 2026-12-28
**Commands:** `npx vitest run <path>` in frontend/, one log per run.

## Results (reviewer)
| Run | Result |
|---|---|
| src/features/auth/pages/LoginPage.test.tsx | 30/30 |
| src/features/platform-console/pages/ConsoleLoginPage.test.tsx | 11/11 |
| src/features/issue-answer/pages/AnswerPage.test.tsx | 6/6 |
| src/app/router (8 files) | 50/50 |
| src/test/guidelines.test.ts | 57/57 |

Total 154 passed, 0 failed, 0 skipped.

## Developer's verify (from the card, not re-run)
Format, typecheck and build ok; lint 0 errors, 1 warning in an untouched file; generate:api no diff. Area tests: 148 passed, 1 failed, 5 skipped; the two failing files (WorkspacesPage.test.tsx, BUG-753, and workspace-load.test.ts, hook timeout) pass alone.

No full suite run and no coverage run. CI: no PR yet.

## Acceptance Criteria → Tests
| Criteria | Frontend test |
|---|---|
| identity AC-001.40 to AC-001.43 | LoginPage.test.tsx |
| platform-console AC-011.7, AC-011.8 | ConsoleLoginPage.test.tsx |
| tracker AC-017.3, AC-017.4 | AnswerPage.test.tsx |

## Failures
None.

## Notes
The BUG-780 to BUG-783 tests were not run against the old code. Read against the diff, each would fail there: the old icon has a `<text>` tile, the old title has no `display` class, and the Console and answer pages had no image.
