---
module: tracker
feature: countdown-job
task: 36
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
---

# Review: tracker — Task 36: Run the countdown on the worker (STORY-018, KAN-544, PR #532)

Scope: `git diff feat/KAN-544-tracker-countdown-schedule...HEAD` (3 handlers, 2 DTOs, 2 test classes). Verdict APPROVE.

## Summary
The three classes copy the JOB-02 pattern (ReviewExpiry Registration / DispatchHandler / JobHandler) and meet the Task 36 description. No CRITICAL finding. Three informational notes.

- Tick always bound to a tenant: `CountdownJobHandler.java:123` calls `execution.runInTenant(workspace, () -> countdown.tick(clock.instant()))`; no other path reaches `tick`.
- Inactive/Suspended/null Workspace: skipped before the tick (`:118`), logged at info with the id only.
- Isolation: the catch at `:124` covers RuntimeException per job, so one Workspace's failure leaves the other Workspaces' jobs alone. `@Job(retries = 0)` (`:115`) stops an immediate retry; the next 15-minute tick retries. The per-Issue try/catch lives in `CountdownServiceImpl` (Task 32); the test at `CountdownJobHandlerTest:136` covers it.
- Worker off: all three beans carry `@ConditionalOnProperty(tsolve.worker.enabled=true)`; the tests at `CountdownDispatchHandlerTest:112/136` check both states.
- Payload: `CountdownJobRequest(UUID workspaceId)` only. `CountdownDispatchRequest` has no fields. `getJobRequestHandler` is `@JsonIgnore`, as in JOB-02. The round-trip test confirms retries 0 and the parameter value.
- Cron: `*/15 * * * *` in `Asia/Ho_Chi_Minh` (fixed +7, no DST), every 15 minutes, above `TICK_BUDGET` and `CLAIM_DURATION` (asserted against the constants). `scheduleRecurrently` with the fixed id `tracker-countdown` on `ApplicationReadyEvent` upserts one recurring job per restart. The test calls `register()` twice against `InMemoryStorageProvider` and finds a single job.
- Logging (AC-021.7): the failure log carries the Workspace id and the exception class name only, with no throwable or message. The test seeds a message containing an address and asserts it is absent.
- Not transactional: the handler has no `@Transactional`, so Jira calls inside `tick` hold no outer database transaction.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-018.1/.2 tick in the tenant with `clock.instant()`; AC-018.6 inactive Workspace skipped; AC-021.7 id + class only. |
| Completeness | pass | All Task 36 files and every test item in the task list exist. Design rows 86, 103, 104 covered. |
| Correctness | pass | `mvn -q test -Dtest='Countdown*Test'` exit 0, re-run by the reviewer. Full verify not re-run: the card gives the developer's result and only tests changed since. |
| Integration | pass | Uses `WorkerTenantService.activeWorkspaceIds/isWorkspaceActive`, `TenantExecutionService.runInTenant`, `JobRunrRuntime.scheduler()` exactly as the worker module and JOB-02 do. Compiles against `CountdownService.tick(Instant)`. |

## Traceability
`sdd.ts trace tracker STORY-018`: 8/8 acceptance criteria have a test (AC-018.1 to AC-018.8). The unknown ids (AC-001.72, AC-002.13, AC-002.16, AC-010.13) are not from this diff. AC-021.7 is named in `CountdownJobHandlerTest`.

## Issues (all informational, none blocks)
1. `CountdownDispatchHandler.java:62` — if one `enqueue` throws partway, the Workspaces after it are enqueued only on JobRunr's default retry. That retry enqueues the earlier Workspaces again, so two tick jobs may run in one Workspace. Due-row steps are protected by the conditional claim; the start step and the pause shift rely on the Task 32 transactions. Fix (optional): catch per Workspace and log id and class, or confirm Task 32's idempotence under concurrent ticks. `ReviewExpiryDispatchHandler` behaves the same way and the Javadoc states it.
2. `CountdownJobHandler.java:124` — the catch is `RuntimeException`, so JobRunr marks a failed tick as succeeded (same as JOB-02). The dashboard will not show the failures; only the log does. Acceptable, matches the pattern.
3. `CountdownJobHandler.java:103` — a missing `Clock` bean falls back silently to `systemUTC`. The only use is `clock.instant()`, so the zone does not matter. JOB-02 requires the bean, so this is only a difference. No change needed.

Also noted: a Suspended Workspace's tick never runs, so the tick's backstop that sets `suspended_at` is unreachable from the job. The design (rows 264-270) relies on `CountdownPauseListener` for suspension, so this is by design and the job skip matches AC-018.6.

## Test Report
`mvn.cmd -q test -Dtest='Countdown*Test'` in `backend/`: exit 0, no failure or error lines. Spotless not re-run; the card names the developer's verify result.
