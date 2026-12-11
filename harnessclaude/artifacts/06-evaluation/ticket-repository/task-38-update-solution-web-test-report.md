# Test Report: ticket-repository — Task 38: update-solution-web (attempt 3)

**Date:** 2026-12-10
**Head:** 1677a865 (branch `feat/KAN-514-ticket-repository-scope-aware-ticket-detail`). Fix range: `2ce98c56..1677a865`.

## Commands
- Local frontend, with Node from the scratchpad:
  `npx vitest run src/features/tickets/pages/TicketDraftEditorPage.test.tsx src/features/tickets/components/UpdateSolutionButton.test.tsx src/features/tickets/components/ReportOutdatedButton.test.tsx src/features/tickets/components/NeedsUpdateWarning.test.tsx`,
  then `npm run typecheck` and `npx eslint src/features/tickets`.
- Local backend: `mvn -o test -Dtest=TicketOpenAccessTest,TicketReportServiceTest,TicketDetailVisibilityTest,TicketReviewTextTest`
  and `mvn -o spotless:check`.
- CI: `gh run view 48405875352` (headSha 1677a865, success).
- Trace: `bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-012 STORY-013`.

## Results
| Suite | Where | Result |
|-------|-------|--------|
| TicketDraftEditorPage, UpdateSolutionButton, ReportOutdatedButton, NeedsUpdateWarning | local | 4 files, 36/36 pass |
| Frontend typecheck (`tsc -b --noEmit`) | local | pass |
| ESLint `src/features/tickets` | local | pass |
| frontend-checks (format, lint, typecheck, build, generate:api) and frontend-tests 1–4/4 | CI | pass |
| TicketDetailVisibilityTest (includes BUG_435) | local and CI | 25/25 pass |
| TicketOpenAccessTest | local and CI | 20/20 pass |
| ScopeTicketDetailIT (includes BUG_435) | CI it-other-b | 6/6 pass |
| UpdateSolutionApiIT | CI it-other-b | 17/17 pass |
| Backend unit (all) | CI | 4060 run, 0 failures |
| spotless:check | local | pass |

Not run locally: the integration tests, because there is no Docker. CI at the same head is the evidence.

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line / branch | not measured (CI does not publish coverage) | spec sets none |

## Acceptance Criteria → Tests
```
✓ AC-013.13  TicketDraftEditorPage.test.tsx, UpdateSolutionButton.test.tsx
             (assignee read path: ScopeTicketDetailIT...AC_008_2_BUG_435)
✓ AC-013.14  TicketDraftEditorPage.test.tsx
trace ticket-repository (STORY-012, STORY-013): 25/25 acceptance criteria have a test
```
