# Test Report: dashboard-audit — Task 10: knowledge-source-audit-action

**Date:** 2026-12-09
**Code:** squash `16a07474` (PR #431), judged on `main` at `e320f057`
**Reviewer:** harnessclaude-reviewer subagent (independent)

## Results

| Check | Result | Evidence |
|-------|--------|----------|
| Tests run locally | NOT RUN | User rule: no Maven, no vitest locally. Tests were verified on CI. |
| PR #431 CI | PASS | `gh pr checks 431`: backend, backend-tests (it-keycloak-a, it-keycloak-b, it-other-a, it-other-b, unit), changes, frontend, frontend-checks, frontend-tests (1-4/4), gitleaks, pr-title all pass. |
| `main` CI | PASS | `gh run list --branch main`: CI success at `e320f057` and `35c1ae83`. |
| `sdd.ts trace dashboard-audit STORY-002` | PASS for this task | AC-002.16 traced to `AuditLogEntryIT`. AC-002.12-15 and AC-002.17 have no test but belong to other tasks. |

## Tests in the range

- `AuditLogEntryIT.storesKnowledgeSourceChangeOnWikiSpace_AC_002_16` — records the action with target type
  `WIKI_SPACE` in a transaction and reads the row back: action, target_type and target_id match. Runs against the
  real constraint through Liquibase.
- `audit-filters.test.ts` "AC-002.16 labels knowledge source changes and accepts them as an action filter" —
  `isAuditAction('KNOWLEDGE_SOURCE_CHANGE')` is true and the label is "Knowledge source change".
