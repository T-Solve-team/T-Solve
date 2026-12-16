# Test Report: platform-console — Task 7: workspace-actions-screen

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
$ bun harnessclaude/hooks/sdd.ts trace platform-console STORY-008 STORY-009
  ✓ AC-008.1  components/WorkspaceActionDialog.test.tsx
  ✓ AC-008.2  components/WorkspaceActionDialog.test.tsx
  ✗ AC-008.3  no test under this module's paths
  ✓ AC-008.5  components/WorkspaceActionDialog.test.tsx
  ✓ AC-008.6  components/WorkspaceActionDialog.test.tsx
  ✓ AC-008.7  components/WorkspaceActionDialog.test.tsx
  ✓ AC-009.1  components/ResendInvitationButton.test.tsx
  ✓ AC-009.2  components/ResendInvitationButton.test.tsx
  ✓ AC-009.3  components/ResendInvitationButton.test.tsx
trace platform-console (STORY-008, STORY-009): 8/9 acceptance criteria have a test   (exit 1)
```

## Failures
None — all 58 tests pass.

## Notes
- AC-008.3 (the email to every Active Admin) is backend-only (feature `workspace-suspend`, Task 6, pending).
  Out of scope for this screen. The screen's part of the email, the "Share the reason" box and AC-008.7's
  `emailQueued`, is tested.
- The backend half of Task 7 (`POST /workspaces/<id>/invitation`, `InvitationResentIT`) does not exist yet;
  AC-009.2's `INVITATION_RESENT` audit and AC-009.3's 409 are proved only against the MSW mock.
