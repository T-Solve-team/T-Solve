# Test Report: ticket-review — Task 31: KAN-681 restyle Ticket Detail

**Date:** 2026-12-27
**Commands:** `npx vitest run src/features/tickets src/features/review` · `npx vitest run src/features/feedback src/features/notifications/components/NotificationLinks src/features/search/pages/SolutionsPage` · `bun harnessclaude/hooks/sdd.ts trace ticket-review STORY-006`

## Results
- tickets + review: 146 total, 144 passed, 2 failed (35 files)
- related screens that open Ticket Detail: 26 passed (5 files)
- Typecheck, lint, format, build, generate:api: not re-run; developer's verify on the card (lint 0 errors, 1 warning in an untouched file)
- Coverage: not run (targeted review)

## Acceptance Criteria → Tests
AC-006.1 to AC-006.8 each have a test (8/8).

## Failures
Both match the developer's result, which says they also fail with the change stashed (not re-checked here: the reviewer does not edit the tree).
- `NeedsUpdateTab.test.tsx` AC-018.10: no button named "Withdraw" (BUG-692).
- `TicketDraftEditorPage.test.tsx` AC-013.14: no button named "Delete draft" in the dialog (no bug-log row).

## Notes
No PR yet, so no CI result.
