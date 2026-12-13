---
module: tracker
feature: pr-543-countdown-lows
task: KAN-544
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer
---

# Review: PR #543 (BUG-455, BUG-456, BUG-457), attempt 2

## Summary
Reviewed commit 755a9656 (`git show`) against the attempt 1 findings. Tests were not re-run by the reviewer; the card reports 564 unit + 33 IT green.

## Attempt 1 findings
- Lock-order inversion in `pauseForJira401`: closed. The pause row is now locked and saved before `releaseClaim`, the same order as `resumeAndShift`.
- Failing rows taking a handled slot every tick: closed. `recordAttemptAndHoldUntil` sets `countdown_claimed_until = now + 15 min x min(attempts+1, 16)`, and the paging queries exclude rows whose claim is still in the future. The back-off stays below the 4-hour cap.
- Failed AutoClose read rescanned every page: closed. It is cached as disabled for the tick.
- Notifier after `handOver`: pre-existing and left as is (informational).

## Checks on the new change
- Close step third-failure hand-over is still reachable. Attempt 1 is held 15 min and attempt 2 is held 30 min. The third tick, after about 45 min, sees `countdown_attempts` = 2, so `attempt` = 3 triggers `handleCloseFailure`. The attempts are only read when the claim has expired.
- The back-off uses the claim column, so `claimCountdown` works again once `retryAt` passes. The reminder success path resets the attempts to 0 (repository line ~274), so the back-off does not carry over.

## Remaining findings
- LOW: a REMINDER_DUE row that keeps failing is still retried every 4 hours with no hand-over. The spec is silent on the reminder step, so this is bounded and acceptable. Decide it in a follow-up if wanted.
- LOW: if `recordAttemptAndHoldUntil` itself fails, the claim expires after 12 minutes. This is acceptable.
