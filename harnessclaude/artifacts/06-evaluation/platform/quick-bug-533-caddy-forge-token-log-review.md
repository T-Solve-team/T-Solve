---
module: platform
feature: quick-bug-533-caddy-forge-token-log
task: 0
verdict: pass
attempt: 2
date: 2026-12-21
reviewer: tsolve-code-reviewer (Opus, high)
---

# Review: platform — KAN-573 PR: keep tokens out of the Caddy logs (BUG-533..536)

Scope: `git diff origin/main...HEAD` on `fix/KAN-573-infra-caddy-jwt-redaction` (worktree `T-Solve-wt-KAN-573`,
HEAD `0d4dbd2b9`, 4 commits, 3 files, +220 −2): `infra/caddy/Caddyfile`, `infra/tests/caddy-hosts.test.sh`,
`docs/bug-log.md`. Attempt 1 (BUG-533 only) passed; this attempt covers the whole PR, mainly `1533ef519` (tests) and
`0d4dbd2b9` (fix). Judged against platform NFR 7 (spec line 107) and the card's decisions: no log line holds a token;
only the log is filtered (requests, redirects and the backend unchanged); lines already on staging are out of scope.

## Summary

One header delete plus one regexp `R` (the same text in all 5 places) is in both Caddy loggers: the `(common)` access
log (`Caddyfile:51-58`, imported by every site) and the global `log default` that writes the 502 error lines
(`Caddyfile:28-36`). `R` redacts the path segment after `/answer/`, `/issue-answers/`, `/signups/links/` and the value
of `code`, `state`, `session_state`, `session_code`, `key`, `id_token_hint`, `token` after `?`, `&` or `#`, in
`request.uri`, `Referer` and (access log only; error lines have no response) `Location`. `X-Signup-Token` is deleted.
`format filter` changes only the encoder, so the upstream request and the client's response are untouched; edges
154/156/158/160 (upstream got the value) and 157/161 (client Location unchanged) prove it. Every one of the 5 places is
pinned by at least one test, so a drift in one copy of `R` would turn a check red. My run on the committed tree: 20/20.
Red check: the same test script against the `be15721f7` Caddyfile (Forge fix only) fails exactly edges 156-164 (9
checks) and passes the rest. Verdict **pass**. No blocking finding.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Each leak the attempt-1 review and the QA sweep listed is filtered in both loggers; see Stage 1 |
| Completeness | pass | BUG-533..536 each have a bug-log row and 3 named checks. EXTRA beyond attempt 1's list (from the QA sweep): `Referer`, `id_token_hint`, `session_code`, `token=`; all tested |
| Correctness | pass | caddy-hosts exit 0, 20/20 (my run, 19:47); `caddy adapt --validate` passes (AC-009.1 check). New checks red on the pre-fix Caddyfile |
| Integration | pass | Backend contracts unchanged: `SignupController.java:58` (header), `:87` (`/links/{token}`), `IssueAnswerController.java:33,42`, `JiraAppTokenController.java:36` all still receive their values (edges 154, 156, 158, 160). alloy.river reads Caddy stdout only through regex stages, no field extraction, so the filtered JSON changes nothing there |

### Stage 1 — compliance with the decisions

| # | Decision / leak | Status | Evidence |
|---|-----------------|--------|----------|
| 1 | BUG-533 Forge system token, access + error log | PASS | `Caddyfile:31,53`; edges 153, 155 |
| 2 | BUG-534 `X-Signup-Token` header, any case | PASS | `Caddyfile:32,54`; edges 156 (access), 162 (error) |
| 3 | BUG-534 `Location: /signup/company#token=` | PASS | `Caddyfile:57`; edge 157 (client still gets it) |
| 4 | BUG-535 path tokens in `uri` | PASS | `Caddyfile:33,55`; edges 158 (`/Answer/` case, `/reason` kept), 163 |
| 5 | BUG-535 answer URL in `Referer` | PASS | `Caddyfile:34,56`; edges 159, 163 |
| 6 | BUG-536 OIDC / Keycloak query values in `uri` | PASS | edges 160 (`codex=`, `xstate=`, `iss`, `client_id` kept), 164 |
| 7 | BUG-536 the same in a redirect `Location` | PASS | edge 161 (www 308; Keycloak's own redirect uses the same `R`, no Keycloak in the test) |
| 8 | Only the log is filtered | PASS | no `header_up` / `redir` / matcher change in the diff; guards in 154, 156-158, 160, 161 |
| 9 | No real token in the repo or the output | PASS | values built at run time (`fake`, `fake_jwt`); failure text prints counts or made-up values only |
| 10 | Old staging lines | out of scope | bug-log rows say so |

### The developer's question: can `access_token=`, a percent-encoded key or an encoded path happen here?

No, not from this app's own traffic:
- `access_token=` in a URL needs the implicit flow. It is off for every client in both realms
  (`infra/keycloak/realm-tsolve.json:121,162`, `realm-tsolve-ops.json:75,95`, staging copies too) and pinned by
  `RealmImportIT.java:346`, `OpsRealmImportIT.java:386,575`, `StagingRealmFilesTest.java:36`. Sign-in is the code flow
  with a backend session cookie; the SSE stream uses the cookie (`useReviewQueueEvents.ts:19`); the Forge app sends
  headers; Grafana uses the code flow with PKCE. No backend `@RequestParam` or frontend URL carries a token-named query.
- Percent-encoded keys or paths: browsers, Keycloak and Spring do not encode ASCII letters, `/` or `=`. The one way a
  secret path could end up encoded is a `returnTo=%2Fanswer%2F<token>`, and that cannot happen: the answer page is
  `PUBLIC` (`features/issue-answer/routes.ts:8`) and only non-PUBLIC routes sit under `RequireAuth`
  (`router/routes.tsx:70-72`, `guards.tsx:19`). An encoded `%2F` inside a token segment is already redacted, because
  `[^/?#]+` takes it. A client that hand-encodes its own token only logs its own token. Residual risk: Low, accepted.

### Security review (STRIDE, this change)

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | n/a (stock `caddy:2.11.7-alpine`, standard `filter` module) | | | |
| Code/config | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 2 (Issues 1, 2; informational) |

- Information disclosure: headers are deleted, not masked; `R` keeps only the key or prefix. Header names are canonical
  in Go, so no case trick passes (156). `Cookie`, `Set-Cookie`, `Authorization`, `Proxy-Authorization` stay `REDACTED`
  by Caddy's default (no `log_credentials`).
- DoS: `R` is RE2 (Go regexp), linear time; no catastrophic backtracking on long URIs.
- Tampering / Spoofing / EoP: no routing, matcher or header_up change.

## Traceability

Not applicable: NFR 7 has no AC id and the quick change adds no criterion. Checks are named with their bug id
(BUG-533..536) and edges 153-164 (free on all remote branches per the QA hand-off).

## Issues

No CRITICAL or blocking findings. All below are informational, ranked.

1. **[Low, non-blocking] Keycloak 26.4 `client_data=` is not redacted.** Keycloak 26 adds `client_data` (base64url JSON
   holding `redirect_uri`, response type and the OIDC `state`) to login-actions URLs, so the `state` that `R` redacts
   elsewhere is still readable there (not checked in a run: no Keycloak in the test). `state` alone is not a
   credential (PKCE and the browser's auth-session cookie are needed).
   Fix (optional): add `client_data` to the key list in all 5 places, or record it as accepted.
2. **[Low, non-blocking] `Set-Cookie` redaction has no guard.** Keycloak's `KEYCLOAK_IDENTITY` cookie is a JWT and the
   backend sets `SESSION`; both rely on Caddy's default `resp_headers.Set-Cookie: REDACTED`. Edge 159 pins `Cookie` only.
   Fix (optional): have the stub set a made-up `Set-Cookie` and assert the value is not in the log.
3. **[Info] Grafana share links** (`/public-dashboards/<accessToken>`, snapshot keys) would put a token in a path. Only
   Editors/Admins create them; operators sign in as Viewer (`grafana-oauth.sh:27`) and the login form is off. No action.
4. **[Info, process] `docs/bug-log.md:555-558`**: the PR column of BUG-533..536 is empty; fill it right after
   `gh pr create` (CLAUDE.local §6).
5. **[Info] Branch is 1 commit behind `origin/main`** (`a702d1034`, `.github/workflows/ci.yml` only): no overlap with
   this diff.

Attempt-1 Issues 4 and 5 (bug-log Test column, edge renumbering 150-152 → 153-155) are fixed in `be15721f7`.

## Assumptions made

- `attempt: 2` because the card asks to update the attempt-1 files for the whole PR rather than add a new pair; the
  verdict covers all four commits.
- The red check used the committed `be15721f7` Caddyfile with the HEAD test script, both copied to the scratchpad
  (no repo file touched).
- BUG-536's severity (Low) is the reporter's; `id_token_hint` is an ID token holding email and name, which NFR 7 also
  counts as personal data. It is fixed now, so the severity only changes the record. Not raised as a finding.

## Test Report

See `quick-bug-533-caddy-forge-token-log-test-report.md`. My run, 2026-12-21 19:47, on HEAD `0d4dbd2b9` (clean tree):
`bash infra/tests/caddy-hosts.test.sh` exit 0, 25.8 s, "caddy-hosts: all checks passed" (20/20). No PR yet, so no CI
result. The full suites were not run (CI runs them on the PR).
