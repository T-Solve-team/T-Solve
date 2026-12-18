---
module: notification
feature: pr-435 (tasks 1-5, 7-10; task 6 partial)
task: 1-10
verdict: fail
attempt: 1
date: 2026-12-08
reviewer: harnessclaude-reviewer
---

# Review: notification — PR #435 (KAN-557), Tasks 1-10

## Summary
All 50 ACs have tests and every run is green. One High defect: the BUG-226 fix does not hold for a batch of decisions. The rest is non-blocking.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Catalogue, links, email buttons, retention, stream and session checks match the spec. |
| Completeness | pass | Task 6 is partial by design: only the four ticket-review senders are wired. Nothing deferred is half-wired. |
| Correctness | fail | BUG-226 regression in batch Reject / Request Changes (Issue 1). |
| Integration | pass | `SessionStatusService` reads only (`findBySessionId` and `isWithinLimits` never touch). The old review email chain is removed, with no double send. |

## Traceability
`sdd.ts trace notification`: 50/50 acceptance criteria have a test.

## Issues
1. BLOCKING (High): `SolutionNotifier.java:41-47` calls `notify` once per ticket. Each call raises its own `NotificationStored` event, so the `NotificationEmailEnqueuer.java` stop at the first `EmailOutboxUnavailableException` covers only that call's entries (one recipient). With the Jobs DB down, a batch of N decisions makes N outbox attempts on the request thread (afterCompletion), each waiting on the Jobs pool. BUG-226 says the wait is 30 s each. The old enqueuer took all decision ids in one event and stopped at the first failure. `NotificationEmailEnqueuerBugTest` covers only one `onStored` with 3 entries, so it does not prove the bug. Fix: a short-lived outage breaker in the enqueuer (skip queueing for some seconds after an outage), or group the batch into one stored event. Add an IT or unit test: N `notify` calls, outbox down, exactly 1 `queue` attempt. Name it with BUG-226.

## Non-blocking notes
- `NotificationStreamIT` uses MockMvc with a capturing emitter. Nothing runs against a real servlet container, so the ASYNC re-dispatch on `emitter.complete()` and Caddy buffering are untested. Smoke-test once on a real server.
- `NotificationStreamServiceImpl` has a shared send pool of 4 threads. A blocked write to one slow client can delay the heartbeats and counts of other streams. Consider per-send timeouts, or a bigger or unbounded pool.
- `NotificationRepository.deleteCreatedBefore` filters on `created_at`, which has no index (`070-create-notification.sql`). The nightly delete scans the table. Acceptable at current volume.
- `SolutionNotifier.waitingReview` sends no event key, so a re-submission always creates a new notification (D2, accepted).
- Lead decisions (company-name footer, Asia/Ho_Chi_Minh stand-in, `jiraIssueKey` = ticket key, 30 min emitter timeout, 400 MSG06 for a malformed id) are consistent with the spec; none needs reversing.

## Test Report
Backend (`mvn verify` with `-Dtest` / `-Dit.test` limited to notification, SessionStatus, SolutionNotifier, SolutionFormTicket, TicketPublication, Review*IT, TicketDecisionIT, AuditRecordingIT and ConventionGuardIT): 78 unit and 112 IT, 0 failures, BUILD SUCCESS. Frontend (`vitest run` on features/notifications, shared/api and app): 20 files, 237 tests, 0 failures. I did not re-run the full verify.

## Attempt 2 — 2026-12-08 — verdict: pass (MERGE)

The blocking BUG-226 finding is fixed by `84ba969e` (`NotificationCommitBatch`: one outbox attempt per committed batch during an outage, one PII-free WARN, rows kept, a later transaction retries; state scoped to the transaction's completion callback). `NotificationOutboxOutageBatchBugTest` fails without the fix. Re-run: notification unit tests and ITs, `SolutionNotifierTest`, `ReviewDecisionApiIT`, `TicketDecisionIT`, `ConventionGuardIT` — 45 unit, 92 IT, 0 failures. Non-blocking: a `notify` called from inside another write's `afterCompletion` can miss the summary WARN (not a regression); the SSE stream is still untested on a real servlet container; the stream send pool is shared.
