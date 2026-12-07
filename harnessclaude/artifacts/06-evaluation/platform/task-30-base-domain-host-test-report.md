# Test Report: platform — Task 30: base-domain-host

**Date:** 2026-12-06
**Commit:** 90bd29b1 (PR #419 head; worktree clean)
**Commands:** `mvn -q -Dtest=HostClassifierTest,TenantResolverFilterTest test` (in `backend/`) ·
`bash infra/tests/caddy-hosts.test.sh` (Docker 29.2.1, `caddy:2.11.7-alpine`) ·
`bun harnessclaude/hooks/sdd.ts trace platform STORY-002 STORY-009` · `gh pr checks 419`
No local full suite (project rule: full suites run in CI on the PR). Spotless and the full verify: developer's result
on the same commit (`mvn spotless:check` exit 0).

## Results
- HostClassifierTest: 58 tests · 0 failures · 0 errors · 0 skipped
- TenantResolverFilterTest: 35 tests · 0 failures · 0 errors · 0 skipped
- Maven exit 0
- caddy-hosts.test.sh: exit 0, 4/4 ok:
  - `ok   AC-009.1 edge 100 the config is valid; the bare and www hosts answer over HTTPS with Strict-Transport-Security`
  - `ok   AC-009.7 edge 100 www answers 308 to the same path and query on the bare domain and proxies nothing`
  - `ok   AC-009.12 AC-009.6 /api/* on the bare domain reaches the backend, with no client Forwarded and the real X-Forwarded-Host`
  - `ok   AC-009.12 /, /signup and /actuator/health on the bare domain reach the web app, never the backend`

## CI (`gh pr checks 419`, at review time)
- pass: frontend, changes, gitleaks, pr-title · skipping: frontend-checks, frontend-tests
- pending: backend-tests (unit), (it-keycloak-a), (it-keycloak-b), (it-other-a), (it-other-b)

## Coverage
No coverage threshold in the spec for this task; not measured.

## Acceptance Criteria → Tests
```
✓ AC-002.6   HostClassifierTest.java, TenantResolverFilterTest.java
✓ AC-002.10  HostClassifierTest.java, TenantResolverFilterTest.java
✓ AC-002.17  HostClassifierTest.java
✓ AC-002.26  HostClassifierTest.java, TenantResolverFilterTest.java
✓ AC-009.1   infra/tests/caddy-hosts.test.sh
✓ AC-009.6   infra/tests/caddy-hosts.test.sh
✓ AC-009.7   infra/tests/caddy-hosts.test.sh
✓ AC-009.10  infra/tests/caddy-hosts.test.sh   (false positive: named in a comment only; out of Task 30)
✓ AC-009.12  infra/tests/caddy-hosts.test.sh
✗ AC-009.2, .4, .5, .8, .9, .11  no test (not Task 30)
```

## Failures
None.

## Notes
- No flaky or skipped tests seen. The Caddy script needs Docker and the Alpine package mirror; it is not run in CI.
- AC-009.1's public certificate can only be shown on the staging deploy (local run uses Caddy's internal CA).
