---
module: fe-foundation
feature: quick-KAN-696
task: 0
verdict: fail
attempt: 1
date: 2026-12-29
reviewer: tsolve-code-reviewer
---

# Review: fe-foundation — KAN-696 (final check of the redesign), PR #919

## Summary
Reviewed `git diff origin/main...HEAD` at a2f543b2e against the sweep findings 1–9, the critique findings F1–F9 and the
criteria of the touched screens. The work is sound apart from the Console: CI is red with two failures, both caused by
this PR. One is a real regression (Operator Audit scrolls sideways at 1366 px again, BUG-759), the other a test that
still expects two error boxes. Both are small fixes.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | Fixing BUG-812 brings BUG-759 back (issue 1). The other findings are fixed |
| Completeness | pass | Sweep 1–9 and F1, F3–F9 done; F2 and the chatbot "Retry" left on purpose (card) |
| Correctness | fail | CI: 2 failed of 1,727 frontend tests; both also fail locally, alone |
| Integration | pass | The guards, route table and Space Settings tests pass; no API or dependency change |

## The four points of the card
- **`useRestoreFocus`**: works. In Chrome on mocks, opened by keyboard and closed with Escape, focus went back to New
  Department (its field has `autoFocus`), Grant access, Reject and Console Suspend.
- **ForbiddenPage and guards**: the file is a pure move (100 % rename); `guards.tsx` changes one import. Conditions and roles
  are unchanged. Space Settings keeps its condition (`!isManager` or 403) and shows MSG08 (wiki AC-006.14).
- **DataTable loading text**: the first load is right. Side effect on empty lists: issue 3.
- **`cells.text` "—"**: read at all call sites; no double dash and no criterion that wants a blank. Leftovers: issues 4 and 5.

## Traceability
`sdd.ts trace` for the touched stories (run on the `main` checkout; this PR changes no spec):
chatbot STORY-002 16/16 · tracker STORY-017 6/6 · platform-console STORY-001, 004, 007, 010, 011 63/63 · workspace
STORY-002 14/14 · wiki STORY-006 14/14 · dashboard-audit STORY-005 11/11 · knowledge-gap STORY-010 11/12 (AC-010.1) ·
identity STORY-004, 006, 012 47/49 (AC-004.9 and AC-004.14 "ambiguous"). The three gaps come from the module path settings
and are not touched by this PR.

## Issues

CRITICAL (blocks pass: failing tests)
1. `frontend/src/features/platform-console/pages/AuditPage.tsx:35` — Action 160 → 220 makes the table 1,130 px in a
   1,086 px area at 1366 px (1,071 px with a scrollbar), so it scrolls sideways: guideline 07 U6, and BUG-759 (Closed) is
   back. `console-tables.test.tsx:72` fails.
   Fix: "Workspace reactivated" needs about 177 px, so set Action to 180 and take 20 px from another column (for example
   Target 230 → 210), total 1,070. Change the `220px` in the BUG-812 test (`AuditPage.test.tsx:31`) too.
2. `frontend/src/features/platform-console/pages/ConsoleLoginPage.test.tsx:94` — expects MSG08 twice ("The counts and the
   table each say so"); since BUG-803 there is one box. The behaviour still meets AC-011.8, the test is out of date.
   Fix: expect one, and correct the comment.

Informational (does not block)
3. `frontend/src/shared/ui/DataTable/DataTable.tsx:121` — `loading && !rows?.length` is also true when a known-empty list
   is refetched. Pages that pass `isFetching` swap "No results found." for "Loading ..." and back: Console Workspaces every
   30 s (reproduced with `?q=zzzz` and Refresh), and User List, Knowledge gaps, audit lists and histories on window focus.
   Fix: use `loading && rows === undefined`, and let pages that pass `[]` while pending (My Tickets) pass `undefined`.
4. `frontend/src/shared/ui/DataTable/cells.tsx:19` — `cells.dateTime` still returns a blank for no value, for example User
   List "Last sign-in" of a person who never signed in; BUG-814 covers text cells only.
   Fix: return "—" there too, or say in BUG-814 that dates are left out.
5. `frontend/src/features/review/components/NeedsUpdateTable.tsx:52` — `cells.text(t.writerName) ?? '—'`: the fallback can no
   longer run. Fix: drop `?? '—'`.
6. `docs/bug-log.md` — the PR column of the Fixed rows BUG-800 to 808, 810 and 812 to 818 is empty. Fix: `#919`. BUG-809 says
   "CI not checked": that test file passes in CI (7 of 7).
7. `frontend/guidelines/07-ui-and-styling.md` §3 — the kit table lacks `ForbiddenPage` / `errorPageStyles` and the new
   `ErrorState` props `retryText` and `isRetryDisabled`. Fix: add them.

## Security
Import path and look only: no endpoint, role, dependency, secret or HTML rendering changed. No finding.

## Test Report
See `quick-KAN-696-test-report.md`.

## Assumptions made
- A sideways scroll at 1366 px counts as a fault although platform-console has no criterion for it: guideline 07 U6 and the
  BUG-759 test both ask for the fit.
- One error box for a refused Console page (issue 2) is the wanted result of BUG-803.
