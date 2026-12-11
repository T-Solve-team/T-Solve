---
module: knowledge-gap
feature: kg-web-detail
task: 18
verdict: pass
attempt: 2
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 18: Web — Knowledge gap detail

PR 506, branch feat/KAN-552-knowledge-gap-web-detail, range `444246c4..HEAD -- frontend`. Attempt 1 (range at `5f6125dd`: 4 files, +517/-4) was `fail`; attempt 2 passes, see "Re-review (attempt 2)" at the end.

## Summary (attempt 1)
`KnowledgeGapDetailPage` shows the AC-003.5 fields in an antd `Descriptions` (status + "Reopened", Department or "No Department", 30-day and total signals,
last signal, created, assignee, due date + "Overdue", and when present closing time, closer name, link, last reopening time, previous link), then the examples
(kind, time, text; an Issue example's key links to `paths.issueAssistDetail(key)`). Links go to `paths.ticketDetail` / `paths.wikiDocument`. The hook
`useKnowledgeGapDetail` wraps the generated `useGetKnowledgeGap`. 404 shows `EmptyState` MSG04, other errors `ErrorState` with retry (MSG06). Text is rendered
as React text nodes only. No asker field exists. No Task 19-21 code; `src/shared` and `shared/api/generated` have no diff.

Attempt 1 blocking finding: the page rendered a second H1, against guideline 07 §126-127 ("Pages don't render their own H1"); the test asserted that H1.

I did not rerun the full suite (card). Related run (attempt 1): `npx vitest run src/features/knowledge-gap/pages/KnowledgeGapDetailPage.test.tsx` → 1 file, 7 tests passed.

## Criteria (attempt 1; Integration fixed in attempt 2)

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table; every AC-003.5 field is shown. |
| Completeness | pass | AC-010.4 and AC-010.8 (detail part) built and tested; AC-010.5 to .7 belong to Tasks 19-20. |
| Correctness | pass | Tests green. One test locked in the guideline violation (Issue 1). |
| Integration | fail → pass | Page H1 duplicated the AppShell H1 (route title "Knowledge gaps"); fixed in `50be802f`. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-010.4 examples with kind and time | PASS | `ExampleItem` (kind badge + `formatDateTime`); test 1 checks three examples |
| 2 | AC-010.4 Issue example key links to Issue Assist detail | PASS | `KnowledgeGapDetailPage.tsx:140-142`; test asserts `href === paths.issueAssistDetail('ITSUP-142')` and `HRHELP-208`; attempt 2 adds an encoded-key test |
| 3 | AC-010.4 link / previous link as link to `/tickets/<id>` or Wiki page | PASS | `linkDestination`; tests 3, 4 |
| 4 | AC-003.5 fields incl. closing time, closer name, last reopening time | PASS | `detailItems`; tests 3, 4 |
| 5 | AC-003.5 "5 newest examples" | PASS | the list renders what the API returns (backend caps at 5); no client slice needed |
| 6 | AC-003.9 unknown / out-of-scope / non-UUID id: same MSG04 | PASS | any 404 → `EmptyState MSG04`; attempt 2 tests all three cases |
| 7 | AC-003.11 no asker / Reporter | PASS | no such field in `KnowledgeGapDetail`; none rendered |
| 8 | AC-010.8 detail load failure: MSG06 with retry | PASS | `ErrorState` + `refetch`; test 'AC-010.8 shows loading, then MSG06 ...' incl. retry |
| 9 | AC-010.9 text, never HTML | PASS | test with `<script>`, `<img onerror>`, `<b>` in title, example and link title |
| 10 | Edge 35 (detail fails to load) | PASS | same test |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-010` → `6/10 acceptance criteria have a test`: AC-010.2, .3, .4, .8, .9, .10 covered. AC-010.1 shows ✗
(its test is in `menu-config.test.ts`, outside the trace paths; known since Task 16). AC-010.5 to .7 are uncovered, owned by Tasks 19-20. AC-010.4 is covered by
`KnowledgeGapDetailPage.test.tsx`.

## Checks against the frontend guidelines
- Feature layout, imports through `@/shared/api`, `@/shared/ui`, `@/shared/routing`; CSS module with antd tokens; no `dangerouslySetInnerHTML`; links only from `paths`.
- Guideline 07 §126-127: the header shows the route title as H1 and "Pages don't render their own H1". Violated in attempt 1 (Issue 1), fixed in attempt 2.
- Loading, error and 404 states use the shared `LoadingState`, `ErrorState`, `EmptyState`.
- Role-dependent UI: none on this page (actions come in Task 19-20).

## Issues (attempt 1)

1. **Medium (blocks)** — `KnowledgeGapDetailPage.tsx:154` — `<Typography.Title level={1}>` rendered a second H1 next to the AppShell header H1 (`AppShell.tsx:30`). Fix: `level={2}` and the test assertions to `level: 2`.
2. Low — `KnowledgeGapDetailPage.tsx:192-193` — a 403 showed `EmptyState MSG08`; the spec defines no 403 here and `ErrorState` already renders MSG08. Fix: drop the branch.
3. Low — `KnowledgeGapDetailPage.tsx:163-165` — an example-less topic showed `EmptyState MSG04`, copy the spec does not give for this case. Fix: remove the branch.
4. Low — `KnowledgeGapDetailPage.test.tsx:148-159` — the 404 test covered one unknown UUID only. Fix: add non-UUID and out-of-scope cases.
5. Informational — the seeded Issue keys had nothing to encode, so the encoded link was not exercised. Fix: add a key such as `A/B 1` and assert `/issue-assist/A%2FB%201`.
6. Informational — labels not literal in the spec (they paraphrase AC-003.5 / AC-010.2 field names; no other copy exists): "Back to Knowledge gaps", "Details", "Examples", "Signals (last 30 days)",
   "Total signals", "Last signal", "Created", "Closed at", "Closed by", "Link", "Last reopened", "Previous link", "Solution", "Wiki page", "Chatbot (Web)", "Chatbot (Jira App)", "Issue", "Overdue", "—".
   The "Back to Knowledge gaps" link has no spec basis at all. Recorded as an assumption; accept after the user agrees.
7. Informational — the task lists `F/hooks/useKnowledgeGaps.ts` for modification; the change adds `hooks/useKnowledgeGapDetail.ts` instead. Harmless; note it in the session log.

## Judgment calls (not settled by the spec)
- Label wording of the detail fields and the Back link (Issue 6).
- Topic title as an H2 under the shell's H1 (chosen in the fix) versus a shell route-title change.

## Test Report
Developer's checks (card): format:check, lint, typecheck, test (2233), build pass. Attempt 1 run: `KnowledgeGapDetailPage.test.tsx` → 7 tests passed. `src/shared` and `src/shared/api/generated` have no diff.

## Re-review (attempt 2)

Verdict: **pass** (APPROVE). Fix commit `50be802f` (`frontend`: 3 files, +45/-23); the later commit `2ceff694` only adds the attempt 1 review file. Worktree clean.

| Finding | Status | Evidence |
|---------|--------|----------|
| 1 second H1 | Fixed | `KnowledgeGapDetailPage.tsx:154` is now `level={2}`; all 6 heading assertions in the test moved to `level: 2`; the AppShell H1 is the only H1 |
| 2 403 branch | Fixed | branch removed; a 403 now goes to `ErrorState` (MSG08 from the error code) |
| 3 empty-examples MSG04 | Fixed | the Examples section renders only when `examples.length > 0`; no invented copy |
| 4 404 cases | Fixed | `it.each` covers an unknown UUID, `not-a-uuid` and an out-of-scope topic (`GAP_IDS.hrUnassigned` as PROJECT_MANAGER; `handlers.test.ts:62` confirms the PM cannot see it); each asserts MSG04, no "Try again", Back link |
| 5 encoded link | Fixed | seed adds example key `A/B 1` (4 examples, within the 5 cap); test asserts href `/issue-assist/A%2FB%201` |

Nothing new broke: `npx vitest run src/features/knowledge-gap` → 3 files, 30 tests passed (includes `mocks/handlers.test.ts` and the list page test that read the seed). `src/shared` has no diff. `EmptyState` is still used (404). Informational items 6 and 7 are unchanged and stay as recorded assumptions. No new findings.
