---
module: identity
feature: none (quick change, KAN-687 signed-out pages)
task: KAN-687
verdict: pass
attempt: 1
date: 2026-12-28
reviewer: Claude (tsolve-code-reviewer)
---

# Review: identity — KAN-687 signed-out pages (Login, Console sign-in, answer page)

## Summary
Pass. Uncommitted change on top of 91b6f69de. Styling only: labels, messages, sign-in handlers, error-code checks and answer requests are unchanged. No CRITICAL finding. One documentation conflict (finding 1) needs a decision before the merge.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | identity AC-001.40 to AC-001.43, platform-console AC-011.7 and AC-011.8, tracker AC-017.3 and AC-017.4 (page part) hold |
| Completeness | pass | Mockup choices 1 to 6 are built; small differences in findings 2 and 3. BUG-780 to BUG-783 have a test each; BUG-784 is logged Open |
| Correctness | pass | 154/154 in the files run (see the test report) |
| Integration | pass | Route, router and guideline tests pass; no reference to the two deleted css files is left; heading names are unchanged |

Security: short inline check instead of the security-review skill, because no auth logic changed. `startSignIn`, `returnTo` and the error-code allow-lists are untouched; the error is still rendered as React text (edge 39 test passes); no new dependency.

## Traceability
`sdd.ts trace` in the worktree: identity AC-001.40 to AC-001.42, platform-console AC-011.7 and AC-011.8, tracker AC-017.1 to AC-017.6 all have a test. AC-001.43 is named in LoginPage.test.tsx.

## Issues
Medium (documentation, not code):
1. frontend/src/shared/ui/SignedOutLayout/SignedOutLayout.tsx:47 and SignedOutLayout.module.css:50 — the line drawing and the 66 px title contradict decision C17 (harnessclaude/artifacts/03-modules/platform-console/spec.md:62): the Workspace app and the Console use "no drawings", and large display headings belong to the landing page and sign-up. The later approved mockup settles the design, so the C17 text is out of date. Fix: add the signed-out pages to C17 (Change Mode, user approval), and to guideline 07.

Low:
2. frontend/src/features/issue-answer/pages/AnswerPage.tsx:41 — card padding is 24 px at both widths; the mockup has 32 px, and 20 px on a phone. It is SectionCard's own padding. Fix: accept 24 px, or add a padding option to SectionCard.
3. frontend/src/features/issue-answer/pages/AnswerPage.module.css:15 — the Issue heading has no line-height, so it takes the H1 token 1.2; the mockup has 1.1. Fix: `line-height: 1.1`.
4. frontend/src/features/platform-console/pages/ConsoleLoginPage.test.tsx:83 and frontend/src/features/issue-answer/pages/AnswerPage.test.tsx:169 — the titles say "the logo and the product name", but only the image's alt text is checked; the tests stay green if the visible name goes. Fix: also assert the visible text.
5. docs/bug-log.md:747-750 — the PR column is empty. Fix: fill it right after `gh pr create`.

## Assumptions made
- Finding 1 does not fail the review: the review card says the mockup is approved as is, and C17 is a style decision, not an acceptance criterion.
- An `<img>` of favicon.svg instead of the LogoMark component is accepted: the AC-001.40 test needs an IMG element, and the BUG-780 test compares the drawing with LogoMark.
- No h1 while loading or on a link error is BUG-784, not a finding (card).

Not checked: nothing was run in a browser. 9 of the 14 "after" screenshots were compared with the mockup source. The pending, loading and send-error states have no screenshot and were read in code only.

## Test Report
See kan-687-signed-out-pages-test-report.md.
