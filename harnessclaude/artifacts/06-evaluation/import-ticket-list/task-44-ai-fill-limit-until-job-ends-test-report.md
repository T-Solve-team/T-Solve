# Test Report: import-ticket-list — Task 44: ai-fill-limit-until-job-ends

**Attempt:** 1 · **Date:** 2026-12-16 · **Code:** HEAD `548bc9a6` (backend and frontend equal to `6b30d962`)

## Run by the reviewer
`mvn verify` with the listed classes: exit 0, BUILD SUCCESS, spotless:check included (`r44-mvn.log`).

| Check | Exit | Result |
|---|---|---|
| Unit: `AiFillServiceImplTest` · `AiFillJobHandlerTest` · `PreviewCleanupJobTest` | 0 | 23/23 · 16/16 · 9/9 (48 in total) |
| Integration: `AiFillIT` · `ConventionGuardIT` | 0 | 14/14 · 9/9 (23 in total) |
| `sdd.ts trace import-ticket-list STORY-018` | 0 | 18/18 criteria have a test |

## Probes, in a copy outside the repository
`ProbeIT` (the tests of `AiFillIT` and six probes) on PostgreSQL: exit 0 (`r44probe/probe.log`).

| Probe | Result |
|---|---|
| A start meets an idle job that is storing a row | waits, then 409; the run goes on |
| A start meets a job that is removing its row | waits, then accepted |
| Stop before pick-up, second delivery, failed enqueue | no row left |
| The daily cleanup stops a queued run | the row stays until the job is delivered |
| A job idle since its start, drafting its first row | a second start is accepted (review issue 1); the first job stores nothing |
| Rollback SQL of `089`, then the table again | works, as plain SQL in a transaction that was undone, not through Liquibase; the policy `tenant_guard` was present |

## Do the tests notice a break?

| Change in the copy | Failing test |
|---|---|
| `jobs.touch` removed | `theJobCountsUntilItsLastRowIsDone_AC_018_17`, `theJobNoLongerCountsAfterAStopOrAnError_AC_018_17` |
| `jobs.deleteRun` after a failed enqueue removed | `aRunThatCannotBeQueuedIsStopped_AC_018_10` |
| Row removed only after success, not in `finally` | `theJobNoLongerCountsAfterAStopOrAnError_AC_018_17` (its error part only, review issue 3) |
| `jobs.save` removed | `startRecordsItsJob_AC_018_17` |

The mutation runs stopped at the failing unit tests, so `AiFillIT` did not run against them.

## Read from logs, not run again

| Run | Exit | Result |
|---|---|---|
| Full backend `mvn verify` (`v44-mvn.log`, `v44-result.log`) | **1** | Unit 5134/5134. Integration 1605 run, **1 failure**: `HttpMetricsLabelIT.labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1` (BUG-492, open, platform) |
| Frontend format:check, lint, typecheck, build, generate:api, test (`v44-*.log`) | 0 each | 157/157 files, 2387/2387 tests |

## Coverage
Not measured. The spec sets no threshold.

Logs are in `/tmp/claude-1000/s/163608254688/scratchpad/`.
