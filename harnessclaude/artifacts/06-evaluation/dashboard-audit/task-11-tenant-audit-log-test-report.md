# Test Report: dashboard-audit — Task 11: tenant-audit-log

**Date:** 2026-12-12
**Branch:** chore/KAN-550-chatbot-dashboard-audit-evaluate (worktree at `origin/main`, `3fcd3df2`)
**Range:** `705849f6..ed360409` (squash commit of PR #474, KAN-531)
**Reviewer:** harnessclaude-reviewer subagent (independent; inputs: spec, design, commit range)

## Results

| Check | Result | Evidence |
|-------|--------|----------|
| `mvn test -Dtest=TenantAuditLogImplTest` (local, `backend/`) | PASS | `Tests run: 8, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS. |
| `TenantAuditLogIT` (Testcontainers) | NOT RUN LOCALLY / PASS IN CI | Needs Docker. PR #474: `backend-tests (it-other-a)`, `(it-other-b)`, `(it-keycloak-a)`, `(it-keycloak-b)` all pass. |
| `npx vitest run src/features/audit-log/hooks/audit-filters.test.ts` | NOT RUN LOCALLY / PASS IN CI | Worktree has no frontend `node_modules`: `ERR_MODULE_NOT_FOUND: Cannot find package '@vitejs/plugin-react'`. PR #474: `frontend-checks` and `frontend-tests (1/4..4/4)` pass. |
| `gh pr checks 474` | PASS | `backend`, `backend-tests (unit)`, 4 IT shards, `changes`, `frontend`, `frontend-checks`, 4 frontend test shards, `gitleaks`, `pr-title` pass; `infra` skipped. |
| `main` CI after later commits | PASS | `gh run list --branch main`: CI at `3fcd3df2` success. Later commits on touched files (`49f8576a` changeset `079` and `AuditAction`, `cc1ef3c4` contract) keep `WORKSPACE_RESTORED` everywhere. |
| `sdd.ts trace dashboard-audit STORY-002` | PASS for task | AC-002.12 to AC-002.15 all traced. 16/17 for the story; the missing AC-002.17 is not part of Task 11. |
| Worktree clean | PASS | `git status --short` empty before the review files were written. |

## Trace output

```
  ✓ AC-002.12  backend/src/test/java/vn/tsolve/analytics/TenantAuditLogIT.java
  ✓ AC-002.13  backend/src/test/java/vn/tsolve/analytics/TenantAuditLogImplTest.java, backend/src/test/java/vn/tsolve/analytics/TenantAuditLogIT.java
  ✓ AC-002.14  backend/src/test/java/vn/tsolve/analytics/TenantAuditLogIT.java
  ✓ AC-002.15  backend/src/test/java/vn/tsolve/analytics/TenantAuditLogIT.java
  ✗ AC-002.17  no test under this module's paths (not in Task 11)
trace dashboard-audit (STORY-002): 16/17 acceptance criteria have a test
```

## Tests in the range

`TenantAuditLogImplTest` (plain unit, mocked `JdbcTemplate` and `PlatformTransactionManager`, real
`ThreadLocalTenantContext`). Every case asserts `verifyNoInteractions(jdbc, transactions)`:

- `AC_002_13_refusesMissingWorkspaceBeforeWriting`: `NoTenantException` (edge case 39).
- `AC_002_13_refusesUnknownOrNullActionBeforeWriting`: null, `RESTORED`, `workspace_restored` (edge case 40).
- `AC_002_13_refusesNullOrBlankActorBeforeWriting`: null, empty, `" \t"` (edge case 41).
- `AC_002_13_refusesUnserializableDetailBeforeWriting`: `Map.of("value", new Object())`.

`TenantAuditLogIT` (two Workspace databases via `TwoWorkspaceDatabases`, routing context, superuser counts):

- `AC_002_12_recordsOneWorkspaceAuditEntryWithoutASignedInUser`: every column, `created_at` within bounds.
- `AC_002_12_commitsTheAuditEntryWhenTheCallerRollsBack`: the outer probe row is rolled back and the entry stays
  (edge case 42).
- `AC_002_12_writesOnlyToTheBoundWorkspaceDatabase`: 1 row in B, 0 in A (edge case 43).
- `AC_002_12_preservesSnapshotTimeAndConsentReferenceAsJsonb`: `pg_typeof = jsonb`, values as given (edge case 44).
- `AC_002_13_propagatesDatabaseFailureAndStoresNothing`: over-long actor gives `DataIntegrityViolationException`
  and 0 rows.
- `AC_002_14_acceptsWorkspaceRestoredInTheDatabaseConstraint`: a direct insert passes `ck_audit_log_entry_action`.
- `AC_002_15_exposesTheAuditBeanInTheOpsProfile`: `ops` active, single `TenantAuditLog` bean (reduced context).

`audit-filters.test.ts`: `AC-002.14 accepts Workspace restores and appends their filter label`.

## Defects

None logged. No bug found against an existing criterion.
