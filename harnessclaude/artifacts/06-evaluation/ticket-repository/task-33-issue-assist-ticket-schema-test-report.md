# Test Report: ticket-repository — Task 33: issue-assist-ticket-schema (attempt 2)

**Date:** 2026-12-08
**Commands:** not run locally — this machine has no mvn, java, node or npm. Project commands (CLAUDE.md): backend
`mvn verify` (tests + `mvn spotless:check`); frontend `npm run format:check`, `lint`, `typecheck`, `test`, `build`,
`generate:api` with no diff. Evidence taken from GitHub CI (`gh pr checks`, `gh run list`).

## Results
- Local run: none (no toolchain). Totals per test are not available from CI summaries.
- CI on PR #449 (the feature, merged as `6174ef76`), run 48075545672: backend-tests unit, it-keycloak-a, it-keycloak-b,
  it-other-a, it-other-b — pass; frontend-checks (format, lint, typecheck, build, generate:api diff) — pass;
  frontend-tests 1/4..4/4 — pass; gitleaks — pass.
- CI on PR #458 (latest backend change, merged as `76cb9ee6`), run 48132171286: backend-tests unit + 4 IT shards —
  pass (frontend jobs skipped: no frontend change).
- CI on PR #457 (latest frontend change, merged as `f7cc16cc`), run 48126099588: frontend-checks + 4 test shards — pass.
- `git diff --stat 76cb9ee6 HEAD -- backend frontend` is empty: commits after PR #458 (`9a4c0194`, `1571894b`,
  `dbcbe841`) are docs only, so the code on `main` is the code CI tested. CI on `main` at `dbcbe841`: success.
- Typecheck: pass (CI frontend-checks) · Lint / spotless: pass (CI).

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line / branch | not collected | spec sets none |

## Acceptance Criteria → Tests
`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-005 STORY-010 STORY-011 STORY-013`:

```
✓ AC-005.1  TicketStatusAssistTest, TicketStatusTest, SolutionDraftServiceImplTest
✓ AC-005.2  TicketStatusTest
✓ AC-005.3  TicketStatusTest, TicketTransitionsTest, SolutionDraftServiceImplTest
✓ AC-005.4  TicketTransitionsTest
✓ AC-005.5  TicketTransitionsTest
✓ AC-010.1  TicketDecisionMigrationIT
✓ AC-010.2  TicketDecisionMigrationIT
✓ AC-010.3  JiraFinishTest, ManualTicketControllerIT
✓ AC-010.4  SendBackApiIT, TicketDecisionIT, TicketPublicationIT
✓ AC-010.5  DashboardOutcomesIT
✓ AC-010.6  TicketDecisionMigrationIT, TicketIssueAssistMigrationIT
✓ AC-010.7  TicketDecisionMigrationIT
✓ AC-011.1  TicketIssueAssistMigrationIT
✓ AC-011.2  JiraRestIssueSourceTest, SolutionScopeImportIT
✓ AC-011.3  SolutionScopeImportIT
✓ AC-011.4  SolutionScopeTicketTest
✓ AC-011.5  SolutionScopeDetailIT
✓ AC-011.6  TicketDetailPage.test.tsx, SolutionScopeTag.test.tsx
✓ AC-013.1  TicketIssueAssistMigrationIT
✓ AC-013.2  TicketIdTakenIT
✓ AC-013.3 .. AC-013.17  (Tasks 36-38 tests: UpdateSolutionApiIT, UpdateSolutionRaceIT, UpdateSolutionServiceTest,
            RepublishReplacedIT, TicketVersionsDetailIT, UpdateSolutionButton/TicketDraftEditorPage/VersionCompare/
            ReplacedByNotice tests)
! ids in tests but not in the spec: AC-005.11, AC-005.12, AC-005.7, AC-005.9, AC-015.2, AC-015.7, AC-016.1,
  AC-017.10, AC-017.8, AC-017.9
trace ticket-repository (STORY-005, STORY-010, STORY-011, STORY-013): 35/35 acceptance criteria have a test
```

Task 33's own criteria: AC-005.1, AC-010.6, AC-011.1, AC-012.8 (event; TicketStatusAssistTest), AC-013.1, AC-013.2 —
all covered.

## Failures
None in CI.

## Notes
- Attempt 1 ran a frontend subset locally (263 pass; two files hit a 10 s hook timeout under load and passed on
  re-run) and had no test for the Ticket List with the new enum values. Attempt 2: `TicketListServiceImplTest` now has
  an accepting test (UPDATE + NEEDS_UPDATE) and a DRAFT rejection case; there is still no frontend test asserting the
  Status dropdown offers "Needs update" and not "Draft" (review, non-blocking 2).
- No skipped or flaky test could be assessed without a local run.
