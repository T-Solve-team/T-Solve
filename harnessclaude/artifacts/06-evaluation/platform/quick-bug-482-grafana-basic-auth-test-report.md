# Test Report: platform — Quick change BUG-482 (KAN-584): remove the Grafana basic authentication

**Date:** 2026-12-18
**Commands:** `bash infra/tests/caddy-hosts.test.sh` · `bash infra/tests/monitoring-config.test.sh` ·
`bash infra/tests/grafana-sso.test.sh` · `bash infra/tests/ops-script-static.test.sh` ·
`bun harnessclaude/hooks/sdd.ts trace platform STORY-016`
Logs (outside the repo): `C:\Users\ADMIN\AppData\Local\Temp\claude\s\106116482946\scratchpad\{caddy-hosts,monitoring-config,grafana-sso,ops-script-static}.log`

## Results (reviewer run, uncommitted state, base `0e939801`)

| Script | Exit | Time | Checks `ok` | `not ok` |
|---|---|---|---|---|
| caddy-hosts | 0 | 8 s | 8 | 0 |
| monitoring-config | 0 | 114 s | 38 | 0 |
| grafana-sso | 0 | 60 s | 7 | 0 |
| ops-script-static | 0 | 15 s | 22 | 0 |

- Typecheck / lint: not applicable (shell and YAML only; no frontend or backend file changed).
- Not re-run (card): `monitoring.test.sh` (about 23 min). Developer: 13/13 passed in 1372 s, with the fixture's
  `GF_AUTH_BASIC_ENABLED: "true"`. `grafana-dashboard` passed for the developer and is unaffected. `data-plane`: 1 failed
  (T11 = BUG-513, also on `main`).
- Full suites: GitHub CI runs them on the PR. There is no PR yet.

## Coverage

There is no coverage tool for the infra scripts. The new and changed checks:
- caddy-hosts `BUG-482 AC-016.10 the grafana host asks for no basic authentication and does not forward the Authorization header`
- monitoring-config `BUG-482 AC-016.10 production Grafana takes no basic auth and serves no public metrics; no hash is left`
- removed: caddy-hosts edge 135 and edge 136, monitoring-config edge 135 (behaviour removed by the change).

## Acceptance Criteria → Tests

```
trace platform (STORY-016): 15/15 acceptance criteria have a test   (exit 0)
  ✓ AC-016.10  infra/tests/caddy-hosts.test.sh, infra/tests/grafana-sso.test.sh, infra/tests/monitoring-config.test.sh
  ✓ AC-016.11  infra/tests/grafana-sso.test.sh
  ! ids in tests but not in the spec: AC-003.8, AC-005.11
```

## Failures

None.

## Notes

- Red-then-green is from the developer only (old code: both BUG-482 checks failed). I did not repeat it.
- The production setting `GF_AUTH_BASIC_ENABLED=false` is checked statically. Its live effect was shown only by the
  developer's throwaway probe (see review Issue 3).
