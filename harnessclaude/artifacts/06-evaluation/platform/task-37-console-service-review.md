---
module: platform
feature: console-service
task: 37
verdict: fail
attempt: 1
date: 2026-12-23
reviewer: tsolve-code-reviewer (Opus, high)
iteration: 2  # currentIteration: 2
---

# Review: platform — Task 37: Run the Platform Console as its own `console` service (KAN-600)

Branch `feat/KAN-600-infra-console-service`, uncommitted changes on `f007c942` (worktree `T-Solve-wt-KAN-600`).

## Summary
The code, Compose, Caddy and CD changes meet the spec, and every check run here passes. One High security finding blocks
the merge: the runbook that removes an Operator does not recreate the new `console` process, which now decides who may
use the Console. The fix is a small edit in one runbook. The KAN-601 gate is also not met yet.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-009.11 and the related criteria hold in code and tests (table below) |
| Completeness | fail | The Operator runbook still recreates only `backend` for the allow-list (H1) |
| Correctness | pass | All tests run here pass (test report) |
| Integration | pass | The split loses no in-process state: Workspace status is read from the Registry, load figures come from Prometheus, and nothing listens to `WorkspaceSuspended` / `WorkspaceReactivated` |

### Spec compliance

| Criterion | Status | Evidence |
|---|---|---|
| AC-009.11 | PASS | `infra/caddy/Caddyfile` `admin.` block; caddy-hosts "AC-009.11" |
| AC-009.2, AC-009.5, AC-009.12 | PASS | caddy-hosts "edge 5 no other host reaches the console" |
| AC-008.4 | PASS | `console` starts after a healthy `backend`; the worker is unchanged. The owner credentials stay in the web process, as decided |
| AC-013.15, identity AC-001.61 | PASS | `ConsoleStartupIT` test 4; data-plane T25: `backend` and `worker` keep the three secrets blank |
| platform-console AC-008.1, AC-008.2, AC-009.2 (BUG-539) | PASS | `SessionConfigConsolePathsTest`, through the real `WebSessionFilter` |
| platform-console AC-008.3 | PASS | `ConsoleStartupIT` test 5: a row in the Jobs outbox |
| platform-console AC-004.7 | PASS for this task | `ProvisioningTimeoutJob` runs in both processes, as decided; the new wording is KAN-601's |
| Edges 1 to 7 | PASS | Tests 2, 3, 6, 7, 9, 11, 12 |

EXTRA: `GRAFANA_TENANT_DASHBOARD_URL` on `console`. Accepted: the Console's Grafana link is now built in that process.

## Traceability
- `sdd.ts trace platform STORY-009`: 8/11. The three without a test (AC-009.8, AC-009.9, AC-009.10) are not in this
  task's "Covers" and the change does not touch them. AC-009.11, AC-008.4 and AC-013.15 have tests.
- `sdd.ts trace platform-console STORY-008 STORY-009`: 9/9.
- The warning "in tests but not in the spec" for AC-001.61: it is an identity id, used on purpose.

## Issues

### High (blocks)
1. **H1** `docs/runbooks/grafana-operators.md:18-21` — "Recreate both readers" recreates `backend` and `grafana` only.
   The allow-list is read once at start-up (`OperatorAllowList`), and after this change `console` serves `admin.`. An
   Operator removed with this runbook therefore keeps the Console (approve, suspend, reactivate) until something else
   recreates `console`; an added Operator is refused until then.
   Fix: `dc up -d --no-deps --force-recreate --wait backend console`, and "Recreate all readers".

### Low (does not block)
2. **L1** `infra/README.md:534` (To roll back) — a rollback to a commit without the service leaves the old `console`
   container running, with the provisioning secrets, its database pools and `ProvisioningTimeoutJob`.
   Fix: add a step that removes that container after such a rollback.
3. **L2** `infra/README.md:92` and `infra/RESTORE.md:239` — still list only backend, worker (and web). In a full-server
   recovery, a started `console` would run the migrations during the restore.
   Fix: add `console` to both, and to the RESTORE step that starts the services again.
4. **L3** `infra/scripts/deploy.sh:140` — if `config --services` fails, its error is hidden and the log names the step
   "build backend web". Unlikely, because `config -q` passed just before. Fix: a `step` line of its own.

### Security review

| Category | Critical | High | Medium | Low |
|---|---|---|---|---|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 1 (H1, elevation of privilege) | 0 | 1 (L1) |

No secret in the diff (the test values are dummies). No dependency changed, so no audit was run. No published port.

## Before the merge
- H1 fixed.
- The KAN-601 code merged. On 2026-12-23 only its spec change (#679) is on `main`; its local branch has no commit yet.
- The new `deploy.sh` reinstalled on the VPS by hand; otherwise `admin.` answers 502.
- CI green on the PR (no PR exists yet), and the caddy-hosts output pasted in it.
- Open PRs #667 (removes `env_file`, lists the names per container) and #666 (edge limits) change the same Compose and
  Caddy files. Whichever merges second must carry `console` over.

## Assumptions made
- H1 is rated High because the documented way to revoke a privileged account would silently not work.
- The ITs were re-run here, because the developer re-wrapped one line after the last IT run.

## Test Report
See `task-37-console-service-test-report.md`. Proposed feature status: `fixing`.
