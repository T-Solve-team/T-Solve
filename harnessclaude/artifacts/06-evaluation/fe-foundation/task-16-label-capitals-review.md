---
module: fe-foundation
feature: label-capitals
task: 16
verdict: pass
attempt: 1
date: 2026-12-31
reviewer: Claude (session that merged the PR; not an independent reviewer)
---

# Review: fe-foundation — Task 16 label-capitals (BUG-824, KAN-717), PR #937

## Summary
Reviewed the diff of PR #937 (merged as ac14a0ae) against AC-005.6. Menu entries, screen titles and popup titles are in title case; buttons, labels, column headers and section titles in sentence case; the Help guides follow. No blocking finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-005.6, by reading the diff and by the named tests |
| Correctness | pass | CI of PR #937 was green on the merged head |

## Tests
Named with the criterion or BUG-824: frontend/src/app/router/routes.test.tsx. They ran in CI only, not locally.

## Not checked
The change was not tried in a browser or on staging. The new test covers menu entries and route titles; popup titles and buttons are covered by the changed tests of their screens, not by one general test.
