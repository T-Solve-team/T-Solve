---
module: knowledge-gap
feature: KAN-693-knowledge-gap-screens (quick change, BUG-695 to BUG-698)
task: KAN-693
verdict: pass
attempt: 1
date: 2026-12-27
reviewer: tsolve-code-reviewer
---

# Review: knowledge-gap — KAN-693 list and detail restyle (uncommitted diff)

## Summary
Pass. Styling only: no label, route, API call or acceptance criterion text changed. The four faults are fixed, each
with a test and a screenshot. One point needs the user before commit: BUG-696 reverses the decision in the spec change
log of 24/12 ("an open topic shows "Open" as text").

## Criteria
| Criterion | Result | Note |
|---|---|---|
| Functionality | pass | AC-010.2 to AC-010.12 unchanged in behaviour; the 41 module tests pass |
| Completeness | pass | BUG-695: date is plain text, Overdue tag stays (test, after-list-1366). BUG-696: Open is a tag (test, after-list-1366). BUG-697: heading font (test pins class and rule, after-detail-1366/375). BUG-698: bar with back link and four buttons, name below (test, after-detail-1366/375) |
| Correctness | pass | No CRITICAL finding |
| Integration | pass | Feature folder and bug log only; no shared or app change; no hex, no `.ant-*` selector, no new dependency |

At 375 px the list, detail, empty, failed and popup shots show no page sideways scroll (the table scrolls in its
frame, allowed by U6). Keyboard focus styles are not overridden; focus visibility was not tried in a browser here.
The detail page restructure keeps the same states: missing id and 404 give MSG04, other errors the retry, then loading.

## Traceability
`sdd.ts trace knowledge-gap STORY-010`: 11/12. AC-010.2 to AC-010.12 have tests in the feature. AC-010.1 is reported
without a test only because it is tested outside the module paths (`frontend/src/app/layout/menu-config.test.ts`
lines 40 and 98 name it); not touched by this diff.

## Issues
CRITICAL: none.

Informational:
1. `harnessclaude/artifacts/03-modules/knowledge-gap/spec.md:16` — the change log says an open topic shows "Open" as
   text; the code now shows a tag (card decision, BUG-696). The AC-010.2 wording allows both. Fix: the user confirms,
   then a change-log row records the new decision (editing the spec needs a new approval).
2. `docs/bug-log.md:709-712` — the PR column holds the branch name. Fix: write the PR number after `gh pr create`.
3. `frontend/src/features/knowledge-gap/pages/KnowledgeGapDetailPage.tsx:149` and `.module.css:7-51` — the sticky bar,
   scroll padding and title style are a copy of `ReviewTicketDetail`. Fix later: move to `shared/ui` with the FE Lead.
4. `frontend/src/features/knowledge-gap/pages/KnowledgeGapDetailPage.module.css:31` — `font-size: 38px` against rule U3
   (no pixel font sizes); same value as Ticket Detail. Fix together with item 3.
5. `frontend/src/features/knowledge-gap/pages/KnowledgeGapDetailPage.module.css:36` — at 375 px the sticky bar with two
   rows of buttons stays about 160 px high while scrolling. No change needed unless the user dislikes it.

## Test Report
See `KAN-693-knowledge-gap-screens-test-report.md`. Vitest `src/features/knowledge-gap`: 6 files, 41 passed.
