# Test Report: search — Task 34: solutions-search-scope (KAN-503, iteration 2)

## Attempt 1 (2026-12-09)

**Change under test:** PR #462, squash 8490dd9f, code as on `chore/KAN-503-search-evaluate` (= `main` 03ec8469).

| # | Command | Result |
|---|---------|--------|
| 1 | `bun harnessclaude/hooks/sdd.ts trace search STORY-007 STORY-009` | 13/14; AC-007.5 "ambiguous" (same id in ticket-repository); test exists at `TicketRankingRepositoryIT` :345 |
| 2 | `gh pr view 462` CI rollup | backend (unit, it-keycloak-a/b, it-other-a/b) SUCCESS, frontend SUCCESS, changes SUCCESS, gitleaks and pr-title SUCCESS (two earlier runs CANCELLED, superseded) |
| 3 | `mvn verify` / Testcontainers | not run: no Docker (instruction) |
| 4 | Frontend tests | not run: no frontend file in the task |

Tests that cover the task (read, not executed): `TicketRankingRepositoryIT` (new fixtures for scope, status, project, mine),
`TicketRankingServiceImplTest`, `TicketSearchControllerTest`, `TicketSearchServiceImplTest`, `TicketSuggestionServiceImplTest`,
`TicketSuggestionControllerTest`, `SuggestionGeneratorTest`. Defects: none. No JaCoCo.
