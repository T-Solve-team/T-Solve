---
module: platform
feature: tenant-alerts
task: 34
verdict: pass
attempt: 2
date: 2026-12-17
reviewer: tsolve-code-reviewer (Sonnet, medium)
iteration: 2  # currentIteration: 2
---

# Review: platform — Task 34: Workspace alerts (stale synchronisation, jobs piling up)

Branch `feat/KAN-525-platform-tenant-alerts`, uncommitted changes on `bf1a43c1` (worktree `T-Solve-wt-KAN-525`).
Attempt 2 re-checks only the fixes for attempt 1 (`staging.env.example`, `tenant-rules.sh`, the README `ALERT_` parts,
design.md edge row 114, the changed checks in `monitoring-config.test.sh`) against decisions Q6 to Q8. The rest of the
diff was reviewed in attempt 1.

## Summary

The blocker and the three informational findings of attempt 1 are settled. The checks pass. One new informational
finding (leading zeros) does not block.

| Attempt 1 issue | Result |
|-----------------|--------|
| 1 CRITICAL: `ALERT_` names required by `deploy.sh` | Fixed: lines commented out (`staging.env.example:235-237`, Q6); `deploy.sh` sees no new name; the test now fails on an uncommented line |
| 2 One reading held 15 minutes can fire | Accepted (Q7), recorded in design.md edge row 114 |
| 3 Interval `0` or an over-long number stops Prometheus | Fixed: `tenant-rules.sh:11` (more than 6 digits falls back with a warning) and `:27` (below 1 is 15); two render tests run promtool on the output |
| 4 README silent | Fixed: names, defaults, how to apply, and both staging live fires (`infra/README.md` section 13) |

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-016.12 to .14 unchanged since attempt 1; edge 114 behaviour tested |
| Completeness | pass | All three criteria implemented and documented |
| Correctness | pass | No CRITICAL finding; checks pass |
| Integration | pass | The CD env name check of `infra/scripts/deploy.sh` is kept |

## Traceability

`bun harnessclaude/hooks/sdd.ts trace platform STORY-016` (12/15):

```
✓ AC-016.12  infra/tests/monitoring-config.test.sh, infra/tests/monitoring.test.sh
✓ AC-016.13  infra/tests/monitoring-config.test.sh, infra/tests/monitoring.test.sh
✓ AC-016.14  infra/tests/monitoring-config.test.sh, infra/tests/monitoring.test.sh
✗ AC-016.9, AC-016.10, AC-016.11  no test (not in Task 34)
```

## Issues

Informational (does not block):

5. `infra/monitoring/tenant-rules.sh:11-16` — a value with a leading zero passes unchanged, and PromQL reads it as
   octal: `ALERT_JOBS_WAITING=0100` alerts above 64, `ALERT_STALE_SYNC_HOURS=010` after 8 hours, with no warning
   (checked: promtool evaluates `vector(0100)` to 64). Fix: strip leading zeros in `number()`, keeping a single `0`.

## Test Report

See `task-34-tenant-alerts-test-report.md`. `monitoring-config.test.sh`: exit 0, 37 ok, all checks passed.
`promtool test rules tenant-test.yml`: exit 0. `monitoring.test.sh`: not run. No PR yet, so no `gh pr checks`.

Proposed status (not changed; the card gives no instruction): `evaluating` then `passing`.
