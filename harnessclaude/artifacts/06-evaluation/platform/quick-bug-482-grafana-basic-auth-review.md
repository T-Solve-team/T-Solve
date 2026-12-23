---
module: platform
feature: quick-bug-482-grafana-basic-auth
task: 0
verdict: pass
attempt: 1
date: 2026-12-18
reviewer: tsolve-code-reviewer (Opus, high)
---

# Review: platform — Quick change BUG-482 (KAN-584): remove the Grafana basic authentication

Scope: the uncommitted diff on `fix/KAN-584-platform-grafana-basic-auth` (base `0e939801`, 13 files, +44 −127).
Judged against platform spec AC-016.10, AC-016.11 and the variables list (spec lines 681-686), and the card's
decision: sign-in through Keycloak only; Caddy `basic_auth` on `grafana.<base>` removed, `header_up -Authorization`
kept; production `GF_AUTH_BASIC_ENABLED=false`; only the test fixture turns it on; other hosts unchanged.
No file changed after the developer's verify (all diff files 23:45-23:46 on 17/12, hand-off 00:15 on 18/12).

## Summary

The change does what AC-016.10 asks for and matches the decision. Caddy's `basic_auth` and `GRAFANA_BASIC_AUTH_HASH`
are gone from every config, template and test, and `Authorization` is still stripped. Grafana gets
`GF_AUTH_BASIC_ENABLED=false` and `GF_METRICS_ENABLED=false`. Only `infra/tests/fixtures/monitoring.compose.yml`
turns basic auth back on, and only `monitoring.test.sh` uses that file. Nothing scrapes Grafana's `/metrics`, so turning
it off breaks nothing. The changed test scripts pass when I run them. Two Low findings are about running it on the server, not
about the code. Verdict **pass**.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-016.10 "basic authentication SHALL be removed": `infra/caddy/Caddyfile:176-186` has no `basic_auth`; `compose.monitoring.yml:168` `GF_AUTH_BASIC_ENABLED: "false"`. OIDC and the allow-list are unchanged (grafana-sso passes). AC-016.11 is unchanged |
| Completeness | pass | Spec line 685 "`GRAFANA_BASIC_AUTH_HASH` is removed": `git grep` finds it only in the test that checks it is gone and in plan/history artifacts. README, runbook, design D5 and the bug-log row are updated. EXTRA: `GF_METRICS_ENABLED=false` is not in the spec, but it is needed because the host is now public, it has a test, and nothing scrapes it (prometheus.yml targets: backend, worker; alloy.river: no grafana target) |
| Correctness | pass | caddy-hosts, monitoring-config, grafana-sso, ops-script-static all pass (my run, below). monitoring.test.sh was not re-run (card): the developer's run was 13/13 |
| Integration | pass | `deploy.sh` checks only names that are *missing* from `.env` (`infra/scripts/deploy.sh:111-116`), so a leftover hash line does not break CD. The ops blanking lists and their tests (`compose.staging.yml`, `monitoring-config.test.sh:93`, `ops-script-static.test.sh:358`) drop the name together |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-016.10 OIDC via `tsolve-ops`, allow-listed verified email only | PASS (unchanged) | grafana-sso.test.sh, 5 AC-016.10 checks pass |
| 2 | AC-016.10 the basic authentication of Grafana SHALL be removed | PASS | Caddyfile:176-186; compose.monitoring.yml:168; caddy-hosts "BUG-482 AC-016.10 …" (no credentials → Grafana stub 200; client `Authorization` arrives empty); monitoring-config "BUG-482 AC-016.10 …" |
| 3 | AC-016.11 refuse outside the allow-list or when the realm is down | PASS (unchanged) | grafana-sso.test.sh |
| 4 | Variables: `GRAFANA_BASIC_AUTH_HASH` removed | PASS | `.env.example`, `staging.env.example`, `compose.staging.yml`, Caddyfile header; monitoring-config fails if it is still in `infra/caddy`, `infra/*.yml`, `infra/*.example` or `.env.example` |
| 5 | `/actuator/prometheus` 404 on the grafana host (AC-016.8) | PASS (kept) | caddy-hosts AC-016.8 check still sends a credential and expects 404 with no stub reached |

### Lost coverage in `caddy-hosts.test.sh` (card check)

The 91 changed lines are all in the grafana section plus two setup lines that only those checks used: the
`compose.staging.yml` mount and `MAIN_PID`, both used only by edge 135. Removed: edge 136 (401 and `WWW-Authenticate`
without credentials, a wrong password does not reach Grafana) and edge 135 (an unset hash keeps the config valid and
the host closed). Both tested behaviour that this change removes on purpose. No check of another host changed (the
diff has no hunk outside the grafana section and its setup). The new check is stronger on one point: it now sends a
foreign `Authorization` and checks that Grafana gets it empty (that was checked before only with valid basic-auth
credentials).

### Security review (STRIDE; auth change)

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | n/a (none changed) | | | |
| Code/config | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 2 |

- Secrets: no hash or password committed (the test uses the throwaway `admin:some-password`; the bcrypt-pattern check
  in monitoring-config still runs). Only `.env.example` and `frontend/.env.example` are tracked.
- Spoofing: now the only way to sign in is Grafana's OAuth through `tsolve-ops` (Google IdP + TOTP, `bruteForceProtected: true` in
  `infra/keycloak/staging/realm-tsolve-ops.json:8`). Grafana's form is off by default
  (`GF_AUTH_DISABLE_LOGIN_FORM` default true), and its HTTP basic auth is off twice over: Caddy strips `Authorization`
  and `GF_AUTH_BASIC_ENABLED=false`. Anonymous access stays off and sign-up stays off.
- Information disclosure: without signing in, the public host now shows Grafana's login page, `/login/generic_oauth`
  (which redirects to Keycloak), `/api/health` and static `/public/*`. `/metrics` is off. `/actuator/prometheus` answers 404.
- Denial of service: there is no rate limit at the edge (stock Caddy has no rate-limit plugin). No unauthenticated
  endpoint left is expensive. BUG-482's cost (a bcrypt cost-14 check for each try) is gone with the `basic_auth`.
- Break-glass (card check): see Issue 2.

## Traceability

```
bun harnessclaude/hooks/sdd.ts trace platform STORY-016   (exit 0)
  ✓ AC-016.8   infra/tests/caddy-hosts.test.sh, infra/tests/monitoring-config.test.sh, infra/tests/monitoring.test.sh
  ✓ AC-016.9   infra/tests/grafana-dashboard.test.sh
  ✓ AC-016.10  infra/tests/caddy-hosts.test.sh, infra/tests/grafana-sso.test.sh, infra/tests/monitoring-config.test.sh
  ✓ AC-016.11  infra/tests/grafana-sso.test.sh
  (AC-016.1 – .15 all ✓)
  ! ids in tests but not in the spec: AC-003.8, AC-005.11
trace platform (STORY-016): 15/15 acceptance criteria have a test
```

The module-wide `trace platform` exit 1 on AC-017.7/.8 (developer's note) comes from STORY-017 and has nothing to do
with this change.

## Issues

No CRITICAL findings.

1. **[Low] Server steps: Caddy changes first, not Grafana.** `infra/scripts/deploy.sh:138,146` recreates Caddy on its own
   whenever `infra/caddy/` changes. CD does not touch `compose.monitoring.yml`, and `MANUAL_RE` (line 32) does not list it.
   So right after the merge, `grafana.<base>` is public while Grafana still runs the old config, until someone runs
   `mon up … grafana`. The hand-off's order ("1. Grafana, 2. Caddy") cannot happen: step 2 is a no-op. What is open in
   that window is limited. Grafana's HTTP basic auth cannot be used because Caddy strips `Authorization`, and the login
   form is off. But Grafana's `/metrics` is public (Grafana's default), which shows the version and internal counters.
   Also, CD recreates backend and worker before anyone deletes the hash line, so they hold the retired bcrypt hash in
   their environment (`env_file`, and the blank override was removed from `compose.staging.yml`). That hash protects
   nothing now, so this is harmless.
   Fix (PR text / runbook, not code): either (a) before merging, `mon stop grafana` (the host answers 502 and Grafana
   alerts pause), merge, wait for CD, then `mon up -d --no-deps --force-recreate --wait grafana`; or (b) accept a
   window of a few minutes and run the Grafana recreate as soon as CD reports DEPLOYED. Drop the Caddy step, or mark it
   "only if CD did not recreate caddy". Then delete `GRAFANA_BASIC_AUTH_HASH=` from `.env`, and recreate backend and
   worker at the next deploy. Put these steps in the PR body: today they are only in a hand-off file outside the repo.
2. **[Low] Break-glass puts a password form on a public host.** While `GRAFANA_DISABLE_LOGIN_FORM=false` is on, anyone
   can try the admin password. The user name is known (`GRAFANA_ADMIN_USER=admin`, `infra/staging.env.example:227`).
   What contains it: the password is generated (`[GEN]`); Grafana's own per-user brute-force lockout is on by default
   and not disabled in compose (about 5 tries per 5 minutes per user name), so guessing it is not realistic; and the
   runbook says to turn the form off as soon as you are done. What is left: someone could keep the admin locked out
   during break-glass by sending wrong passwords. Grafana also logs the failures, but there is no alert on them. Not
   serious at staging scale. Optional containment, which would need a decision: during break-glass, let in only the
   operator's IP (a `remote_ip` matcher on `/login` in the grafana block, turned on together with the form), or reach
   Grafana through an SSH tunnel instead of the public host. Note: because `GF_AUTH_BASIC_ENABLED=false`, break-glass
   cannot use the HTTP API with `curl -u` either; only the browser form works (the runbook already describes that flow).
3. **[Info] The "no basic auth in production" check is static only.** `monitoring-config.test.sh:372` reads the compose
   value, and the only live Grafana test (`monitoring.test.sh`) runs with the fixture that turns basic auth on. The
   developer's throwaway probe of `grafana/grafana:12.1.0` (basic auth → 401, `/metrics` → 302) is evidence that
   lives outside the repo. That is acceptable for a config flag. Optional: a short live probe in `grafana-sso.test.sh`.
4. **[Info] Stale plan text.** `harnessclaude/artifacts/04-plans/platform/iteration-2/tasks.md:105,449` still says the
   basic auth "stays until Task 33" or that a "follow-up PR removes" it. That is history and can stay; add "(done: KAN-584)" if
   the plan is touched again.
5. **[Info] Bug-log row BUG-482**: the PR column is empty. Fill it in right after `gh pr create` (CLAUDE.local.md §6).

## Assumptions made

- The card's decision (form-only break-glass on the public host, no IP restriction) is accepted as the intended
  design. Issue 2's containment is offered as an option, not a requirement.
- This is a quick change (`quick-bug-482-…`), so there is no feature in `progress.json` and no status to change.

## Test Report

See `quick-bug-482-grafana-basic-auth-test-report.md`. My run, 2026-12-18, on the uncommitted state:
caddy-hosts exit 0 (8 s, "all checks passed"); monitoring-config exit 0 (114 s); grafana-sso exit 0 (60 s);
ops-script-static exit 0 (15 s); no `not ok` lines. I did not re-run monitoring.test.sh (card): the developer's run was 13/13.
The data-plane T11 failure is BUG-513 and is also on `main`. There is no PR yet, so there is no CI result.
