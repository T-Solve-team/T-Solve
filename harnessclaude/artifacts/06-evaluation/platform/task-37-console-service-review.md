---
module: platform
feature: console-service
task: 37
verdict: pass
attempt: 2
date: 2026-12-23
reviewer: tsolve-code-reviewer (Opus, high)
iteration: 2  # currentIteration: 2
---

# Review: platform — Task 37: Run the Platform Console as its own `console` service (KAN-600)

Branch `feat/KAN-600-infra-console-service`, head `92599f34`, PR #688. Attempt 2 covers the four findings of attempt 1
and what their fixes touch. Attempt 1 (fail: 1 High, 3 Low) is in this file's history at `208ab0a8`.

## Summary
All four findings are fixed, and the fixes break nothing. No new finding. Going by file times, only the four fixed files
and two bookkeeping files changed after attempt 1, so its spec check still holds. The merge still waits for the gates at
the end.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Unchanged since attempt 1 (table below) |
| Completeness | pass | The Operator runbook now recreates `console` (H1) |
| Correctness | pass | CI green on `92599f34`; the infra tests run here pass (test report) |
| Integration | pass | Test-merges with `main` and with KAN-601 (#686) have no conflict |

### Findings of attempt 1

| Finding | Status | Evidence |
|---|---|---|
| H1 (High) the Operator runbook did not recreate `console` | Fixed | `docs/runbooks/grafana-operators.md:18-24` recreates `backend`, `console` and `grafana`. `WebSessionFilter:197-203` checks the list at every request, so the recreate also ends a removed Operator's open Console session |
| L1 rollback left the old `console` running | Fixed | `infra/README.md`, "To roll back", step 4. The name matches the project `tsolve-staging`, and `docker rm` stops `restart: unless-stopped` from starting it again. It comes after the deploy, when Caddy no longer routes to `console` |
| L2 `console` missing from two lists | Fixed | `infra/README.md:92`, `infra/RESTORE.md:239` and `:260` (started after the inventory check, with the worker) |
| L3 hidden error named the wrong step | Fixed | `infra/scripts/deploy.sh:140`. Run with a failing `config --services`: "FAILED at step 'list compose services'", exit 1, no `up` |

Looked for the same gap as H1 in the other runbooks: `restore-workspace.md:131` restarts only `backend`. That is right,
because the restart is there to migrate the databases, which `backend` does.

### Spec compliance (from attempt 1, code unchanged)

| Criterion | Status | Evidence |
|---|---|---|
| AC-009.11 | PASS | `infra/caddy/Caddyfile` `admin.` block; caddy-hosts "AC-009.11" |
| AC-009.2, AC-009.5, AC-009.12 | PASS | caddy-hosts "edge 5 no other host reaches the console" |
| AC-008.4 | PASS | `console` starts after a healthy `backend`; the worker is unchanged |
| AC-013.15, identity AC-001.61 | PASS | `ConsoleStartupIT` test 4; data-plane T25 |
| platform-console AC-008.1, AC-008.2, AC-009.2 (BUG-539) | PASS | `SessionConfigConsolePathsTest` |
| platform-console AC-008.3 | PASS | `ConsoleStartupIT` test 5 |
| platform-console AC-004.7 | PASS for this task | The new wording is KAN-601's |
| Edges 1 to 7 | PASS | Tests 2, 3, 6, 7, 9, 11, 12 |

EXTRA, accepted in attempt 1: `GRAFANA_TENANT_DASHBOARD_URL` on `console`.

## Traceability
- `sdd.ts trace platform STORY-009`: 8/11. AC-009.8, AC-009.9 and AC-009.10 have no test; they are not in this task's
  "Covers".
- `sdd.ts trace platform-console STORY-008 STORY-009`: 9/9.

## Issues
No issues found.

### Security review

| Category | Critical | High | Medium | Low |
|---|---|---|---|---|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 0 |

A pattern search of the diff found no secret. No dependency changed, so no audit was run.

## Before the merge
Safe to merge once these are met, in this order:
1. KAN-601 (#686) merged. On 2026-12-23 it is open, with CI green.
2. This branch updated from `main` (GitHub shows it as behind) and CI green again on the new head.
3. The new `deploy.sh` reinstalled on the VPS by hand, from that head (`infra/README.md`, "Rollout of the KAN-600
   change"). Otherwise `admin.` answers 502.

PRs #666 and #667 conflict with this branch in the Caddyfile and the Compose file. Whichever merges second must keep
`console`. #667 also replaces `env_file` with a list of names per container, so `console` needs its own list there,
`PLATFORM_OPERATOR_EMAILS` included; without that name every Operator is refused.

## Assumptions made
- "Only the four files changed after attempt 1" rests on file times in the worktree, because attempt 1 reviewed
  uncommitted code. All later code edits would show there.

## Test Report
See `task-37-console-service-test-report.md`. Proposed feature status: `passing` (it is still `pending` in
`progress.json`).
