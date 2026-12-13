---
module: ticket-review
feature: review-needs-update-signals
task: 27
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: ticket-review — Task 27: review-needs-update-signals

## Summary
Independent review of AC-017.1 to AC-017.8 at `main` `f6fcd12c` (PR #454, KAN-548). `NeedsUpdateSignalListener` (AFTER_COMMIT) catches and logs only the Ticket UUID and the exception class, then calls `NeedsUpdateSignalService.check` (REQUIRES_NEW). `check` locks the Ticket, stops unless it is Published, counts ratings and distinct wrong-mark Resolvers since the last STILL_RIGHT, applies the Project thresholds over the environment defaults, and moves the Ticket through `TicketReportService.moveToNeedsUpdate` with the signal text and no user. `NeedsUpdateDefaults` validates the four variables at start. All eight criteria are implemented and have tests that check them. Targeted tests: 30 (18 + 7 unit, 5 integration), 0 failures. No Critical or High finding; two Low findings. **Verdict: pass.** The earlier combined review of Tasks 27 and 28 (`task-27-28-needs-update-backend-review.md`) was read after the code and agrees.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-017.1: ratings counted by `updated_at` after `findLastStillRightAt`; low rate is `helpful < threshold × total` in `BigDecimal` with `total >= minRatings` (`NeedsUpdateSignalServiceImpl.java:80-81,96-101`), so the E10 boundaries have no rounding error. AC-017.2: wrong marks are read from `max(lastStillRight, now − wrongDays)` and counted as distinct Resolvers (`:86-90`). AC-017.3: `moveToNeedsUpdate(ids, null, "T-Solve", reason)` stores one NEEDS_UPDATE decision with `reviewer_id` null (`TicketReportServiceImpl.java:86-109`) and the reasons "Low helpful rate: 2 of 6" and "Marked wrong by 2 Resolvers in 30 days". AC-017.4: `check` returns when the status is not PUBLISHED (`:62-64`). AC-017.5: `NeedsUpdateDefaults` reads the four variables, uses 0.5, 5, 2 and 30 when unset or blank, and throws `IllegalStateException` naming the variable for a bad value. AC-017.6, AC-017.8: `NeedsUpdateThresholds` and `SuggestionWrongMarks` are ports; an empty answer falls back to the defaults. AC-017.7: the listener runs after the commit of the rating, so a failing check cannot undo it; the log carries the Ticket UUID and the exception class only. |
| Completeness | pass | AC-017.1 to .8 and E7 to E14 map to tests. `.env.example` and `application.yml` carry the four keys. Events `TicketRatingChangedEvent` and `SuggestionMarkedWrongEvent` exist; the wrong-mark publisher is now live (`WrongMarkServiceImpl.java:88`). |
| Correctness | pass | 30/30 targeted tests; spotless passed. |
| Integration | pass | `lockForReview` accepts the internal id or the public id, so the id in the triage event works. `check` is the only writer of the status here and re-reads the status under the lock, so concurrent ratings give one decision (E7 test). The search module does not yet publish `TicketRatingChangedEvent` (no publisher on main), so the rating path is reachable only from tests until `search` does; this is a known dependency in the plan, not a defect of this task. |

### Stage 1 — Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-017.1 | PASS | `NeedsUpdateSignalIT.movesPublishedTicketOnLowHelpfulRateAndIgnoresOldRatings_AC_017_1_AC_017_3_E9`; unit boundaries in `NeedsUpdateSignalServiceImplTest` |
| 2 | AC-017.2 | PASS | `movesPublishedTicketOnWrongMarksAndRespectsStillRightAndWindow_AC_017_2_AC_017_3_E9` |
| 3 | AC-017.3 | PASS | same two ITs assert `reviewer_id` null, `reviewer` "T-Solve" and the exact reason text |
| 4 | AC-017.4 | PASS | `doesNotChangeNonPublishedTickets_AC_017_4_E11` |
| 5 | AC-017.5 | PASS | `NeedsUpdateDefaultsTest` (18 cases: defaults, blank, bounds, each bad value names its variable) |
| 6 | AC-017.6 | PASS (weak, see Low 1) | `NeedsUpdateSignalServiceImplTest.standInThresholdsAndWrongMarksReturnEmpty_AC_017_6_AC_017_8` |
| 7 | AC-017.7 | PASS | `keepsCommittedRatingWhenSignalCheckFailsAndLogsOnlyTicketUuid_AC_017_7_E8` |
| 8 | AC-017.8 | PASS (weak, see Low 1) | same test plus `appliesPartialProjectThresholdsOverEnvironmentDefaults_AC_017_5_AC_017_8_E13` |

## Traceability
```
  ✓ AC-017.1  backend/src/test/java/vn/tsolve/review/service/impl/NeedsUpdateSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/review/NeedsUpdateSignalIT.java
  ✓ AC-017.2  backend/src/test/java/vn/tsolve/review/service/impl/NeedsUpdateSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/review/NeedsUpdateSignalIT.java
  ✓ AC-017.3  backend/src/test/java/vn/tsolve/review/service/impl/NeedsUpdateSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/review/NeedsUpdateSignalIT.java
  ✓ AC-017.4  backend/src/test/java/vn/tsolve/review/service/impl/NeedsUpdateSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/review/NeedsUpdateSignalIT.java
  ✓ AC-017.5  backend/src/test/java/vn/tsolve/review/service/impl/NeedsUpdateSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/review/config/NeedsUpdateDefaultsTest.java
  ✓ AC-017.8  backend/src/test/java/vn/tsolve/review/service/impl/NeedsUpdateSignalServiceImplTest.java
  ✓ AC-017.6  backend/src/test/java/vn/tsolve/review/service/impl/NeedsUpdateSignalServiceImplTest.java
  ✓ AC-017.7  backend/src/test/java/vn/tsolve/review/service/impl/NeedsUpdateSignalServiceImplTest.java, backend/src/test/java/vn/tsolve/review/NeedsUpdateSignalIT.java
trace ticket-review (STORY-017): 8/8 acceptance criteria have a test
```

## Issues

No Critical or High finding.

1. **LOW (test depth, AC-017.6 and AC-017.8): the "stand-in" test asserts a lambda, not production code.** `NeedsUpdateSignalServiceImplTest.java:153-170`. The stand-in classes were removed when `project` (`ProjectNeedsUpdateThresholds`) and `triage` (`SuggestionWrongMarksImpl`) implemented the ports, so the test builds `projectId -> ProjectThresholds.EMPTY` itself and proves only that the service falls back to the defaults. That is the real behaviour AC-017.8 needs, but the test name now describes classes that do not exist. Fix: rename it to say "empty port answers use the defaults", and let the criterion live in the real adapters' tests.
2. **LOW (robustness): a failed check is not retried.** `NeedsUpdateSignalServiceImpl.java:88` reads the wrong marks after the rating check. If that read throws, the rating signal has already been tested (so it is not lost), but the wrong-mark signal is dropped: the listener logs the UUID and nothing re-runs the check until the next rating or mark. This matches AC-017.7 (the rating or mark is kept, the failure is logged) and the event-driven D-R4; consider a periodic re-check only if missed signals matter.

Assumptions made (no user available):
- The missing `search` publisher is a dependency listed in the plan ("works and is tested without them"), so it is not a finding of this task.
- Security: the listener and the service take no user input; the log line has the UUID and the class name only; the decision text holds counts, no user text.

## Test Report
See `task-27-review-needs-update-signals-test-report.md`. Summary: `NeedsUpdateSignalIT` 5/5, `NeedsUpdateSignalServiceImplTest` 7/7, `NeedsUpdateDefaultsTest` 18/18; spotless passes.
