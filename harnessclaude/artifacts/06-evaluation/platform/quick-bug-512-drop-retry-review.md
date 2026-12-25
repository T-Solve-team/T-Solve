---
module: platform
feature: quick-bug-512-drop-retry
task: KAN-607 (quick change, BUG-512)
verdict: pass
attempt: 1
date: 2026-12-23
reviewer: tsolve-code-reviewer (Claude)
---

# Review: platform — KAN-607: BUG-512 retry the Workspace database drop

## Summary
Scope: the uncommitted diff on `fix/KAN-607-platform-drop-autovacuum` (base `c00f4609`):
`TenantDatabaseProvisioner.java`, the new `TenantDatabaseProvisionerTest.java`, and the BUG-512 and BUG-559 rows in
`docs/bug-log.md`.

The change does what was decided on 2026-12-23: `DROP DATABASE` is tried 5 times, 200 ms apart, on SQLState 42501 and
55006 only; `DROP ROLE` runs once, after success; giving up throws with the SQLState; no new grant. No blocking finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-013.6: the undo now outlasts a short autovacuum worker (`TenantDatabaseProvisioner.java:119-138`). Accepted limit: a worker that outlasts all 5 tries still leaves the database. |
| Completeness | pass | Each point of the decision is in the code. Nothing extra. |
| Correctness | pass | 3/3 new tests pass; all 3 fail on the base class. The statement runs in autocommit, so a refused drop does not break the next try. An interrupt restores the flag and keeps the SQLState. |
| Integration | pass | The only production caller is `WorkspaceProvisioningService.compensate` (line 243). `drop` keeps its signature and its exception, so the failure is still collected as a suppressed exception. |

## Traceability
```
✓ AC-013.6  ConsoleWorkspaceCreateIT.java, WorkspaceProvisioningIT.java, seed/OpsRunnerIT.java
! ids in tests but not in the spec: AC-003.8, AC-005.11
trace platform (STORY-013): 31/31 acceptance criteria have a test
```

## Security
No finding. The only value in the SQL is the database name, built from a checked prefix and a UUID. There is no new
grant, secret, log line or input. The exception names only the Workspace id and the SQLState, as before.

## Issues
CRITICAL: none.

Informational (does not block):
1. `TenantDatabaseProvisionerTest.java:52-73`: no test checks that another SQLState is tried once only, though "42501
   and 55006 only" is part of the decision. Retrying on every error would pass all 3 tests.
   Fix: add one test that throws `42P01` and verifies one `DROP DATABASE`.
2. `TenantDatabaseProvisioner.java:119-138`: the tries take about 0.8 s in total for 42501, but PostgreSQL waits about
   5 s before it answers 55006 (5095 ms measured without FORCE). Five 55006 answers would therefore hold the caller for
   about 26 s, and the Console creates a Workspace in the request (`SignupReviewServiceImpl.java:94`). This is rare
   (55006 was never seen in the QA measurement) and far below the 10-minute provisioning timeout.
   Fix: none needed; the user should know it.

## Bug log
- BUG-559 is free: no local or remote branch and no worktree has it. BUG-556 and BUG-557 are on
  `origin/feat/KAN-587-tracker-done-events`, BUG-558 on `origin/fix/KAN-606-identity-mock-caller-it-order`.
  `KAN-600` and `KAN-601` have no remote branch yet; their local worktrees do not use the id.
- The BUG-559 text is right: `AuditLogPage.tsx` has no details column, `AuditEntryMapper.java:13` always sets `summary`
  to null, and `restore-workspace.md:73-74` promises both values.
- The BUG-559 owner, Trần Hải Anh, wrote the runbook (#669). That fits, but the user has not confirmed it.
- The BUG-512 row keeps its reproduction evidence. Its "Fixed in" cell is empty until the PR exists.

## Assumptions made
None.

## Test Report
See `quick-bug-512-drop-retry-test-report.md`. The full suites were not run; CI runs them on the PR.
