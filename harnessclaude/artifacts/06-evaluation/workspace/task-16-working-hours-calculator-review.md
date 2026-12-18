---
module: workspace
feature: working-hours-calculator
task: 16
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: workspace — Task 16: Working hours types and working-time arithmetic

## Summary

APPROVE. The three port types match the Interface Contracts block exactly (signatures, package `vn.tsolve.common.workspace`). `WorkingTimeCalculator` follows WH5 (local-date walk, `ZonedDateTime.of` windows). I hand-checked the arithmetic and found no off-by-one for AC-018.4 to AC-018.8. One non-blocking finding: the WH6 bound can still fire for valid settings in a corner case (F1). `WorkingTimeCalculatorTest` passes: 18 tests, 0 failures (`mvn -q test -Dtest=WorkingTimeCalculatorTest`, exit 0). I did not run spotless or the full suite. The card asks for `mvn spotless:check` and a full `mvn verify` on CI.

## Hand-checked cases (default 08:00–17:00 Mon–Fri, Asia/Ho_Chi_Minh unless stated)

| Case | Computation | Code result |
|---|---|---|
| Fri 16:00 + 8 h | 1 h Fri, 7 h left, Mon 08:00 + 7 h | Mon 15:00 (matches AC-018.8) |
| Mon 15:00 + 16 h | 2 h Mon, 14 h left; Tue 9 h, 5 h left; Wed 08:00 + 5 h | Wed 13:00 (matches AC-018.8). From Fri 16:00 the same 16 h gives Tue 14:00; the spec's 16 h case starts from Monday 15:00. |
| `from` inside a window (Mon 09:30 + 1 h) | `effectiveStart` = `from` | 10:30 |
| Ends exactly at window end (Mon 16:00 + 1 h) | `remaining <= available` returns `effectiveStart + remaining` | 17:00 the same day, not the next start (WH-E11) |
| `from` = 17:00 | `!effectiveStart.isBefore(windowEnd)` skips the day | next window start (WH-E9) |
| `from` on a non-working day | the weekday check skips it | next window start (WH-E8) |
| Berlin 01:00–04:00, spring day | 01:00 CET to 04:00 CEST | 2 h |
| Berlin 01:00–04:00, autumn day | 01:00 CEST (not in the overlap) to 04:00 CET | 4 h |
| Window ending 23:30 | `ZonedDateTime.of(date, 23:30)` | fine; `LocalTime` has no 24:00 problem, so the last allowed end is 23:30 |
| Berlin 02:00–02:30 on the spring day | Both times are in the gap, so both shift +1 h to 03:00–03:30 | the window stays 30 min, not zero (see I1) |
| Berlin 02:30–03:00 on the spring day | start becomes 03:30 CEST, end 03:00 CEST | `!windowEnd.isAfter(windowStart)` skips it; zero |
| 30-min window, one weekday, very large time | see F1 | the bound can be too small |

## Criteria

| Criterion | Result | Detail |
|---|---|---|
| Functionality | pass | AC-018.4 to AC-018.8 hold in the hand checks and the tests. |
| Completeness | pass | All files of Task 16 exist. Both `plus` and `between` handle null, negative and degenerate settings with `IllegalArgumentException`. |
| Correctness | pass | 18/18 tests pass. The Saturday-only 30-min test (start after the window, 50 h) needs day 706 of a bound of 707, so it fails if the bound is `7×n` (700). That is a real off-by-one guard. |
| Integration | pass | `WorkingHours`, `WorkingHoursSettings` and `WorkspaceSuspension` match the contract. The record copies `weekdays` into an unmodifiable `EnumSet`. The `common/` types have no logic beyond the record's constructor. |

## Traceability (`sdd.ts trace workspace STORY-018`, AC-018.4 to .8)

```
✓ AC-018.4  WorkingTimeCalculatorTest.java
✓ AC-018.5  WorkingTimeCalculatorTest.java
✓ AC-018.6  WorkingTimeCalculatorTest.java
✓ AC-018.7  WorkingTimeCalculatorTest.java
✓ AC-018.8  WorkingTimeCalculatorTest.java
```

I read the tests: each names a case that checks the AC (zero time, Sat 10:00 +1 h, 18:00 +1 h, 16:00 +1 h, null and negative arguments, weekend, in-window, multi-week, `to <= from`, `from` at end, Berlin spring and autumn, default X and Y, WH6 termination).

## Issues

None blocking. The findings below are non-blocking.

1. **F1 (Low-Medium, non-blocking) — WH6 bound can fire for valid settings.** `WorkingTimeCalculator.java:110-122` (used at `:37` and thrown at `:58`).
   - The bound `7×ceil(workingTime ÷ window) + 7` allows for the one zero-length window a gap can produce, but not for one such window per year.
   - Example: `SUNDAY` only, `02:30–03:00`, `Europe/Berlin`. Both are valid under AC-016.4 to AC-016.7, and each spring change day has a zero-length window. A `workingTime` of about 27 h or more (more than 52 windows, so a span over a year) crosses two change days. It needs about `6 + 7(n+2)` days against a bound of `7n+7`, and `plus` throws `IllegalStateException`.
   - It only happens for a 30-minute window that overlaps the gap, on the zone's change weekday. It contradicts the design claim that the bound always suffices.
   - Fix: add one week per year of span, for example `maxDays = 7*windows + 7 + 7*(windows/52 + 1)`. Or drop the day bound and stop at `LocalDate.MAX`. Add a test for the Sunday-only Berlin case.

2. **F2 (Low) — an enormous `workingTime` effectively hangs or throws the wrong type.** `WorkingTimeCalculator.java:121`, `:39`.
   - `Duration.ofSeconds(Long.MAX_VALUE)` gives a bound of about 10^16 days. The loop runs for practically ever, or ends in `DateTimeException` at `LocalDate.MAX`, or in `ArithmeticException` from the `Math.*Exact` calls.
   - Callers pass SLA-sized values, so this is unlikely. Consider rejecting beyond a cap (for example 100 years of working time) with `IllegalArgumentException`.

3. **I1 (Informational) — a window wholly inside a gap is shifted, not dropped.** `:43-44`.
   - `02:00–02:30` on the Berlin spring day counts as 03:00–03:30 (30 min). This is what WH5 says (`ZonedDateTime.of` moves a time in the gap forward), so it is not a defect. But the task text says "a DST gap makes zero-length", which is true only when the shifted end is not after the shifted start (for example `02:30–03:00`, `02:00–03:00`). No test covers a zero-length window. Add one, because it protects the `!windowEnd.isAfter(windowStart)` guards at `:45` and in `between`.

4. **I2 (Informational) — test gaps (not a failing AC).**
   - DST tests use hour-aligned `between` and `plus` only.
   - There is no `plus` test whose `from` is inside a window and crosses to the next day.
   - There is no test of a window ending at 23:30.
   - There is no test of the autumn overlap when the window start lies inside the overlap (for example `02:00–03:00`). The code picks the earlier offset, per WH5.

## Test Report

`D:/apache-maven-3.9.9/bin/mvn.cmd -q test -Dtest=WorkingTimeCalculatorTest` in `backend/`: exit 0, `Tests run: 18, Failures: 0, Errors: 0, Skipped: 0` (surefire report). I did not run the full suite or `spotless:check`, which the card assigns to CI.

**Proposed status:** `passing` (no status was changed).

**Assumption made:** I treated the design's WH6 text ("the bound always suffices") as a claim to verify. The finding stays non-blocking because it needs a 30-minute window that overlaps a DST gap on the zone's change weekday, and a span over a year.
