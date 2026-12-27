---
module: ticket-review
feature: kan-680-review-screen-restyle
task: KAN-680
verdict: pass
attempt: 1
date: 2026-12-27
reviewer: tsolve-code-reviewer
---

# Review: ticket-review — KAN-680 Review screen restyle (PR #892, 8117defa3)

## Summary
Styling only, as asked. No label, route, handler or state changed; `danger` on Reject and the `actions` wrapper are the only markup changes of substance. No CRITICAL finding. CI on the PR is green, including the four frontend test shards. Security review not run: the change touches no auth, personal data, upload or user-supplied URL/HTML.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | The five criteria of the card hold (table below). |
| Completeness | pass | The card's decisions are in the code: one frame, `--table-outline: none`, tab counts, toolbar, title weight, tag corners, pagination, 760 px rules. The pixel look was not checked here (no browser run); it relies on the developer's screenshots. |
| Correctness | pass | 84 of 87 local review tests passed; the three failures are explained in the test report. CI green. |
| Integration | pass | No API or generated-client change. `--table-outline` is inherited only inside the tab panel; dialogs are portals and are not affected. |

### Stage 1 — Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-001.3 | PASS | `SelectionStatus` unchanged, now a direct child of the toolbar; `ReviewQueuePage.test.tsx` 7/7 alone |
| 2 | AC-001.8 | PASS | `selectedCount > 0` / `selected.length > 0` guards kept in all three toolbars |
| 3 | AC-007.3 | PASS | No selection logic change; `ExpiredTicketsPage.test.tsx` 7/7 alone |
| 4 | AC-018.9 | PASS | Same three buttons and handlers; `NeedsUpdateTab.test.tsx` AC-018.9 passes |
| 5 | AC-019.1 | PASS | Tabs items unchanged, only `classNames` added; `ReviewPage.test.tsx` passes |

## Traceability
`sdd.ts trace ticket-review`: 100/142 have a test. The misses are outside this diff ("ambiguous" test names and backend criteria). For STORY-001, 007, 018, 019: 30/32; missing AC-001.9 and AC-001.10 (spec change of KAN-670, "Due today" tag and date without time, not part of this card).

## Issues

CRITICAL: none.

Informational:
1. **LOW** `frontend/src/features/review/pages/ReviewHistoryPage.tsx:150-158` — the MSG39 and MSG06 texts are now direct children of the frame with no padding (`Flex vertical` lost its gap, the panel has none), so the text touches the toolbar line and the left border. Fix: wrap them in an element with the toolbar's padding (CSS Module).
2. **LOW** `docs/bug-log.md:705` — the BUG-693 row has "—" under "Fixed in"; the workbook asks for the PR number in the same PR. Fix: write #892.
3. **LOW** `frontend/src/features/review/pages/ReviewPage.module.css:14,28-32,51-66` — element selectors (`ul`, `li`, `div:has(> table)`) with repeated classes reach into antd internals (the spirit of guideline U3); an antd upgrade would break the look silently. Fix: for pagination and table scroller, let the FE Lead expose antd `classNames` through `DataTable`.
4. **LOW** `frontend/src/features/review/pages/ReviewPage.module.css:61-66` — a browser without scroll-driven animations (Firefox by default) applies the end frame of `fade-end` at once, so it shows no fade. The table still scrolls. Read from the CSS, not tried in a browser.
5. **LOW** `frontend/src/features/review/pages/ReviewPage.test.tsx:87-94` — the BUG-693 test checks only that the class is wired to the tab; it does not check the wrap rule. Accepted (jsdom has no layout).

## AC-001.1 flakiness
Not caused by this diff, as far as the evidence goes. In the whole-folder run it timed out at `ReviewQueuePage.test.tsx:45` (a button still disabled after 5 s; the test took 15.6 s); alone the file passes 7/7 and CI passes. The diff changes nothing that enables or disables a button. It was not run on `main`, so this is inference, not a measurement. The same run also timed out `ExpiredTicketsPage.test.tsx:88` (AC-007.3), which passes alone (7/7).

## Judgment calls
- AC-001.9 and AC-001.10 have no test: not counted against this card, which changes no criterion.
- The developer's verify had two failing tests; the card names both and CI is green on the same commit, so the review went ahead.
- No status changed in `progress.json` (the card asks for none).

## Test Report
See `quick-kan-680-review-screen-restyle-test-report.md`.
