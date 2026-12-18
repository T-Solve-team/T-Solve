# Test Report: dashboard-audit — Task 13: dashboard-read-model

- Date: 2026-12-13
- Commit: `2c7767fc` (squash of PR #517, head `768c1a65`)
- Source of results: GitHub Actions CI on PR #517 (no local run, by the dispatcher's rule)

## CI run 48960339891 (and 48960339935 for gitleaks / pr-title)

| Check | Result | Time |
|-------|--------|------|
| changes | pass | 9s |
| backend-tests (unit) — includes `DashboardReadModelJobTest` | pass | 3m51s |
| backend-tests (it-other-a) | pass | 3m46s |
| backend-tests (it-other-b) | pass | 6m47s |
| backend-tests (it-keycloak-a) | pass | 3m21s |
| backend-tests (it-keycloak-b) | pass | 4m4s |
| backend (aggregate, incl. Spotless) | pass | 4s |
| frontend-checks | pass | 1m10s |
| frontend-tests (1/4 … 4/4) | pass | 3m6s / 3m59s / 2m12s / 2m52s |
| frontend (aggregate) | pass | 3s |
| infra | skipped (no infra change) | — |
| gitleaks | pass | 9s |
| pr-title | pass | 14s |

`DashboardReadModelIT` is not a Keycloak IT, so it runs in an `it-other-*` part on the shared `TwoTenantDatabases`
container. Both parts passed.

## Task tests

`DashboardReadModelJobTest` (unit, mocks): AC-007.1 schedule + tenant run; AC-007.2 cursor and run rows; AC-007.3
backfill start; AC-007.4 resolved time; AC-007.5 first window and watermark; AC-007.7 no recount; AC-007.8 partial
Project failure, whole-run failure rethrown sanitized with rollback, tracker stand-in; AC-007.9 log content;
AC-007.10 Suspended Workspace skip.

`DashboardReadModelIT` (real PostgreSQL, Liquibase changelog applied): AC-007.2 store, upsert after reopen and day
watermark; AC-007.6 deflection with linked/unlinked askers and the 72 h window boundary; AC-007.7 Department at
counting time, Jira App answers ignored, day kept after conversations are deleted; AC-007.8 failed Project keeps
rows, nothing published until a complete run, recovery read from the last success; whole-run rollback; AC-007.9
columns and logs hold no text or accountId.

## Traceability

`bun harnessclaude/hooks/sdd.ts trace dashboard-audit STORY-007` →
`trace dashboard-audit (STORY-007): 10/10 acceptance criteria have a test`.

## Coverage

No coverage tool runs in CI; coverage is judged from the trace and the test list above.

## Defects

None found for this task.
