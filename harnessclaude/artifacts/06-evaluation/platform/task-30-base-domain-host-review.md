---
module: platform
feature: base-domain-host
task: 30
verdict: pass
attempt: 1
date: 2026-12-06
reviewer: tsolve-code-reviewer (Opus, high)
iteration: 2  # currentIteration: 2
---

# Review: platform — Task 30: The bare base domain serves the sign-up; `www.` redirects

PR #419, branch `feat/KAN-519-platform-base-domain-host`, range `origin/main...90bd29b1` (ad70063b tests, 90bd29b1
code). Judged from spec AC-002.6, .10, .17, .26, AC-009.1, .6, .7, .12, design "The bare base domain" and edge rows
#99–#101, the diff, and the tests. AC-009.10 is left out on purpose (KAN-317 accepted deviation: staging has no basic
authentication on any host). `/actuator/health` on the bare domain going to the web app follows AC-009.12.

## Summary

Small, correct change. `HostClassifier` returns `HostKind.BaseDomain` when the host, lower-cased and without a port,
equals the base domain; `TenantResolverFilter` needed no change: `BaseDomain` is neither `NotASite` nor `Site`, so
it passes with no lookup and nothing bound, and a Jira App path on it is refused as off `api.` (404 `MSG06`). Caddy
splits the old apex+www 404 block: `www.` answers `redir https://{$TSOLVE_DOMAIN}{uri} 308`; the bare block sends
`/api/*` to the backend (with `proxy_headers`, `request_body max_size 12MB`, `lb_try_*`) and the rest to the web app.

Host isolation (the card's question). A request on the bare host cannot reach tenant data or bind a Workspace:
- `TenantResolverFilter` reads the raw `Host` only; `X-Forwarded-Host`, `Forwarded` and `X-Workspace-Id` change
  nothing (test `passesTheBareBaseDomainUnboundWithoutALookup_AC_002_26`).
- Through Caddy, client `Forwarded` is dropped and `X-Forwarded-Host` is overwritten with the real host (script check
  `AC-009.12 AC-009.6`: `fwd=` empty, `xfh=tsolve.localhost`).
- `WebSessionFilter.java:175-177`: no session counts on a host that is not `admin.` or a known site, so the bare host is
  anonymous; `SecurityConfig.java:47-48` makes every `/api/**` except the public paths need authentication (401
  `MSG07`); `SignInStartController.java:63-66` answers 404 on the bare host; the callback chain matches only `admin.` or
  a site host.
- `www.` never reaches the backend or the web app (script check `AC-009.7`, both stub logs unchanged for GET, query,
  `/api/…` and POST). The backend still refuses `www.` with `MSG151` as a second line.
- The bare Caddy block has what matters from the sites block (body limit, retries, `proxy_headers`); only the `@sse`
  handler is absent, which the bare domain does not need (Issue 4).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Every AC below checked against code and tests (Stage 1 table) |
| Completeness | pass | No MISSING; no EXTRA. AC-009.10 out by decision. Spec gap on AC-005.8 (Issue 2) |
| Correctness | pass | HostClassifierTest 58/0, TenantResolverFilterTest 35/0, caddy-hosts 4/4 ok, re-run by the reviewer; CI backend jobs still pending at review time |
| Integration | pass | No other `HostKind` consumer in main code; identity host checks treat the bare host as "no site" |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-002.6 `www.`, `staging.` (prod), deep, foreign → 404 MSG151, no lookup; bare no longer refused | PASS | `HostClassifier.java:51-53,66`; `refusesWwwStagingDeepAndForeignWithoutALookup_AC_002_6`; `nonSiteHosts` rows incl. `tsolve.io.vn.`, `www.staging…`, prod bare under staging template |
| 2 | AC-002.10 `login.`/`api.`/`admin.` bind nothing | PASS | unchanged; existing rows still green |
| 3 | AC-002.17 / edge 101 `localhost` base domain, `acme.localhost` a site | PASS | `classifiesLocalhostAsTheBaseDomain_edge_101_AC_002_17`, `passesLocalhostUnbound_edge_101_AC_002_26` |
| 4 | AC-002.26 / edge 99 bare host binds nothing, no lookup, request through; case and port ignored | PASS | `HostClassifier.java:50-53`; `classifiesTheBareBaseDomain_AC_002_26` (6 rows); `passesTheBareBaseDomainUnboundWithoutALookup_AC_002_26` (GET/POST, upper case + port, spoofed forwarded headers, `totalLookups()==0`, holder empty) |
| 5 | AC-009.1 bare and `www.` over HTTPS | PASS (local CA only) | script check `AC-009.1` (valid config, TLS + HSTS on both); the public certificate is only provable on the staging deploy |
| 6 | AC-009.6 original `Host` to the backend for `/api/v1/**` | PASS | script `host=tsolve.localhost uri=/api/v1/me` |
| 7 | AC-009.7 / edge 100 `www.` → 308 same path and query, nothing proxied | PASS | `Caddyfile:138-141`; script check `AC-009.7` |
| 8 | AC-009.12 bare `/api/*` → backend with Host; rest → web | PASS | `Caddyfile:145-166`; script checks for `/api/v1/me` and `/`, `/signup`, `/actuator/health` |
| — | AC-009.10 basic auth on bare staging | OUT (decision) | KAN-317 accepted deviation; see Issue 1 for the trace side effect |

## Traceability

`bun harnessclaude/hooks/sdd.ts trace platform STORY-002 STORY-009` (relevant rows):

```
✓ AC-002.6   HostClassifierTest.java, TenantResolverFilterTest.java
✓ AC-002.10  HostClassifierTest.java, TenantResolverFilterTest.java
✓ AC-002.17  HostClassifierTest.java
✓ AC-002.26  HostClassifierTest.java, TenantResolverFilterTest.java
✓ AC-009.1   infra/tests/caddy-hosts.test.sh
✓ AC-009.6   infra/tests/caddy-hosts.test.sh
✓ AC-009.7   infra/tests/caddy-hosts.test.sh
✓ AC-009.10  infra/tests/caddy-hosts.test.sh   <- false positive: only a comment names it (Issue 1)
✓ AC-009.12  infra/tests/caddy-hosts.test.sh
✗ AC-009.2, .4, .5, .8, .9, .11  no test (other tasks, not Task 30)
```

## Issues

No CRITICAL or High issue.

1. Low — `infra/tests/caddy-hosts.test.sh:14`: the comment "AC-009.10 (basic authentication …) is out of Task 30"
   makes `sdd.ts trace` report AC-009.10 as covered, though nothing tests it. Later audits will read a deviation as
   coverage. Fix: drop the id from the comment (e.g. "staging basic authentication: out of Task 30, KAN-317
   deviation").
2. Low (spec gap) — `spec.md:228` AC-005.8 lists Workspace site, `login.` and `admin.` for "Jira App path → 404
   `MSG06`", not the bare base domain. The code (`TenantResolverFilter.java:120`) and the edited row
   `TenantResolverFilterTest.java:337-338` answer `MSG06` on the bare host and cite AC-002.26. The behaviour is the
   safe one; the spec should say it. Fix: Change Mode adds the bare base domain to AC-005.8; then cite AC-005.8 in the
   test row's comment.
3. Low — `04-plans/platform/iteration-2/tasks.md:295-300`: the Task 30 walkthrough still expects
   `/actuator/health` on the bare staging domain to reach the backend and lists AC-009.10 in Covers; both contradict
   the decisions (AC-009.12; KAN-317). "Done when: the walkthrough works" cannot be met as written. Fix: reword the
   walkthrough (a `/api/v1/…` path → 404 `MSG06`; `/actuator/health` → web app) and drop AC-009.10 from Covers.
4. Info — `infra/caddy/Caddyfile:145-166`: the bare block has no `@sse` handler (no buffering, no read timeout). Fine
   now (sign-up has no stream, and no session counts on the bare host). If a sign-up stream is added later, copy it.
5. Info — `infra/tests/caddy-hosts.test.sh` runs by hand only; no CI job covers `infra/caddy/**`. Follow-up: a
   path-filtered job running the script on `ubuntu-latest`.
6. Info (pre-existing pattern) — `AuthHosts.hostOf` (`AuthHosts.java:23`) reads `getServerName()`, which under
   `forward-headers-strategy: framework` follows `X-Forwarded-Host`, while `TenantResolverFilter` reads the raw `Host`.
   A request that bypassed Caddy with `Host` = bare, `X-Forwarded-Host` = a site and that site's own valid session cookie
   would run bound to that site's Workspace. No escalation (it needs that Workspace's session, valid on its own host),
   the backend is not published, and Caddy overwrites `X-Forwarded-Host` (proven by the script). Same as for `admin.`
   before this PR. Follow-up only: one host source for both filters.

## Assumptions made

- The bare `/api/v1/jira-app/*` → 404 `MSG06` is taken as intended (AC-005.7/.8 spirit: Jira App paths on `api.` only)
  pending Issue 2.
- The trailing-dot bare host (`tsolve.io.vn.`) staying `NotASite` follows the card's decision.

## Test Report

See `task-30-base-domain-host-test-report.md`. Reviewer runs on commit 90bd29b1 (clean worktree, equal to the PR head):
`mvn -q -Dtest=HostClassifierTest,TenantResolverFilterTest test` exit 0 (surefire: 58 tests 0 failures 0 errors;
35 tests 0 failures 0 errors); `bash infra/tests/caddy-hosts.test.sh` exit 0, "caddy-hosts: all checks passed" (4 ok).
`gh pr checks 419`: frontend, changes, gitleaks, pr-title pass; backend-tests (unit, it-keycloak-a/b, it-other-a/b)
pending. Proposed status: `base-domain-host` → `passing` once the CI backend jobs are green (it is `pending` in
progress.json today, so it must go through `implementing`/`evaluating` first).
