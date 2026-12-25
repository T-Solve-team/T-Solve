# Test Report: platform-console — Task 12: signup-screens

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
$ bun harnessclaude/hooks/sdd.ts trace platform-console STORY-001 STORY-002
  ✓ AC-001.1  signup/pages/EmailPage.test.tsx
  ✗ AC-001.2  no test under this module's paths
  ✓ AC-001.3  signup/pages/EmailPage.test.tsx
  ✓ AC-001.4  signup/pages/EmailPage.test.tsx
  ✓ AC-001.5  signup/pages/CodePage.test.tsx, signup/pages/EmailPage.test.tsx
  ✓ AC-001.6  signup/pages/CodePage.test.tsx
  ✓ AC-001.7  signup/pages/CodePage.test.tsx
  ✓ AC-001.8  signup/pages/CodePage.test.tsx
  ✓ AC-001.9  signup/pages/CompanyPage.test.tsx
  ✓ AC-001.10  signup/pages/LinkPage.test.tsx
  ✓ AC-001.11  signup/pages/CodePage.test.tsx
  ✓ AC-001.12  signup/pages/CodePage.test.tsx
  ✓ AC-001.13  signup/pages/CodePage.test.tsx
  ✓ AC-001.14  signup/pages/EmailPage.test.tsx
  ✓ AC-001.19  signup/pages/EmailPage.test.tsx
  ✓ AC-001.15  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.1  signup/pages/CompanyPage.test.tsx, signup/lib/suggestSiteName.test.ts
  ✓ AC-002.2  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.3  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.4  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.5  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.6  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.7  signup/pages/CompanyPage.test.tsx
  ✗ AC-002.8  no test under this module's paths
  ✓ AC-002.9  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.10  signup/pages/CompanyPage.test.tsx
  ✗ AC-002.11  no test under this module's paths
  ✓ AC-002.12  signup/pages/CompanyPage.test.tsx
  ✓ AC-002.13  signup/pages/CompanyPage.test.tsx, signup/pages/LinkPage.test.tsx
trace platform-console (STORY-001, STORY-002): 26/29 acceptance criteria have a test   (exit 1)
```

## Failures
None — all 58 tests pass.

## Notes
- AC-001.2 (identical 202 for every domain), AC-002.8 (database hold) and AC-002.11 (replacement in one
  transaction) are backend-only (Tasks 9 and 10, pending). Out of scope for these screens.
- The backend-facing criteria the trace marks ✓ here (AC-001.1, AC-001.5–AC-001.8, AC-002.7 …) are proved only for
  the page's handling of the answers, against the MSW mock; their backend halves still need Tasks 9–10.
- AC-001.14 is cited by a test that always leaves the field (`user.tab()`) and waits for the warning before acting
  (`EmailPage.test.tsx:57-67`); the usual path, typing and clicking "Send code" at once, is not tested (review,
  issue 1). I tried to run a scratch probe of that path, but Vitest would not load a test file from outside
  `frontend/`, and no file in the repo may be added, so the finding comes from reading the code.
- `CodePage.test.tsx` AC-001.11 waits for the real 3-second poll (guideline 10 T5 prefers testing the option).
