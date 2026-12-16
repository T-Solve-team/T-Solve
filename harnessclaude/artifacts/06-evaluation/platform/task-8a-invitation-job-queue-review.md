---
module: platform
feature: invitation-job-queue
task: 8a
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: tsolve-code-reviewer (Opus)
iteration: 1
---

# Review: platform — Task 8a invitation-job-queue (PR #568)

- Reviewer: tsolve-code-reviewer (Opus), 2026-12-15, attempt 1
- Range: `origin/main...feat/KAN-256-platform-invitation-job-queue`, i.e. 4c6979e3..548439f4 (3 commits). The worktree is clean and HEAD equals the PR head (548439f4), the same state as the developer's verify.
- Inputs: tasks.md "Task 8a" and the 8b header; spec AC-013.15, .17, .18; hand-offs `KAN-256-task-8a.md` and `KAN-256-task-8a-qa-step2.md`; the 3 production files and the 4 test files.

## Stage 1: spec compliance

| AC / edge | Status | Evidence |
|---|---|---|
| AC-013.15 `ops` has an `InvitationJobQueue` bean, else refuses and names it | PASS | `JobRunrInvitationJobQueue.java:17-18` uses the same `@ConditionalOnExpression` as `WebJobsConfiguration` and `WebSuggestionJobQueue`. `application-ops.yml` sets web-jobs on and worker off. `JobRunrInvitationJobQueueTest` (U4, 4 flag pairs) and `ProvisioningPortsCheckTest` P1, P2, P3 (ops starts; refuses with web jobs off and names `InvitationJobQueue`; refuses without a URL and names `JOBS_DB_URL`) |
| AC-013.17 one job after the commit, only the Workspace id and the Account id | PASS | `JobRunrInvitationJobQueue.java:30` wraps `runIn(workspaceId, enqueue(TYPE, accountId))`. In IT1, the registry row already holds the Admin when the queue is called (after the commit). Exactly one `ENQUEUED` row exists, and its deserialized parameters equal `TenantJobRequest(id, TYPE, accountId)`. The JSON has no email or domain. The worker runs it once inside the Workspace (`SUCCEEDED`, one log line with both ids). The type in the payload is Q4 = A |
| AC-013.18 enqueue fails: Workspace and Admin kept, log without the email | PASS | The queue does not catch (U2: same exception, binding released). `WorkspaceProvisioningService:151-159` logs the class name and the site name only. IT2, with the Jobs DB unreachable: ACTIVE, the Admin is recorded, the DB exists, there is no Keycloak undo, the log line names `inv-b`, and no email appears in the output |
| AC-013.18 "worker SHALL retry the job" | Deferred to 8b (by plan) | Commit 548439f4 moved the retry test to 8b (tasks.md:1408-1410). The 8a handler cannot fail |
| Edge 62 ids only | PASS | IT1 checks the payload; H2 checks the log |
| Edge 64 | PASS | P2, P3 |
| Edge 70 | PASS, partly | IT2 shows the Workspace is kept. The 3 s bound is not asserted (finding 2) |
| Edge 71 one job per call | PASS | U1 (two calls, two jobs); IT1 (exactly one after `create`) |
| Edge 71b another Workspace already bound | PASS at the queue level | U3: `IllegalStateException`, nothing queued, outer binding kept. The service-level path is not tested (finding 4) |

Nothing is EXTRA. No file under `worker/`, no `pom.xml`, no `application.yml` and no `WorkspaceProvisioningService` change, as decided.

## Stage 2: quality and security

Impact: `application-ops.yml` is the only shared change. No test boots a full context with `ops` plus `WebJobsConfiguration` other than the new ones. `TenantAuditLogIT`, `ProvisioningProfileTest` and `ProvisioningLockTest` use runners without `WebJobsConfiguration`. No compose or script starts `ops` yet (Task 9). The handler is a `@Component` like the other `TenantJobHandler`s, and its type `platform.first-admin-invitation` follows the `<module>.<job>` pattern (`tracker.suggestion`, `knowledge-gap.group`).

Security (personal data; STRIDE info-disclosure and repudiation):
- No secrets in the diff (test credentials only: `jobs`, Testcontainers). The only tracked env files are `.env.example`.
- No dependency change, so no audit was run.
- The payload, the logs and the exception messages of the new code hold ids only. `runIn` refusals carry fixed messages. The worker's `WebJobs.enqueue` failure reaches the service, which logs only `getSimpleName()`.
- Elevation of privilege: `runIn` refuses an unknown Workspace and refuses a second, different binding (U3). The binding is released on failure (U2).
- Critical/High: 0.

## Findings (all minor, ranked)

1. `harnessclaude/artifacts/04-plans/platform/iteration-1/tasks.md:1306`: 8a "Covers" still says "the worker's JobRunr retries a failed job" for AC-013.18, but commit 548439f4 moved that test to 8b. Fix: drop it from 8a's Covers, or mark it "(8b)".
2. `backend/src/test/java/vn/tsolve/platform/InvitationJobQueueIT.java:176`: edge 70 says the lazy runtime fails within `TSOLVE_WORKER_CONNECTION_TIMEOUT` (3 s). The test bounds `create` at 30 s with a refused port (127.0.0.1:1), so the connect-timeout path is never exercised. Fix: accept it (the timeout belongs to the worker), or tighten the bound to about 10 s and note in the edge row that the timeout itself is the worker's test.
3. `backend/src/test/java/vn/tsolve/platform/FirstAdminInvitationJobHandlerTest.java:46`: `doesNotContain("@")` cannot fail in 8a, because the handler never sees an email. This is fine as a placeholder. Fix in 8b: feed a real address through `AccountEmailLookup`, and assert that it is absent from the logs and from the thrown message on a lookup failure (edge 62/71c).
4. `backend/src/test/java/vn/tsolve/platform/JobRunrInvitationJobQueueTest.java:83`: edge 71b's service path is untested in both cases: through `create` (step 6 refuses first and the Workspace is undone) and on a resend (logged, Workspace kept). The QA hand-off records this as plan Q1. Fix: cover the resend path with the AC-013.27 task, and name edge 71b there.
5. `backend/src/main/resources/application-ops.yml:4-6`: `ops` now always starts web jobs for every module (for example, `WebSuggestionJobQueue` also exists in `ops`). The hard-coded `enabled: false` overrides `TSOLVE_WORKER_ENABLED`. Both are intended by the plan. Informational for Task 9: the `ops` launcher must pass `JOBS_DB_*`.

## Assumptions made

- The card says "write only the review file". So this review is written here, not in `harnessclaude/artifacts/06-evaluation/platform/`, and no `sdd.ts feature` status was changed. Proposed status: `invitation-job-queue` → `passing`.
- The it-keycloak-b failure is treated as infrastructure (a Maven Central 429 while building a test image), not a regression. It should be confirmed by re-running that job.

## Test report

- `mvn -B test -Dtest=JobRunrInvitationJobQueueTest,FirstAdminInvitationJobHandlerTest,ProvisioningPortsCheckTest`: Tests run 18, Failures 0, Errors 0, BUILD SUCCESS (7 + 2 + 9).
- `mvn -B verify -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=InvitationJobQueueIT`: Tests run 2, Failures 0, Errors 0, BUILD SUCCESS (IT 15.8 s).
- `bun harnessclaude/hooks/sdd.ts trace platform STORY-013 STORY-001`: AC-013.15 ✓ (JobRunrInvitationJobQueueTest, ProvisioningPortsCheckTest); AC-013.17 ✓ (handler test, queue test, InvitationJobQueueIT, WorkspaceProvisioningIT); AC-013.18 ✓ (the same four). The ✗ rows (AC-001.34, AC-013.7-10, .12, .27-31) are outside Task 8a.
- The full suite was not run locally (per the card). CI results are on line 3.
