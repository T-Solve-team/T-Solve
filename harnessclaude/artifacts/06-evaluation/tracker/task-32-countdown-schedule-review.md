---
module: tracker
feature: countdown-schedule
task: 32
verdict: fail
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
---

# Review: tracker — Task 32: Countdown schedule, working time and pause (STORY-018, KAN-544, PR #528)

Verdict in the reviewer's words: **REQUEST_CHANGES** (frontmatter `fail` = the template's value for "changes needed").
Proposed status: `fixing`. Not changed (the card did not ask).

## Summary

Reviewed `origin/main...HEAD` (branch `feat/KAN-544-tracker-countdown-schedule`) against spec STORY-018
(AC-018.1..018.8), design "STORY-018: the countdown", OD6/OD7, TR4/TR5, AC-021.7, changeset 075 and `backend/AGENTS.md`.
The structure is sound: the Jira calls (`selfAccountId`, `issueState`, steps) all run outside any transaction, and the
DB writes of pause and resume sit in short transactions through `CountdownTransactions`. The claim is a conditional
update with the state and an expiry guard. Overlapping causes keep the first `paused_since`. A gap with no cause shifts
nothing. A missing `WorkingHours` bean returns before anything is started. The three constructor-injected collaborators
are package-private and their signatures fit Tasks 33-35.

One defect blocks: the resume-and-shift is not safe when two ticks run at once. Design says a duplicate tick is
"harmless — claims", but the claim covers due rows only, not the pause row (finding 1). Two lower findings and the
test gaps follow. CountdownPauseListener is absent on purpose (KAN-240); its consequence is recorded as an accepted
gap, not a finding.

Not run by me: Maven is not on this machine's PATH, and the card says unit 4504 / ITs 30 pass, so I rely on that and on
reading the tests. I did not re-run anything; the code is unchanged since the card's result (git status clean).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | Resume can shift twice under two concurrent ticks (finding 1). Everything else in AC-018.1/3/6/7 matches the design. |
| Completeness | pass (with accepted gap) | Suspension start is only seen by the `isSuspended()` backstop until KAN-240's listener exists (see Accepted gap). Reminder/close/stop logic is Tasks 33-35 by design. |
| Correctness | pass (by report) | Card: unit 4504, IT 30 pass. Tests read; weak spots in "Tests that would pass if broken". |
| Integration | pass | `CountdownService.tick(Instant)` fits Task 36. No-op signatures fit Tasks 33-35 (notes below). |

## Stage 1 — spec compliance (STORY-018)

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-018.1 reminder after X working hours | PASS for this task's part (due = `plus(from, X)`); posting is Task 34 | `CountdownServiceImpl:256-277`, test `countsReminderDueAcrossWeekend…_row_92` |
| 2 | AC-018.2 close | Task 35 (no-op `CountdownCloseStep`); trace ✗ is only the cross-module id clash with `workspace`, not a missing test of this task | |
| 3 | AC-018.3 off → stays PENDING; later on → due from the comment; off at due → released | PASS | `:264-270`, `:308-312`; tests `…_AC_018_3`, `_row_89` |
| 4 | AC-018.4 / 018.5 stop | PASS for the wiring (outcome ≠ WAITING → STOPPED; `stopCheck` called after one `issueState`); checks are Task 33 | `:304-317` |
| 5 | AC-018.6 pause / shift | Partial: lost-Jira and backstop built; shift math correct; concurrency defect (finding 1); listener absent (accepted) | `:139-254` |
| 6 | AC-018.7 working-time due | PASS | `:269`; fake `WorkingHours` test |
| 7 | AC-018.8 third failure | Task 35; here only attempts + release on 5xx/timeout and 4xx | `:329`, `:336` |
| 8 | AC-021.7 no body/PII in logs | PASS: only issue key, exception class, status are logged | log calls; test `isolatesUnexpectedRowException…_AC_021_7` |

## Focus points asked

1. **Claim concurrency and expiry.** `claimCountdown` (`SuggestionResultRepository`) is one conditional UPDATE guarded by
   state and `claimed_until IS NULL OR < now`; two workers cannot both get 1. Real SQL is covered by
   `SuggestionResultRepositoryIT.claimsRowConditionallyUntilClaimExpires…`. Expiry uses strict `<` in both the select
   and the claim, so they agree. Gaps: the claim does not re-check `countdown_due_at <= now` or the outcome, and the
   in-memory `row` was read before the claim (finding 3). The pause row has no equivalent guard (finding 1).
2. **Shift math.** `effectivePausedSince()` keeps the first cause; `clearSuspended()` keeps `paused_since` while
   `jira_lost_at` is set; `markJiraLost` does not move `paused_since`; resume computes
   `between(pausedSince, now)` once and applies `plus(due, shift)` / `plus(from, shift)`. Overlap: one shift from the
   first cause to the last clear. No cause → no marker row → no shift. Correct, tests `…_row_90`, `_row_107` check it
   with the real calculator. The one defect is concurrency (finding 1).
3. **Tenant.** The service assumes a bound tenant: it has no tenant argument and all repositories are tenant-bound.
   That matches the design ("in the Workspace of the job"; Task 36's `runInTenant`). Nothing in this PR calls
   `tick`, so there is no wrong-tenant path now. Nothing guards a call outside a tenant; Task 36 must bind before the
   call (Info 5).
4. **No Jira call in a transaction.** Confirmed: `probeJiraConnection`, `issueState` and the step calls are never inside
   `transactions.run`. The class is not `@Transactional`. Repository `@Modifying` methods carry their own short
   `@Transactional`. OK.
5. **No `WorkingHours` bean.** `tick` returns at `:122` before the pause bookkeeping, start and due steps; nothing is
   started and no hours are guessed. Test `startsAndAdvancesNothing…_row_106` plus `IssueAssistContextIT`. One side
   effect: no pause marker is recorded in this state (harmless, no running rows can exist without the bean).
6. **No-op collaborators.** `CountdownStopCheck.check(row, state, account, now) → boolean` (design has three args; the
   extra `now` is fine). `CountdownReminderStep.run(row, state, account, autoClose, workingHours, now)` has what Task 34
   needs (Y from `AutoClose`, time zone from `WorkingHours.current()`). `CountdownCloseStep.run(row, state, account, now)`
   fits Task 35. See Info 4 for two contract points those tasks must meet.
7. **Tests that pass if broken.** See below.

## Issues

### Findings

1. **MEDIUM — `CountdownServiceImpl.java:218-254` (resume) with `CountdownPause.java` / `CountdownPauseRepository.java`:
   two ticks can shift twice.** The pause row is read with a plain `findBySingletonTrue()` (no lock, no `@Version`)
   inside the transaction; `clearAll()` + `save` is an unconditional update. A second tick that read the paused row
   before the first commit, then reads `findRunningCountdowns()` after the first commit, sees already-shifted
   values and shifts again (`plus(due, shift)` is relative to what it read). Window is small but the design relies on
   "a duplicate tick is harmless". Fix: take the pause row with `@Lock(PESSIMISTIC_WRITE)` (a
   `findBySingletonTrueForUpdate`) inside the same transaction and re-check `isPaused()` after the lock (the code
   already re-reads and re-checks at `:220-223`, so the lock is the only missing part), or clear it with a conditional
   update and shift only when it changed 1 row. Add a test that proves the second resume does nothing.
2. **LOW — `CountdownServiceImpl.java:237-248` and `SuggestionResultRepository.findRunningCountdowns/findPendingCountdowns`:
   unbounded, full-entity loads, one UPDATE per row.** `startPendingCountdowns` loads every PENDING row each tick
   (and with AutoClose off for a project they stay PENDING forever, so they are re-read every 15 minutes);
   resume loads every running row and issues a statement each in one transaction. Not N+1 selects, but it grows with
   the number of Issues. Fix (can wait): two bulk `UPDATE … SET countdown_due_at = …` cannot call the working-time
   function in SQL, so keep the loop but project only `id, state, from, due_at` (a small interface projection), and
   page the pending scan.
3. **LOW — `CountdownServiceImpl.java:291-317`: the row is stale after the claim.** `findDueCountdowns` reads `outcome`
   once; the claim does not check `outcome` or `countdown_due_at`. A Reporter answer or a pause shift between select
   and claim runs the step on old data. Tasks 34/35 already use conditional updates (design), so no wrong write is
   possible today, but a reminder could be posted for a row just answered. Fix: add `and r.countdownDueAt <= :now and
   r.outcome = 'WAITING_FOR_REPORTER'` to the claim, or re-read the row after the claim.

### Info

4. **Contract for Tasks 33-35.** (a) A step that advances the row must clear `countdown_claimed_until` (the no-op steps
   leave the row claimed for 12 min, so with them a due row is re-handled — one `issueState` call — on every tick; not
   reachable until Task 36 schedules the tick). (b) The service's blanket `JiraUnavailableException` handler calls
   `recordAttemptAndRelease` also when the exception comes from `stopCheck` (Reporter hand-over outage), which adds to
   `countdown_attempts`; design says that case is only "released", and AC-018.8's "third failure" reads the same counter. Task 33 should catch
   it itself, or the service should not count attempts for stop-check failures. (c) A permanent per-Issue 403/404 is
   retried every tick forever (attempts grow, row never stops); Task 35 owns the third-failure rule, but 404 on a
   deleted Issue should stop or hand over there.
5. **Tenant guard.** `tick` has no assertion that a tenant is bound; Task 36's `CountdownJobHandler` must call it only
   through `runInTenant`. Worth one line in the Task 36 review.
6. **Dead code.** `CountdownPause.markSuspended/markJiraLost` compute `paused_since` from the other cause only when
   `paused_since` is null, which cannot happen with the other cause set; harmless, can go.

### Accepted gap (user decision, not a finding)

The design says a Suspended Workspace "gets no tick, so the start comes from the platform event". Without
`CountdownPauseListener` the only suspension signal is the `isSuspended()` backstop, which a worker that skips
Suspended Workspaces never reaches. So until KAN-240 lands and the listener is added, AC-018.6's Suspended cause
does not shift anything in production; the lost-Jira cause works. Keep the listener as a tracked follow-up (it is in
Task 32's file list) and do not mark AC-018.6 fully delivered before it is done.

## Tests that would pass if broken

- No test of two concurrent resumes (finding 1); unit tests mock the repositories, so the transaction semantics are
  never exercised. `new CountdownTransactions()` in the tests is not a proxy, so `@Transactional` itself is not proven
  (the reflection test `isNotTransactional…` only shows the service class lacks it). One `*IT` of resume against the
  real DB (pause cleared and shifts atomic; a failure in the shift rolls the clear back) would close this.
- `skipsDueRowWhenAnotherTickAlreadyClaimedIt_row_86` stubs `claimCountdown → 0`, so it proves only that a 0 result is
  skipped; the real exclusion is proven by `SuggestionResultRepositoryIT`, which is fine, but nothing runs two ticks.
- `SuggestionResult` rows are Mockito mocks with `lenient()` stubs; a wrong getter used by the service would still pass
  if the stub was also unused. The state/outcome stale case (finding 3) cannot be expressed.
- The 10-minute budget test advances a fake clock in the close step (good); it does not cover the boundary
  `== 10:00` (code uses `>=`), minor.
- No test that a non-401 `selfAccountId` failure keeps the pause (code logs and returns false); the 401 and
  no-account cases are tested.

## Traceability

`bun harnessclaude/hooks/sdd.ts trace tracker STORY-018`:

```
✓ AC-018.1 … CountdownServiceImplTest
✗ AC-018.2  ambiguous (another module's spec has the same id) — Task 35's criterion, not this task's
✓ AC-018.3 … CountdownServiceImplTest, IssueAssistPortsTest, IssueAssistContextIT
✓ AC-018.4, 018.5, 018.8 … CountdownServiceImplTest
✓ AC-018.6 … CountdownServiceImplTest, IssueAssistPortsTest, SuggestionResultRepositoryIT
✓ AC-018.7 … CountdownServiceImplTest, IssueAssistPortsTest
```

7/8; the ✗ is the cross-module id clash, not a missing test.

## Assumptions made

- AC-018.2 and AC-018.8 are judged as Tasks 35's; only the shared retry/release paths were reviewed here.
- The tick running with no `WorkingHours` bean while it is Suspended not recording the pause is treated as acceptable.

## Test Report

Taken from the card, not re-run (no Maven on this machine, code unchanged since): unit 4504 pass, ITs 30 pass. Files read:
`CountdownServiceImplTest`, `SuggestionResultRepositoryIT` (claim/due/shift cases), `IssueAssistPortsTest`,
`IssueAssistContextIT`. See `harnessclaude/artifacts/06-evaluation/tracker/task-32-countdown-schedule-review.md` only;
no separate test-report file written.
