---
module: wiki
feature: wiki-other-screens
task: 31
verdict: pass
attempt: 1
date: 2026-12-28
reviewer: tsolve-code-reviewer
---

# Review: wiki — Task 31: restyle the document page, upload and Space settings (KAN-685, PR #905, 7a3bc1785)

## Summary
Styling and layout only. Labels, actions, their order and the conditions that show them are unchanged.
No CRITICAL finding. No hex colour, `.ant-*` override or new dependency. The pass holds only if the four
`frontend-tests` shards of CI, still running at review time, finish green.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Actions on 11.2 moved to the card head with the same conditions (AC-005.13, AC-005.18, AC-009.19). Upload controls wrapped in a card, handlers unchanged (AC-004.18 to AC-004.23). Space settings: title class and column widths only (AC-006.11 to AC-006.14) |
| Completeness | pass | 11.2, 11.3 and 11.5 restyled. No behaviour outside the spec |
| Correctness | pass | Wiki tests 67/67 here. BUG-709 to BUG-712 have tests naming them |
| Integration | pass | No API, route or interface change |

Security review: not run; no change to auth, roles, upload handling or user-supplied HTML.

## Traceability
`sdd.ts trace wiki STORY-002 STORY-004 STORY-005 STORY-006`: 83/83 acceptance criteria have a test.
Warning, not from this change: AC-024.11 is named in tests but not in the wiki spec.

## Issues (informational, none blocks)

1. `docs/bug-log.md:719-722`: the PR column of BUG-709 to BUG-712 still says "TBD (PR not opened)". Fix: write
   `PR #905`, commit and push before reporting the PR ready. Rows BUG-705 to BUG-708 of #902 will conflict: keep both.
2. `frontend/src/features/wiki/components/WikiUploadTable.tsx:58,118`: at 1366 px the Title input shows about
   11 characters and Extracted text reads "Connect to t..." (`after-upload-rows-1366.png`). Fix: take width from
   Visibility and Result and give it to Title, keeping the total at 1000.
3. `frontend/src/features/wiki/pages/WikiDocumentPage.module.css:581`: the details rail is looser than the mockup,
   so Index falls below the fold at 1366 x 768 (`after-doc-data-1366.png`). Fix: tighten the spacing of the
   `Descriptions` items with its `classNames`.

Not verified: the rendered PDF/DOCX view on 11.2 (no screenshot; the mocks fall back to plain text).

## Test Report
See `task-31-wiki-other-screens-test-report.md`.
