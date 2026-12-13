---
module: dashboard-audit
feature: tenant-audit-log
task: 11
verdict: pass
attempt: 1
date: 2026-12-12
reviewer: harnessclaude-reviewer (subagent)
iteration: 1
---

# Review: dashboard-audit — Task 11: tenant-audit-log

## Summary

Range `705849f6..ed360409` (one squash commit, PR #474, KAN-531). The commit adds the port
`vn.tsolve.platform.service.TenantAuditLog` (`void record(String action, String actor, Map<String, Object> detail)`)
and `TenantAuditLogImpl` (`@Service`, no `@Profile`). The impl checks four things before any write: a bound
Workspace (`requireWorkspaceId`), an `AuditAction` name (`valueOf`), a non-blank actor, and JSON-serialisable
detail. It then runs one `INSERT` into `audit_log_entry` inside a `TransactionTemplate` with `REQUIRES_NEW`. The row
has `actor_id` NULL, `actor_email` = actor, target `WORKSPACE`, target id = bound Workspace, `details` as `jsonb` and
`created_at` = now. All values are bind parameters. `AuditAction.WORKSPACE_RESTORED` is added. Changeset `077`
replaces `ck_audit_log_entry_action` with the full list plus `WORKSPACE_RESTORED`. The contract enum, the generated
model and the filter label "Workspace restored" follow. Later commits on `main` (`49f8576a` changeset `079`,
`cc1ef3c4` contract) keep `WORKSPACE_RESTORED` in the enum, the constraint and the contract. Unit tests re-run
locally: 8/8 pass. PR #474 CI passed every job, including the IT shards and frontend tests. `main` CI at `3fcd3df2`
is green. No blocking finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-002.12 to AC-002.15 behave as written (per-AC table below). Design edge cases 39–44 each have a test. |
| Completeness | pass | Every AC of the task has a test that names it. Trace for STORY-002: AC-002.12–002.15 all ✓. |
| Correctness | pass | `TenantAuditLogImplTest` 8/8 locally (`mvn test`, BUILD SUCCESS). `TenantAuditLogIT` and `audit-filters.test.ts` were not run locally (Docker / frontend `node_modules` missing in the worktree). PR #474 CI: `backend-tests (unit, it-other-a/b, it-keycloak-a/b)`, `frontend-checks` and `frontend-tests (1-4/4)` all pass. |
| Integration | pass | Port in `platform.service`, impl in `common.audit.impl`, as the spec's Interface Contracts say. The read path maps `actor` from `actor_email` (`AuditEntryMapper:10`) with no join on `actor_id`, so a NULL `actor_id` row lists and shows the actor as given (Q10 = A). Changeset `077` sits between `076` and the `runAlways` tenant-guard changeset; `079` (later) carries `WORKSPACE_RESTORED` forward. |

### Per acceptance criterion

| AC | Verdict | Evidence |
|----|---------|----------|
| AC-002.12 | pass | `TenantAuditLogImpl.java:52-56` inserts with `actor_id` NULL, `actor_email` = actor, `'WORKSPACE'`, the bound Workspace id, `?::jsonb`, `Timestamp.from(Instant.now())` (a UTC instant into `timestamptz`). `REQUIRES_NEW` via `TransactionTemplate`; no `SecurityContext` read. IT: row columns and `created_at` between before/after; the entry stays when the caller's outer transaction rolls back while the caller's own probe row is gone; the entry is only in Workspace B's physical database (superuser read, so row policies cannot hide a misrouted row); detail stored as `jsonb` with snapshot time and consent reference. |
| AC-002.13 | pass | Checks run before the transaction starts. Unit: no Workspace → `NoTenantException`; `null`, `"RESTORED"`, `"workspace_restored"` → `IllegalArgumentException`; null, empty, `" \t"` actor → `IllegalArgumentException`; unserialisable detail → `IllegalArgumentException`. Each asserts `verifyNoInteractions(jdbc, transactions)`. IT: a database failure (actor longer than the column) throws `DataIntegrityViolationException` and stores nothing. |
| AC-002.14 | pass | Enum `AuditAction.java:20`; constraint `077` (and later `079`); contract `tsolve-api.yaml` enum; generated `auditAction.ts:27`; label `audit-filters.ts:19`. IT inserts a `WORKSPACE_RESTORED` row past the constraint. Frontend test checks `isAuditAction` and the label. |
| AC-002.15 | pass | No `@Profile` on the impl. IT starts a context with the `ops` profile active and asserts a single `TenantAuditLog` bean (see non-blocking 1 on the reduced context). |

### Code-review checklist

- **Injection:** SQL is a constant text block; every value is a `?` parameter. Action goes through the enum, so only
  known names reach the database.
- **Transaction:** `REQUIRES_NEW` suspends a caller's transaction, and the routing data source resolves the bound
  Workspace on the new connection (IT on two databases). Validation happens before the transaction, so a bad call
  opens no connection.
- **Failure reporting:** the impl catches nothing from the `INSERT`, so platform sees the exception (AC-002.13).
- **Personal data / logging:** no logger. The actor is an ops-script id, not a user's personal data.
- **AGENTS.md:** constructor injection, AC-id test names, Testcontainers ITs, no wildcard imports. CI's
  `backend` job (Spotless) passed.

## Traceability

```
  ✓ AC-002.1  AuditServiceImplTest, AuditLogEntryIT
  ✓ AC-002.2  AuditServiceImplTest, AuditLogEntryIT
  ✓ AC-002.3  AuditServiceImplTest, AuditLogEntryIT
  ✓ AC-002.4  AuditLogEntryIT
  ✓ AC-002.5  AuditLogEntryIT
  ✓ AC-002.6  AuditLogEntryIT
  ✓ AC-002.7  AuditRecordingIT
  ✓ AC-002.8  AuditRecordingIT
  ✓ AC-002.9  AuditRecordingIT
  ✓ AC-002.10  AuditRecordingIT
  ✓ AC-002.11  AuditLogEntryIT
  ✓ AC-002.12  TenantAuditLogIT
  ✓ AC-002.13  TenantAuditLogImplTest, TenantAuditLogIT
  ✓ AC-002.14  TenantAuditLogIT
  ✓ AC-002.15  TenantAuditLogIT
  ✓ AC-002.16  AuditLogEntryIT
  ✗ AC-002.17  no test under this module's paths
trace dashboard-audit (STORY-002): 16/17 acceptance criteria have a test
```

Task 11 covers AC-002.12 to AC-002.15: 4/4 traced. AC-002.17 is not part of this task (see non-blocking 4).

## Issues

### Blocking

None.

### Non-blocking

1. `backend/src/test/java/vn/tsolve/analytics/TenantAuditLogIT.java:162` and `:198` — the AC-002.15 test builds a
   reduced context (`@ComponentScan` of `vn.tsolve.common.audit.impl` plus routing). It proves that no `@Profile`
   hides the bean, not that the real application context in `ops` contains it. Suggested: when platform Task 35 adds
   its start-up check, add one test that boots the real `ops` profile and finds the bean.
2. `frontend/src/features/audit-log/hooks/audit-filters.test.ts:18` — the test asserts `WORKSPACE_RESTORED` is the
   *last* entry of `ACTION_LABELS` (`at(-1)`). The next action appended (e.g. AC-002.17's
   `SOLUTION_VERSION_CHANGE` / `UPDATE_ASSIGNED`) breaks this test without a behaviour change. Suggested:
   `expect(ACTION_LABELS.WORKSPACE_RESTORED).toBe('Workspace restored')`.
3. `backend/src/main/java/vn/tsolve/common/audit/impl/TenantAuditLogImpl.java:56` — `Instant.now()` reads the
   system clock directly, not an injected `Clock`. That is correct, but a test can only bound the time, not fix it.
   Cosmetic.
4. Outside this task: `AuditAction.java` has `ASSIGN_UPDATE` where spec AC-002.17 names `UPDATE_ASSIGNED`. The
   contract enum and `ACTION_LABELS` lack `SOLUTION_VERSION_CHANGE` / `UPDATE_ASSIGNED`. Trace shows AC-002.17 with
   no test. This belongs to the AC-002.17 work, not Task 11. Do not block this task on it.

## Assumptions made

- **Tests partly re-run.** `TenantAuditLogImplTest` was re-run locally (8/8). `TenantAuditLogIT` needs Docker /
  Testcontainers, and the worktree has no frontend `node_modules` (`ERR_MODULE_NOT_FOUND: @vitejs/plugin-react`).
  For both, the pass relies on PR #474 CI (all jobs pass) and on the green `main` CI at `3fcd3df2`. Open judgment
  call: accept CI as evidence for the IT and the frontend test (the team rule says "verify via GitHub CI").
- **"Bad actor"** means null or blank. Over-long actors are not checked in code; the database refuses them, which
  meets the "or fails" branch of AC-002.13 (tested).
- **`detail` null** is stored as SQL NULL (`details` is nullable in `018`). The spec does not say whether null detail
  is allowed. Accepted as given.
- **AC-002.15 evidence:** a reduced `ops` context is accepted as enough for this task (non-blocking 1). Open
  judgment call for the user: should an end-to-end `ops` start-up check be required now, or with platform Task 35?

## Test Report

See `task-11-tenant-audit-log-test-report.md`. Local: `TenantAuditLogImplTest` 8/8, BUILD SUCCESS. CI PR #474: all
jobs pass (`gitleaks`, `pr-title`, backend unit + 4 IT shards, frontend checks + 4 test shards). Trace: AC-002.12 to
AC-002.15 4/4.
