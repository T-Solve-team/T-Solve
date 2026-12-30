---
module: platform
feature: grafana-server-admin
task: 40
verdict: pass
attempt: 1
date: 2026-12-30
reviewer: tsolve-code-reviewer (Opus, high)
iteration: 2
---

# Review: platform — Task 40: Grafana server administrator (KAN-721)

## Summary

Reviewed the uncommitted diff on `600efba53`. The role rules are right: only a verified email of `GRAFANA_ADMIN_EMAILS`
becomes server administrator, other Operators stay Viewer, everyone else is refused. This was checked with real sign-ins
to a throwaway Grafana 12.1.0 started from `infra/compose.monitoring.yml` (mock identity provider), not only on the
expression. No Critical or High finding. Four Medium findings are worth fixing before the merge.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-016.10, AC-016.11 and AC-016.18 hold in real sign-ins (table below) |
| Completeness | pass | All Task 40 files done. EXTRA: the sign-in settings lock and the mounted `grafana.ini`; user decision Q1 = A covers it, `design.md` does not (finding 3) |
| Correctness | pass | Developer's verify: `grafana-sso: all checks passed`; not re-run (card). CI has not run |
| Integration | pass | Fits the monitoring step of `deploy.sh` (read, not run); the server's Compose version is not verified (finding 4) |

### Spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-016.10 | PASS | Operator: role Viewer, `/api/admin/stats` 403. `grafana-sso.test.sh:175`, `:301`, `:313` |
| 2 | AC-016.11 | PASS | Stranger, and an admin-list email with `email_verified: false`: 401. `grafana-sso.test.sh:334`, `:354`. Realm unreachable: unchanged by this diff, not tried |
| 3 | AC-016.18 | PASS | `isGrafanaAdmin: true`, organisation role Admin, `/api/admin/stats` 200. `grafana-sso.test.sh:261`, `:272`, `:289` |

### Who becomes administrator

| Case | Result (real sign-in unless noted) |
|------|--------|
| List entry ` Admin@Tsolve.io.vn ` (capitals, spaces), claim in lower case | Server administrator |
| Claim with capitals | Refused: fails closed. The script relies on Keycloak giving lower case |
| In both lists | Server administrator |
| Admin list empty | Nobody; an earlier administrator who is an Operator goes back to Viewer (flag cleared), else refused |
| Both lists empty | Everyone refused; Grafana starts |
| Unverified | Refused |
| Partial match | No role (developer's test, expression only) |

### The mounted grafana.ini

- It replaces the image's file. That file has seven active lines; six equal `defaults.ini`. The only effective change is
  `[recording_rules] timeout` 30s to 10s, for Grafana-managed recording rules, which this repository does not use.
- It is needed: with the provider list alone, `PUT /api/v1/sso-settings/ldap` answered 204. With the file, an OAuth server
  administrator gets 404 for `ldap`, `generic_oauth`, `google` and `saml`, and the settings list is `[]`.
- CD: the content is inline, so the server needs no new file. `deploy.sh` sees the changed compose file and recreates the
  monitoring services with `--force-recreate`. Works on Compose v5.1.0 (local).

## Traceability

`trace platform (STORY-016): 17/18 acceptance criteria have a test`. AC-016.10, AC-016.11 and AC-016.18 are covered. The
missing one, AC-016.16, is not in Task 40. Full output in the test report.

## Issues

None blocks. Critical 0, High 0, Medium 4, Low 3.

1. **[Medium] `infra/compose.monitoring.yml:147`: a server administrator can publish a dashboard to people who are not
   signed in.** Tried: the OAuth administrator made a public dashboard and a snapshot, and both were read without a session
   (200). Viewers could not create a snapshot (403). Publishing to `snapshots.raintank.io` is on too. This role is new
   to OAuth users, and `grafana.<domain>` is on the internet, so one click goes around the sign-in of AC-016.10/.11.
   Fix: `GF_PUBLIC_DASHBOARDS_ENABLED: "false"` and `GF_SNAPSHOTS_ENABLED: "false"`, with a check in the sso test.
2. **[Medium] `infra/tests/grafana-sso.test.sh:472`: no test covers the LDAP half of the lock.** The test reads the
   provider list only; removing the `configs` blocks keeps it green and reopens LDAP settings (decision Q1 = A).
   Fix: assert that the rendered compose mounts a config at `/etc/grafana/grafana.ini` with `ssoSettingsLDAP = false`.
3. **[Medium] `harnessclaude/artifacts/04-plans/platform/design.md:1173`: the lock is not in the design.** Neither the
   provider list, the mounted `grafana.ini` nor decision Q1 = A is written down; the spec does not mention the lock either.
   Fix: add to the Task 40 bullet: the decision, both settings, that the file replaces the image's `grafana.ini`, and the
   Compose minimum.
4. **[Medium] `infra/compose.monitoring.yml:211`: inline `configs` content needs Compose 2.23.1 or newer, and the VPS
   version is not recorded.** On an older version I expect (not tried) the whole file to be refused: CD would stay red at
   step `monitoring` with the application deployed and the old monitoring running, `deploy.sh` hides the Compose error
   (`2>/dev/null`), and the runbook's `mon` commands, break-glass included, would fail.
   Fix: run `docker compose version` on the VPS before the merge; name the minimum in `infra/README.md`.
5. **[Low] `infra/README.md:696`, `:717`, `:791`: still say that only `PLATFORM_OPERATOR_EMAILS` gets in, as Viewer.**
   Fix: name `GRAFANA_ADMIN_EMAILS` there.
6. **[Low] `docs/runbooks/grafana-operators.md:45`: undoing the feature does not clear the flag.** With
   `ALLOW_ASSIGN_GRAFANA_ADMIN` back to `false`, a former administrator who is still an Operator kept server
   administration after a new sign-in (tried). Fix: one sentence: empty the list and let them sign in before a rollback,
   or delete the user.
7. **[Low] `harnessclaude/progress.json`: `grafana-server-admin` is not registered**, so its status cannot be set.
   Fix: register it through `sdd.ts`, then set the status.

### Security review

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 2 (1: disclosure; 2: privilege) | 1 (6) |

- No secret in the added lines; tracked env files are `.example` only; no dependency changed, so no audit was run.
- Comes with the role: the administrator can add data sources and contact points that reach services on the `tsolve`
  network, and can manage the break-glass account. Inviting outside users is refused while the login form is off (400).

## Assumptions made

- The lock counts as justified extra behaviour: the user chose it (Q1 = A) and it protects AC-016.10.
- Public dashboards do not fail AC-016.11, which speaks of a refused sign-in. Whether to turn them off is the user's call.

## Test Report

`task-40-grafana-server-admin-test-report.md`. Proposed status: `passing`, once CI is green.
