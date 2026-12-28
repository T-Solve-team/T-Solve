---
module: triage
feature: quick-KAN-686-issue-assist-restyle
task: quick
verdict: pass
attempt: 1
date: 2026-12-28
reviewer: tsolve-code-reviewer
---

# Review: triage — KAN-686: restyle Issue Assist (PR #901, commit 133743c3e)

## Summary
Styling change plus the four logged faults. Labels, requests and criteria are unchanged. No blocking finding;
four informational ones.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-009.9, 009.10, 009.11, 009.13, 009.14 and AC-008.7 keep their code and tests (27 page tests pass) |
| Completeness | pass | BUG-705 to 708 fixed, each with a named test (deep-link part of 708 untested, issue 2) |
| Correctness | pass | No CRITICAL finding; run tests pass |
| Integration | pass | `StatusTag` only gains five entries; no other importer of the changed CSS module |

## Traceability
`sdd.ts trace triage STORY-009`: 14/14 acceptance criteria have a test (009.1, 009.3 to 009.8 and 009.12 are
backend, untouched). The same run lists ids in tests but not in the spec (AC-004.5, 015.7, 015.24, 021.3, 022.1,
023.16), none added by this diff.

## Issues (all informational)

1. `docs/bug-log.md:719-722` — the PR column of BUG-705 to 708 is `TBD`. Fix: write `PR #901` in the four rows.
2. `frontend/src/features/triage/pages/IssueAssistPage.test.tsx:703` — the deep-link scroll has no test: with the
   `useEffect` at `IssueAssistPage.tsx:79` removed, `onClick` alone still satisfies every expectation. Fix: render
   `paths.issueAssistDetail(ISSUE)` with the phone `matchMedia` stub and expect the pane to scroll.
3. `frontend/src/shared/ui/StatusTag/status-tags.ts:53-61` and `features/triage/lib/issue-assist-labels.ts:14` — the
   outcome labels are now written twice (filter and tag), while guideline 07 keeps status labels in `STATUS_TAGS`.
   Fix: build the filter options from `STATUS_TAGS[key].label`.
4. `frontend/src/features/triage/components/IssueAssist.module.css:42` — at 1366 px the selected Outcome
   "Waiting for reporter" is cut to "Waiting for repor..." (`after-empty-1366.png`). The same is in
   `before-empty-1366.png`, so it is not new. Fix, if wanted: give the Outcome column more width.

## Screens against the mockup
Compared: all `after-*.png` (chosen, none, loading, empty, error; 1366 and 375) with the mockup rendered in headless
Edge. No sideways scroll or clipped text in them except issue 4. Differences:
- Detail title 20 px, on one line at 1366 (mockup 24 px, two lines): accepted.
- The empty-state icon is the kit's `EmptyState` inbox, not the mockup's drawing.
- App shell (two more menu items, user name, bell count, dev user switcher) and row order come from the mock app.
- "Not a duplicate", "Confirm" and "Mark as wrong" are absent: shots signed in as Project Manager, and the code
  keeps the same conditions.
- "Skip to content" shows over the detail in `after-chosen-full-375.png`: shell skip link, outside this diff.

Not covered by any shot: date error, detail not found, the four dialogs, the duplicate and wrong-mark buttons, a
filled date range, the "Reopened", "Closed, no response", "Waiting for reporter" and "No suggestion" tags, and the
timeline at 1366.

Not verified: a deep link scrolls while the list above is still loading. In a browser without CSS scroll anchoring
the detail could move down when the rows arrive.

## Test Report
See `quick-KAN-686-issue-assist-restyle-test-report.md`. Security review not run: the change touches no
authorisation, data, upload or URL handling.
