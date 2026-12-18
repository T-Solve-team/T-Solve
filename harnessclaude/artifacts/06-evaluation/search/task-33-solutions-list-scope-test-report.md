# Test Report: search — Task 33: solutions-list-scope (KAN-503, iteration 2)

## Attempt 1 (2026-12-09)

**Change under test:** PR #461, squash 94347910, code as it is on `chore/KAN-503-search-evaluate` (= `main` 03ec8469).

| # | Command | Result |
|---|---------|--------|
| 1 | `bun harnessclaude/hooks/sdd.ts trace search STORY-006 STORY-008` | 19/19 acceptance criteria have a test |
| 2 | `gh pr view 461` CI rollup | passed (per dispatcher); backend unit, it-keycloak-a/b and it-other-a/b green |
| 3 | `mvn verify` / Testcontainers ITs | not run: no Docker in this environment (instruction) |
| 4 | Frontend tests | not run: the task changes no frontend file |

Tests that cover the task (read, not executed locally): `TicketListServiceImplTest`, `TicketListControllerTest`,
`TicketSummaryMapperTest`, `TicketListRepositoryIT`, `TicketListVersionChainIT`, `TicketFeedbackServiceImplTest`,
`TicketFeedbackControllerTest`, `TicketFeedbackRepositoryIT`. Defects: none found. Coverage: no JaCoCo; by reading, each branch of `visible`, `latestVisibleVersion`, the filters and the Feedback guards has a test.
