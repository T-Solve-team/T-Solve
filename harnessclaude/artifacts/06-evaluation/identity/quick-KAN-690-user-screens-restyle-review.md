---
module: identity
feature: quick-KAN-690-user-screens-restyle
task: quick
verdict: pass
attempt: 1
date: 2026-12-28
reviewer: tsolve-code-reviewer
---

# Review: identity — KAN-690: restyle the user screens and My Profile (PR #911, head 1cdbc8e37)

## Summary
Styling change plus three logged bugs. Labels, columns, requests, roles and permissions are unchanged. No blocking
finding; six informational ones, of which issue 1 is the one worth fixing before the merge.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Same labels, columns, handlers, disabled rules and `aria-describedby` links in the diff; the five screens match the mockup at 1366 and 375 px, except the issues below |
| Completeness | pass | BUG-760 to 762 fixed, each with a test named with its id; AC-003.14 to 003.16 and 003.25 keep their code |
| Correctness | pass | No CRITICAL finding; CI green on the head; the one local failure (BUG-763) also fails on unchanged `main` |
| Integration | pass | No change in `src/shared`; no import from `features/review`; no new dependency, hex colour, `.ant-*` selector or `!important` |

## Traceability
`sdd.ts trace identity STORY-003 STORY-004 STORY-005 STORY-006 STORY-012 STORY-013 STORY-014`: 113/115. The other two,
AC-004.9 and AC-004.14, are "ambiguous" (`UserListIT.java`; the workspace spec has the same ids), not without a test.
Both are backend and not touched here.

## Issues (all informational)

1. `frontend/src/features/users/components/UserScreens.module.css:131` (`.checks`) — the role checkboxes now stand in
   a column 22 px apart; the mockup gives each row 32 px (`.check{min-height:32px}`). On a phone that is under the
   24 px minimum target size (WCAG 2.5.8), and these boxes change a user's Roles. Fix: add
   `row-gap: var(--ant-margin-xs)` to `.checks` (User Detail and Add user).
2. `UserScreens.module.css:94` and `features/my-profile/components/MyProfile.module.css:50` (`.rows tr td`) — antd's
   own rule wins over the bottom padding: measured 8 px above and 16 px below, and 8/0 on the last row, where the CSS
   and the mockup say 8/8. Review's Ticket Detail measures the same 8/16, so the screens are consistent. Fix, if
   wanted: double the class, here and in Review together.
3. `UserScreens.module.css:34` (`.part`) — when the mapping options fail to load there is no Save row, so the last
   part's line and the frame's line make a double line at the bottom. Fix: no bottom border on the last part when no
   `.foot` follows it.
4. `frontend/src/features/users/pages/UserListPage.tsx:38` — several long Department names are still cut with "…" on a
   phone, where the full text (a hover tooltip) cannot be opened; guideline 07 U6 says nothing may be cut off there.
   The cut itself is not new. Fix, if wanted: `ellipsis: false` and plain text, as for Roles.
5. `frontend/src/features/users/components/UserStatusActions.tsx:85` — on an Admin's own User Detail at 375 px the
   Deactivate button stands in the middle of the bar, because it is right-aligned inside a block that wraps to the
   left. The component is not in the diff. Fix, if wanted: let that block fill the row on a phone.
6. `docs/bug-log.md:754` — BUG-763 says "Not checked in CI". The test passes in CI on this PR, so the failure is seen
   only in local (Windows) runs. Fix: update the note.

## The two `Section.tsx` copies
Not worth merging within this scope. A feature may import another only for the allowed pairs (guideline 01, lint rule
`import-x/no-restricted-paths`), so the only shared home is `src/shared/ui`, which is out of scope. The components are
17 and 23 lines; the real repetition is the CSS (`.title`, `.columns`, `.main`, `.side`, `.rows`, `.label`, `.list`).
Review's `DetailSection` is a third copy of the same title style, so a follow-up for the FE Lead makes sense: one ruled
section in `shared/ui` for the three features. That would also end these uses of the 24 px font size outside the kit,
which guideline 07 U3 allows only in `shared/ui`.

## Screens against the mockup
Rendered from the branch on the mock API in headless Chrome at 1366, 768 and 375 px, with the fixtures and with long
values. No page scrolls sideways at any of the three widths; at 768 px the User List table scrolls inside its frame, as
the kit intends. The phone pager fits on one line.

- BUG-760: My Profile is 375 px wide at 375 px, and the Projects rows stack.
- BUG-761: five Roles wrap over three lines and are all readable.
- BUG-762: tag and mark share one line (47 px rows); two marks on one user wrap to a second line.
- Accepted differences: My Profile keeps the folder icon of the Spaces (mockup: a small arrow), and long Space names
  stay cut with "…" (card decision).

Not covered: the hand-over and confirm dialogs, the "checking" and error states inside the User Detail bar, a failed
save on Jira mapping, and other browsers.

## Assumptions made
- The developer's verify ran before `main` was merged in. The only file that both the merge and this PR change is
  `docs/bug-log.md` (no duplicate id, no conflict marker), and CI passed on the merged head, so I took CI as the full
  result instead of asking for a new local run.

## Test Report
See `quick-KAN-690-user-screens-restyle-test-report.md`. Security review not run: the diff touches no authorisation,
request, upload or URL handling.
