---
module: notification
feature: pr-520 (needs-update-key)
task: KAN-557 BUG-445
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
---

# Review: notification — PR #520 (KAN-557), Needs update key from the move time

Range: `origin/main...HEAD` (1 commit, fff83c29). Verdict: APPROVE, no blocking findings.

## Summary
`TicketsNeedUpdateEvent` now carries `movedAt`. `NeedsUpdateNoticesImpl.of(ids, movedAt)` puts that instant in `NeedsUpdateNotice.movedAt`, and `NeedsUpdateNotifier` builds the key `needs-update:<movedAt>` from it. The key no longer depends on `ticket.updated_at` read after commit. Matches notification AC-001.3 (same key for the same recipient, type and target stores one notification) and D2 (a stable occurrence value as the event key, reused on retry or replay).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | PASS | The key is fixed when the event is published, so a later write to the Ticket (e.g. `assignUpdate`) or a replay gives the same key. |
| Completeness | PASS | The one publisher and the one listener are both changed. No other main code uses the event or `NeedsUpdateNotices`. |
| Correctness | PASS (not re-run by me) | The card gives unit 4437/4437 and ITs 49/49. `mvn` is not on this shell's PATH (exit 127), so I could not re-run the five changed unit test classes. Judged by reading. |
| Integration | PASS | Interface change is internal (record and service interface); no REST/OpenAPI or frontend use. |

## Checks asked for

1. **Instant is the one the move writes.** `TicketTransitions.move(tickets, to, at)` calls `ticket.moveTo(to, at)` (`Ticket.java:290-295` sets `updatedAt = at`) and then `new TicketsNeedUpdateEvent(ids, at)` (`TicketTransitions.java:38`). Same variable, same value, one batch one instant. PASS.
2. **Publishers and listeners (all of backend/src/main).** The only `new TicketsNeedUpdateEvent` is `TicketTransitions.java:38`. The only listener is `NeedsUpdateNotifier.java:47`. The only caller of `NeedsUpdateNotices.of` is the notifier (`:50`); `UpdateAssignedNotifier` uses its own `notices.of(ticketId)` of another interface. Every `transitions.move(..., NEEDS_UPDATE, ...)` caller (`TicketReportServiceImpl:79,99`, `UpdateSolutionServiceImpl:172,192`, the decision service via `to`) passes a real instant (`now` or `clock.instant()`), so `movedAt` is never null. PASS.
3. **A later move gets a new key.** Each move passes its own `at` from the clock and `moveTo` rejects a repeat move to the same status (MSG06), so a second move to Needs update needs an intervening status change and a later instant. Different instants give different keys. Only a clock that returns the same instant twice (fixed test clock) would collide; that is not a production case. PASS.
4. **Tests named BUG-445.** `NeedsUpdateNoticesImplTest.usesThePassedMoveTimeInsteadOfTicketUpdatedAt_BUG_445` sets `updatedAt` to a later value than `movedAt` and expects `movedAt` in the notice; with the old code (`ticket.getUpdatedAt()`) it would get the later value and fail (the old signature also does not compile with it). `NeedsUpdateNotifierTest.usesTheMoveTimeCarriedByTheEventAsTheKey_BUG_445` runs the real `NeedsUpdateNoticesImpl` into the notifier and checks the key `needs-update:<movedAt>` with a later `updatedAt`; same reasoning. Both are real regression tests by reading; I did not revert the fix and run them. The publisher side is covered by the changed `verify(events).publishEvent(new TicketsNeedUpdateEvent(ids, NOW/AT))` assertions in `TicketReportServiceTest`, `TicketStatusAssistTest`, `UpdateSolutionServiceTest` (plus a new one at `TicketReportServiceTest:221`).
5. **Bug-log row.** `docs/bug-log.md` header has 14 columns (ID, Found on, Found by, Detected at, Owner, Area, Severity, Summary, Steps, Status, Jira, Fixed in, Test, Notes); the BUG-445 row has 14 cells in that order, status Fixed, test name matches the real test. PASS.

## Traceability
Spec ids touched: notification AC-001.3 (dedupe by key), AC-001.1 and AC-001.5 (existing notifier tests, updated for the new signature). BUG-445 tests above add the missing coverage of the key's source.

## Issues

CRITICAL: none.

Informational:
- `backend/src/main/java/vn/tsolve/ticket/event/TicketsNeedUpdateEvent.java:12` (Low) — `movedAt` has no null check; a future publisher passing null would produce the key `needs-update:null`, which collapses all such moves. Fix: `Objects.requireNonNull` in a compact constructor. Not needed now, all callers pass an instant.
- `NeedsUpdateNoticesImpl.java:30` (Info) — a Ticket moved on and then back to Needs update before the listener runs would be notified with the first event's `movedAt` for the second move too (both events carry their own instant, so each stays correct; only the "still in Needs update" filter is shared). Acceptable, no change.

## Assumptions made
- Key text keeps the `Instant.toString()` form, as before; the in-memory instant may carry more precision than the stored `updated_at`, which is fine because it is now the single source for the key.

## Test Report
Not re-run: card reports unit 4437/4437 and ITs 49/49 for the same head; `mvn` was not available in this shell, so no independent run of the changed test classes (exit 127). No test report file written.
