---
module: knowledge-gap
feature: kg-web-list
task: 17
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 17: Web — Knowledge gaps list

PR 505, branch feat/KAN-552-knowledge-gap-web-list, range `f31f8ab2..HEAD -- frontend` (8 files, +793/-4). Worktree clean at HEAD.

## Summary
The change replaces the placeholder `KnowledgeGapsPage` with filters (`KnowledgeGapFilters`), a `DataTable`-based `KnowledgeGapsTable` and the
`useKnowledgeGaps` / `useKnowledgeGapDepartments` hooks, plus one test file. State (status, assignedToMe, departmentId, page) lives in the URL
(`useSearchParams`); each filter change drops `page`, so the list reloads from page 0 (API `page = urlPage - 1`). The No Department option maps to
`departmentId=none`. Rows come in the server's order (no client sort). The size is the default `PAGE_SIZE` 20, below the cap of 100. The empty state uses
`MSG_NEW_KG_4` through `DataTable emptyCode`; errors use `ErrorState` / `DataTable error` (MSG06 with retry). Titles render through `cells.link`, so as text.
No files outside the task's list are touched in `frontend` (`src/shared` diff is empty, `shared/api/generated` untouched); no Task 18-21 code (no dialogs,
no detail page change). No blocking finding. The page `h1` comes from the route title (the test asserts `h1 "Knowledge gaps"`).

I did not rerun the full suite (card). Related run: `npx vitest run src/features/knowledge-gap` → 2 files, 20 tests passed (log `kg17.log` in the scratchpad).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table. |
| Completeness | pass | AC-010.2, .3, .8, .9 built and tested; AC-010.4 to .7 belong to Tasks 18-20. |
| Correctness | pass | 20 tests green; tests assert columns, order, URL, request params, states. |
| Integration | pass | Uses generated hooks (`useListKnowledgeGaps`, `useListKnowledgeGapDepartments`), shared `DataTable` and `paths.knowledgeGapDetail`; the Task 16 MSW handlers serve the tests. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-010.2 list in server order with title, Department / "No Department", status + "Reopened", 30-day and total signals, last signal time, assignee, due date, overdue shown | PASS | `KnowledgeGapsTable.tsx` COLUMNS (order as in spec); rows unsorted; overdue = red date + "Overdue" badge from `gap.overdue`; tests `AC-010.2 lists open Knowledge gaps ...` and the role-scoped one |
| 2 | AC-010.3 status Open/Closed/All, Assigned to me, Department filters; reload from page 0; in the URL | PASS | `KnowledgeGapsPage.tsx` `updateParams` sets `page: null` on each filter change; URL restored on load; `departmentId=none` for No Department; 4 tests `AC-010.3 ...` |
| 3 | AC-010.8 MSG06 with retry on load failure; `MSG_NEW_KG_4` when empty | PASS | `DataTable error/onRetry`, `emptyCode="MSG_NEW_KG_4"`; a Departments failure also shows `ErrorState` with retry; 3 tests `AC-010.8 ...` |
| 4 | AC-010.9 titles as text, never HTML | PASS | titles via `cells.link` text node; test with a `<script>` title (Edge 29) |
| 5 | Edge 35 list fails / empty | PASS | the two AC-010.8 tests |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-010` → `5/10 acceptance criteria have a test`: AC-010.2, .3, .8, .9, .10 covered by the
knowledge-gap test files. AC-010.1 shows ✗ because its test sits in `menu-config.test.ts`, outside the module's trace paths (known, Task 16 review
Issue 1). AC-010.4 to .7 are uncovered, owned by Tasks 18-20.

## Checks against the frontend guidelines
- Feature layout and imports follow `frontend/AGENTS.md`: the page imports hooks and components from its own feature, the API only through `@/shared/api`; the hook file uses feature names for the generated hooks (design).
- Shared `DataTable` carries the table label ("Knowledge gaps"), loading, error, empty and paging; the status group and the Department select have labels (`aria-labelledby`, `htmlFor`).
- Text: Open / Closed / All, "Assigned to me", "No Department", "Reopened" and `MSG_NEW_KG_4` come from the spec. Column titles and "Overdue" are labels derived from AC-010.2 wording (Issue 3).
- Role-dependent UI: the list has no role-specific control; scope by role is the backend's (AC-003.2, AC-003.7), tested with "No Department" hidden for non-KM.
- No `dangerouslySetInnerHTML`, no user URLs; the detail link is `paths.knowledgeGapDetail(id)`.

## Issues
All informational; none blocks.

1. `frontend/src/features/knowledge-gap/components/KnowledgeGapFilters.tsx:42-46` and `pages/KnowledgeGapsPage.tsx:61-67` — if the URL carries a `departmentId` (a UUID or `none`) that is not among the loaded options, or the options have not loaded yet, the Select shows "All Departments" while the request still sends that `departmentId`; the shown filter and the rows disagree. A failed Departments lookup also disables the Select, so the user cannot clear a URL-given Department. Fix: send `departmentId` only when it is among the loaded options (or show it as selected), and keep a way to reset it when the lookup fails.
2. `KnowledgeGapFilters.tsx:36` — the option label "All Departments" is not in the spec (it names "No Department" only). Fix: accept as a neutral control label after the user agrees, or use a placeholder with allowClear.
3. `KnowledgeGapsTable.tsx:33-110` — "Last 30 days", "Total signals", "Last signal", "Overdue", "Status", "Department" and the "—" placeholder are not literal spec strings; they paraphrase AC-010.2 and no other copy exists. Accept as column labels; recorded as an assumption.
4. `KnowledgeGapsPage.tsx:88-92` — `page` is 1-based in the URL (`?page=2`) while the spec says "page 0"; behavior is right (API page 0 after a filter change). No change needed.
5. `KnowledgeGapsTable.tsx:12-14` — the `+07:00` offset is hard-coded in `formatDueDate`. Fix: use a shared helper for date-only values if one exists.

## Judgment calls (not settled by the spec)
- URL parameter names (`status`, `assignedToMe`, `departmentId`, `page`) and the 1-based `page`: the spec only says "keep them in the URL". Accepted.
- Default `size` 20 with no size control, so the cap of 100 is never reached from the UI; the cap is backend behavior (AC-003.4).
- Column labels and "Overdue" wording (Issue 3).

## Test Report
Developer's checks (card): format:check, lint, typecheck, test (2238), build pass. My run: `npx vitest run src/features/knowledge-gap` → 2 files, 20 tests passed, 0 failed (jsdom "getComputedStyle pseudo-elements" notices are noise). No flaky test seen. `src/shared/api/generated` has no diff.
