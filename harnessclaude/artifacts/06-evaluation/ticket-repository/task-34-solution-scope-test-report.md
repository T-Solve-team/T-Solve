# Test Report: ticket-repository — Task 34: solution-scope (attempt 2)

**Date:** 2026-12-08
**Commands:** not run locally — this machine has no mvn, java, node or npm. Project commands (CLAUDE.md): backend
`mvn verify` (tests + `mvn spotless:check`); frontend `npm run format:check`, `lint`, `typecheck`, `test`, `build`,
`generate:api` with no diff. Evidence taken from GitHub CI (`gh pr checks`, `gh run list`).

## Results
- Local run: none (no toolchain). Per-test totals are not available from CI summaries.
- PR #449 (the feature, merged as `6174ef76`), run 48075545672: backend-tests unit + it-keycloak-a/b + it-other-a/b,
  frontend-checks, frontend-tests 1/4..4/4, gitleaks — all pass.
- PR #458 (latest backend change, `76cb9ee6`), run 48132171286: backend-tests unit + 4 IT shards — pass.
- PR #457 (latest frontend change, `f7cc16cc`), run 48126099588: frontend-checks + 4 test shards — pass.
- `git diff --stat 76cb9ee6 HEAD -- backend frontend` is empty (later commits are docs), so `main` = tested code. CI on
  `main` at `dbcbe841`: success.
- Typecheck: pass (CI) · Lint / spotless: pass (CI).

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line / branch | not collected | spec sets none |

## Acceptance Criteria → Tests
From `bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-005 STORY-010 STORY-011 STORY-013`
(`35/35 acceptance criteria have a test`), STORY-011 rows:

```
✓ AC-011.1  TicketIssueAssistMigrationIT            (Task 33)
✓ AC-011.2  JiraRestIssueSourceTest, SolutionScopeImportIT
✓ AC-011.3  SolutionScopeImportIT
✓ AC-011.4  SolutionScopeTicketTest
✓ AC-011.5  SolutionScopeDetailIT
✓ AC-011.6  TicketDetailPage.test.tsx, SolutionScopeTag.test.tsx
```

Full trace output is in `task-33-issue-assist-ticket-schema-test-report.md`.

## Failures
None in CI.

## Notes
- `SolutionScopeDetailIT.keepsDepartmentAccessRuleForCompanyScopeTicketDetail_AC_011_5` passes in CI but asserts the
  pre-2026-12-08 AC-008.1 rule (COMPANY ticket refused outside its Department). It will have to change with Task 39
  (review, non-blocking 1).
- AC-011.4 is covered at entity level only (review, non-blocking 2).
- No skipped or flaky test could be assessed without a local run.
