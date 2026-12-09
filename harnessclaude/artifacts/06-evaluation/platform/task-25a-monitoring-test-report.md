# Test Report: platform — Task 25, PR A: Redis down reaches the alert channel

**Date:** 2026-12-08
**Commands:** `promtool check config` and `promtool test rules` (prom/prometheus:v3.5.0) ·
`bash infra/tests/monitoring-config.test.sh` · `docker compose … config` (merged overlay) ·
`bun harnessclaude/hooks/sdd.ts trace platform STORY-014 STORY-016`

## Results
- promtool check config: pass (1 rule file, 1 rule). promtool test rules: SUCCESS.
- Static checks: 4 passed, 0 failed (`monitoring-config: all checks passed`).
- Merged staging + monitoring compose with dummy values: renders.
- Live `monitoring.test.sh`: not re-run (card). Developer's result: `monitoring: all checks passed`, 182 s.
- No PR yet: the new CI job `infra` has not run.
- Not run: `caddy-hosts.test.sh` and `data-plane.test.sh` (unchanged; by reading, the new env example lines do not
  break the T11 "no credential value" check).
- Typecheck / lint / coverage: not applicable (infrastructure files only).

## Acceptance Criteria → Tests (this PR)
```
✓ AC-014.7  infra/tests/monitoring-config.test.sh, infra/tests/monitoring.test.sh
✓ AC-016.8  infra/tests/caddy-hosts.test.sh, infra/tests/monitoring-config.test.sh, infra/tests/monitoring.test.sh
trace platform (STORY-014, STORY-016): 10/28 acceptance criteria have a test
```

## Reviewer's trial for the open point (scratch files, outside the repo)
| Rule variant | Fresh start, 15 s | Collector dead, 1 min 30 s |
|--------------|-------------------|----------------------------|
| `or absent(redis_up)` (current) | recorded | nothing |
| `or absent_over_time(redis_up[1m])` | recorded | recorded |
| `or (absent_over_time(...) and on() count(up offset 1m))` | nothing | recorded |

## Failures
None.

## Notes
- `rules/infra-test.yml` checks the vanished series only at 10 min, which both a 1 min and a 5 min delay pass.
- `monitoring.test.sh` clears the webhook sink before stopping Redis, so a start-up alert is not observed.
