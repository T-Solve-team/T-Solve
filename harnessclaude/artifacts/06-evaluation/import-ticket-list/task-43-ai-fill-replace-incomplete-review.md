---
module: import-ticket-list
feature: ai-fill-replace-incomplete
task: 43
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 43: MSG36 counts incomplete AI drafts

## Summary
Commit `1f8bd780`, judged at HEAD `f3dbfba5`. Fill solution now reads all rows up to the highest selected number and counts Valid rows and AI-drafted rows with at least one section. AC-019.9 holds and AC-015.5 still holds. **Verdict pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `useCountSolutions` (`useImportPreview.ts:97-115`). Any of the five sections counts; an empty draft does not. |
| Completeness | pass | Incomplete draft, empty draft, a row after the first 100 and a failed read each have a test. |
| Correctness | pass | All tests run pass, and three changes made in a copy were each noticed. |
| Integration | pass | The rows list returns `aiDrafted` and the sections (cut to 200 characters, so a filled section stays filled). |

## Row reading, checked against the backend
- **Order:** the backend orders by row number (`ImportPreviewRowRepository.findByIdPreviewIdOrderByIdRowNo`).
- **Paging:** numbers start at 1 and are unique for CSV and Jira, so row n is never after position n. The backend allows 100 rows per page.
- **Removed rows:** they stay in the list. They are neither Valid nor selectable for Fill solution (AC-015.4).
- **Published rows:** they leave the list, which only moves later rows forward. The page limit stays right.
- **Errors:** a failed read of any page saves nothing and keeps the popup open with its text.

## Traceability
`sdd.ts trace import-ticket-list STORY-018 STORY-019` → exit 0, `27/27`. STORY-015 is 7/7.

| AC | Test in `AiFillBar.test.tsx` and what it asserts | Status |
|---|---|---|
| AC-019.9 | `:295`: of an incomplete draft, an empty draft and a plain row, MSG36 counts 1 and nothing is saved. `:307`: row 101 of 105 is counted | PASS |
| AC-015.5 | `:229,243,261`: Valid rows selected earlier, on another page, or drafted while the popup was open. `:320`: a failed read saves nothing. Also `ImportPreviewPage.test.tsx` | PASS |

## Issues
CRITICAL (blocks pass): none.

Informational (does not block):
1. **[Low] The check gets slow for a high row number.** `frontend/src/features/ticket-import/hooks/useImportPreview.ts:104-106`. The pages are read one after another, even when only one row is selected. Scenario: the Project Manager selects row 5,000 alone; Apply waits for 50 requests before it saves. The button shows that it is busy. The design accepts this and names a count endpoint as the next step.
2. **[Low] A row can be missed while another tab publishes rows.** Same place. Scenario: during the reading, another tab publishes a row of a page already read. The first row of the next page moves back and is not read, so MSG36 can be one too low or not asked. The window is the time between two requests, and the earlier code had the same weakness.

## Assumptions made
- The number in MSG36 is one sum of Valid rows and incomplete drafts, each row once.
- A draft whose sections are all empty is not counted, because AC-019.9 asks for at least one stored section.

## Test Report
See `task-43-ai-fill-replace-incomplete-test-report.md`. Coverage was not measured.
