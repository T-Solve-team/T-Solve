# Test Report: ticket-repository — Task 35: needs-update-report (attempt 4)

**Date:** 2026-12-10
**Head:** 1677a865 (branch `feat/KAN-514-ticket-repository-scope-aware-ticket-detail`). Fix range: `2ce98c56..1677a865`.

## Commands
- Local backend, with the JDK and Maven from the scratchpad:
  `mvn -o test -Dtest=TicketOpenAccessTest,TicketReportServiceTest,TicketDetailVisibilityTest,TicketReviewTextTest`
  and `mvn -o spotless:check`.
- Local frontend: `npx vitest run` on NeedsUpdateWarning, ReportOutdatedButton, UpdateSolutionButton and
  TicketDraftEditorPage tests, then `npm run typecheck` and `npx eslint src/features/tickets`.
- CI: `gh run view 48405875352` (workflow_dispatch, headSha 1677a865, conclusion success).
- Trace: `bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-012 STORY-013`.

## Results
| Suite | Where | Result |
|-------|-------|--------|
| TicketOpenAccessTest | local and CI unit | 20/20 pass |
| TicketReportServiceTest | local and CI unit | 20/20 pass (includes BUG_434) |
| TicketDetailVisibilityTest | local and CI unit | 25/25 pass |
| TicketReviewTextTest | local | 14/14 pass |
| Backend unit (all) | CI | 4060 run, 0 failures, BUILD SUCCESS |
| TicketReportApiIT | CI it-other-b | 10/10 pass (includes COMPANY 201 and PROJECT 403, BUG_434) |
| ScopeTicketDetailIT | CI it-other-b | 6/6 pass |
| Backend IT shards it-keycloak-a/b, it-other-a/b | CI | pass |
| spotless:check | local | pass |
| Frontend 4 files | local | 36/36 pass |
| Frontend typecheck and lint (tickets) | local | pass |
| Frontend checks and tests 1–4/4 | CI | pass |

Note: the CI unit job shows an `##[error] unexpected send failure` annotation. It is log output from the
`ReviewQueueEventServiceImplTest.drainRecoversAfterAnUnexpectedError_BUG_173` thread, which throws on purpose, and the
test passes. It is not related to this task.

Not run locally: the integration tests, because this machine has no Docker. CI at the same head is the evidence.

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line / branch | not measured (CI does not publish coverage) | spec sets none |

## Acceptance Criteria → Tests
```
✓ AC-009.1  TicketPublicationTest, TicketPublicationIT, TicketReportApiIT (not changed)
✓ AC-012.1  TicketReportServiceTest, TicketReportApiIT
✓ AC-012.2  TicketReportApiIT
✓ AC-012.3  TicketReportServiceTest, TicketReportApiIT
✓ AC-012.4  TicketReportServiceTest
✓ AC-012.5  TicketReportApiIT
✓ AC-012.6  NeedsUpdateWarning.test.tsx
✓ AC-012.7  ReportOutdatedButton.test.tsx
✓ AC-012.8  TicketStatusAssistTest
trace ticket-repository (STORY-012, STORY-013): 25/25 acceptance criteria have a test
```
