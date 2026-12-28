# Test Report: project-integration, KAN-689 restyle

**Date:** 2026-12-28
**Commands:** `npx vitest run src/features/jira-integration src/shared/ui/StatusTag src/shared/ui/DataTable` (in
`frontend/`, this worktree) · `npx vitest run src/features/jira-integration/components/SiteProjectsTable.test.tsx`
(main checkout at 62b2a4dab)

## Results
- Worktree: total 63, passed 62, failed 1, skipped 0, 130 s.
- `main` 62b2a4dab: `SiteProjectsTable.test.tsx` total 10, passed 9, failed 1 (the same test, the same error).
- Developer's verify (not re-run): format:check clean, lint exit 0 on jira-integration (one old warning),
  typecheck exit 0, vitest 78 passed and 1 failed (AC-016.4), build ok, generate:api no diff.
- CI: no PR yet.

## Coverage
Not measured; the change is styling and layout.

## Acceptance Criteria → Tests
`sdd.ts trace`: STORY-013/015/016 24/24; STORY-001/018/019/023 42/42 criteria have a test.

## Failures
### `SiteProjectsTable.test.tsx`: AC-016.4
- Error: Unable to find an accessible element with the role "button" and name "Deactivate" (line 387).
- Cause: pre-existing on `main`, not investigated; logged as BUG-746 (Open).
- Suggested fix: handle under BUG-746. Until then AC-016.4 has no passing local run; watch CI on the PR.

## Notes
Layout itself is not testable in jsdom; checked on the developer's screenshots.
