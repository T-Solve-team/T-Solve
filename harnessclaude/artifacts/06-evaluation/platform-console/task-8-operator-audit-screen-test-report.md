# Test Report: platform-console — Task 8: operator-audit-screen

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
$ bun harnessclaude/hooks/sdd.ts trace platform-console STORY-010
  ✓ AC-010.1  backend/.../service/impl/OperatorAuditServiceImplTest.java
  ✓ AC-010.2  backend/.../repository/OperatorAuditEntryRepositoryTest.java, backend/.../OperatorAuditIT.java
  ✗ AC-010.3  no test under this module's paths
  ✓ AC-010.4  pages/AuditPage.test.tsx, hooks/audit-filters.test.ts, backend (service, repository, controller, IT)
  ✓ AC-010.7  pages/AuditPage.test.tsx, hooks/audit-filters.test.ts, backend/.../OperatorAuditServiceImplTest.java
  ✓ AC-010.8  backend/.../CatalogOperatorAuditTrailTest.java, backend/.../OperatorAuditIT.java
  ✓ AC-010.9  backend/.../CatalogOperatorAuditTrailTest.java, backend/.../OperatorAuditIT.java
  ✓ AC-010.10  backend/.../ConsoleCatalogConfigTest.java, backend/.../OperatorAuditIT.java
  ✓ AC-010.11  hooks/audit-filters.test.ts, backend/.../OperatorAuditIT.java
trace platform-console (STORY-010): 8/9 acceptance criteria have a test   (exit 1)
```

## Failures
None — all 58 tests pass.

## Notes
- AC-010.3 (no entry for sign-in, page views or a refused action) is backend-only and belongs to the actions that
  write entries (Tasks 2, 6, 13). Out of scope for this screen.
- The backend tests in the trace were not run here (no mvn); only the frontend tests were run.
- AC-010.4 "opening it from a Workspace row" is cited by `AuditPage.test.tsx:63`, which opens
  `/audit?workspaceId=…` directly; no Workspace row links there (see the review, issue 1).
