---
module: platform
feature: edge-caddy
task: 14
verdict: pass
attempt: 1
date: 2026-12-30
reviewer: tsolve-code-reviewer (Opus, high)
---

# Review: platform — Task 14: wildcard certificate for company sites (KAN-262, BUG-825)

Scope: the uncommitted diff against `origin/main` (`600efba53`) on `fix/KAN-262-platform-wildcard-certificates`, 10 files
without `harnessclaude/events/events.jsonl`. No file changed after the developer's verify (last edit 01:54:31, hand-off
01:57:07).

## Summary
The fix does what AC-009.1 asks: a Workspace site that is in no list gets HTTPS with no Caddy restart. The fixed hosts keep
working if Cloudflare refuses the token. There is no critical or high finding. Two documentation findings (1 and 2) should be
fixed in this PR, because the text is used during and right after this rollout.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-009.1, .2, .4 to .9, .11, .12 checked one by one below |
| Completeness | pass | AC-009.10 (staging basic auth) is out of this fix by decision; not a finding. Token-rotation runbook (edge 47) added |
| Correctness | pass | Four targeted infra tests exit 0; full suites run in CI on the PR |
| Integration | pass | `deploy.sh` applies the new image, compose values and Caddyfile without a change; two rollout texts to fix |

### Spec compliance

| Criterion | Status | Evidence |
|-----------|--------|----------|
| AC-009.1 | PASS | `Caddyfile:150-155`; `caddy-hosts.test.sh` checks "BUG-825 a Workspace site that is in no list", edge 47 (two), edge 48; `service-env.test.sh` (three). Real issuance can only be checked after the deploy |
| AC-009.2, AC-009.6 | PASS | `Caddyfile:105-148`; BUG-825 route check with `Host`, dropped `Forwarded`, and stub log counts |
| AC-009.4 | PASS | `Caddyfile:165-187`; new check with a Keycloak stub |
| AC-009.5 | PASS | `Caddyfile:191-207`; new check |
| AC-009.7, AC-009.11, AC-009.12 | PASS | Existing checks still green, so the explicit hosts win over the wildcard |
| AC-009.8 | PASS | New check: 308 to HTTPS on a Workspace site; HSTS checked on that site |
| AC-009.9 | PASS | New check: the request waits for a backend that returns after 3 s |
| AC-009.10 | out of scope | Decision on the card |
| AC-008.2 | PASS | `Caddyfile.local` is unchanged; not re-run |

### Checks beyond the tests (throwaway containers)

- **Fixed hosts do not depend on Cloudflare.** The real Caddyfile was run against a local ACME test server (Pebble), with
  `ACME_EMAIL` empty and set. `admin.`, `login.`, `api.`, `www.`, `grafana.` and the bare domain used HTTP-01 and TLS-ALPN-01;
  only `*.` used DNS-01.
- **Many made-up site names do not exhaust Caddy.** The wildcard lets any name create a per-site rate-limit entry. With the
  shipped limits and `--memory 128m`, 10 addresses sending 2,900 new names every 10 s for about 3 minutes peaked at 74 MB
  (`main`: 67 MB for unlisted names, 71 MB for letter-case variants of a listed host).

### How CD applies it, and a merge with the token missing

- The image tag changed, so `deploy.sh:159-163` builds the new image and recreates Caddy with the new compose values. The
  script itself did not change, so it needs no reinstall.
- Name missing from `.env`: the deploy stops at "env file names" (`deploy.sh:120-126`). Name present but empty: it stops at
  "compose file check" (`:131-136`). The running containers keep serving in both cases.
- The commit is already checked out by then (`:117`), so the server is not in a safe resting state:
  - A Caddy restart or a VPS reboot loads the new Caddyfile into the old image. Reproduced: `module not registered:
    dns.providers.cloudflare`; Caddy does not start and every host is down.
  - `docker compose ps` fails without the name (reproduced), and `backup-db.sh:118` uses it to find Garage, so the nightly
    backup would miss the Garage files. The database dumps use `exec`, which still works.
  - Way out: add the token and run "CD staging" again.

## Traceability

`bun harnessclaude/hooks/sdd.ts trace platform STORY-009`: 10/11. Only AC-009.10 has no test (out of scope by decision). Whole
module: 192/231, the same number as the developer's run. Full output in the test report.

## Issues

No CRITICAL finding.

Fix in this PR:

1. **Medium** `infra/RESTORE.md:15` — tells the person to arrange Caddy's `TSOLVE_SITE_HOSTS`, which nothing reads any more. A
   staging stack prepared from this text has no `CLOUDFLARE_API_TOKEN`, and compose refuses to start. Fix: "Arrange DNS (with
   the wildcard record), `CLOUDFLARE_API_TOKEN` and sign-in origins as in README sections 3 and 15."
2. **Medium** `infra/README.md:674-687` — the rollout leaves out two things the person needs:
   - What happens if the merge comes before the token (see above): do not restart Caddy or reboot; add the token, rerun "CD
     staging".
   - Existing company sites have no HTTPS from the Caddy recreate until the wildcard certificate is issued. Caddy does not
     fall back to the old per-site certificates (certmagic v0.25.6 `handshake.go:386` loads them from disk only for on-demand
     TLS or an almost full cache). The smoke test retries for about 1 minute, so the run can go red while Caddy is still
     fine: check `dc logs caddy`, then rerun.

Informational:

3. **Low** `infra/README.md:677,690` — `/user/tokens/verify` only shows that the token is active, not that it may edit this
   zone. A token with the wrong rights passes and then breaks every company site. Fix: also call
   `/client/v4/zones?name=<domain>` and check that it returns the zone with DNS edit rights. Reading the token from the
   env file also keeps it out of the shell history.
4. **Low** `infra/tests/caddy-hosts.test.sh:44,621`, `edge-limits.test.sh:32`, `data-plane.test.sh:317` — leftover
   `TSOLVE_SITE_HOSTS`. No effect: copies of the first two scripts without it still pass every check, and the third only
   renders compose, which no longer reads it. Not required; best removed here, as the QA plan intended.
5. **Low** `infra/tests/caddy-hosts.test.sh:620-637` — the production check covers the wildcard policy only. Nothing fails if
   the fixed hosts later move to the Cloudflare challenge. Fix: in the same `jq`, assert that the policy of `admin.`, `login.`,
   `api.`, `www.` and `grafana.` has no `challenges.dns`.
6. **Low** `infra/keycloak/staging/README.md:39` — still says the Caddy hosts are edited by hand for another company.

## Security Review — platform — 2026-12-30

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 1 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 0 |

- Secrets: no token in the diff; only the `caddy` service gets it (tested); the config keeps the placeholder
  `{env.CLOUDFLARE_API_TOKEN}`, so Caddy's config endpoint does not show the value. The Low is finding 3 (shell history). A
  malformed token is printed in Caddy's log; the README says so.
- Dependencies: `caddy-dns/cloudflare` is pinned to v0.2.4. No vulnerability scan was run on the Caddy image.
- Denial of service: see the memory check above.

## Assumptions made

- Proposed status for `edge-caddy` (now `pending`): `passing` once findings 1 and 2 are fixed and CI is green. Not changed.
- The hand-off proposes two commits. `CLAUDE.md` asks for the fix, its test and the bug row in the same commit, so this
  should be one commit. The PR column of BUG-825 is filled after `gh pr create`.

## Test Report
`task-14-edge-caddy-test-report.md`
