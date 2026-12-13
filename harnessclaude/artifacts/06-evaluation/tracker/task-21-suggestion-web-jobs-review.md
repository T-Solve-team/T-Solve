---
module: tracker
feature: suggestion-web-jobs
task: 21
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
---

# Review: tracker — Task 21: Queue the suggestion job for the worker from the web process (KAN-370, BUG-342)

## Summary
Independent review of code already on main (PR #294, plus the test-only follow-up for KAN-455, PR #470, and the Workspace binding of KAN-467), judged against spec.md (AC-011.9, AC-011.10, AC-011.11, AC-003.9) and the current code. The feature is live in staging (`infra/compose.staging.yml` sets `TSOLVE_WORKER_WEB_JOBS_ENABLED: "true"`) and has not been superseded. The queue selection is exclusive: worker queue when `tsolve.worker.enabled`, web queue when only `web-jobs-enabled`, in-process only when both are off. `IssueCreatedServiceImpl` now binds the caller site's Workspace around both the insert and the enqueue, so the job is queued for the right tenant. All targeted tests pass, including `WebJobsIT` against a real Jobs database. Verdict: pass. One Low spec-wording drift and one Low test gap.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `WebSuggestionJobQueue` (`@ConditionalOnExpression` web-jobs true and worker not true) calls `WebJobQueue.enqueue("tracker.suggestion", suggestionId)` and catches `RuntimeException`, logging only the issue key and the exception class (WebSuggestionJobQueue.java:30-41). `WebJobsConfiguration.WebJobs.enqueue` reads the Workspace with `tenantContext.requireWorkspaceId()` (line 64), so nothing bound throws before any JobRunr runtime exists; JobRunr is created on the first job, enqueue-only (`new JobRunrRuntime(properties, NO_JOBS, false)`), and the request carries only `TenantJobRequest(workspaceId, type, recordId)`. `InProcessSuggestionJobQueue` is conditioned on both flags not true (AC-011.9). `application.yml:107`, `.env.example:99` and `infra/compose.staging.yml:240` have the flag |
| Completeness | pass | AC-011.9, AC-011.10, AC-011.11 and the AC-003.9 binding are covered; no unneeded bean is created (no `JobRunrRuntime`, `TenantJobService` or `WorkerTenantService` in a web process, so other modules do not mistake a request for a worker job) |
| Correctness | pass | 308/308 pass in surefire and in failsafe, WebJobsIT 1/1 on top (see the test report) |
| Integration | pass | `SuggestionJobQueue` has exactly one bean in each flag combination (`SuggestionJobQueueSelectionTest`, 5 cases); the worker side runs the job through `SuggestionJobHandler.TYPE`; the Wiki's own web queueing (KAN-370 for `wiki-index`) is unaffected because `WebJobQueue` is not a `TenantJobService` |

### Stage 1: acceptance criteria
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-011.9 in-process only while both flags are off | PASS | SuggestionJobQueueSelectionTest `runsInProcessWhenTheWorkerIsNotConfigured_AC_011_9`, `…WorkerIsDisabled…`; InProcessSuggestionJobQueueTest (3) |
| 2 | AC-011.10 web process queues for the worker, runs no job itself | PASS | WebSuggestionJobQueueTest `queuesOnlyTheReferenceForTheWorker_AC_011_10_BUG_342`; SuggestionJobQueueSelectionTest `queuesForTheWorkerProcessWhenWebJobsAreEnabled…`; WebJobsConfigurationTest `startsWithoutTouchingTheJobsDatabaseOrAnyJobRuntimeBean_AC_011_10_BUG_342`; WebJobsIT `theWorkerRunsTheWebJobInItsWorkspace_AC_011_10_BUG_342` |
| 3 | AC-011.10 "request's Workspace" | PASS | IssueCreatedServiceImplTest `queuesTheSuggestionJobForTheWorkspaceOfTheCallersSite_BUG_393` and `reachesTheDatabaseAndTheQueueBoundToTheWorkspaceOfTheCallersSite_BUG_403` |
| 4 | AC-011.11 no Workspace or queue failure: no job, warning with key and error type only, 202 | PASS | WebSuggestionJobQueueTest `logsWithoutThrowingWhenTheJobCannotBeQueued_AC_011_11_BUG_342`; WebJobsConfigurationTest `refusesToQueueWithNothingBound_AC_002_16` |
| 5 | Both flags on: worker wins | PASS | SuggestionJobQueueSelectionTest `usesTheWorkerWhenBothAreEnabled_AC_011_1_BUG_342`; WebJobsConfigurationTest `backsOffWhenTheFullWorkerIsEnabled_BUG_342` |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-011 STORY-003`: **16/16 acceptance criteria have a test**; for this task AC-011.9 (InProcessSuggestionJobQueueTest, SuggestionJobQueueSelectionTest), AC-011.10 (SuggestionJobQueueSelectionTest, WebSuggestionJobQueueTest) and AC-011.11 (WebSuggestionJobQueueTest) are ✓. Spurious ids found in tests but not in the spec: AC-001.72, AC-002.13, AC-002.16, AC-010.13, AC-022.5, AC-022.7 (outside this task).

## Issues
No Critical, no High, no Medium.

1. **Low (spec drift)** — AC-011.10 still says "in the request's Workspace **or else the single Active Workspace of the configured list**", but `backend/src/main/java/vn/tsolve/worker/config/WebJobsConfiguration.java:64` uses only the bound Workspace and refuses when nothing is bound, even with exactly one Active Workspace in the catalog (WebJobsConfigurationTest `refusesToQueueWithNothingBound_AC_002_16`). The spec's own note under AC-011.10 says the alternative "does not arise" for the issue-created webhook, so behavior is right; the criterion text is stale. Fix: change the spec (plan skill, change mode) to "in the request's Workspace" and AC-011.11 to "no Workspace bound".
2. **Low** — `backend/src/test/java/vn/tsolve/tracker/service/impl/WebSuggestionJobQueueTest.java:41` simulates the "no Workspace" failure with an `IllegalStateException` on a mock; the real exception is `NoTenantException` (covered in WebJobsConfigurationTest, so the chain is tested in two halves, not end to end through `WebSuggestionJobQueue`). Fix: one case with `willThrow(new NoTenantException(...))`.
3. **Low** — no session log for Task 21 in `05-implementation/tracker`; the work is in PR #294 and the BUG-342 row of `docs/bug-log.md`, which names the tests and is consistent with the code.

## Assumptions made
- `WebJobsIT` (in `vn.tsolve.worker`, outside the tracker pattern) is part of this feature's evidence; it was run separately and passes.
- The AC-011.8 gap (a `tsolve-asked` issue stores no row) is not part of this task; see the Task 17 review, finding 1.

## Test Report
Targeted run on main f6fcd12c: 308 run, 0 failures per plugin, WebJobsIT 1/1. Details are in `task-21-suggestion-web-jobs-test-report.md`.
