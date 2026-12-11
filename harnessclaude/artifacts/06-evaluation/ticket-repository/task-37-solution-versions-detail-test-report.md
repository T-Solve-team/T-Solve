# Test Report: ticket-repository — Task 37: solution-versions-detail (attempt 2)

**Date:** 2026-12-08
**Commands:** not run locally. This machine has no `mvn`, `java`, `node` or `npm`. Evidence is GitHub CI (`gh pr checks 453|457|458`, `gh run list --branch main`) and `bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-013`.

## Results
- Suites NOT re-run locally.
- PR #453 (squash 28882d4f, the task's code), CI run 48106341594: backend-tests unit, it-keycloak-a, it-keycloak-b, it-other-a and it-other-b passed; frontend-checks (format, lint, typecheck, build, generate:api diff) passed; frontend-tests 1/4 to 4/4 passed; gitleaks and pr-title passed.
- PR #457 (f7cc16cc, changed TicketPublicationActions Re-publish hiding), CI run 48126099588: frontend-checks and frontend-tests 1/4 to 4/4 passed; backend skipped (no backend change).
- PR #458 (76cb9ee6, last code commit on main), CI run 48132171286: backend-tests unit plus 4 IT shards passed; frontend skipped (no frontend change).
- Main after 76cb9ee6: docs-only commits (`git diff --name-only 76cb9ee6..HEAD` outside harnessclaude/ is empty). Main CI runs are green.
- Typecheck: pass (CI frontend-checks) · Lint: pass (CI frontend-checks).

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line coverage | not measured | spec sets none |

## Acceptance Criteria → Tests
```
  ✓ AC-013.12  backend/src/test/java/vn/tsolve/ticket/assist/TicketVersionsDetailIT.java
  ✓ AC-013.15  frontend/src/features/tickets/components/VersionCompare.test.tsx
  ✓ AC-013.16  frontend/src/features/tickets/components/ReplacedByNotice.test.tsx
trace ticket-repository (STORY-013): 17/17 acceptance criteria have a test
```
Related: `wordDiff.test.ts` (5 cases incl. the large-input fallback); `TicketPublicationActions.test.tsx` (Re-publish hidden behind an open newer version, kept for a closed one).

## Failures
None in CI.

## Notes
- Attempt 1: `task-37-38-versions-pr453-test-report.md` (frontend 37 files / 393 tests run locally then; backend not re-run).
- Gap: no IT for the `replacedByTicketId` fallback when the direct successor is hidden (review, non-blocking 2).
