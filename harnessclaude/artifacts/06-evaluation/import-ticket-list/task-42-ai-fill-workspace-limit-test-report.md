# Test Report: import-ticket-list — Task 42: ai-fill-workspace-limit

**Attempt:** 1 · **Date:** 2026-12-15 · **Code:** HEAD `f3dbfba5`

## Run by the reviewer
`mvn verify` with the listed classes (spotless:check included): exit 0, 302/302 unit tests and 28/28 integration tests, BUILD SUCCESS (`rv43-mvn.log`).

| Check | Exit | Result |
|---|---|---|
| `AiFillServiceImplTest` · `AiFillJobHandlerTest` · `AiFillIT` | 0 | 21/21 · 13/13 · 12/12 |
| `npx vitest run src/features/ticket-import src/shared/messages` | 0 | 12/12 files, 408/408 tests (`rv43-fe.log`) |
| `sdd.ts trace import-ticket-list STORY-018 STORY-019` | 0 | 27/27 criteria have a test |

## Do the tests notice a break?
In a copy outside the repository, the call of `lockAiFillStart` was removed. `startTakesTheWorkspaceLockBeforeThePreviewLock_AC_018_17` and `AiFillIT.ofTwoStartsAtTheSameTimeOnlyOneIsAccepted_AC_018_17` failed (`rv43-mut-unit.log`, `rv43-mut-it.log`).

## Read from logs, not run again
`git diff 9cf30c7b HEAD -- backend` is empty, so the backend log applies to HEAD `f3dbfba5`. The commits after `1f8bd780` change no frontend file.

| Run | Exit | Result |
|---|---|---|
| Full backend `mvn verify` on `9cf30c7b` (`v42-mvn.log`, `v42-result.log`) | **1** | Unit 4940/4940. Integration 1549 run, **1 failure**: `HttpMetricsLabelIT.labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1` (BUG-492, open, platform) |
| Full frontend run on `1f8bd780` (`v43-*.log`) | 0 each | format:check, lint, typecheck, build, generate:api; test 156/156 files, 2382/2382 tests |

## Coverage
Not measured. The spec sets no threshold.

Logs are in `/tmp/claude-1000/s/163608254688/scratchpad/`.
