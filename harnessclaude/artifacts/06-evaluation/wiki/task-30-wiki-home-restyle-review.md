---
module: wiki
feature: wiki-home-restyle
task: 30
verdict: pass
attempt: 1
date: 2026-12-28
reviewer: tsolve-code-reviewer
---

# Review: Wiki Home restyle (KAN-685, PR #902, 0f6b4c368)

## Summary
Pass. Styling and layout only: labels, actions, role gates (New folder, Space Settings, Upload documents) and
requests are unchanged. No CRITICAL finding. Quick change, so no feature status was changed. security-review not
run: no auth, data, upload or URL handling changed.

## Criteria
| Criterion | Result | Evidence |
|---|---|---|
| Functionality | pass | AC-002.14 to .18, .21 to .25, .27 hold; WikiHomePage tests pass |
| Completeness | pass | BUG-705 to 708 fixed, each with a named test; search stays in the list pane (accepted difference) |
| Correctness | pass | 66 of 68 local; the 2 failures are in untouched TrashTable and pass in CI |
| Integration | pass | CSS classes used by WikiPreview and FolderTree exist; no reference to the removed `.ellipsis` |

Visual check: developer screenshots (data, search with no result, failed index; 1366 and 375) against the mockup's
CSS and markup. Guideline 07: no hex colour, no `.ant-*` override, no new dependency, panes stack at 760 px.

## Traceability
`sdd.ts trace wiki STORY-002`: 28/28 acceptance criteria have a test. The id AC-024.11 is in tests but not in this
spec (not touched by this PR).

## Issues (informational)
1. `docs/bug-log.md:719` to 722 - the PR column of BUG-705 to 708 is empty. Fix: write #902.
2. `frontend/src/features/wiki/components/TrashTable.test.tsx:266` and `:297` - fail on this machine and are not in
   the bug log. The button is still named "loading Restore" / "loading Delete permanently" when `getByRole` runs
   (antd loading icon not yet removed in jsdom). Fix: log a Low bug; in a later change use `findByRole`.

## TrashTable failures
Not date-dependent: the fixture dates are only displayed. Not caused by this PR: component and test are unchanged.
Failed in both local runs (wiki folder, then the file alone) and passed 5/5 in CI (frontend-tests 3/4). So it
depends on the environment (timing of the antd animation, likely cause), not a product defect.

## Test Report
See `task-30-wiki-home-restyle-test-report.md`.
