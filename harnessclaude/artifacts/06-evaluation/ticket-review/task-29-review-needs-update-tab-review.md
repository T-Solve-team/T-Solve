---
module: ticket-review
feature: review-needs-update-tab
task: 29
verdict: pass
attempt: 1
date: 2026-12-08
reviewer: harnessclaude-reviewer
---

# Review: ticket-review — Task 29: The Needs update tab in the web app (PR #447, KAN-548)

## Summary

Pass (MERGE). The tab, table, Assign update and Still right dialogs, Withdraw, hooks, MSW handlers and the OpenAPI contract of Task 28 match AC-018.8–AC-018.10. Scope is the frontend on mocks: AC-018.2–AC-018.7 are backend criteria (Task 28) and are not claimed by this PR. No blocking finding. The contract is a sound base for Task 28, with the non-blocking notes below.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-018.8: a row per Ticket with every AC-018.1 field and a Ticket Detail link (`NeedsUpdateTable.tsx`), MSG04 when empty. AC-018.9: Assign update (single row, picker from `/assignees`), Still right (required reason), Withdraw after MSG21, success message then refresh. AC-018.10: refusal shows the Problem message (MSG06 fallback) and refreshes in `onSettled`. |
| Completeness | pass | All three ACs have named tests. Loading, error with retry, empty and double-submit states exist. Withdraw uses the generated `unpublishTickets`. |
| Correctness | pass | Vitest of `src/features/review` and `src/shared/messages`: 20 files, 380 tests pass. `tsc --noEmit` 0, eslint 0, prettier check 0, `npm run generate:api` leaves a clean tree. |
| Integration | pass | Contract matches spec "Interface Contracts" line 317 (routes, bodies, 204, `{count}`, history enum). Feature boundaries respected: `@/shared/*` only, TanStack Query through the generated hooks, `shared/ui` kit, MSG catalog. |

## Stage 1 — Spec compliance (STORY-018, this task)

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-018.8 | PASS | `NeedsUpdateTab.test.tsx:29` (fields, links, Department), `:55` (MSG04, retry) |
| 2 | AC-018.9 | PASS | `NeedsUpdateTab.test.tsx:80,121,155,235`; `AssignUpdateModal.test.tsx:12,49,115` |
| 3 | AC-018.10 | PASS | `NeedsUpdateTab.test.tsx:184,215`; `AssignUpdateModal.test.tsx:67,95` |
| 4 | AC-018.1–018.7 | OUT OF SCOPE | Backend Task 28. Contract only: see Integration. `sdd.ts trace` shows ✗ for AC-018.2–018.7 until then. |

## Lead decisions

- Assignee fields `id, fullName, email`: accept. Follows `UserSummary`; the spec fixes no shape. Update the design sketch (`{accountId, name}`) so Task 28 does not follow the old one.
- `helpfulRate` 0–1, nullable when `ratingCount` is 0: accept. Matches `DashboardFeedback`. The D-R3 threshold (0.5) is also a ratio. The UI rounds to a percent.
- Selection: accept as a mock-level choice, but the code does not do "per page" as the PR body says (see N1).
- Mock-only `NEEDS_UPDATE` status: accept. `MockTicketStatus` widens only the mock type; Ticket Detail maps it to `PUBLISHED` so the real `TicketStatus` enum is unchanged (`handlers.ts:227`). Revisit when ticket-repository adds the status (KAN-537).

## Contract notes for Task 28

- Sound: 204 for assign, `ReviewDecisionResult` for still-right, error order for assign, shared `Page`, `Size`, `Sort` parameters, validated sort fields, signals "since the last STILL_RIGHT" stated.
- `department` is required in `NeedsUpdateTicketItem` but is not in AC-018.1 and the UI does not use it. Keep (cheap) or drop; the backend must fill it either way.
- The `getReviewHistory` description no longer says UNPUBLISH and REPUBLISH return an empty page, while the spec Out of Scope still does. Restore that sentence or change the spec.
- `ReviewHistoryItem.actorId` becomes nullable: a breaking change for any other consumer; typecheck passes here.

## Traceability

```
✓ AC-018.1  NeedsUpdateTab.test.tsx
✗ AC-018.2–AC-018.7  no test (backend Task 28)
✓ AC-018.8  NeedsUpdateTab.test.tsx
✓ AC-018.9  NeedsUpdateTab.test.tsx, AssignUpdateModal.test.tsx
✓ AC-018.10 NeedsUpdateTab.test.tsx, AssignUpdateModal.test.tsx
trace ticket-review (STORY-018): 4/10 acceptance criteria have a test
```

## Issues

Blocking: none.

Non-blocking:
1. N1 `components/NeedsUpdateTable.tsx:127` — `preserveSelectedRowKeys: true` keeps off-page selections, contradicting "per page" in the PR body, and the user can submit ids they cannot see. Fix: drop it (and clear selection on page or sort change), or reword the PR.
2. N2 `pages/NeedsUpdateTab.tsx:62` — after a refused Withdraw or Still right, selection is not reconciled with the refreshed list; the next attempt can hit 404 or 409 on stale ids. Fix: filter `selectedIds` against the new rows.
3. N3 `mocks/needs-update-handlers.ts:237,285` — still-right and unpublish check 404, 403, 409 ticket by ticket, so the status depends on id order. The contract says the whole batch is validated; settle the order in Task 28.
4. N4 `StillRightModal.tsx` — the 1,000-character limit (`rules.maxLength`) has no test; the E19 test covers only blank and HTML text. Add an over-limit case (MSG02).
5. N5 `pages/NeedsUpdateTab.tsx:19` — `UUID_PATTERN` and the Department `Select` duplicate `ReviewQueueToolbar` and the queue page; the page also imports CSS modules of two other components. Extract when Task 30 touches these files.

Not covered by a test: the Review History display of a NEEDS_UPDATE decision with a null actor (AC-018.6; backend plus Task 30 or a history test).

## Test Report

Run in this review: `npx vitest run src/features/review src/shared/messages` (20 files, 380 passed, 0 failed), `npx tsc --noEmit` (0), `npx eslint src/features/review src/shared/messages` (0), `npx prettier --check openapi src/features/review src/shared/messages` (0), `npm run generate:api` (0, no diff). The developer's full-suite result (135 files, 2133 tests) was not re-run, and no code changed after it. `npm run build` is left to CI. See `task-29-review-needs-update-tab-test-report.md`.
