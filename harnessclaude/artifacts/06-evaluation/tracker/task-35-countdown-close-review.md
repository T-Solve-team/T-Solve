---
module: tracker
feature: countdown-close
task: 35
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: tsolve-reviewer
iteration: 2
---

# Review: tracker — Task 35: Close for no response

Scope: `git diff feat/KAN-544-tracker-countdown-stop...HEAD -- backend` (PR #534, stacked on #531). Verdict: APPROVE (no blocking finding).

## Summary
`CountdownCloseStep` follows the design "Close" section and edge rows 93, 94, 95 and 105. The Jira calls (`doneTransition`, `transition`, `handOver`) run outside any transaction. Only the conditional update, the timeline event and the event publication run in one short transaction through `CountdownTransactions`. The remaining findings are low severity.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | The step transitions to Done. It then runs `markClosedNoResponse` (WAITING_FOR_REPORTER only), writes the CLOSED_NO_RESPONSE event and publishes `IssueClosedEvent` in one `CountdownTransactions.run`. An update count of 0 records nothing and publishes nothing (row 93). |
| Completeness | pass | AC-018.2 and AC-018.8 are covered: no Done transition (row 94), a 4xx on the read or the transition, the third unavailable attempt (row 95), and hand-over unavailable (row 105). AC-021.7 is covered by logging and notice checks. |
| Correctness | pass | `mvn -q test -Dtest='Countdown*Test'` exits 0. The developer reports the full unit run (4548) and ITs (34) green. The trace shows no uncovered criterion. |
| Integration | pass | `tracker.event.IssueClosedEvent(String issueKey, IssueOutcome outcome, UUID bestTicketId)` matches the design's superset record. Triage and ticket-repository have no consumer on this branch yet (grep finds none), so there is nothing to mismatch. Both specs (triage AC-007.5, ticket-repository AC-014.3) name the "issue closed" event with these fields. |

## Focus checks
- **Transition outside a transaction.** `CountdownCloseStep` has no `@Transactional`, and a test asserts it. The Jira calls happen first. `CountdownCloseStep.java:~150` wraps only the DB work.
- **Conditional close.** `SuggestionResultRepository.markClosedNoResponse` has `where outcome = WAITING_FOR_REPORTER`. The IT proves a SOLVED_AUTOMATICALLY row is untouched (`SuggestionResultRepositoryIT:768`). It also sets FINISHED, `closed_at` and clears the claim.
- **Event published once, after commit.** The step publishes only when the update count is above 0, inside the transaction. "After commit" depends on the listeners using `@TransactionalEventListener(AFTER_COMMIT)`, which is the consumer modules' job. The step itself publishes only inside the transaction, as the design says.
- **Third unavailable attempt.** The Task 34 branch `feat/KAN-544-tracker-countdown-reminder` has `markReminded` set `countdownAttempts = 0` on entering CLOSE_DUE. I checked the repository on that branch. The tick increments attempts through `recordAttemptAndRelease` on a `JiraUnavailableException`. The close step hands over when `attempts + 1 >= 3`, so the third failing tick (attempts 0, 1, 2) hands over. A test covers it.
- **Failure path order.** `handOver` runs first. The ACTION_FAILED event and the PM notification come after it. Only the recorder's outcome change sets STOPPED. If `handOver` throws `JiraUnavailableException`, nothing is recorded and the tick counts an attempt and releases the row, which stays CLOSE_DUE (row 105). A test covers it.
- **401.** It is rethrown from `doneTransition` and `transition`, and from `handOver` by propagation. The tick pauses on it (`CountdownServiceImpl.pauseForJira401`). It is never handed over. A test covers it.
- **Logging.** The logs carry only the issue key, the reason code, the attempt and the status. A test asserts that summary and token are absent. `IssueAssistReasons.text` maps reasons to fixed sentences, including `CLOSE_REFUSED_<3 digits>`.

## Traceability
```
✓ AC-018.2  CountdownCloseTest.java, SuggestionResultRepositoryIT.java
✓ AC-018.8  CountdownCloseTest.java, CountdownServiceImplTest.java
```
`sdd.ts trace tracker STORY-018` shows no ✗ for the criteria of this task.

## Issues (none blocking)
1. LOW — `CountdownCloseStep.java` `handleCloseFailure`: once `handOver` has recorded HANDED_TO_PERSON, the row is STOPPED. If the later `recorder.record(ACTION_FAILED)` or `notifier.actionFailed` throws, the tick only releases the claim and never retries. The PMs are then not told, and the reason event is lost. This matches the design's order. Fix, if wanted: catch and log the failure of these two steps, and accept the loss explicitly in the design.
2. LOW — `IssueHandoverImpl.recordActionFailed` already records an ACTION_FAILED event and notifies when the Jira account or the resolver is missing, or the read is refused. The close step then adds its own ACTION_FAILED and notification, so the PMs can get two notices. The dedupe keys differ. Accept it, or have `handOver` signal that it already notified.
3. LOW — The rollback window: if the DB transaction in `recordClosed` fails after Jira has moved to Done, the next tick's stop check reads Done and stops with ISSUE_NOT_OPEN. The outcome stays WAITING_FOR_REPORTER and no `IssueClosedEvent` is published. The design does not cover it. Note it as a known edge.
4. INFO — No test runs a real transaction with an AFTER_COMMIT listener. The unit tests use a stub `CountdownTransactions`. That is fine while no consumer exists. Add an IT when triage or ticket-repository wire their listeners.

## Test Report
- Command: `D:/apache-maven-3.9.9/bin/mvn.cmd -q test -Dtest='Countdown*Test'` in `backend/`. It exited 0, with log at `C:/Users/anime/AppData/Local/Temp/t35-unit.log`.
- Full unit (4548) and IT (34) results come from the developer's run and were not repeated. The code is unchanged since the commits named in the PR.
- Spotless and the frontend were not rerun.
