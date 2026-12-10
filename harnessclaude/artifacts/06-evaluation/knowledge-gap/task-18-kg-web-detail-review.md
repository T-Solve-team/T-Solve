---
module: knowledge-gap
feature: kg-web-detail
task: 18
verdict: fail
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 18: Web — Knowledge gap detail

PR 506, branch feat/KAN-552-knowledge-gap-web-detail, range `444246c4..HEAD -- frontend` (4 files, +517/-4). Worktree clean at HEAD.

## Summary
`KnowledgeGapDetailPage` shows the AC-003.5 fields in an antd `Descriptions` (status + "Reopened", Department or "No Department", 30-day and total signals,
last signal, created, assignee, due date + "Overdue", and when present closing time, closer name, link, last reopening time, previous link), then the examples
(kind, time, text; an Issue example's key links to `paths.issueAssistDetail(key)`). Links go to `paths.ticketDetail` / `paths.wikiDocument`. The hook
`useKnowledgeGapDetail` wraps the generated `useGetKnowledgeGap`. 404 shows `EmptyState` MSG04, other errors `ErrorState` with retry (MSG06). Text is rendered
as React text nodes only. No asker field exists. No Task 19-21 code; `src/shared` and `shared/api/generated` have no diff.

One blocking finding: the page renders a second H1, against guideline 07 §126-127 ("Pages don't render their own H1"); the test asserts that H1.

I did not rerun the full suite (card). Related run: `npx vitest run src/features/knowledge-gap/pages/KnowledgeGapDetailPage.test.tsx` → 1 file, 7 tests passed.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table; every AC-003.5 field is shown. |
| Completeness | pass | AC-010.4 and AC-010.8 (detail part) built and tested; AC-010.5 to .7 belong to Tasks 19-20. |
| Correctness | pass | 7 tests green. One test locks in the guideline violation (Issue 1). |
| Integration | fail | Page H1 duplicates the AppShell H1 (route title "Knowledge gaps"): two `h1` on the screen. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-010.4 examples with kind and time | PASS | `ExampleItem` (kind badge + `formatDateTime`); test 1 checks three examples |
| 2 | AC-010.4 Issue example key links to Issue Assist detail | PASS | `KnowledgeGapDetailPage.tsx:140-142`; test asserts `href === paths.issueAssistDetail('ITSUP-142')` and `HRHELP-208` (helper applies `encodeURIComponent`; no key with a special character is tested, see Issue 5) |
| 3 | AC-010.4 link / previous link as link to `/tickets/<id>` or Wiki page | PASS | `linkDestination`; tests 3, 4 |
| 4 | AC-003.5 fields incl. closing time, closer name, last reopening time | PASS | `detailItems`; tests 3, 4 |
| 5 | AC-003.5 "5 newest examples" | PASS | the list renders what the API returns (backend caps at 5); no client slice needed |
| 6 | AC-003.9 unknown / out-of-scope / non-UUID id: same MSG04 | PASS (partly tested) | any 404 → `EmptyState MSG04`; the test covers an unknown UUID only (Issue 4) |
| 7 | AC-003.11 no asker / Reporter | PASS | no such field in `KnowledgeGapDetail`; none rendered; no test asserts absence (informational) |
| 8 | AC-010.8 detail load failure: MSG06 with retry | PASS | `ErrorState` + `refetch`; test 'AC-010.8 shows loading, then MSG06 ...' incl. retry |
| 9 | AC-010.9 text, never HTML | PASS | test with `<script>`, `<img onerror>`, `<b>` in title, example and link title |
| 10 | Edge 35 (detail fails to load) | PASS | same test |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-010` → `6/10 acceptance criteria have a test`: AC-010.2, .3, .4, .8, .9, .10 covered. AC-010.1 shows ✗
(its test is in `menu-config.test.ts`, outside the trace paths; known since Task 16). AC-010.5 to .7 are uncovered, owned by Tasks 19-20. AC-010.4 is now covered by
`KnowledgeGapDetailPage.test.tsx`.

## Checks against the frontend guidelines
- Feature layout, imports through `@/shared/api`, `@/shared/ui`, `@/shared/routing`; CSS module with antd tokens; no `dangerouslySetInnerHTML`; links only from `paths`.
- Guideline 07 §126-127: the header shows the route title as H1 and "Pages don't render their own H1". Violated (Issue 1).
- Loading, error and 404 states use the shared `LoadingState`, `ErrorState`, `EmptyState`.
- Role-dependent UI: none on this page (actions come in Task 19-20).

## Issues

1. **Medium (blocks)** — `frontend/src/features/knowledge-gap/pages/KnowledgeGapDetailPage.tsx:154` — `<Typography.Title level={1}>` renders a second H1 next to the AppShell
   header H1 (`AppShell.tsx:30`, route title "Knowledge gaps"); guideline 07 §126-127 says pages do not render their own H1. Fix: use `level={2}` (the topic title as the
   screen's heading) and change the test assertions (`KnowledgeGapDetailPage.test.tsx:35, 88, 105, 128, 190, 222`) to `level: 2`. If the team wants the topic title as the page H1,
   that is a route-title change in the shell (a shared decision), not a second page-level H1.
2. Low — `KnowledgeGapDetailPage.tsx:192-193` — a 403 shows `EmptyState MSG08`; the spec defines no 403 for `GET /knowledge-gaps/{gapId}` (AC-003.9: 404 only) and `ErrorState` already
   renders MSG08 for a 403. Fix: drop the branch, or keep it after the user agrees; no test covers it.
3. Low — `KnowledgeGapDetailPage.tsx:163-165` — an example-less topic shows `EmptyState MSG04` ("No results found."); the spec names MSG04 only for a 404, and `MSG_NEW_KG_4` for an empty
   list only. A topic always has at least one signal, so the branch is dead in practice. Fix: remove it, or render nothing without invented copy.
4. Low — `KnowledgeGapDetailPage.test.tsx:148-159` — the 404 test covers one unknown UUID. The task and AC-003.9 name an out-of-scope topic and a non-UUID id too ("same message"). Fix: add a case with
   `/knowledge-gaps/not-a-uuid` and one with a seeded topic of another Department opened as a role that cannot see it, both asserting MSG04.
5. Informational — the Task 16 review asked for an encoded-link assertion: the test uses `paths.issueAssistDetail(key)`, which encodes, but the seeded keys (`ITSUP-142`, `HRHELP-208`) have no
   character to encode, so the encoding is not exercised. Fix (optional): add one example with a key such as `A/B 1` and assert `/issue-assist/A%2FB%201`.
6. Informational — labels not literal in the spec (they paraphrase AC-003.5 / AC-010.2 field names; no other copy exists): "Back to Knowledge gaps", "Details", "Examples", "Signals (last 30 days)",
   "Total signals", "Last signal", "Created", "Closed at", "Closed by", "Link", "Last reopened", "Previous link", "Solution", "Wiki page", "Chatbot (Web)", "Chatbot (Jira App)", "Issue", "Overdue", "—".
   The "Back to Knowledge gaps" link has no spec basis at all. Record as an assumption; accept after the user agrees.
7. Informational — the task lists `F/hooks/useKnowledgeGaps.ts` for modification; the change adds `hooks/useKnowledgeGapDetail.ts` instead. Harmless; note it in the session log.

## Judgment calls (not settled by the spec)
- Label wording of the detail fields and the Back link (Issue 6).
- Topic title as the screen's H1 (needs a shell decision) or as an H2 (guideline-compliant).

## Test Report
Developer's checks (card): format:check, lint, typecheck, test (2233), build pass. My run: `npx vitest run src/features/knowledge-gap/pages/KnowledgeGapDetailPage.test.tsx` → 1 file,
7 tests passed, 0 failed. No flaky test seen. `src/shared` and `src/shared/api/generated` have no diff in the range.
