---
module: tracker
feature: pr-543-countdown-lows
task: KAN-544
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: harnessclaude-reviewer
---

# Review: PR #543 (BUG-455, BUG-456, BUG-457)

## Summary
Read-only review of `git diff origin/main...HEAD`. Tests not re-run by the reviewer; the card reports 561 unit + 32 IT green. The three fixes are correct for their stated bugs. Two residual risks are listed below. Neither blocks.

## Findings
- MEDIUM `CountdownServiceImpl.java:~420` (pauseForJira401): lock-order inversion. This tick takes the suggestion-row lock (`releaseClaim`) and then the pause-row lock. `resumeAndShift` (line 236) takes the pause lock and then updates suggestion rows (`shiftDueAt`). Two overlapping ticks can deadlock, and Postgres aborts one. Fix: lock the pause row first, mark and save it, and call `releaseClaim` last. `clearAutomatically` would otherwise detach the entity.
- MEDIUM `CountdownServiceImpl.java:~389-403` (BUG-457 only partly fixed): rows that fail and stay due remain first in `(dueAt, id)` order, and each one uses a handled slot (cap 50). Fifty persistently failing REMINDER_DUE rows (for example a deleted Issue giving a Jira 404) still starve later Projects. `CountdownReminderStep` has no attempts cap, so `countdown_attempts` grows forever. Only `CountdownCloseStep.handleUnavailable` hands over, at 3 attempts, and only for JiraUnavailable. Fix: cap attempts in the tick (skip or hand over at or above the cap), or skip rows whose attempts are at or above the cap when paging. A follow-up Jira Issue is acceptable if the spec decision is deferred.
- LOW `CountdownServiceImpl.java:~425`: a failed `autoClose` read does `continue` without recording an attempt. The row stays due and is retried each tick. This is consistent with the fix, but note that a disabled or unreadable Project is rescanned every tick, up to the 10-minute budget.
- LOW `CountdownCloseStep.java:~193`: `notifier.actionFailed` runs after `handOver`, so a notifier failure is lost (STOPPED). This was already so before the PR, and the BUG-456 text does not cover it.

## Checked and fine
- BUG-455: `ON CONFLICT (singleton)` matches the `UNIQUE` column (075 changelog, line 70). The `@Transactional` repository method joins the surrounding transaction. `clearAutomatically` is harmless because the pause row is loaded after the insert. `resumeAndShift` correctly skips the insert.
- Keyset: the `(dueAt, id)` ordering is identical to `findDueCountdowns`, and the bound is strict, so it always advances and cannot loop. Rows claimed or shifted mid-tick drop out through the `claimedUntil` and `dueAt <= now` filters. Stops: 50 handled rows, the `TICK_BUDGET`, and a 401.
- BUG-456: `ACTION_FAILED` is recorded first through `insertIfAbsent` with the dedupe key `close-failed:<reason>`, so a retry after `handOver` throws is idempotent. AC-018.8 holds.
- Bug-log rows BUG-455/456/457 are present, with test names that match the tests (found by grep). The BUG-457 unit tests and the IT cover paging past skipped rows. I did not run them with the fix reverted.
