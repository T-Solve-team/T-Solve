---
module: import-ticket-list
feature: ai-fill-bar
task: 38
verdict: fail
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 38: AI fill bar on the Import Preview

## Summary
Commit `ca2ee9be` (repo `default`), judged as the code stands at HEAD `5c24a6d5`, with `main` (`cc84f99e`) merged in.

The button, the progress, Stop, the 5-second refresh and the not-opened count work as AC-019.1 to AC-019.4 and AC-019.8 say. But the new way of checking selected rows before Fill solution misses rows on another page, so AI drafts are replaced without the question AC-015.5 requires. I reproduced it. **Verdict fail.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | AC-019.1 to AC-019.4 and AC-019.8 hold. AC-015.5 is broken while AI fill runs (issue 1). |
| Completeness | pass | Every criterion of the task has a test that checks it. The test for AC-015.5 covers only a row on the page shown. |
| Correctness | fail | The repository's tests pass; my added test for the two-page case fails. |
| Integration | pass | One page serves CSV and Jira previews, and the bar is hidden for a file with Solutions. A failed refresh keeps an open popup. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace import-ticket-list STORY-018 STORY-019` → `24/24 acceptance criteria have a test`. The tests of this task's criteria were opened and read:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-019.1 | `AiFillBar.test.tsx:63,69,75,213`: enabled for Jira and for a file without Solutions, disabled with no row left, hidden for a file with Solutions | PASS |
| AC-019.2 | `AiFillBar.test.tsx:81,168`: text, bar, Stop, one read of Summary and rows per 5 seconds, open popup kept | PASS |
| AC-019.3 | `AiFillBar.test.tsx:81,122`: one more read at the end, then none | PASS |
| AC-019.4 | `AiFillBar.test.tsx:133,146`: MSG06 shown and Summary read again, for start and stop | PASS |
| AC-019.8 | `AiFillBar.test.tsx:81,117`: shown next to Valid, hidden at 0 | PASS |
| AC-015.5 (existing, affected) | `AiFillBar.test.tsx:193` covers the page shown. The two-page case has no test and fails | **FAIL** |

## Issues
1. **[High, blocks pass]** Fill solution replaces AI drafts without asking when the selected row is on another page.
   - Where: `frontend/src/features/ticket-import/pages/ImportPreviewPage.tsx:103-116` (`openFill`), used by `replaceCount` at `:164`.
   - Cause: `openFill` takes the row statuses from the cached pages. While AI fill runs, only the page shown is read again. The cached copy of any other page still says Needs Solution.
   - Scenario: a preview with more than 20 rows. The Project Manager selects row 1, goes to page 2 and clicks AI fill. AI drafts row 1, which becomes Valid. The Project Manager clicks Fill solution, writes a Solution and clicks Apply. Expected (AC-015.5): MSG36 with count 1. Actual: the request is sent at once, and the draft of row 1 is lost.
   - Evidence: my test in a copy of the frontend, outside the repository. With page 1 shown, MSG36 appears and nothing is sent. With page 2 shown, one `fill-solution` request is sent without a question, and Root cause of row 1 becomes `x`.
   - Fix: read the pages of the rows again before opening the popup, for example `await queryClient.refetchQueries({ queryKey: getGetImportPreviewRowsQueryKey(previewId), type: 'all' })`, then compute the statuses. This also closes the gap of up to 5 seconds on the page shown. Add a test with the row on another page, and log the bug in `docs/bug-log.md`.

## Assumptions made
- AC-015.5 belongs to STORY-015, but this task's commit added `openFill` to keep it true during AI fill. So I count the failure against this task.
- The checklist does not list this case as CRITICAL. I fail the task because an approved criterion is broken in a way I reproduced, and text is lost without a warning. The user may accept the limit instead; that would be a spec change.
- The failing `HttpMetricsLabelIT` does not count against this task: it also fails on `origin/main` without these features (see the test report).

## Test Report
See `task-38-ai-fill-bar-test-report.md`. Frontend checks all exit 0 (2375/2375 tests). Backend `mvn verify` exits 1 on one test outside this module, `HttpMetricsLabelIT` (BUG-470, open); 4928/4928 unit tests and 1544/1545 integration tests pass.
