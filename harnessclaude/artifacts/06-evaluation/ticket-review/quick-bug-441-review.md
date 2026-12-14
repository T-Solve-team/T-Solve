---
module: ticket-review
feature: quick-bug-441
task: 0
verdict: pass
attempt: 1
date: 2026-12-14
reviewer: tsolve-code-reviewer
---

# Review: ticket-review — Quick change BUG-441 (KAN-514), branch fix/KAN-514-review-events-heartbeat-wait

## Summary
Read-only review of `git diff origin/main..HEAD`. The change touches only `ReviewQueueEventsIT.java` (test) and one `docs/bug-log.md` row. No production code changed. The main session ran ReviewQueueEventsIT: 18 tests, 0 failures. I ran no tests myself.

## Checks
| Check | Result |
|-------|--------|
| New `HEARTBEAT_WAIT_MS = 15_000` (`ReviewQueueEventsIT.java:93`); `WAIT_MS = 5_000` unchanged (line 91) | pass |
| `awaitHeartbeat()` is the only helper changed (line 176). Its only caller is line 308, the heartbeat test | pass |
| Second wait in that test (line 311) uses `HEARTBEAT_WAIT_MS`. It waits for a later heartbeat, so a longer deadline only tolerates scheduler delay | pass |
| `awaitOpen()` (lines 179, 251, 287, 446) still uses `WAIT_MS` on its own latch (line 252). The BUG-186 "stream opens quickly" check (`isLessThan(WAIT_MS)`, line 321) is unchanged | pass |
| Assertions kept: content type `text/event-stream`, a second `:hb` strictly after the first, `eventNames()` zero | pass |
| A heartbeat that never arrives still fails, after 15 s instead of 5 s, so a real "no heartbeat" defect is not hidden | pass |
| Test renamed with a `_BUG_441` suffix; the bug-log row names it | pass |
| bug-log row: Fixed, branch, test name, 16 pipe-split fields, same as neighbours; only that one line changed in the diff | pass |
| Other BUG-441 row (PR #508): `grep BUG-441 docs/bug-log.md` finds only one row on this branch (line 466), and the diff touches nothing else | note |

## Findings
No CRITICAL issues.

Informational:
1. `backend/src/test/java/vn/tsolve/review/ReviewQueueEventsIT.java:93` — 15 s is 15 times the 1 s heartbeat. Generous, but it only costs time on failure. Fine.
2. `docs/bug-log.md:466` — the Notes cell says "second heartbeat waits 15 s", but the first heartbeat wait also moved to 15 s. Cosmetic.
3. Judgment call: the fix widens a timing tolerance; it does not remove the CI load behind the flake. If it recurs, look at the heartbeat scheduler instead of raising the wait again.
4. I could not find a second BUG-441 row on this branch (the task said one exists for PR #508). Check that the duplicate number is not a merge artifact on main. This diff does not touch it.

## Test Report
Not re-run (the card gives the green ReviewQueueEventsIT run). Static check of the diff only.
