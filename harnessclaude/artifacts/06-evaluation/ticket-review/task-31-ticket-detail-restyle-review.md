---
module: ticket-review
feature: review-ticket-detail
task: 31
verdict: pass
attempt: 1
date: 2026-12-27
reviewer: tsolve-code-reviewer
---

# Review: KAN-681 PR 1, restyle Ticket Detail (uncommitted changes)

## Summary
Pass. The card's layout list is met and nothing was left out: "Used N times" is there (ReviewTicketContent.tsx:89), and
the review comment, MSG18, version tag, Evidence and every Details row are kept. No label, behaviour or route change.

## Criteria
| Criterion | Result | Evidence |
|---|---|---|
| Functionality | pass | AC-006.7 bar, place, Previous/Next unchanged; AC-006.8 order and columns in code and in the after-* shots |
| Completeness | pass | All card decisions found; no extra behaviour |
| Correctness | pass | 144 passed, 2 failed, both reported as failing without the change (developer verify) |
| Integration | pass | `ReviewTicketDetail` has one caller (TicketDetailPage); `notices` is its new prop |

## Traceability
`sdd.ts trace ticket-review STORY-006`: 8/8 acceptance criteria have a test.

## Issues
CRITICAL: none.

Informational:
1. `docs/bug-log.md` has no row for the failing `TicketDraftEditorPage.test.tsx` AC-013.14 test (BUG-692 covers only
   AC-018.10). Add one (project rule "Log every bug").
2. `ReviewTicketDetail.test.tsx:59` checks the DOM order only; the new AC-006.8 clause (one column: AI check, Solution,
   Evidence, Description, Details) is CSS `order` (ReviewTicketDetail.module.css:142-172), which jsdom cannot show.
   Proven only by the 375 px shot. Accept, or cover in a browser check.
3. `ReviewTicketDetail.module.css:26,55,78`, `VersionList.module.css:7`: pixel font sizes in feature CSS; guideline 07
   U3 allows them only in `shared/ui`. The card gives the sizes; ask the FE Lead, or move the title styles to `shared/ui`.
4. `VersionList.module.css:2-12` copies `.sectionTitle`; reuse `DetailSection` (export it from `features/review`) or
   share it with item 3.
5. `ReviewTicketDetail.module.css:7-16`: on a phone a published ticket's bar is about 160 px high and stays stuck
   (after-published-375-first-screen). Allowed by the card; check it is wanted.

Notes: on a narrow screen a screen reader reads Solution and Description before the AI check (DOM order). Keyboard
focus order still matches, because Solution and Description hold no controls.

## Test Report
See `task-31-ticket-detail-restyle-test-report.md`.
