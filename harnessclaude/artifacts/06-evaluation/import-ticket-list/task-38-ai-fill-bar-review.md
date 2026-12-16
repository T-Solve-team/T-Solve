---
module: import-ticket-list
feature: ai-fill-bar
task: 38
verdict: pass
attempt: 2
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 38: AI fill bar on the Import Preview

## Summary
Feature commit `ca2ee9be` and fix commit `6b183ae0` (repo `default`), judged as the code stands at HEAD `11b33ac1`.

Attempt 1 failed on one issue: Fill solution replaced the AI draft of a selected row on another page without asking MSG36 (AC-015.5, BUG-494). The fix resolves it. Apply in the Fill solution popup now asks the backend which selected rows are Valid, and saves only after that answer. The three new tests fail on the code before the fix and pass at HEAD. No regression found. **Verdict pass**, with three Low findings that do not block.

The fix differs from the suggestion of attempt 1 (read the cached pages again when the popup opens). It is better: it also covers a draft that arrives while the popup is open, and it does not depend on which pages are cached.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-019.1 to AC-019.4 and AC-019.8 hold as in attempt 1. AC-015.5 now holds for a row on another page and for a draft that arrives while the popup is open. A short race remains (issue 1). |
| Completeness | pass | Every criterion of the task has a test that checks it, the two-page case included. |
| Correctness | pass | All tests pass. My seven probe tests pass: more than 100 Valid rows, an error on a later page, double click on Apply and on OK, Cancel during the check, a Jira preview that is gone, and a draft that arrives during MSG36 (this one records issue 1). |
| Integration | pass | `GET /imports/previews/{id}/rows` takes `status`, `page` and `size`, caps `size` at 100, orders by row number and returns `page.totalPages` (`ImportController.java:103-113`, `ImportPreviewServiceImpl.java:65-69,169-175`). This is what the fix asks for. CSV and Jira previews share the code. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace import-ticket-list STORY-015 STORY-019` → `15/15 acceptance criteria have a test` (exit 0). The tests of this task's criteria were opened and read:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-019.1 | `AiFillBar.test.tsx:67,73,79,279`: enabled for Jira and for a file without Solutions, disabled with no row left, hidden for a file with Solutions | PASS |
| AC-019.2 | `AiFillBar.test.tsx:85,172`: text, bar, Stop, one read of Summary and rows per 5 seconds, open popup kept | PASS |
| AC-019.3 | `AiFillBar.test.tsx:85,126`: one more read at the end, then none | PASS |
| AC-019.4 | `AiFillBar.test.tsx:137,150`: MSG06 shown for start and stop; the Summary is read again | PASS |
| AC-019.8 | `AiFillBar.test.tsx:85,121`: shown next to Valid, hidden at 0 | PASS |
| AC-015.5 | `AiFillBar.test.tsx:215,229,247,262`: MSG36 for a row on the page shown, on another page, and drafted while the popup is open; a failed check saves nothing and keeps the text. `ImportPreviewPage.test.tsx:565,590,638,655`: no question at 0, count across pages, refusal, OK, rejection | PASS |

## Issues
None blocks the pass.

1. **[Low]** A draft that arrives after the check is still replaced without being counted.
   - Where: `frontend/src/features/ticket-import/components/SolutionFormModal.tsx:143-148` and `:192-195`.
   - Scenario: rows 1 and 2 are selected and AI fill runs. Row 1 is drafted. Apply asks MSG36 with count 1. While the question is open, row 2 is drafted. OK saves both rows, so the draft of row 2 is lost although the question said 1. Reproduced (probe G). With count 0 the same can happen between the answer of the check and the save, a window of one request.
   - Why it does not block: the number was right when the question was asked, and the lost draft is seconds old. Had the save come just before the draft, AC-018.7 would discard that draft anyway.
   - Fix, if wanted: check again on OK and ask again when the number grew. Only a check in the backend inside `fillSolution` closes the window fully; that is a spec and API change.
2. **[Low]** The number in MSG36 can be off by one when the Valid rows change between two page reads.
   - Where: `frontend/src/features/ticket-import/hooks/useImportPreview.ts:101-111`.
   - Scenario (from reading the code, not reproduced): a preview with more than 100 Valid rows. AI drafts a row with a low number between the reads of page 0 and page 1. The last row of page 0 moves to page 1 and is counted twice if it is selected. The other way round, a row removed in another browser tab between the reads can hide one selected row.
   - Fix: collect the row numbers in a `Set` and return its size. This removes the double count.
3. **[Low]** No repository test covers a check of more than one page, or that the request sends `status=VALID`.
   - Where: `frontend/src/features/ticket-import/mocks/handlers.ts:393-401` ignores `status`, so the tests pass through the filter in the browser (`useImportPreview.ts:107-109`), and no test has more than 100 rows.
   - Scenario: a later change that breaks the loop, for example reads only page 0, keeps the suite green while drafts beyond the first 100 Valid rows are replaced without a question. My probe A shows the code is right today: three requests, `?status=VALID&page=0..2&size=100`, and MSG36 with count 1 for a row on the third page.
   - Fix: let the mock honour `status`, and add one test with more than 100 Valid rows.

## Checked and found correct
- **Single-row popup and Apply & publish:** they skip the check, as before (`SolutionFormModal.tsx:138-141,93-134`). AC-015.5 is about Fill solution only.
- **Selection status after a single-row save:** the page no longer sets it to Valid. Nothing needs it: Fill solution accepts Needs Solution and Valid alike, and the number comes from the backend.
- **Cancel during the check:** the popup stays open until the check and the save finish, the same rule as during a save.
- **Errors of the check:** shown once, the popup keeps the text. A 404 on a Jira preview returns to Import Tickets. A 401 shows only the global dialog.
- **Cost:** one request per 100 Valid rows, one after another. A CSV of about 5,000 rows, all Valid, needs about 50 requests on Apply. Acceptable, as the popup shows that it is busy.
- **Access:** the rows endpoint checks the owner and the Project on every read. The fix adds no new data exposure.
- **Bug log:** BUG-494 has its row, and the tests carry its id.

## Assumptions made
- "Already have a Solution" in AC-015.5 means a Valid row, as the design says. A draft that AC-018.5 stores on a row that stays Needs Solution (incomplete or too long) is replaced without MSG36. The spec does not name this case; the Product Owner may decide otherwise.
- I accept the race of issue 1 as within AC-015.5. The user may ask for the second check instead.
- I count AC-015.5 (STORY-015) for this task, as in attempt 1.

## Test Report
See `task-38-ai-fill-bar-test-report.md`. Full frontend run on this code, read from its logs: all exit 0, 2378/2378 tests. Run by the reviewer: `src/features/ticket-import` 176/176, exit 0. The fix changes no backend code; the backend result of attempt 1 stands (one failure outside this module, BUG-492).
