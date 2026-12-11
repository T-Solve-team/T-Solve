---
module: tracker
feature: countdown-schedule
task: 32
verdict: pass
attempt: 2
date: 2026-12-11
reviewer: harnessclaude-reviewer
---

# Review: tracker — Task 32: Countdown schedule, working time and pause (STORY-018, KAN-544, PR #528)

Attempt 2 verdict: **APPROVE** (frontmatter `pass`). Attempt 1 was REQUEST_CHANGES (`fail`); its text follows the
attempt-2 section. Proposed status: `passing`; not changed (the card did not ask).

# Attempt 2 (re-review of commit c67bba8b)

Scope: the fix commit `17daff87..c67bba8b` against attempt-1 findings 1-4. I did not re-run tests (Maven is not on
this machine's PATH); I rely on the card: unit 4512/4512, `SuggestionResultRepositoryIT` + `IssueAssist*IT` 33/33. I read
the code and the new tests.

| # | Attempt-1 finding | Result | Evidence |
|---|-------------------|--------|----------|
| 1 | Resume could shift twice under two ticks | FIXED | `CountdownPauseRepository.findBySingletonTrueForUpdate` (`PESSIMISTIC_WRITE`, `SELECT ... FOR UPDATE`); `CountdownServiceImpl.resumeAndShift` takes it inside `transactions.run` and re-checks `isPaused()` after the lock |
| 2 | Unbounded full-entity scans | FIXED | interface projections `PendingCountdown` / `RunningCountdown`; the pending scan pages by `id > :afterId` (200 per page; the cursor strictly increases, so it ends) |
| 3 | Claim used a stale row | FIXED | `claimCountdown` now needs `outcome = WAITING_FOR_REPORTER` and `countdown_due_at <= :now`; the service stops a non-waiting row before claiming; IT `claimSkipsAnAnsweredRow_row_86` covers answered and shifted rows |
| 4 | Stop-check outage counted an attempt | FIXED | inner `catch (JiraUnavailableException)` around `stopCheck.check` only releases the claim; test `releasesWithoutCountingAttemptWhenStopCheckJiraUnavailable…` |

## Questions asked

**Does `PESSIMISTIC_WRITE` on the singleton row serialise two ticks when the pause row exists?** Yes. Tick B's
`SELECT … FOR UPDATE` blocks on the row until tick A commits. Under PostgreSQL READ COMMITTED it then re-evaluates the
row and gets the committed version (`paused_since` null, causes cleared). B runs in its own transaction with a new
persistence context, so Hibernate hydrates from that result, not from a cached copy. `isPaused()` is false, B returns
before reading the running rows, and the shift happens once. The lock, the clear and the shifts share one transaction,
so a shift failure rolls the clear back too. The Jira probe runs before the transaction, so no HTTP call holds the row
lock. `resumeShiftsOnlyOnceForTwoTicks_AC_018_6` is a real two-thread run against PostgreSQL with the real transaction
proxy (`CountdownTestFactory.withRealTransactions`) and a barrier, so both ticks have probed before either resumes. It
asserts one shift for a REMINDER_DUE row and a PENDING row. Caveat: with the lock removed the test fails only when the
second tick reads the running rows after the first commit, so it is timing-dependent in the broken direction (it never
fails a correct build). Acceptable.

**No pause row yet — can two ticks both insert one?** No. `findBySingletonTrueForUpdate` returns empty and resume
returns (nothing to resume), so the resume path never inserts. The insert paths (`recordSuspended`,
`recordJiraLostAndClearSuspended`, `pauseForJira401`) read without a lock and use `orElseGet(unpaused)`, so two ticks
can both try to insert. But `tracker_countdown_pause.singleton` is `BOOLEAN NOT NULL DEFAULT TRUE UNIQUE CHECK (singleton)`
(changeset 075 line 70; `countdownPauseTableEnforcesSingletonRow` passes), so the second insert fails and there is never
a second row. The only consequence is that the losing tick ends with an exception (finding 5).

## Remaining findings (none blocking)

5. **LOW — `CountdownServiceImpl.java` `recordSuspended` / `recordJiraLostAndClearSuspended` / `pauseForJira401`:** the
   losing tick of a first-insert race throws `DataIntegrityViolationException` out of `tick`. Benign (the row exists, the
   next tick is the retry, the job handler logs the class). In `pauseForJira401` the exception is thrown inside a catch
   block and its transaction also holds `releaseClaim`, so that claim stays for 12 minutes. Optional fix: catch
   `DataIntegrityViolationException` in those three methods and re-read the row. Add one unit test with a throwing `save`.
6. **INFO — the three mark paths read the pause row without the lock and save the whole entity.** A mark racing a resume
   could write back stale cause values. It needs one tick to decide "suspended / Jira lost" while another decides
   "recovered" for the same Workspace, and the next tick corrects it. Using `findBySingletonTrueForUpdate` there too would
   remove it; not required.
7. **INFO — carried from attempt 1:** the accepted gap (suspension start unseen until the KAN-240 listener), the Task
   33-35 contract notes (clear `countdown_claimed_until` when a step advances; 403/404 on a deleted Issue retries every
   tick) and the Task 36 tenant-binding check still apply.

Attempt-2 test notes: claim exclusion is now proven in SQL for state, outcome, due time and expiry; two-worker exclusion
of one due row is still proven by the conditional UPDATE test, not by two live ticks (fine). No unit test for the
first-insert race (finding 5). Traceability unchanged: 7/8, the ✗ (AC-018.2) is the cross-module id clash and is Task 35's.

---

# Attempt 1 (REQUEST_CHANGES) — kept for the record

Reviewed `origin/main...HEAD` against spec STORY-018 (AC-018.1..018.8), design "STORY-018: the countdown", OD6/OD7,
TR4/TR5, AC-021.7, changeset 075 and `backend/AGENTS.md`. Jira calls all run outside transactions; DB writes of pause and
resume sit in short transactions through `CountdownTransactions`; the claim is a conditional update with state and expiry;
overlapping causes keep the first `paused_since`; a gap with no cause shifts nothing; no `WorkingHours` bean returns
before anything starts; the no-op collaborator signatures fit Tasks 33-35. CountdownPauseListener is absent on purpose
(KAN-240). Maven was not available, so the card's result (unit 4504, ITs 30) was relied on.

| Criterion | Result (attempt 1) | Detail |
|-----------|--------|--------|
| Functionality | fail | Resume could shift twice under two concurrent ticks (finding 1) |
| Completeness | pass (accepted gap) | Suspension start seen only by the `isSuspended()` backstop until the KAN-240 listener exists |
| Correctness | pass (by report) | Card: unit 4504, IT 30 |
| Integration | pass | `tick(Instant)` fits Task 36; no-op signatures fit Tasks 33-35 |

Stage 1 (STORY-018): AC-018.1/.3/.6/.7 and AC-021.7 PASS for this task's part; AC-018.4/.5 wiring PASS (checks are
Task 33); AC-018.2/.8 belong to Task 35 (trace ✗ for AC-018.2 is only the cross-module id clash).

Attempt-1 findings (all fixed in attempt 2):
1. MEDIUM — `CountdownServiceImpl.java:218-254`: plain unlocked read of the pause row, so two ticks could shift twice. Fix: lock the row, re-check `isPaused()`.
2. LOW — `CountdownServiceImpl.java:237-248`, `:257`: unbounded full-entity loads, one UPDATE per row. Fix: projections, page the pending scan.
3. LOW — `CountdownServiceImpl.java:291-317`: the claim did not re-check `due_at` or `outcome`; the row was stale after the claim. Fix: add both to the claim.
4. INFO — contract for Tasks 33-35: a stop-check `JiraUnavailableException` was counted as an attempt (design says release only); steps must clear `countdown_claimed_until`; 403/404 retries forever; Task 36 must bind the tenant (`tick` has no guard).

Accepted gap (user decision): without `CountdownPauseListener`, a Suspended Workspace's tick never runs, so the
suspension pause does not shift anything in production until KAN-240's listener lands; the lost-Jira cause works. Keep
the listener as a tracked follow-up and do not call AC-018.6 fully delivered before it exists.

Attempt-1 test weaknesses (now partly closed): no concurrent-resume test and no real `@Transactional` proxy in unit
tests (closed by the new IT); mocked rows with lenient stubs; no test that a non-401 `selfAccountId` failure keeps the pause.

## Traceability

`bun harnessclaude/hooks/sdd.ts trace tracker STORY-018`: ✓ AC-018.1, 018.3, 018.4, 018.5, 018.6, 018.7, 018.8;
✗ AC-018.2 (ambiguous: another module's spec has the same id; Task 35's criterion). 7/8.

## Test Report

From the card, not re-run by me: attempt 1 unit 4504 / IT 30; attempt 2 unit 4512 / `SuggestionResultRepositoryIT` +
`IssueAssist*IT` 33. No separate test-report file written.
