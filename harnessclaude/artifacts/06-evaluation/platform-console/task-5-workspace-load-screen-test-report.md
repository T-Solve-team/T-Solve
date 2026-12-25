# Test Report: platform-console — Task 5: workspace-load-screen

**Date:** 2026-12-16
**Commands** (run from `frontend/`, on the checkout `456b10ff` = origin/main, which holds the squash commits `3a1067cb` (#580) and `6b547628` (#581)):
- Typecheck: `npm run typecheck` (`tsc -b --noEmit`) — exit 0
- Lint: `npm run lint` (`eslint .`) — exit 0, no findings
- Tests + coverage: `npx vitest run src/features/platform-console src/features/signup --hookTimeout=30000 --no-file-parallelism --coverage.enabled --coverage.include="src/features/{platform-console,signup}/**" --coverage.reporter=text` — exit 0
- No `mvn` or backend build was run (instruction of the dispatcher; CI checks the backend).

## Results
- Test files: 13 passed (13) · Tests: 58 passed (58) · Failed: 0 · Skipped: 0 · Duration: 268.58 s
- Typecheck: pass · Lint: pass
- The run covers both features (`platform-console`, `signup`); it is the same run for Tasks 5, 7, 8, 12 and 14.

## Coverage (`src/features/{platform-console,signup}/**`)
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Statements | 97.21 % (663/682) | none in the spec |
| Branches | 94.33 % (450/477) | none in the spec |
| Functions | 99.59 % (247/248) | none in the spec |
| Lines | 98.87 % (614/621) | none in the spec |

Every feature file other than the two MSW mock files is at 100 %; below 100 %: `platform-console/mocks/handlers.ts`
(lines 23, 93, 99, 178) and `signup/mocks/handlers.ts` (lines 73, 89, 142). The spec sets no threshold (NFR 1 asks
only for a test per criterion), so the numbers are reported, not judged.

## Acceptance Criteria → Tests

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

## Failures
None — all 58 tests pass.

## Notes
- AC-007.2 (Prometheus queries, users through the identity port) and AC-007.3 (flag thresholds) are backend
  criteria: the contract (`GET /api/v1/console/workspaces`, design "Flags and sort … computed in the backend")
  puts both in feature `workspace-load-api` (Task 4, pending). Out of scope for this screen, not a failure of it.
- AC-007.7 is cited only by "refreshes at once with Refresh" (`WorkspacesPage.test.tsx:92`); the 30-second
  interval and the pause while the tab is hidden have no test (see the review, issue 1).
- No flaky, skipped or slow (>5 s per test) results stood out; per-test times were not printed by this reporter.
