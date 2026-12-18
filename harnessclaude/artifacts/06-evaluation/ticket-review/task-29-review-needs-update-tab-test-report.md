---
module: ticket-review
feature: review-needs-update-tab
task: 29
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Test report: ticket-review — Task 29: review-needs-update-tab

Worktree `kan-547-eval`, branch `docs/KAN-547-ticket-review-evaluate`, `main` `f6fcd12c`. Frontend only. This file replaces the merge-time report of PR #447 (in git history).

## Frontend (from `frontend/`, after `npm ci`)

| Command | Result |
|---------|--------|
| `npx vitest run src/features/review/components/VersionTag.test.tsx src/features/review/components/ApproveDialog.test.tsx src/features/review/pages/NeedsUpdateTab.test.tsx src/features/review/components/AssignUpdateModal.test.tsx src/features/review/pages/ReviewPage.test.tsx src/app/layout/menu-config.test.ts src/app/router` | 14 files, 168 tests passed, 0 failed (40 s) |
| `npm run typecheck` (`tsc -b --noEmit`) | exit 0 |
| `npx eslint src/features/review src/app/layout src/app/router` | exit 0, no output |
| `npx prettier --check src/features/review src/app/layout src/app/router src/shared/routing` | pass |
| `npm run generate:api`, then `git status --short` | no diff in `src/shared/api/generated` |

| File | Tests | Failed |
|------|-------|--------|
| `src/features/review/pages/NeedsUpdateTab.test.tsx` | 11 | 0 |
| `src/features/review/components/AssignUpdateModal.test.tsx` | 5 | 0 |
| **Total (this task)** | **16** | **0** |

Not run: the full `npm run test` (about 2,100 tests), `npm run build`.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-review STORY-018` → 10/10 acceptance criteria have a test (AC-018.8 to AC-018.10 are this task's; the rest are Task 28's).

## Coverage
No coverage tool was run (no threshold in the spec).
- AC-018.8: fields of AC-018.1, Ticket Detail links, Department filter, MSG04 when empty, error state with retry, selection cleared on page change.
- AC-018.9: Assign update for one row only (disabled for several), picker of eligible accounts, Still right with a required reason (HTML shown as text, E19; over 1,000 characters shows MSG02 and sends nothing), Withdraw after MSG21 with MSG22, double-submit guard on Withdraw and Assign.
- AC-018.10: refused Withdraw (409 with no code gives MSG06, 403 gives MSG08, E21), refused Still right for an open new version, refused Assign (MSG06 fallback), list refresh after every refusal, stale selected id dropped.

## Failures
None.

## Notes
The jsdom message "Not implemented: getComputedStyle with pseudo-elements" is existing antd noise. No skipped or flaky test; no re-run was needed.
