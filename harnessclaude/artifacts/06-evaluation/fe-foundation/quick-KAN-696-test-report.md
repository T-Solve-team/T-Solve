# Test Report: fe-foundation — KAN-696, PR #919

**Date:** 2026-12-29 · **Attempt:** 2 · **Commit:** 8f0dd0661
**Commands:** `gh pr checks 919` · `npx vitest run <changed tests> --maxWorkers=2` · headless Chrome on own dev server (5196)

## Results

| Run | Files | Tests |
|-----|-------|-------|
| CI, the full frontend suite (4 shards) | all pass | all pass |
| Reviewer, changed tests | 8 passed | 106 passed |
| Developer (from the card, at 571a7299d) | — | changed 106 passed; related 231 passed, 1 failed (BUG-692) |

CI: `frontend-checks`, `frontend-tests (1/4 to 4/4)`, `frontend`, `backend`, `gitleaks`, `sonar`, `pr-title` pass;
`backend-tests` and `infra` skipped. The reviewer ran no local full suite, lint, typecheck or build.

Changed tests: `src/shared/ui/DataTable`, `MyTicketsPage`, `AuditPage`, `console-tables`, `ConsoleLoginPage`,
`UserStatusPage`, `WorkspaceSettingsPage`.

Attempt 1 (a2f543b2e) failed on `console-tables.test.tsx` and `ConsoleLoginPage.test.tsx`; both pass now.

## Coverage
Not measured: the card asks for targeted tests only.

## Acceptance Criteria → Tests
See Traceability in `quick-KAN-696-review.md`.

## Failures
None.

## Browser measurements (headless Chrome, mocks)

| Check | Result |
|-------|--------|
| Operator Audit, 1366 px | page 1366 of 1366, table 1,086 of 1,086; no Action cell cut; "Workspace reactivated" fits |
| Deactivate user, Escape, 1366 and 375 px | focus on Deactivate, after the popup and beside the sole-manager explanation |
| Workspace Settings, every request failing, 1366 and 375 px | 1 error box, no table or "Show deleted", New Department stays; no sideways scroll |
| Workspace Settings, then Try again | error gone, both tables back |

Not checked: the hand-over popup (with recipients), screen readers.
