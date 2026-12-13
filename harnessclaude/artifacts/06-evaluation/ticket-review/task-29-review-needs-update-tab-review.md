---
module: ticket-review
feature: review-needs-update-tab
task: 29
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: ticket-review — Task 29: review-needs-update-tab

## Summary
Independent review of AC-018.8 to AC-018.10 at `main` `f6fcd12c` (PR #447, KAN-548). `NeedsUpdateTab` shows the Department filter, `NeedsUpdateTable` (the AC-018.1 fields, a link to Ticket Detail, MSG04 when empty, multi-select) and three actions: Assign update (`AssignUpdateModal`, one row, picker from `/assignees`), Still right (`StillRightModal`, required reason up to 1,000 characters) and Withdraw (generated `unpublishTickets` after MSG21). Success shows MSG_NEW_REVIEW_3, MSG_NEW_REVIEW_4 or MSG22, then the tab refreshes; a refusal shows its message (MSG06 when none) and refreshes. All three criteria are implemented and have tests that check them. Targeted tests: 16 (11 + 5), 0 failures; typecheck, eslint, prettier and `generate:api` (no diff) pass. No Critical or High finding; one Medium and three Low. **Verdict: pass.** This file replaces the merge-time review of PR #447 (same file name, `reviewer: harnessclaude-reviewer`, written before the backend of Task 28 existed; it stays in git history, `git show f6fcd12c:harnessclaude/artifacts/06-evaluation/ticket-review/task-29-review-needs-update-tab-review.md`). Its notes N1 (selection kept off-page), N2 (stale selection after a refusal) and N4 (no over-limit test) are fixed: see the tests "clears selection when changing pages", "drops a stale selected id after a refused action…" and "shows MSG02 and sends nothing when Still right reason exceeds 1,000 characters". N3 (refusal order) is settled by the backend (`refusesEveryDisallowedAssigneeAndChecksOrder_AC_018_3_E16`). N5 (duplicated UUID pattern and Department select) remains as Low 3.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-018.8: `NeedsUpdateTable.tsx:11-83` shows ticket id with version, title (link to `paths.ticketDetail`), Project, writer, entered time, signals (reports, helpful rate with ratings, wrong marks), assignee and open-version status; `emptyCode="MSG04"`. AC-018.9: Assign update is enabled for exactly one selected row (`NeedsUpdateTab.tsx:77,119-124`), Still right and Withdraw for 1 to the selection limit; success handlers show MSG_NEW_REVIEW_3 (`AssignUpdateModal.tsx:58`), MSG_NEW_REVIEW_4 (`useNeedsUpdateActions.ts:44`) and MSG22 (`:61`), and `onSettled` invalidates the list, History and ticket queries. AC-018.10: the modals call `applyApiErrors` or `showMessage(error.code, …)`; Withdraw uses the global error toast; every action refreshes in `onSettled` on success and failure. |
| Completeness | pass | AC-018.8 to .10, E19 (HTML reason as text), E21 (refused Withdraw) and the double-submit guard map to tests. The MSW handlers (`needs-update-handlers.ts`) run on the review store and the catalog has the two new messages. The tab has no route of its own; Task 30 mounts it. |
| Correctness | pass | 16/16 tests. Typecheck, eslint and prettier pass. |
| Integration | pass | Hooks call the generated client (`listNeedsUpdateTickets`, `listNeedsUpdateAssignees`, `assignUpdate`, `markStillRight`, `unpublishTickets`), whose contract matches the backend of Task 28. Sort keys (`enteredAt`, `sourceTicketId`, `title`, `project`) are the ones the backend accepts. Withdraw uses the existing Unpublish endpoint, which accepts Needs update tickets. |

### Stage 1 — Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-018.8 | PASS | `NeedsUpdateTab.test.tsx` "lists Needs update tickets with AC-018.1 fields, Ticket Detail links, and Department filter"; "shows MSG04 when empty and recovers from query errors with retry" |
| 2 | AC-018.9 | PASS | "assigns an update for one row, disables Assign update for multiple rows…"; "confirms Still right with a required reason, renders HTML reason as text (E19)…"; "withdraws selected tickets after MSG21 confirmation, shows MSG22, and refreshes"; "shows MSG02 and sends nothing when Still right reason exceeds 1,000 characters"; `AssignUpdateModal.test.tsx` (loads accounts, requires an assignee) |
| 3 | AC-018.10 | PASS | "shows the Problem message (or MSG06 when none) and refreshes when Withdraw is refused (E21)" (409 and 403 cases); "shows the error message and refreshes when Still right is refused for a ticket with an open new version"; `AssignUpdateModal.test.tsx` "shows MSG06 when refused without a code, keeps the modal open, and refreshes the tab query" |

## Traceability
```
  ✓ AC-018.8  frontend/src/features/review/pages/NeedsUpdateTab.test.tsx
  ✓ AC-018.9  frontend/src/features/review/pages/NeedsUpdateTab.test.tsx, frontend/src/features/review/components/AssignUpdateModal.test.tsx
  ✓ AC-018.10  frontend/src/features/review/pages/NeedsUpdateTab.test.tsx, frontend/src/features/review/components/AssignUpdateModal.test.tsx
trace ticket-review (STORY-018): 10/10 acceptance criteria have a test
```
AC-018.1 to AC-018.7 are Task 28's criteria (the trace for the story is shown whole).

## Issues

No Critical or High finding.

1. **MEDIUM (usability, AC-018.10): after a refused Assign update or Still right the dialog stays open, and the refresh may leave it unusable.** `AssignUpdateModal.tsx:68-70` and `StillRightModal.tsx:41-44` show the message and keep the dialog open; the refresh then removes a Ticket that is no longer in Needs update from the selection (`NeedsUpdateTab.tsx:56-60`), so `ticketId` becomes null or `ticketIds` empty and the OK button is disabled. The user must press Cancel, and the form still shows the old Ticket's picker. The spec only asks for the message and the refresh, and the test ("keeps the modal open") documents the choice, so this does not fail the task. Fix: close the dialog on a 404, 409 or 403 refusal (after the message), keep it open for a 400 that applyApiErrors maps to a field.
2. **LOW (i18n): the labels "Assign update", "Still right", "Withdraw", "Department" and the dialog titles are literal strings in the components.** The spec quotes them and they have no MSG ids; add catalog entries only if the team wants one place.
3. **LOW (duplication, N5 of the earlier review): `UUID_PATTERN` and the Department `Select` are repeated** in `NeedsUpdateTab.tsx:20-24,111-125`, `ReviewHistoryPage.tsx` and the queue toolbar, and the page imports the CSS modules of two other components. Extract a shared Department filter when one of these files is next changed.
4. **LOW (UX): the Withdraw error path closes the dialog and relies on the global toast** (`NeedsUpdateTab.tsx:94-95`, `useNeedsUpdateActions.ts:55-65`). It works and has a test; it differs from the two modals, which handle their own errors. Fine; keep in mind when the toast layer changes.

Assumptions made (no user available):
- "Withdraw (the existing Unpublish)" means the generated `unpublishTickets` call with MSG21 and MSG22; no new endpoint is expected.
- The request body carries the raw reason; the server strips it (checked in Task 28).
- Security: the reason and the Ticket titles render as React text nodes (E19 test with an HTML reason); no `dangerouslySetInnerHTML` in the files of this task.

## Test Report
See `task-29-review-needs-update-tab-test-report.md`. Summary: `NeedsUpdateTab.test.tsx` 11/11, `AssignUpdateModal.test.tsx` 5/5; typecheck, eslint, prettier pass; `generate:api` leaves no diff.
