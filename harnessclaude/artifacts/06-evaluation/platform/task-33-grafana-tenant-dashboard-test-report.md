# Test Report: platform — Task 33: Grafana "Tenant load" dashboard and sign-in through `tsolve-ops`

## Attempt 2 (2026-12-17) — re-check of the fixes

**Worktree:** `T-Solve-wt-KAN-524`, uncommitted on `b01bbcce` (15 tracked files changed, 7 untracked)
**Commands:** `bash infra/tests/grafana-sso.test.sh` · in `infra/`, `docker compose -p tsolve-monitoring-test -f
compose.monitoring.yml -f tests/fixtures/monitoring.compose.yml config -q` with `monitoring.test.sh`'s exports, once
with and once without `GRAFANA_OIDC_CLIENT_SECRET` · `bun harnessclaude/hooks/sdd.ts trace platform STORY-016`

Not re-run (card): `monitoring.test.sh` (23 min), `monitoring-config.test.sh`, `grafana-dashboard.test.sh`. No PR yet,
so no GitHub CI result to read.

### Results
- `grafana-sso.test.sh`: 7 checks, 7 passed, 0 failed, exit 0 — "grafana-sso: all checks passed". The check
  "AC-016.10 AC-016.11 Grafana signs in only through tsolve-ops …" now also asserts
  `GF_AUTH_LOGIN_MAXIMUM_LIFETIME_DURATION=1d` (`grafana-sso.test.sh:268`).
- Live monitoring compose render: with the suite's exports (now including `GRAFANA_OIDC_CLIENT_SECRET`), exit 0; with
  that name unset, the attempt 1 error comes back ("required variable GRAFANA_OIDC_CLIENT_SECRET is missing a value"),
  so the new export is what makes it render. The rendered Grafana service carries
  `GF_AUTH_LOGIN_MAXIMUM_LIFETIME_DURATION: 1d`.
- Developer's verify (card, uncommitted state): grafana-sso, monitoring-config and monitoring "all checks passed".
- Docker Desktop was not running at first; I started it for the SSO suite (it runs yq in a container).

### Acceptance Criteria → Tests
```
  ✓ AC-016.13  infra/tests/monitoring-config.test.sh, infra/tests/monitoring.test.sh
  ✓ AC-016.14  infra/tests/monitoring-config.test.sh, infra/tests/monitoring.test.sh
  ✓ AC-016.15  infra/tests/monitoring-config.test.sh, infra/tests/monitoring.test.sh
  ! ids in tests but not in the spec: AC-003.8, AC-005.11
trace platform (STORY-016): 15/15 acceptance criteria have a test
```

### Failures
None.

### Notes
- Log: `C:/Users/ADMIN/AppData/Local/Temp/claude/s/981800214206/scratchpad/grafana-sso-r2.log`.

---

## Attempt 1 (2026-12-17)

**Date:** 2026-12-17
**Worktree:** `T-Solve-wt-KAN-524`, branch `feat/KAN-524-platform-tenant-dashboard`, uncommitted on `b01bbcce`
**Commands:** `bash infra/tests/grafana-dashboard.test.sh` · `bash infra/tests/grafana-sso.test.sh` ·
`bun harnessclaude/hooks/sdd.ts trace platform STORY-016` · a `docker compose config` render of the live monitoring
test's compose files with its own environment (see Failures)

No Maven or npm code changed; no data-plane run (card). Full suites run in GitHub CI on the PR (none open yet).

## Results
- `grafana-dashboard.test.sh`: 5 checks, 5 passed, 0 failed, exit 0, 19 s — "grafana-dashboard: all checks passed"
- `grafana-sso.test.sh`: 7 checks, 7 passed, 0 failed, exit 0, 46 s — "grafana-sso: all checks passed"
- Developer's verify (from the card, same uncommitted file list as `git status` now): grafana-dashboard and grafana-sso
  all passed; `monitoring-config.test.sh` all passed; `data-plane.test.sh` 1 failed (T11 only, fails on `main` too,
  #572); trace 151/222 for the whole module, exit 1, from other tasks.
- Typecheck / lint: not applicable (bash, YAML, JSON). The JSON parses (checked by the dashboard test).

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line coverage | not measured (shell and config) | spec gives none |

## Acceptance Criteria → Tests
```
  ✓ AC-016.9   infra/tests/grafana-dashboard.test.sh
  ✓ AC-016.10  infra/tests/grafana-sso.test.sh
  ✓ AC-016.11  infra/tests/grafana-sso.test.sh
  (AC-016.1 to AC-016.8 and AC-016.12 to AC-016.15 covered by earlier tasks)
  ! ids in tests but not in the spec: AC-003.8, AC-005.11
trace platform (STORY-016): 15/15 acceptance criteria have a test   (exit 0)
```
Edge rows: 109 (unverified email, tested on the expression), 110 (empty list), 111 ("No data", no made-up zero).

## Failures
### `infra/tests/monitoring.test.sh` — the live monitoring stack no longer starts (all 13 cases)
- Error (render with the script's own exports, `GRAFANA_OIDC_CLIENT_SECRET` unset):
  `Error while interpolating services.grafana.environment.GF_AUTH_GENERIC_OAUTH_CLIENT_SECRET: required variable
  GRAFANA_OIDC_CLIENT_SECRET is missing a value: set GRAFANA_OIDC_CLIENT_SECRET in the env file` (exit 1)
- Cause: `infra/compose.monitoring.yml` now requires the name (`:?`); `monitoring.test.sh` exports every other required
  name (lines 16–30) but not this one, so its `dc up` fails and `stop_all` reports every case failed. The developer
  updated `monitoring-config.test.sh` and `data-plane.test.sh` but not this script. It is the by-hand live suite for
  AC-014.7, AC-016.8 and AC-016.12 to AC-016.15.
- Suggested fix: `export GRAFANA_OIDC_CLIENT_SECRET=monitoring-test-only` next to the other exports (after line 27).

## Notes
- The live sign-in (staging steps M1 to M5 in `infra/README.md` section 13 step 6) is not run yet; the plan puts its
  results in the PR. AC-016.10 and AC-016.11 are proven here on the role expression and the rendered compose only.
- `data-plane.test.sh` T11 fails on `main` too (#572) and has no row in `docs/bug-log.md`.
- The SSO test installs `jmespath==1.0.1` from PyPI at run time (no hash pin); test-only.
- Logs: `C:/Users/ADMIN/AppData/Local/Temp/claude/s/981800214206/scratchpad/grafana-dashboard.log`,
  `.../grafana-sso.log`, `.../trace.log`.
