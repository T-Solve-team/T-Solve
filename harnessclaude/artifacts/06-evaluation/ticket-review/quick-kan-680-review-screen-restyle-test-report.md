# Test Report: ticket-review — KAN-680 Review screen restyle

**Date:** 2026-12-27 · commit 8117defa3
**Commands:** `npx vitest run src/features/review` · then each failing file alone · `bun harnessclaude/hooks/sdd.ts trace ticket-review` · `gh pr checks 892`
Typecheck, lint, format, build and generate:api: developer's verify (pass), and CI `frontend-checks` pass.

## Results
- Whole folder: 87 tests, 84 passed, 3 failed, 23 files, 123 s
- `ReviewQueuePage.test.tsx` alone: 7/7 passed (44 s)
- `ExpiredTicketsPage.test.tsx` alone: 7/7 passed (36 s)
- `NeedsUpdateTab.test.tsx` alone: 7/8, AC-018.10 fails (BUG-692)
- CI on PR #892: all checks pass (frontend-tests 1-4, frontend-checks, gitleaks, sonar, pr-title); backend-tests and infra skipped
- Coverage: not run; the spec sets no threshold for this change

## Failures
- `NeedsUpdateTab.test.tsx` AC-018.10 — no button "Withdraw" at the second withdraw. Logged as BUG-692; the developer reports the same failure on `main` (not re-checked here). It passes in CI.
- `ReviewQueuePage.test.tsx` AC-001.1 — button still disabled after 5 s under the whole-folder load. Passes alone and in CI: load flake.
- `ExpiredTicketsPage.test.tsx` AC-013.9/AC-007.3 — link "EXP-323" not found in time under the whole-folder load. Passes alone and in CI: load flake. Not in the developer's verify result.

## Acceptance Criteria → Tests
100/142 for the module; 30/32 for STORY-001, 007, 018, 019 (AC-001.9 and AC-001.10 missing, both from KAN-670).

## Notes
- Slow test: AC-001.1 in `ReviewQueuePage.test.tsx` (15.6 s in the folder run).
- Layout at 375 px and 1366 px was not checked in a browser by the reviewer.
