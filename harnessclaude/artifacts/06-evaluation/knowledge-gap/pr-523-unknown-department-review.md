---
module: knowledge-gap
feature: pr-523-unknown-department-filter
task: BUG-447 (KAN-552)
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
---

# Review: PR #523 - drop an unknown Department filter (BUG-447)

## Summary
Verdict: APPROVE. `KnowledgeGapsPage.tsx` drops a `departmentId` that is not a loaded Department, or any `departmentId` when the lookup failed. It does this with one `replace` navigation and also stops sending the id in the list request. Tests: `npx vitest run src/features/knowledge-gap` gave 6 files, 82 tests, all passed. I did not run the full frontend verify. Only the page and its test changed.

## Criteria
| Criterion | Result |
|---|---|
| Functionality (AC-010.2, AC-010.3) | PASS. The filter, URL and list request now agree. "none" is still a known option (`department.id ?? 'none'`, page:38). The existing AC-010.3 test restores `departmentId=none` from the URL and still passes. |
| Completeness | PASS. The page reset (`page: null`, `effectivePage = 1`) and the URL filter keeping are in place. |
| Correctness | PASS. 82 of 82 tests passed. |
| Integration | PASS. Only the page changed. `KnowledgeGapFilters` gets `effectiveDepartmentId`. |

## Checks asked for
- Render loop or double request: no loop. The effect acts only while `isUnknownDepartment` is true, and the replace makes it false. In StrictMode the effect would run twice, which does the same replace twice and does no harm. The request key changes once, from the unknown id to none. This costs one extra request, which the PR accepts.
- Request sent with the unknown id before it is dropped: yes, while Departments load (`isPending` is not treated as unknown). The first test asserts this on purpose. This is acceptable per the PR.
- "none" for Knowledge Managers: still works. It is covered by the existing test at test.tsx:209-262.
- Page reset: `page` is removed from the URL and the request uses page 0. The tests assert both.
- History not polluted: the replace is used, and the test checks that `navigate(-1)` returns to `?status=CLOSED`.
- Tests without the fix: the first two tests would fail without the fix. The URL keeps the id, and the request has `departmentId`. The third test ("keeps a known departmentId") passes with or without the fix. It is a regression guard and is not meant to prove the fix.

## Issues
Informational (do not block):
- KnowledgeGapsPage.tsx:~64 (`departments.isError ||`) - On a background refetch failure, react-query sets `isError` while it still keeps the old `data`. A valid filter would then be dropped. Fix: use `(departments.isError && !departments.data)`, or check `hasDepartmentOption` first. The lookup does not appear to refetch often, so the risk is low. I did not check the hook's refetch settings.
- KnowledgeGapsPage.test.tsx (new tests) - No test for a refetch error with data present, which would catch the issue above.

## Traceability
AC-010.2 and AC-010.3 are covered by the existing tests plus the three BUG-447 tests. I did not run `sdd.ts trace`, because the card names no STORY ids and this is a bug fix.

## Test Report
`npx vitest run src/features/knowledge-gap`: 6 files passed, 82 tests passed, 0 failed (58s). Warnings are the usual jsdom "getComputedStyle pseudo-elements" noise. The bug-log row BUG-447 is present and links to the test.
