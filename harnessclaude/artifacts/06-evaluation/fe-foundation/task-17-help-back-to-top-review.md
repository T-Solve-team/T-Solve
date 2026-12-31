---
module: fe-foundation
feature: help-back-to-top
task: 17
verdict: pass
attempt: 1
date: 2026-12-31
reviewer: Claude (session that merged the PR; not an independent reviewer)
---

# Review: fe-foundation — Task 17 help-back-to-top (BUG-822, KAN-715), PR #939

## Summary
Reviewed the diff of PR #939 (merged as 9b3d5ad7) against AC-014.5. A "Back to top" button returns the view and the focus to the start of the guide. No blocking finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-014.5, by reading the diff and by the named tests |
| Correctness | pass | CI of PR #939 was green on the merged head |

## Tests
Named with the criterion or BUG-822: frontend/src/features/help/pages/HelpPage.test.tsx. They ran in CI only, not locally.

## Not checked
The change was not tried in a browser or on staging. The test does not check that the button is visible: jsdom never ends its fade. `sdd.ts trace` does not find AC-014.x, because the paths of the module leave out `features/help`.
