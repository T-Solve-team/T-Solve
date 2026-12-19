---
module: platform
feature: grafana-tenant-dashboard
task: 33
verdict: pass
attempt: 2
date: 2026-12-17
reviewer: tsolve-code-reviewer (Opus, high)
iteration: 2  # currentIteration: 2
---

# Review: platform — Task 33: Grafana "Tenant load" dashboard and sign-in through `tsolve-ops`

## Attempt 2 (2026-12-17) — re-check of the attempt 1 fixes only

Worktree `T-Solve-wt-KAN-524`, uncommitted on `b01bbcce` (15 tracked files +148/-40, 7 untracked). Scope: the fixes
for attempt 1's Issues 1, 2, 3 and 5, and the decisions on the card (secret exported; `1d` maximum session lifetime plus
the manual delete; both READMEs; T11 logged, not fixed; spec metric names left for a later Change Mode). The rest of the
task was judged in attempt 1 and is not re-reviewed.

### Summary

The blocker is fixed: the live monitoring compose renders with the suite's own environment. The session bound, the
README entries and the T11 bug row are in. One Low finding remains (a bug id now taken on `main`), to fix when the branch
is updated from `main`; it does not block. Verdict **pass**.

### Fix check

| Attempt 1 issue | Fix | Result | Evidence |
|---|---|---|---|
| 1 (Medium, blocker) live suite cannot start | `export GRAFANA_OIDC_CLIENT_SECRET=monitoring-test-only` (`infra/tests/monitoring.test.sh:18`) | fixed | `docker compose -p tsolve-monitoring-test -f compose.monitoring.yml -f tests/fixtures/monitoring.compose.yml config -q` with the suite's exports: exit 0; with the name unset: the same "required variable … missing" error as attempt 1, so the export is what fixes it. Full live run not repeated (card). |
| 2 (Low) removed Operator keeps a 30-day session | `GF_AUTH_LOGIN_MAXIMUM_LIFETIME_DURATION: 1d` (`infra/compose.monitoring.yml:164`); runbook step 3 now says "up to 1 day", manual delete for immediate removal (`docs/runbooks/grafana-operators.md:25-27`) | fixed | Rendered compose carries `1d`; asserted in `grafana-sso.test.sh:268` (exact value, so removing the line fails the test). After expiry the next sign-in re-runs the role expression built from the current list (Grafana is recreated in step 2), and `role_attribute_strict` refuses a removed email, so the bound holds even when the Keycloak session is still open. |
| 3 (Low) READMEs do not name the new variable | `README.md:110` clause; `infra/keycloak/staging/README.md:21` row | fixed | Both name the client `grafana` of `tsolve-ops`; the root one says "any value locally". |
| 4 (Info) spec metric names | left for a later Change Mode (card decision) | open by decision | — |
| 5 (Info) T11 has no bug row; base behind `main` | `docs/bug-log.md:519` row BUG-510, Open | logged, id collides (Issue A) | Row content is correct (steps, expected/actual, `compose.staging.yml:159`, origin #572). |
| 6 (Info) sign-out does not end the Keycloak session | not in scope | open, follow-up | — |

Security note for the `1d` change: it only shortens Grafana's own session; it adds no auth path and changes no role
logic. No new secret, image or package.

### Issues

CRITICAL (blocks pass): none.

Informational (does not block):

A. **[Low] `docs/bug-log.md:519`** — the new row uses BUG-510, but `origin/main` now has BUG-510 and BUG-511 (KAN-574,
   #593, merged after this branch's base `b01bbcce`). The row's note "Id 509 is on `main`" is stale too. Updating from
   `main` will conflict on the same lines (end of the table).
   Fix: when updating the branch from `main` before the PR, renumber the row to the next free id (BUG-512 today, check
   again then) and drop or correct the note.

### Assumptions made

- The card's developer verify (grafana-sso, monitoring-config, monitoring "all checks passed") applies to the current
  state: `git status` lists the files the card names and no commit was added on `b01bbcce`. I did not re-run
  `monitoring.test.sh` (23 min, card) or `monitoring-config.test.sh`.
- No PR exists yet, so there are no GitHub CI checks to read; the full suites run in CI on the PR.

### Test Report

`task-33-grafana-tenant-dashboard-test-report.md` (attempt 2 section): `grafana-sso.test.sh` 7/7, exit 0, fresh;
live monitoring compose render exit 0 with the suite's environment; trace STORY-016 15/15. Proposed feature status:
`passing` (not changed here; the card does not ask for it).

---

## Attempt 1 (2026-12-17) — verdict fail

Worktree `T-Solve-wt-KAN-524`, branch `feat/KAN-524-platform-tenant-dashboard`, uncommitted on `b01bbcce` (11 tracked
files +142/-39, 5 new). Judged from spec AC-016.9 to AC-016.11, Task 33 of `iteration-2/tasks.md`, the card's decisions
D5/H2 and D6, the code and the tests.

## Summary

The dashboard, the URL template and the sign-in wiring meet the task's scope, and the security points the card asked
about hold: the role expression cannot be widened by a list entry or a claim, and the OIDC secret reaches only Keycloak
and Grafana. One regression blocks: `infra/compose.monitoring.yml` now requires `GRAFANA_OIDC_CLIENT_SECRET`, and the
live monitoring suite `infra/tests/monitoring.test.sh` does not set it, so that stack no longer starts (one-line fix).
Two Low and three informational findings do not block.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 below: AC-016.9, AC-016.10 (task scope), AC-016.11 PASS. |
| Completeness | pass | No MISSING. AC-016.10's "basic authentication SHALL be removed" is left to the follow-up by D5/H2 (BUG-482 stays Open), as the task's "Covers" line says. EXTRA: `GF_SECURITY_COOKIE_SECURE` (justified, see Security). |
| Correctness | fail | The two new suites pass (12/12). The live suite `monitoring.test.sh` cannot start its stack (Issue 1). |
| Integration | pass | Metric names in the panels match the code (`WorkspaceGaugeCollector`, `OllamaHttp`); `GRAFANA_TENANT_DASHBOARD_URL` reaches the backend with `{siteName}`; uid and variable match the link. Spec contract drift noted (Issue 4). |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-016.9 dashboard "Tenant load", variable `workspace` from `tsolve_workspace_info`, one panel over time per load number, URL template with `{siteName}` | PASS | `infra/monitoring/dashboards/tenant-load.json` (uid `tenant-load`, 8 panels: requests/min, 5xx share, users 24 h, jobs waiting+failed, AI calls `sum by (status)`, storage db+objects, sync age, sync result); mount `infra/compose.monitoring.yml:171`; default `infra/compose.staging.yml:305`; tests "AC-016.9 …" (4 checks) |
| 2 | AC-016.10 OIDC against `tsolve-ops`, access only for a verified allow-listed email | PASS (task scope) | `infra/monitoring/grafana-oauth.sh:8-33`, `infra/compose.monitoring.yml:150-164`; tests "AC-016.10 …" evaluate the built expression with the reference JMESPath engine on sample claims, including hostile list entries |
| 3 | AC-016.10 basic authentication removed | deferred by D5/H2 | Caddy `basic_auth` + `header_up -Authorization` kept (`infra/caddy/Caddyfile:184-190`); follow-up PR |
| 4 | AC-016.11 outside email or unreachable realm → refused, no dashboard | PASS (config) | strict role, login form off, anonymous unset (off), no other auth path from outside (Caddy strips `Authorization`); tests "AC-016.11 edge 109 …" and "AC-016.10 AC-016.11 Grafana signs in only through tsolve-ops …". Live proof is manual step M2/M3 |

Tests against the spec: each test checks what its AC says, not only the code's shape (the expression is evaluated, the
rendered compose is read, the secret holders are counted). AC-016.11's "realm cannot be reached" is only provable live
(M3); the plan accepts that.

### Security review (STRIDE, this diff)

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 1 |

- **Role expression (EoP).** Entries are lower-cased and whitelisted to `[a-z0-9._%+@-]` with exactly one inner `@`;
  anything else is dropped with a warning (`grafana-oauth.sh:16-23`). No quote, backtick, bracket, `$` or `(` can reach
  the JMESPath literal, so an entry cannot change the expression, and Grafana's `${…}` / go-ini `%(…)s` expansion has
  nothing to expand. The result is `'Viewer'` or a non-string; `role_attribute_strict` refuses the latter. No
  `allow_assign_grafana_admin`, no `org_mapping`, insecure email lookup off (tested). Claims: `email_verified ==
  \`true\`` rejects a missing, false or string value (tested); a `tsolve-ops` user who edits their email loses
  `email_verified`; the Google broker's `trustEmail` is realm configuration outside this diff.
- **Secret holders (Information disclosure).** `GRAFANA_OIDC_CLIENT_SECRET` is given to `keycloak` (staging and local)
  and to `grafana` only; `backend`, `worker` and `ops` blank it through the `x-no-unrelated-secrets-ops` anchor that the
  other two anchors merge. The test counts the holders of the rendered staging compose with the `ops` profile
  (`keycloak` only) and checks Grafana's value in the overlay. As before, `docker-socket-proxy` inspect exposes every
  container's environment to Alloy (documented in `infra/README.md` section 13).
- **`GF_SECURITY_COOKIE_SECURE: "true"`** (`compose.monitoring.yml:147`, not in the plan): correct, Grafana is reached
  only over HTTPS through Caddy and the session cookie now carries the Operator sign-in. The live suite uses basic
  auth to the API, which no cookie setting affects.
- **Open session after removal (Spoofing, Low).** See Issue 2.
- **Secrets grep:** only test fixtures (`kcgraf`, `x`); env examples empty; `.env*` ignored; no tracked `.env`.
- **Dependencies:** no new runtime image or package; the SSO test installs `jmespath==1.0.1` from PyPI at run time.

## Traceability

```
  ✓ AC-016.9   infra/tests/grafana-dashboard.test.sh
  ✓ AC-016.10  infra/tests/grafana-sso.test.sh
  ✓ AC-016.11  infra/tests/grafana-sso.test.sh
  ! ids in tests but not in the spec: AC-003.8, AC-005.11
trace platform (STORY-016): 15/15 acceptance criteria have a test
```

## Issues

CRITICAL (blocks pass):

1. **[Medium] `infra/tests/monitoring.test.sh:27`** — the live monitoring suite no longer starts. Its own exports
   (lines 16–30) lack `GRAFANA_OIDC_CLIENT_SECRET`, which `compose.monitoring.yml:156` now requires with `:?`; rendering
   its compose files with its environment fails with "required variable GRAFANA_OIDC_CLIENT_SECRET is missing a value",
   so `stop_all` fails all 13 cases (AC-014.7, AC-016.8, AC-016.12 to AC-016.15).
   Fix: add `export GRAFANA_OIDC_CLIENT_SECRET=monitoring-test-only` next to the other exports. Re-render (`docker
   compose … config -q`) to confirm; a full live run is not needed for the fix.

Informational (does not block):

2. **[Low] `infra/compose.monitoring.yml:150-164`, `docs/runbooks/grafana-operators.md:25`** — an Operator removed from
   `PLATFORM_OPERATOR_EMAILS` keeps an open Grafana session up to 30 days (7 days idle, Grafana defaults); only the
   runbook's manual user deletion ends it. The runbook states it correctly.
   Fix (decision for Hiếu): keep the runbook step, or add `GF_AUTH_LOGIN_MAXIMUM_LIFETIME_DURATION` (for example `1d`)
   so a removed Operator is out within a day without the manual step.
3. **[Low] `README.md:106-110`, `infra/keycloak/staging/README.md:18-20`** — `docker compose up` (local) and the staging
   Keycloak now require `GRAFANA_OIDC_CLIENT_SECRET`, but neither variable list names it. The `:?` message and
   `.env.example` do name it, so a developer is told what is missing.
   Fix: one clause in the root README's `.env` list ("`GRAFANA_OIDC_CLIENT_SECRET` (client `grafana` of `tsolve-ops`;
   any value locally)") and one row in the staging Keycloak table. Recommended, since every developer's local stack
   stops after the merge until they add it.
4. **[Info] `harnessclaude/artifacts/03-modules/platform/spec.md:641`** — the Interface Contracts table names
   `tsolve_jira_sync_last_run_timestamp_seconds` and `tsolve_jira_sync_last_run_failed`; the code, the identity spec
   (line 680) and this dashboard use `…_last_success_…` and `…_last_failure_timestamp_seconds`. The dashboard follows the
   code; AC-016.9 does not name metrics. Fix: correct the table in Change Mode (not this PR's code).
5. **[Info] `docs/bug-log.md`** — `data-plane.test.sh` T11 fails on `main` (#572, `PG_MONITOR_PASSWORD:
   ${PG_MONITOR_PASSWORD:-}`) with no bug row (project rule: log every bug). Also the branch base `b01bbcce` is behind
   `main` (`e928a616` edits `docs/bug-log.md`); update from `main` before the PR.
6. **[Info]** Grafana sign-out does not end the Keycloak session (no `GF_AUTH_SIGNOUT_REDIRECT_URL`), so the next
   sign-in is silent while that session lives. Acceptable for Viewer-only access; note for the follow-up.

## Assumptions made

- AC-016.10's basic-auth removal is out of this task by D5/H2; the feature is judged on the task's "Covers" line.
- AC-016.11's unreachable-realm case is accepted on configuration plus the manual M3 step, as the plan says.
- `monitoring.test.sh` is "local only, by hand", not in CI; it still counts as a failing related test (evaluate rule).
- The developer's verify result applies: `git status` lists the same uncommitted files the hand-off names.

## Test Report

`task-33-grafana-tenant-dashboard-test-report.md`: grafana-dashboard 5/5, grafana-sso 7/7 (run fresh here, exit 0);
trace STORY-016 15/15; the live monitoring compose render fails without the new name (Issue 1). Developer's verify:
monitoring-config all passed; data-plane T11 fails on `main` too. Proposed feature status: `fixing` (attempt 1).
