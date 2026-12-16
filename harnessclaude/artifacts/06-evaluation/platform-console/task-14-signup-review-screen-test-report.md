# Test Report: platform-console — Task 14: signup-review-screen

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
$ bun harnessclaude/hooks/sdd.ts trace platform-console STORY-004 STORY-005
  ✓ AC-004.1  platform-console/pages/SignupsPage.test.tsx
  ✗ AC-004.2  no test under this module's paths
  ✓ AC-004.3  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-004.4  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-004.5  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-004.6  platform-console/pages/SignupsPage.test.tsx
  ✗ AC-004.7  no test under this module's paths
  ✓ AC-004.8  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-004.9  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-005.1  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-005.2  platform-console/pages/SignupsPage.test.tsx
  ✓ AC-005.3  platform-console/pages/SignupsPage.test.tsx
trace platform-console (STORY-004, STORY-005): 10/12 acceptance criteria have a test   (exit 1)
```

## Failures
None — all 58 tests pass.

## Notes
- AC-004.2 (claim → `create` outside the transaction) and AC-004.7 (provisioning timeout job) are backend-only
  (Task 13, pending). Out of scope for this screen.
- The AC-004.5 test answers each approve with a stubbed 502 and never retries against a row whose version moved;
  the MSW approve handler returns 502 without changing the version (`platform-console/mocks/handlers.ts:158-160`),
  so the stale-version retry of the review's issue 1 cannot show up in the tests.
