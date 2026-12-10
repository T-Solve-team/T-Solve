---
module: ticket-review
feature: review-tabs
task: 30
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
---

# Review: ticket-review — Task 30: One Review screen with tabs (PR #456, 4226cfe7)

## Summary
MERGE. AC-019.1–019.3 are met by `ReviewPage` (antd Tabs, `?tab=`, only the active tab mounted), three redirect routes that keep the other query parameters, and one "Review" menu entry. No blocking finding. Non-blocking: landing path and the Back link still use the legacy URLs (two redirect hops); some edge paths are untested.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Tabs Waiting for review / Expired / Needs update / History, first by default (ReviewPage.tsx:19-50); unknown or missing tab falls back to queue via `parseReviewTab`; tab change is a push (Back/Forward work); `setSearchParams({tab})` drops the previous tab's filters (no leak between tabs); old routes redirect with `replace`, other params kept, any `tab` param dropped (ReviewPage.tsx:54-63). |
| Completeness | pass | AC-019.1, .2, .3 each have a named test; E22 and E23 covered. Role: routes keep `roles: ['PROJECT_MANAGER']` (routes.ts) as the spec names; legacy routes keep the same guard, so a non-PM is refused before any redirect. |
| Correctness | pass | 458 tests in src/features/review, src/app, src/shared/auth pass (38 files); developer reports format, lint, typecheck, 2,231 tests, build pass. SSE: `useReviewQueueEvents` opens in the queue body only; the test shows the stream closes on leaving the queue tab, none opens on Expired or Needs update, a new one opens on Back to queue. |
| Integration | pass | Inner pages are unchanged; they update the URL with `setSearchParams((current) => ...)` (useListSearchParams, history clearDates), so `tab` survives filter, sort and page changes. Edits in src/app and src/shared are the registration points only (see below). |

### Rule 10 / registration pattern
- `shared/routing/paths.ts` (+1 line `review`) and `app/layout/menu-config.ts` follow the existing pattern (paths in one file, menu entries read `paths`). Both are named in the task's Files list. Needed.
- `menu-config.ts` `REVIEW_LEGACY_PATHS` in `selectedMenuPath` is extra: the legacy routes redirect at once, so the highlight is only transient. Harmless, but not the minimum (issue 2).
- App tests edited (menu-config, guards, host-routes, route-table, routes, global-errors) only for the new landing route; each still asserts what it asserted before (landing sends role to its screen; 401 gives Login with returnTo; role table). Page tests changed their URL to `/review?tab=...` and still check the same filter-reset and selection behaviour. `ReviewHistoryPage.test` now scopes the label lookup to the table because the tab label "History" is a second match; it checks the same thing.

## Traceability
```
✓ AC-019.1  frontend/src/features/review/pages/ReviewPage.test.tsx
✓ AC-019.2  frontend/src/features/review/pages/ReviewPage.test.tsx
✓ AC-019.3  frontend/src/features/review/pages/ReviewPage.test.tsx
trace ticket-review (STORY-019): 3/3 acceptance criteria have a test
```

## Issues (non-blocking)
1. `frontend/src/shared/auth/landing.ts:7` — the Project Manager landing is still `paths.reviewQueue`, so "/" takes two hops (`/` → `/review-queue` → `/review?tab=queue`); the same legacy URL is used at `features/review/components/ReviewTicketDetail.tsx:64` (Back link) and `features/notifications/mocks/data.ts:20`. Works through the redirect; pointing them at `/review` is a small change but outside the task's Files list (landing.test.ts would change too), so decide with the code owner.
2. `frontend/src/app/layout/menu-config.ts:100-114` — the legacy-path special case in `selectedMenuPath` is not needed once the redirect has run. Drop it, or keep it and accept the extra code.
3. `frontend/src/app/router/host-routes.test.tsx:45-49` — waits for h1 "Review Queue", the title of the transient redirect route, then asserts the pathname; after the redirect the h1 reads "Review". It passes, but can race and no longer shows the landing screen. Wait for h1 "Review" or the tab instead.
4. `ReviewPage.test.tsx` — no test that switching tabs clears the old tab's filters (e.g. `/review?tab=queue&departmentId=..` then Expired gives `?tab=expired`); the code does it, but it is unproven. The access test covers only TICKET_RESOLVER (Admin and Employee go through the same guard).
5. The redirect drops the URL hash; `/review?tab=foo` keeps `tab=foo` in the URL while showing the queue (AC-019.3 only asks to open the queue). Acceptable.

## Test Report
See `task-30-review-tabs-test-report.md`. `sdd.ts trace`: 3/3.
