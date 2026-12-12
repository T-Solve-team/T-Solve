# Test Report: dashboard-audit — Task 9: jira-questions-gap

**Date:** 2026-12-09
**Code:** squash `ed3ea2d3` (PR #274), judged on `main` at `e320f057`
**Reviewer:** harnessclaude-reviewer subagent (independent)

## Results

| Check | Result | Evidence |
|-------|--------|----------|
| Tests run locally | NOT RUN | User rule: no Maven, no vitest locally. Tests were verified on CI. |
| PR #274 CI | PASS | `gh pr checks 274`: backend, backend-tests (it-keycloak-a, it-keycloak-b, it-other, unit), changes, frontend, frontend-checks, frontend-tests (1-4/4), gitleaks, pr-title all pass. |
| `main` CI | PASS | `gh run list --branch main`: CI success at `e320f057` and `35c1ae83`. |
| `sdd.ts trace dashboard-audit STORY-004` | PASS | 15/15; AC-004.11 traced to `DashboardReuseGapsIT`. |

## Test in the range

`DashboardReuseGapsIT.countsAJiraQuestionInTheDepartmentOfItsProject_AC_004_11` (`@DataJpaTest`, Testcontainers
Postgres). Seeds one web NO_SOURCE answer and two `JIRA_APP` answers (one per Department's Project). Asserts the
Department scope counts 2 with both questions, the other Department sees only its Jira question, and the Workspace
scope counts 3. Hand-checked against the query: matches.
