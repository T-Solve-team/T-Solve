---
module: platform
feature: ops-script
task: 9b
verdict: pass
attempt: 2
date: 2026-12-16
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: platform — Task 9b: ops script, compose `ops` services, runbook (KAN-257)

# Attempt 2 — the B1 and S1 fixes (2026-12-16)

## Summary
Scope: `2bfd8c27` (BUG-488, B1) and `e1dca077` (BUG-489, S1), at head `e1dca077`; the PR head on GitHub is the
same commit, and the working tree has no code change. The rest of 9b was reviewed in attempt 1 and is out of scope.
Both fixes do what the user's decisions of 16/12 asked. B1 follows decision A. A new optional
`tsolve.keycloak-provisioning.admin-base-url` (`KEYCLOAK_ADMIN_BASE_URL`) is used for the token and the Admin API.
When it is unset, the old `TSOLVE_LOGIN_ORIGIN` behaviour stays. Only staging `ops` sets it, to
`http://keycloak:8080`. There is no Caddy route. S1: the orphan list now matches only `TENANT_DB_NAME_PREFIX`, through
`starts_with`, which avoids LIKE wildcards. The drop refuses a name without that prefix or a name the Registry holds.
Names go through psql variables (`:'n'`, `:"n"`), so no quoting or injection hole is left. No blocker. Two
should-fix items are below. Neither is a CRITICAL finding.

The developer's choice beyond the card is acceptable. Plain http is allowed for the admin URL only on localhost or a
one-label host. It is stricter than "any http". It refuses the realistic misconfiguration (an http public name such
as `http://login.example`) and keeps the public origin https-only. One residual risk remains: a one-label name that
Docker cannot resolve would fall through to the host's DNS search domains. With the value fixed in compose, that
risk is Low. A stricter rule, allowing only the host `keycloak`, is possible but not needed.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | B1: token and Admin API go to `adminApiBaseUrl()` (`KeycloakAdminClient.java:234,238,286`). Staging `ops` sets `http://keycloak:8080` (`compose.staging.yml:384`), on network `tsolve` with `keycloak`. S1: README section 15 list and drop are limited to this environment |
| Completeness | pass | Both decisions done as written. N1 – N5 left as decided. No spec text pins the Admin API URL (identity AC-001.60/.61, platform AC-013.22), so this is no spec change |
| Correctness | pass | `KeycloakAdminClientTest` 7/7 (2 new). Static test 19/19. Developer verify on the committed files: 5092/0, 4 ITs 45/0. CI has not run on these commits (see below) |
| Integration | pass (to confirm on staging) | Keycloak `KC_HOSTNAME` is a full URL, so the token issuer stays public whichever host serves it. The developer's probe showed Admin GET 200 and POST 201. A real staging `create` is still unproven (BUG-488 Notes say so) |

### Stage 1 — spec compliance (the fixed criteria)

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-013.22 step 5 reaches Keycloak on staging (B1) | PASS | `KeycloakProvisioningProperties.java:85-87`, `KeycloakAdminClient.java:238`; `callsTheAdminBaseUrl_BUG_488`: the public origin `http://localhost:1` has no listener, so with the old code the call is refused and the test fails |
| 2 | AC-001.61 secret only in `ops`, origin still https | PASS | `plainHttpOnlyInsideTheStack_BUG_488`: `http://keycloak:8080` accepted, `http://login.example.test` refused, an http public origin still refused; the variable is set only on `ops` |
| 3 | AC-013.6 runbook cleanup touches only this environment (S1) | PASS (manual) | `infra/README.md:719-744`; run by the developer against a throwaway Postgres. No automated test (S2) |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace platform STORY-013`: 26/31. AC-013.22 ✓ (static test,
`WorkspaceProvisioningIT`; the new tests carry AC-013.22 too, under identity's paths). ✗ AC-013.27 – .31: not 9b, and
not changed by these commits. The `!` lines for AC-003.8 and AC-005.11 are other modules' tags.

## Issues (attempt 2)

### Blocker
None.

### Should-fix
1. **S2** `docs/bug-log.md:511` (BUG-489). The fix has no test named with the bug id. Bug-log step 4 and
   `backend/AGENTS.md` §10 ask for one. The row says so openly ("run by hand"). Fix: add a `BUG-489` row to
   `infra/tests/ops-script-static.test.sh`. It should check that section 15 uses `starts_with(datname, :'p')` and
   `TENANT_DB_NAME_PREFIX`, has both `refused:` guards, and has no `LIKE 'tsolve\_%\_ws\_%'`.
2. **S3** PR #578 is `CONFLICTING` with `main` (`harnessclaude/artifacts/_registry/artifact-index.md`, after #577
   merged). So `pull_request` CI never ran on `2bfd8c27` / `e1dca077`. The last CI run is on `f2059f5b` (success).
   The card's "CI is running on #578" is not the case. Fix: merge `main` (resolve the index conflict), push, then
   read `gh pr checks 578`. `main` adds no change to the Keycloak, compose, README or bug-log files, so no semantic
   clash is expected.

### Nits
3. **N6** `docs/bug-log.md:510-511`. The "Fixed in" column holds the branch name. Step 5 of the file asks the fix PR
   to fill it in. 134 of the fixed rows hold `#N` or `PR #N`, against about 40 with a branch name. `CLAUDE.local.md`
   §6 asks for the PR number. #578 already exists, so write `#578` in both rows.
4. **N7** `infra/README.md:719,734`. `sed` keeps quotes and a trailing CR. A quoted `TENANT_DB_NAME_PREFIX="…"` gives
   an empty list (read as "no orphans") and a refused drop. That fails safe, but silently for the list. Optional:
   strip `"`, `'` and `\r`, or say in the text that the value is unquoted, as in `staging.env.example`.
5. **N8** Keycloak probe. The developer's notes do not say whether the probe set `KC_HOSTNAME_ADMIN` and
   `KC_PROXY_HEADERS` as staging does (`compose.staging.yml:249-253`). Keycloak documents that `hostname-admin` does
   not restrict the Admin REST API, so no failure is expected. The first staging `create` is the proof, and
   BUG-488's Notes already say "to confirm on staging".

### Assumptions made
- The review covers the two commits only. N1 – N5 of attempt 1 stay open by the user's decision and are not
  re-raised.
- The one-label http rule is judged acceptable, as above. Allowing only `keycloak` would be stricter, and the user
  may prefer it.
- S2 is should-fix and not a blocker. The README commands are runbook text. The developer ran them by hand against
  Postgres, and the row records that.

## Security Review — platform (Task 9b, attempt 2) — 2026-12-16

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 1 (N7) |
| STRIDE | 0 | 0 | 0 | 1 (one-label http) |

- Secrets: the diff adds no secret value. Only `.env.example` files are tracked. The new error message names the
  variable and not its value. `toString` adds `adminBaseUrl`, a non-secret URL. No new log line.
- Information disclosure: the `tsolve-provisioner` client secret now crosses `http://keycloak:8080` in plain text, on
  the internal `tsolve` bridge network. Every container on that network could already reach Keycloak on 8080, so
  the change adds no exposure. The public origin stays https-only. Low.
- Elevation / spoofing: no Caddy route was added, so `/admin` on `login.` still answers 404 to the internet. The
  admin URL is set only on `ops`, and `backend` / `worker` never load the provisioner properties (`@Profile("ops")`).
- Tampering: the drop now refuses other environments' prefixes and Registry-held names. The psql variables quote
  the literal and the identifier. The Registry check uses `ON_ERROR_STOP=1` under `set -eu`, so a failed check
  aborts before the drop.

## Test Report (attempt 2)
`task-9-ops-script-infra-test-report.md`, section "Attempt 2". `KeycloakAdminClientTest` 7/7, BUILD SUCCESS. The static
test passed 19/19. Trace: 26/31, with AC-013.22 covered. CI: none on the fixed head, because the PR conflicts (S3).

**Proposed status** (no `sdd.ts` change made): `ops-script` → `passing` once CI on #578 is green after the merge of
`main` (S3). S2 and N6 can go in the same push.

---

# Attempt 1 (2026-12-16)

## Summary
Scope: `88fc64a9` (static test), `eb20533e` (`infra/ops/workspace.sh`, `docker-compose.yml`, `infra/compose.staging.yml`,
`infra/README.md`), `c067a72f` (plan), at head `f2059f5b`. The script is minimal and correct: no logic, no secret
printed, arguments and exit codes pass through, `run --rm -T --no-deps`, mode 100755. The local `ops` service matches
decision Q1, and the static test checks it (local values blank, staging values set). Blanking still holds for
`backend` and `worker` after the anchor split.

One blocker (B1): on staging, `create` cannot reach the Keycloak Admin API. The `ops` provisioner calls
`TSOLVE_LOGIN_ORIGIN` + `/admin/realms/tsolve/...`. The network alias sends that host to Caddy, and Caddy answers
`/admin` on `login.` with 404. So step 5 fails, and every staging `create` undoes itself. Runbook section 15 tells
operators to run it there. The fix is outside 9b's file list (Caddyfile or identity's Keycloak client), so the user
has to choose where it goes. The runbook's orphan listing also needs narrowing before the shared edge Postgres
(Task 13) exists (S1).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | Script and local service meet AC-013.1 – .4, .12, .13 (script part). Staging `create` cannot do step 5 (AC-013.1, AC-013.22): B1 |
| Completeness | pass | All 9b plan items present: script, both `ops` services, README section 15 (usage, orphan list and drop, host worker), static test. AC-013.7 / .11 stack checks are Task 11 by plan |
| Correctness | pass | Static test 19/19, shellcheck clean; CI infra, gitleaks, frontend pass, backend pending. Walkthrough not run (card) |
| Integration | fail | Staging `ops` ↔ Caddy `login.` allow-list ↔ `KeycloakAdminClient` do not fit (B1). `KeycloakProvisioningProperties` accepts only an https or loopback base URL, so `http://keycloak:8080` cannot be set in compose as a workaround |

### Stage 1 — spec compliance (9b's part of each criterion)

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-013.1 script runs create through the `ops` profile, prints the address | PASS local / FAIL staging (B1) | `infra/ops/workspace.sh:27`; `docker-compose.yml:83-111`; `compose.staging.yml:375-396`; static test "create prints the address" (stub) |
| 2 | AC-013.2 – .4 refusals named, nothing created | PASS (pass-through) | static test rows AC-013.2 – .4; rules in 9a Java tests |
| 3 | AC-013.7 suspend | PASS (pass-through); stack check Task 11 | `OpsRunnerIT`, `WorkspaceSuspendIT` |
| 4 | AC-013.11 resolved on next request | Not 9b (Task 11) | `TenantResolverFilterTest`, `WorkspaceProvisioningIT` |
| 5 | AC-013.12 VPS / dev machine, owner credentials from `.env`, no password printed | PASS | `workspace.sh:17-25` (file and `DB_MIGRATION_PASSWORD` checks print only the path); static test "stops when … missing", "edge 62 prints no password or email" |
| 6 | AC-013.13 no logic in the script | PASS | `workspace.sh` has no `psql`/`curl`/argument checks; static test greps and argv check (quotes, `$HOME`, `*`, Vietnamese text unchanged) |
| 7 | AC-013.22 sign-in set up at step 5 | Local: skipped by decision Q1. Staging: FAIL (B1) | `compose.staging.yml:382` keeps the three values; `Caddyfile:96-116` blocks `/admin` |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace platform STORY-013`: 26/31. Every 9b criterion (AC-013.1 – .4, .7, .11 – .13,
.22) has a test. ✗ AC-013.29 – .31 belong to Tasks 28 and 29. Full list in `task-9-ops-script-infra-test-report.md`.

## Issues

### Blocker
1. **B1** `infra/compose.staging.yml:375-396` with `infra/caddy/Caddyfile:96-116` and
   `backend/src/main/java/vn/tsolve/identity/keycloak/KeycloakAdminClient.java:233-235`. Staging `ops` provisioning
   uses `base-url: ${TSOLVE_LOGIN_ORIGIN}` (`application.yml:203`) = `https://login.<domain>`. On the `tsolve`
   network, that host is Caddy's alias (`compose.staging.yml:68-69`). Caddy's `login.` site proxies only `/realms/*`,
   `/resources/*` and `/robots.txt`, and answers 404 to everything else, `/admin` included. The token call
   (`/realms/tsolve/protocol/openid-connect/token`) gets through. `/admin/realms/tsolve/organizations` does not. So
   step 5 always fails and the undo runs. A staging `create`, as runbook section 15 describes it, never makes a
   Workspace. The static test cannot catch this, and the walkthrough runs only locally, where Keycloak is off
   (Q1). No KAN-247 branch touches either file.
   Fix (needs a user decision; outside 9b's files):
   - (a) Recommended: give the provisioner its own internal admin base URL, e.g. `KEYCLOAK_ADMIN_BASE_URL=http://keycloak:8080`. Set it only on staging `ops`, and allow plain http for that one property. Keycloak issues the token with the fixed `KC_HOSTNAME` issuer, whichever host serves the call.
   - (b) A Caddy matcher on `login.` that proxies `/admin/realms/tsolve/*` only for `remote_ip private_ranges`. This is weaker: every container on the network then reaches the Admin API.
   Until then, section 15 should say that staging `create` does not work yet.

### Should-fix
2. **S1** `infra/README.md:721`. `LIKE 'tsolve\_%\_ws\_%'` matches every environment's prefix (`tsolve_staging_ws_`,
   `tsolve_local_ws_`, a future `tsolve_prod_ws_`). Design § Infrastructure moves PostgreSQL to `compose.edge.yml`,
   shared by both environments (Task 13). After that move, staging's list would show production's live Workspace
   databases as orphans, and the drop command at line 729 would drop one. That is a live database lost. Today the
   instance is per environment, so the list is correct now. Fix: match the environment's `TENANT_DB_NAME_PREFIX`
   (`tsolve\_staging\_ws\_%`; locally `tsolve\_local\_ws\_%`). Make the drop step refuse a name that
   `tenant_workspace` holds, e.g. one `sh -s` block that checks the Registry first.

### Nits
3. **N1** `infra/README.md:729`. The drop has no `-v ON_ERROR_STOP=1`: if `DROP DATABASE` fails, `DROP ROLE` still runs. Add the flag.
4. **N2** `infra/README.md:720-722`. `… | grep -Fxv … || true` (no `pipefail` in `sh`) hides a failure of the second `psql`, and empty output reads as "no orphans". Fail on an empty or failed `pg_database` query.
5. **N3** `infra/compose.staging.yml:378`. `mem_limit: 1g` is fixed. The other services use `${*_MEM_LIMIT:-…}`, so a bigger server changes only `.env` (design § Infrastructure). Use `${OPS_MEM_LIMIT:-1g}`.
6. **N4** `docker-compose.yml:83-111`. The local `ops` service blanks no unrelated secret: it gets `POSTGRES_PASSWORD`, `KEYCLOAK_DB_PASSWORD` and the rest from `.env`. This is local only, but the staging service shows the pattern. Optional.
7. **N5** `infra/staging.env.example:14` (a 9a file). "exactly ONE company on this stack" contradicts README section 15 (add the new host to `TSOLVE_SITE_HOSTS`). The Caddyfile accepts several hosts. Reword.

### Assumptions made
- B1 is reviewed as a 9b blocker. 9b ships the staging `ops` service and the runbook that says to run `create` there. The defect is in the integration, not in 9b's own lines.
- Local `ops` startup with the host-style values `.env` still carries (`FILE_STORAGE_ENDPOINT=http://localhost:3900`, Ollama, Docling) is unverified, because the walkthrough was not run. If a bean contacts them at startup, the local walkthrough will show it.

## Security Review — platform (Task 9b) — 2026-12-16

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 1 (S1) | 2 (N1, N2) |
| STRIDE | 0 | 0 | 0 | 1 (N4) |

- Secrets: none in the diff (pattern grep; gitleaks pass on #578). Only `.env.example` files are tracked. The script prints only the env-file path, never a value. No `set -x`. No secret is on the command line: `ps` shows the compose file, the env-file path and the operator's arguments. That includes `--admin-email`, by design of AC-013.1. Secrets reach the container through `env_file` and are visible to `docker inspect` only while the `--rm` container runs. That is the same exposure as `backend` and `worker`.
- Least privilege: staging `ops` blanks the superuser, Keycloak DB, Grafana, Garage and monitoring secrets, and keeps the three it needs. `backend` and `worker` still blank all of them (checked on a throwaway env).
- Dependencies: no new dependency (shell and compose only).
- Tampering / elevation: the README drop command can remove a live database if an operator picks a wrong name (S1, N1). No other mutation path.

## Test Report
`task-9-ops-script-infra-test-report.md`. The static test passed 19/19 (shellcheck clean). Trace: every 9b criterion is
covered. CI #578: infra, frontend and gitleaks pass, backend pending. The walkthrough and the README commands were
not run.

**Proposed status** (no `sdd.ts` change made): `ops-script` stays as it is until the user decides B1. Then
`fixing` → re-review (attempt 2).
