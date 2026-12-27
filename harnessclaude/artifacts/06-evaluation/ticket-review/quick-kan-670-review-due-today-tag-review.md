---
module: ticket-review
feature: quick-kan-670-review-due-today-tag
task: KAN-670
verdict: pass
attempt: 2
date: 2026-12-27
reviewer: tsolve-code-reviewer
---

# Review: ticket-review — KAN-670: "Due today" tag and review due date without a time

Reviewed: uncommitted diff against `main` (`6fb06020d`) on `feat/KAN-670-ticket-review-due-today-tag`, plus
untracked `ReviewDueDate.tsx` and `ReviewDueToday.test.tsx`.

## Summary

Both CRITICAL findings of attempt 1 are fixed. The due day is now the printed (Vietnam) date and "today" is taken
in the Workspace's zone. The zone tests send `+07:00` values only.

Attempt 1 findings:

1. `ReviewDueDate.tsx` — due day read in the Workspace zone: fixed (`ReviewDueDate.tsx:15-16`,
   `date.tz(APP_TIME_ZONE)` compared with `todayIn(timeZone)`; `formatDate` prints in the same zone).
2. `ReviewDueToday.test.tsx` — payload with an offset the API never sends: fixed. All values are `+07:00`; cases
   behind UTC+07:00 added (Pago Pago on both screens, Asia/Kolkata at 23:30 on 04/10 and 11:30 on 05/10).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-001.9 and AC-001.10 hold, also for zones behind UTC+07:00 |
| Completeness | pass | AC-001.9, AC-001.10 and search AC-001.3 implemented; no extra behaviour |
| Correctness | pass | 14/14 in `ReviewDueToday.test.tsx`; no CRITICAL finding |
| Integration | pass | Matches the API encoding of `reviewDueDate` (00:00+07:00) |

| AC | Status | Evidence |
|----|--------|----------|
| ticket-review AC-001.7 | PASS | column order unchanged; the tag wrapping under the date is accepted as "beside" (FE Lead, card) |
| ticket-review AC-001.9 | PASS | `ReviewDueDate.tsx:15-16`; `ReviewDueToday.test.tsx` AC-001.9 cases, both screens |
| ticket-review AC-001.10 | PASS | `ReviewDueDate.tsx:19`; `ReviewDueToday.test.tsx` AC-001.10, both screens |
| search AC-001.3 (STORY-001) | PASS | `SolutionsTable.tsx:48`; unchanged since attempt 1 |

## Traceability

- `trace ticket-review STORY-001` (this attempt): 10/10 acceptance criteria have a test.
- `trace search STORY-001` (attempt 1; the search files are unchanged since): 19/19.

## Issues

CRITICAL: none.

Informational: none.

Security review: not run; the change reads `session.timeZone` for display only and touches no auth, role,
personal data, upload or URL handling.

## Test Report

See `quick-kan-670-review-due-today-tag-test-report.md`. No PR yet, so no CI result.
