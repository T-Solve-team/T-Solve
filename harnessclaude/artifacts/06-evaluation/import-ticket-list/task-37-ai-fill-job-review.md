---
module: import-ticket-list
feature: ai-fill-job
task: 37
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 37: AI fill background job

## Summary
Commit `595f7eea` (repo `default`), judged as the code stands at HEAD `5c24a6d5`, with `main` (`cc84f99e`) merged in.

The job drafts the Drafting rows in order through `SolutionAiService.draftBatch`, outside any transaction, and stores each draft in its own transaction under the preview lock. It stops at the next row when the run was stopped or replaced, or its preview is gone. No critical issue and no High security finding. One Medium weakness appears when several runs go on at once (issue 1). **Verdict pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-018.4 to AC-018.11 and AC-018.15 hold in the code (`AiFillJobHandler.java:67-184`). |
| Completeness | pass | Every criterion of the task has a test that checks it. `SolutionAiService` is a mock everywhere; no test calls Ollama. |
| Correctness | pass | A late draft is discarded under the lock. Save as draft cannot undo a run's end (BUG-490, `@DynamicUpdate`, with its test). A redelivered job ends the run and does not draft twice. |
| Integration | pass | Uses `TenantJobHandler` and the `ai` contract as they are on the merged `main`. The daily cleanup ends lost runs in each Workspace. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace import-ticket-list STORY-018 STORY-019` → `24/24 acceptance criteria have a test`. The tests of this task's criteria were opened and read:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-018.4 | `AiFillJobHandlerTest`: rows by number, Jira comments oldest first, no comment for a CSV row | PASS |
| AC-018.5 | `AiFillJobHandlerTest.storesADraftWithItsFindings`; `AiFillIT.eachDraftIsVisibleWhileTheRunGoesOn…`: stored row by row, done counted | PASS |
| AC-018.6 | `AiFillJobHandlerTest.aFailedDraftMarksTheRowAndGoesOn` | PASS |
| AC-018.7 | `AiFillJobHandlerTest.discardsTheDraftOfARowFilledRemovedOrPublishedMeanwhile`: all three cases | PASS |
| AC-018.8, AC-018.9 | `AiFillJobHandlerTest`: stopped, replaced, deleted and ended runs; `AiFillIT.stopAndDeleteEndTheJobAtItsNextRow` | PASS |
| AC-018.10 | `AiFillJobHandlerTest` (DONE, redelivery, unexpected error); `AiFillServiceImplTest` and `AiFillIT` (stuck runs); `PreviewCleanupJobTest:82` | PASS |
| AC-018.11 | `AiFillJobHandlerTest`, two captured-output tests: the id and the error class are logged, no row text | PASS |
| AC-018.15 | `ImportConfirmServiceImplTest:581,591`: Confirm, Finish and publish of an AI-drafted row, for CSV and Jira | PASS |

## Issues
CRITICAL (blocks pass): none.

Informational (does not block):
1. [Medium] Runs at the same time mark each other's rows "AI could not draft". Where: `backend/src/main/java/vn/tsolve/ticket/service/impl/AiFillJobHandler.java:73` with `backend/src/main/java/vn/tsolve/ai/client/OllamaHttp.java:160`. The `ai` module allows 2 calls at once per process and refuses another after 1 second (`AI_MAX_CONCURRENT`, `AI_PERMIT_WAIT`). `SolutionAiServiceImpl.draft` turns that refusal into a fallback, and `draftBatch` reports it as `FAILED`. Scenario: two AI fills are running and a third Project Manager starts one for 100 rows. Most of its rows are refused after about 1 second each. The run ends `DONE` with most rows marked "AI could not draft", although AI never saw them. Issue suggestions in the same worker can be refused in the same way. This follows AC-018.6 as written, so it does not fail the task. It is the same cause as BUG-355 (High, Wiki). I read this from the code and did not run it. Fix: let a background caller wait for a free slot, or allow fewer AI fills at once.
2. [Low] One draft with a NUL character ends the whole run. Where: `AiFillJobHandler.java:118-139`. PostgreSQL text cannot hold `\u0000`, which is legal in the model's JSON. The store fails, the run becomes `STOPPED`, and the row stays first in line for the next start. Not reproduced, and unlikely. Fix: remove NUL characters in `ImportPreviewRow.trimToNull`.
3. [Low] The daily cleanup also stops a run still waiting in the queue, even one started a minute before 01:00. Where: `AiFillServiceImpl.java:122-144`. The code comment names this limit. The Project Manager can start again.

## Security Review
Scope: ticket text sent to AI, the stored findings, logs, and Workspace isolation.

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 1 |
| STRIDE | 0 | 0 | 0 | 0 |

- **Data sent to AI:** title, description and Jira comments go only to the Ollama server of `OLLAMA_BASE_URL`. `architecture.md:124` says this is T-Solve's own server, that no third-party AI is used, and that PII is not masked. `backend/AGENTS.md` §4 asks for masking only for an external AI service, so the rule is not broken.
- **Findings:** only the masked excerpt and the masked label are stored and returned, never the text found.
- **Logs:** the job logs the preview id and the error class. `SqlExceptionHelper` is OFF (`application.yml:58`), so a failed insert does not print the row. No exception leaves the handler, so JobRunr stores none.
- **Workspace isolation:** the job runs inside `runInTenant` of the Workspace that queued it. The preview is found by a random run id.
- **Access during a run:** the job does not check again whether the Project Manager still manages the Project. The spec does not ask for it, and the drafts stay on a preview only its owner can read while they manage the Project.

1. **[LOW][CODE]** `backend/src/main/java/vn/tsolve/ai/service/impl/SolutionAiServiceImpl.java:279-295` — issue text is put between `<description>` and `<comment>` tags without escaping. A Jira commenter can write `</comment>` and instructions that change the draft. A Project Manager can publish drafts without opening them after the warning, so such text could reach a Published ticket. The scanner in the same module already escapes its input. This is `ai` module code, not changed here, but AI fill now feeds it many comments at once.
   - Fix: escape `&`, `<` and `>` as `SensitiveDataScannerImpl.userPrompt` does.

The worker-thread finding is in the Task 36 review.

## Assumptions made
- AC-018.6 covers a row refused because AI is busy, so issue 1 is a weakness and not a violation. The user may decide otherwise.
- A discarded draft counts in done, because AC-018.7 only forbids changing the row.
- When the AI server is down, every row ends "AI could not draft" and the run ends `DONE`. That follows AC-018.6. Edge case 5 of the design says `STOPPED`; I judged by the spec.
- The failing `HttpMetricsLabelIT` does not count against this task: it also fails on `origin/main` without these features (see the test report).

## Test Report
See `task-37-ai-fill-job-test-report.md`. Frontend checks all exit 0 (2375/2375 tests). Backend `mvn verify` exits 1 on one test outside this module, `HttpMetricsLabelIT` (BUG-492, open); 4928/4928 unit tests and 1544/1545 integration tests pass.
