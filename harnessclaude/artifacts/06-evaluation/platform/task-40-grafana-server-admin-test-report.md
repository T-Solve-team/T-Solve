# Test Report: platform — Task 40: grafana-server-admin (attempt 1)

**Date:** 2026-12-30
**Commands:** `bun harnessclaude/hooks/sdd.ts trace platform STORY-016` · throwaway Grafana (below)
State: uncommitted worktree on `600efba53`.

## Results

| Check | Result |
|-------|--------|
| Developer's verify (from the card) | `grafana-sso: all checks passed` (209 s) |
| `infra/tests/grafana-sso.test.sh` | not re-run by the reviewer (card: only if a finding needs it) |
| Other infra tests | not run; `compose.monitoring.yml` changed, so read their CI result |
| CI (`gh pr checks`) | no PR yet |

The files were last changed before the developer's hand-off was written (compose file 01:43:43, hand-off 01:47:59).

## Reviewer's check on a running Grafana

`grafana/grafana:12.1.0` from `infra/compose.monitoring.yml` on Compose v5.1.0, with a mock identity provider in place of
Keycloak and plain HTTP; basic authentication was also on, but these sign-ins used OAuth. Everything was removed afterwards.

| Check | Result |
|-------|--------|
| Admin-list email, verified | server administrator, organisation Admin, `/api/admin/stats` 200 |
| Same email, not verified | 401 |
| Email in both lists | server administrator |
| Operator only | Viewer, `/api/admin/stats` 403 |
| In neither list | 401 |
| Claim with capitals | 401 |
| Admin list emptied, new sign-in | Operator: Viewer, flag cleared; other: 401 |
| Both lists empty | everyone 401; Grafana healthy |
| `ALLOW_ASSIGN_GRAFANA_ADMIN=false` after being administrator, still an Operator | Viewer, but still server administrator |
| Administrator: PUT sso-settings `ldap`, `generic_oauth`, `google`, `saml` | 404 each; list `[]` |
| Provider list without the `grafana.ini` (separate container, admin account): PUT `ldap` | 204 |
| Administrator: public dashboard, read without a session | 200 |
| Administrator: snapshot, read without a session | 200 |
| Administrator: invite an outside user | 400 |

Not checked: the real Keycloak and Google sign-in, `deploy.sh`, the VPS Compose version, a Compose older than v5.1.0.

## Coverage

No coverage command for infra; the spec sets no threshold.

## Acceptance Criteria → Tests

```
✓ AC-016.10  infra/tests/caddy-hosts.test.sh, infra/tests/grafana-sso.test.sh, infra/tests/monitoring-config.test.sh
✓ AC-016.11  infra/tests/grafana-sso.test.sh
✓ AC-016.18  infra/tests/grafana-sso.test.sh
✗ AC-016.16  no test under this module's paths (not in Task 40)
! ids in tests but not in the spec: AC-001.61, AC-003.8, AC-005.11
trace platform (STORY-016): 17/18 acceptance criteria have a test
```

## Failures

None in the checks above.

## Notes

- The LDAP half of the sign-in settings lock has no automated test (review, finding 2).
