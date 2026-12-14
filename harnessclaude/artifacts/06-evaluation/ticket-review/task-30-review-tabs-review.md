---
module: ticket-review
feature: review-tabs
task: 30
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: ticket-review — Task 30: review-tabs

## Summary
Independent review of AC-019.1 to AC-019.3 at `main` `f6fcd12c` (PR #456, plus the follow-up PR #457 that moved the landing path and links to `/review?tab=…`). `ReviewPage` shows the antd Tabs Waiting for review, Expired, Needs update and History with the key in `?tab=`; only the active tab mounts; an unknown or missing tab opens the queue; the three old routes redirect to their tab and keep their other parameters; the menu has one "Review" entry. All three criteria are implemented and tested. Targeted tests: 204 (10 in `ReviewPage.test.tsx` and 194 in the route, menu, landing and page tests that PR #456 changed), 0 failures; typecheck, eslint, prettier pass. No Critical or High finding; four Low findings. **Verdict: pass.** This file replaces the merge-time review of PR #456 (same file name, `reviewer: harnessclaude-reviewer`; it stays in git history). Its issues 1, 3 and 4 are fixed: the landing path now uses `paths.reviewTab('queue')` (`shared/auth/landing.ts:7`), `host-routes.test.tsx` waits for the h1 "Review" (`:46,65`), and `ReviewPage.test.tsx` has the "clears the previous tab filters and sort" test. Its issue 2 remains as Low 1.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-019.1: four tabs in the order of the spec, `queue` first and default (`ReviewPage.tsx:25-56`); each body is the existing page, rendered only when active. AC-019.2: `handleTabChange` calls `setSearchParams({ tab }, { replace: false })`, so Back and Forward move between tabs (`:22-24`); `ReviewTabRedirect` puts `tab` first and appends every other parameter except an old `tab` (`:58-64`); the three legacy routes are lazy redirects (`routes.ts:13-30`). AC-019.3: `parseReviewTab` falls back to `queue` for null or unknown values (`:14-16`). |
| Completeness | pass | The route table, menu, guard and landing tests name the new entry. Routes keep `roles: ['PROJECT_MANAGER']`, so the legacy routes are guarded before the redirect. E22 and E23 map to tests. The generated client and the OpenAPI do not change in this task. |
| Correctness | pass | 204/204 targeted tests. Typecheck, eslint and prettier pass. |
| Integration | pass | The inner pages change the URL through `setSearchParams((current) => …)` (`useListSearchParams`, History `clearDates`), so `tab` survives filter, sort and page changes. The queue stream (`useReviewQueueEvents`) lives in the queue body, so it closes when the tab changes (E23 test). `menu-config.ts` has one `REVIEW` entry shown to the Project Manager. |

### Stage 1 — Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-019.1 | PASS | `ReviewPage.test.tsx` "opens Waiting for review by default and switches across Expired, Needs update and History tabs"; "denies /review to a TICKET_RESOLVER, ADMIN, EMPLOYEE without loading queue data" (3 roles); `menu-config.test.ts` |
| 2 | AC-019.2 | PASS | "clears the previous tab filters and sort when switching tab"; "redirects old route … keeping its query parameters (E22)" (3 routes); "moves between tabs on Back and Forward and keeps the queue SSE open only on the queue tab (E23)" |
| 3 | AC-019.3 | PASS | "opens Waiting for review when the URL names an unknown tab (E22)" |

## Traceability
```
  ✓ AC-019.1  frontend/src/features/review/pages/ReviewPage.test.tsx
  ✓ AC-019.2  frontend/src/features/review/pages/ReviewPage.test.tsx
  ✓ AC-019.3  frontend/src/features/review/pages/ReviewPage.test.tsx
trace ticket-review (STORY-019): 3/3 acceptance criteria have a test
```

## Issues

No Critical or High finding.

1. **LOW (dead code, N2 of the earlier review): `selectedMenuPath` still special-cases the legacy paths.** `frontend/src/app/layout/menu-config.ts:105-119`. The legacy routes redirect at once, and nothing links to them now, so the branch (and `REVIEW_LEGACY_PATHS`) only covers a transient render. Fix: remove it, or keep it and say so in a comment.
2. **LOW (test data): the History redirect case uses `decision=REJECT`, which is not a History decision.** `ReviewPage.test.tsx:138`. The enum value is `REJECTED`; the test only checks that parameters survive, but the History tab behind it receives an invalid filter. Fix: use `REJECTED`.
3. **LOW (URL hygiene): an unknown tab stays in the URL and the redirect drops the hash.** `?tab=foo` shows the queue but keeps `tab=foo` (AC-019.3 only asks to open the queue); `ReviewTabRedirect` ignores `location.hash`. Optional: `replace` the URL with `?tab=queue` for an unknown value.
4. **LOW (i18n): the tab labels are literal strings in `ReviewPage.tsx`.** The spec quotes them and they have no MSG ids; accepted.

Assumptions made (no user available):
- AC-019.2 asks for "the tab in the URL", not for the other parameters to survive a tab change, so clearing the previous tab's filters when switching is accepted (it is tested).
- The Needs update tab body is covered in Task 29; here it is only checked that it mounts on `?tab=needs-update`.

## Test Report
See `task-30-review-tabs-test-report.md`. Summary: `ReviewPage.test.tsx` 10/10; `menu-config.test.ts` 11/11; `src/app/router` 127/127; `global-errors.test.tsx` 10/10; `landing.test.ts` 8/8; Expired, History, Queue and Queue recovery page tests 38/38; typecheck, eslint, prettier pass.
