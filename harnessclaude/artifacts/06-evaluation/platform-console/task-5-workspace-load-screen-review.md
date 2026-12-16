---
module: platform-console
feature: workspace-load-screen
task: 5
verdict: fail
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
---

# Review: platform-console — Task 5: Overview and Workspaces screens

## Summary
Code: squash commit `3a1067cb` (#580, KAN-555), frontend only (`features/platform-console`: `ConsoleLayout`,
`OverviewPage`, `WorkspacesPage`, `WorkspaceTable`, `HealthFlag`, `WorkspaceFilters`, `useWorkspaceLoad`,
`workspace-load`, MSW handlers; `app/router` and the OpenAPI contract). The backend (`workspace-load-api`,
`console-overview`) does not exist yet; the screens were judged against `frontend/openapi/tsolve-api.yaml` and the
spec. The screens do what STORY-006 and STORY-007 ask of the Console: four counts linking to filtered lists, "—"
without Prometheus, every column of AC-007.1, flag tooltips with value and limit, server-side sort, combined filters
in the address with "Clear filters", the "unavailable" banner, and the Grafana link in a new tab. Checks are green.
Verdict **fail** on one point: AC-007.7's automatic 30-second refresh and its pause while the tab is hidden have no
test. The test that cites AC-007.7 checks only the Refresh button. The code looks right when read, but nothing proves it.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-006.1/006.2 `OverviewPage.tsx:20-31`; AC-007.1 `WorkspaceTable.tsx:57-111`; AC-007.4 `HealthFlag.tsx:13`, `workspace-load.ts:50-65`; AC-007.5 server sort via `sort` param; AC-007.6 `WorkspacesPage.tsx:17-47`, `WorkspaceFilters.tsx`; AC-007.7 `useWorkspaceLoad.ts:17-24` (interval from `refreshSeconds`, TanStack skips it while hidden), `WorkspacesPage.tsx:59-66`; AC-007.8 `WorkspacesPage.tsx:77-79` + `figure()`; AC-007.9/007.10 `WorkspaceTable.tsx:100-110` (no link when `grafanaUrl` is null) |
| Completeness | fail | AC-007.7 "every 30 s while visible / not while hidden" not covered by any test (issue 1). AC-007.2 and AC-007.3 are backend criteria (Task 4), out of scope here |
| Correctness | pass | typecheck, lint, 58/58 tests pass; no CRITICAL finding |
| Integration | pass | Uses the generated client (`useListWorkspaceLoad`, `useGetConsoleOverview`) and the contract's fields (`loadAvailable`, `refreshSeconds`, `flags[].reasons`, `grafanaUrl`, repeated `status`/`health` params with `explode: true`) |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-006.1 | PASS | `OverviewPage.tsx:20-31`; `OverviewPage.test.tsx:16` |
| 2 | AC-006.2 | PASS | `figure(null)` → "—"; `OverviewPage.test.tsx:37` |
| 3 | AC-007.1 | PASS | columns `WorkspaceTable.tsx:57-111`; "tracker" wording per changelog 16/12 |
| 4 | AC-007.2 | out of scope | backend (Prometheus, identity port) |
| 5 | AC-007.3 | out of scope | flags computed by the backend (contract, design Key Decisions) |
| 6 | AC-007.4 | PASS | `WorkspacesPage.test.tsx:48` |
| 7 | AC-007.5 | PASS | default order from backend; click sort `WorkspacesPage.test.tsx:78` |
| 8 | AC-007.6 | PASS | `WorkspacesPage.test.tsx:58` |
| 9 | AC-007.7 | MISSING (partly) | Refresh button tested (`WorkspacesPage.test.tsx:92`); interval and hidden pause untested |
| 10 | AC-007.8 | PASS | `WorkspacesPage.test.tsx:105` |
| 11 | AC-007.9 | PASS | link `target="_blank"` asserted in `WorkspacesPage.test.tsx:41` |
| 12 | AC-007.10 | PASS (screen part) | null `grafanaUrl` renders no link (`WorkspaceTable.tsx:104-109`); WARN is backend |

## Traceability

```
$ bun harnessclaude/hooks/sdd.ts trace platform-console STORY-006 STORY-007
  ✓ AC-006.1  frontend/src/features/platform-console/pages/OverviewPage.test.tsx
  ✓ AC-006.2  frontend/src/features/platform-console/pages/OverviewPage.test.tsx
  ✓ AC-007.1  pages/WorkspacesPage.test.tsx, hooks/workspace-load.test.ts
  ✗ AC-007.2  no test under this module's paths
  ✗ AC-007.3  no test under this module's paths
  ✓ AC-007.4  pages/WorkspacesPage.test.tsx, hooks/workspace-load.test.ts
  ✓ AC-007.5  pages/WorkspacesPage.test.tsx
  ✓ AC-007.6  pages/WorkspacesPage.test.tsx
  ✓ AC-007.7  pages/WorkspacesPage.test.tsx
  ✓ AC-007.8  pages/WorkspacesPage.test.tsx
  ✓ AC-007.9  backend/.../config/ConsolePropertiesTest.java
  ✓ AC-007.10  backend/.../config/ConsolePropertiesTest.java
trace platform-console (STORY-006, STORY-007): 10/12 acceptance criteria have a test   (exit 1)
```


AC-007.2 and AC-007.3 are backend criteria of `workspace-load-api` (Task 4). They are out of scope for this screen
and do not count against it.

## Issues
1. **[Major — blocks] AC-007.7 auto-refresh is untested.** `frontend/src/features/platform-console/pages/WorkspacesPage.test.tsx:92-103`
   is the only test naming AC-007.7, and it clicks Refresh. Spec: "WHILE the browser tab is visible, THE Console
   SHALL refresh the table every `CONSOLE_REFRESH_SECONDS` … WHILE it is hidden, THE Console SHALL not refresh".
   Expected: a test proving the interval (from `refreshSeconds`) and the pause. Actual: neither is checked. The
   behaviour lives in `hooks/useWorkspaceLoad.ts:21`, which relies on the TanStack default
   `refetchIntervalInBackground: false`.
   Fix: following guideline 10 T5, add an `AC-007.7` test with fake timers. It should advance `refreshSeconds` and expect
   a second request, then set `document.visibilityState` to `hidden` (or use `focusManager.setFocused(false)`),
   advance again and expect no request. It may also assert the hook's `refetchInterval` option.

Informational (does not block):
- `pages/WorkspacesPage.tsx:80-83` — when a background refresh fails after a successful load, `load.isError` turns
  true and the whole table becomes the error state every time a 30-second refresh fails once. Fix: show the
  error state only when there is no data (`load.isError && !load.data`) and a small inline warning otherwise.
- `components/WorkspaceTable.tsx:132-151` — the row has no link to the Operator Audit prefiltered on the Workspace
  (AC-010.4). It is reported as a failure under Task 8, but the fix goes in this table.
- `pages/OverviewPage.tsx:29` — "Sign-ups waiting" counts PENDING_APPROVAL but opens the Open tab, which also lists
  PROVISIONING. Acceptable reading of "its filtered list"; noted only.

## Assumptions made
- The backend computes flags, default order and thresholds (AC-007.2, AC-007.3, part of AC-007.5). I took this from the
  contract and the design, so these criteria are out of scope for the screen.
- A test that cites a criterion but proves only one of its clauses counts as MISSING for the other clauses, so
  AC-007.7 fails. **Judgment call for the user:** accept the Refresh-only test plus code reading, or require the
  interval/hidden test (my verdict assumes the latter).

## Test Report
`task-5-workspace-load-screen-test-report.md`: typecheck pass, lint pass, 13 files / 58 tests passed, 0 failed,
268.6 s. Feature coverage: statements 97.21 %, branches 94.33 %, functions 99.59 %, lines 98.87 %. Only the MSW mock files are
below 100 %. Trace STORY-006/007: 10/12 (the two ✗ are backend criteria).
