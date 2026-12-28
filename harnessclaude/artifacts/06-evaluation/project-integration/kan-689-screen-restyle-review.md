---
module: project-integration
feature: kan-689-screen-restyle
task: KAN-689
verdict: pass
attempt: 1
date: 2026-12-28
reviewer: tsolve-code-reviewer
---

# Review: KAN-689 restyle of Jira Integration and Project Detail

## Summary
Pass. Uncommitted diff on 62b2a4dab (11 modified, 6 new files). Styling and layout only: no label, behaviour,
role check, route or mock handler changed. It matches the "Decisions you need" of KAN-689-2-dev. The one failing
test (AC-016.4, BUG-746) fails the same way on `main` and is not caused by this diff.

## Criteria
| Criterion | Result | Evidence |
|---|---|---|
| Functionality | pass | AC-013.7 columns and five state texts kept (`SiteProjectsTable.tsx`); AC-015.6 reason under the tag (`WaitingState.tsx`); AC-001.5, AC-018.7, AC-019.6 fields, order and texts unchanged |
| Completeness | pass | Three states are kit tags (grey, grey, yellow), stacked Jira tables, framed tabs, grouped Settings. No EXTRA behaviour |
| Correctness | pass | 62 of 63 tests pass; the failure is pre-existing (test report). No CRITICAL finding |
| Integration | pass | `STATUS_TAGS` only gains three keys; the colour-group test is updated; DataTable is used through its own `stacked` and `scrollX` props |

Card decisions checked: Action column 140 px with ellipsis off (BUG-682 kept); no hex colour, `.ant-*`
selector or new dependency. BUG-740..745 each have a test named with the id; by reading the old code, each
assertion fails without the fix (not re-run against reverted code). Ids 740..746 are not used on `origin/main`
or on an unmerged remote branch.

Screenshots spot-checked (`handoffs/KAN-689-shots/`): admin 1366 and 375, PM 375, members 1366 and 375,
settings 1366 and 375, waiting 1366. The Add member popup has no screenshot.

## Traceability
`sdd.ts trace project-integration STORY-013 STORY-015 STORY-016`: 24/24 acceptance criteria have a test
(AC-017.5, AC-017.6, AC-024.1 are named in tests but not in the spec; not from this diff).
`... STORY-001 STORY-018 STORY-019 STORY-023`: 42/42 acceptance criteria have a test.

## Issues
CRITICAL: none.

Informational (does not block):
1. `frontend/guidelines/07-ui-and-styling.md:86-90`: the StatusTag colour table lacks the three new tags.
   Fix: add "Waiting to complete" to Yellow, "Not in T-Solve" and "Not in Jira" to Grey (outside the developer
   card's scope; the mockup notes ask for it).
2. `docs/bug-log.md:746-751`: "Fixed in" of BUG-740..745 holds the branch name. Fix: put the PR number after
   `gh pr create`.
3. `frontend/src/features/jira-integration/components/MembersTable.module.css:17-28`: from about 530 to 760 px
   the Add member popup table (464 px) has no sideways scroll, so the scroll timeline is inactive and the fade
   mask stays on its last 32 px. Reasoned from the CSS, not seen in a browser. Fix: limit the `.candidates`
   rule to the widths where the table overflows.

## Test Report
See `kan-689-screen-restyle-test-report.md`. No PR yet, so there is no CI result.
