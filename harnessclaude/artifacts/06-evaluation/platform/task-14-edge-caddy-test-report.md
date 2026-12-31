# Test Report: platform — Task 14: edge-caddy (KAN-262, BUG-825)

**Date:** 2026-12-30
**State tested:** uncommitted tree on `fix/KAN-262-platform-wildcard-certificates`, base `600efba53`
**Commands:** the four scripts below · `bun harnessclaude/hooks/sdd.ts trace platform [STORY-009]`

## Results

| Script | Exit | Checks ok | Failed | Duration |
|--------|------|-----------|--------|----------|
| `bash infra/tests/service-env.test.sh` | 0 | 11 | 0 | 3 s |
| `bash infra/tests/caddy-hosts.test.sh` | 0 | 31 | 0 | 19 s |
| `bash infra/tests/edge-limits.test.sh` | 0 | 5 | 0 | 24 s |
| `bash infra/tests/data-plane.test.sh --static` | 0 | 11 | 0 | 14 s |

- `git diff --check`: clean.
- Full suites not run locally (card); there is no PR yet, so there is no CI result.
- Typecheck, lint and coverage do not apply: only shell, Caddy, compose and Markdown files changed.

## Acceptance Criteria → Tests

`sdd.ts trace platform STORY-009` (exit 1, because of AC-009.10):

```
✓ AC-009.1  infra/tests/caddy-hosts.test.sh, infra/tests/service-env.test.sh
✓ AC-009.2  infra/tests/caddy-hosts.test.sh, infra/tests/local-stack.test.sh
✓ AC-009.4  infra/tests/caddy-hosts.test.sh, infra/tests/local-stack.test.sh
✓ AC-009.5  infra/tests/caddy-hosts.test.sh, infra/tests/local-stack.test.sh
✓ AC-009.6  infra/tests/caddy-hosts.test.sh, infra/tests/local-stack.test.sh
✓ AC-009.7  infra/tests/caddy-hosts.test.sh
✓ AC-009.8  infra/tests/caddy-hosts.test.sh
✓ AC-009.9  infra/tests/caddy-hosts.test.sh
✗ AC-009.10 no test (out of this fix by decision)
✓ AC-009.11 infra/tests/caddy-hosts.test.sh, infra/tests/local-stack.test.sh
✓ AC-009.12 infra/tests/caddy-hosts.test.sh
trace platform (STORY-009): 10/11 acceptance criteria have a test
```

Whole module: 192/231 (exit 1), the same number as the developer's run.

## Extra checks by the reviewer (throwaway containers, nothing left behind)

| Check | Result |
|-------|--------|
| ACME challenge per host, real Caddyfile against Pebble, `ACME_EMAIL` empty and set | fixed hosts and bare domain: `http-01`, `tls-alpn-01`; `*.`: `dns-01` |
| New Caddyfile in the image of `main` | refused: `module not registered: dns.providers.cloudflare` |
| Token empty, `dummy`, quoted, or with a trailing space | config refused in all four cases |
| Compose without the token name | `ps` fails and names the variable; `exec` still works |
| Memory with made-up site names, 128 MB limit, 10 addresses, about 3 min | peak 74 MB; no kill |
| `caddy-hosts` and `edge-limits` copies without `TSOLVE_SITE_HOSTS` | all checks pass |
| Public DNS (1.1.1.1) for an unused name under `tsolve.io.vn` | same address as `admin.` and `bluefin.`; the zone is on Cloudflare name servers |

## Failures
None.

## Notes
- Not provable before the deploy: the token's rights, real issuance by Let's Encrypt, and how long it takes.
- The certificate checks use Caddy's internal CA for the wildcard; the production issuer is checked in the adapted config only.
