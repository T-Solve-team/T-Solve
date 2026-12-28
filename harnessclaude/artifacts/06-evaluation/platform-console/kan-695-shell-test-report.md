# Test Report: platform-console — KAN-695 Console shell

**Date:** 2026-12-28
**Commands:** `npx vitest run …` in frontend/. Typecheck, lint, format, build and generate:api come from the developer's verify and were not re-run.

## Results
| Run | Result |
|---|---|
| src/features/platform-console, whole area | 85 passed, 3 failed (30 s timeout), 5 skipped (workspace-load.test.ts: beforeAll hook timeout) |
| AuditPage.test.tsx alone | 3/3 |
| WorkspaceActionDialog.test.tsx + workspace-load.test.ts, one worker | 8/8 |
| WorkspacesPage.test.tsx alone | 25/26; "AC-007.1 … AC-007.7 lists Workspaces" timed out at 31.9 s |
| That test alone, --testTimeout=120000, this change | pass, 15.5 s |
| That test alone, --testTimeout=120000, main at 62b2a4dab | pass, 30.5 s |
| src/app/layout, src/app/router, src/test/guidelines.test.ts | 116/116 |

No full suite run. CI: no PR yet.

## WorkspacesPage timeout
Older than this change: the same test needs 30.5 s on unchanged main, over the 30 s limit. The times swing a lot with machine load (15.5 s to over 30 s), so these two numbers do not show that this change makes it faster. The other timeouts passed once their files ran with less load.

## Notes
Claude Code stopped the background run once because the machine was low on memory, after two files; the rest ran in the foreground. The whole-area run on main did not happen; the single test was compared instead.
