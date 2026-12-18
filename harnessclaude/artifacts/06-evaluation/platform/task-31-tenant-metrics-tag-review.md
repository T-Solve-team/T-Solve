---
module: platform
feature: tenant-metrics-tag
task: 31
verdict: pass
attempt: 1
date: 2026-12-07
reviewer: tsolve-code-reviewer (Opus, high)
iteration: 2  # currentIteration: 2
---

# Review: platform — Task 31: Metrics labelled per Workspace (`TenantMetrics`, HTTP metrics, the Prometheus endpoint)

PR #424, branch `feat/KAN-523-platform-tenant-metrics`, range `origin/main...1d821d69` (merge-base 2067fa62; this task:
abb5b8b6 tests, 3741c4c6 code). Judged from spec AC-016.1, .2, .3, .7, .8, design "Metrics labelled per Workspace",
D10, edge rows #102–#104, the diff and the tests. The 5 commits the branch was rebased onto (38a45b23..2067fa62) touch
`harnessclaude/` only, so the developer's verify still applies to this code. Task 32 has its own review
(`task-32-workspace-gauges-review.md`); findings that touch both are listed in both.

## Summary

Correct and small. `TenantResolverFilter` writes the bound site name into the request attribute `tsolve.workspace`
(only after a successful Site lookup, so unknown, invalid, Suspended and non-site hosts never set it) and
`TenantServerRequestObservationConvention` adds `workspace` from it, `_none` otherwise; a scanner cannot create label
values (edge 103). `TenantMetrics.workspaceTag()` reads the bound Workspace through a per-id cache over
`WorkspaceCatalog.findById`, `_none` without a binding or a catalog. Caddy answers 404 to `/actuator/prometheus` on
every public host through the `common` snippet; `www.` now answers it directly instead of redirecting first.

The card's security questions:
- **Can anything reach `/actuator/prometheus` from the public edge?** No. Only Caddy publishes ports in
  `infra/compose.staging.yml` (80/443; Keycloak on 127.0.0.1); the backend has no `ports:`. Every public host
  answers 404 (checked by `caddy-hosts.test.sh`, including case, `%70`, `//` and `/api/../` variants that never reach
  the backend log). Before this PR the path went to `web` on site hosts, so no backend route existed either.
- **Does the new chain or `ANY_HOST` widen access?** No. `securityMatcher("/actuator/prometheus")` (Boot 3.3.5, MVC
  matcher, no trailing-slash match) and the exact `AntPathRequestMatcher` in `ANY_HOST` cover that one path;
  `SecurityConfig` still ends with `anyRequest().denyAll()` for `/actuator/info` and the rest. `ANY_HOST` is needed
  because the scrape's `Host: backend:8080` would otherwise be classified `NotASite` and answered 404.
- **Is a security chain in a metrics installer the right place?** Works, but it is the wrong home (finding 3).
- **Logs and tags:** no new log line in this task; tags are `method`, `uri` (template), `status`, `outcome`,
  `exception`, `error`, `workspace` = site name. The outbound HTTP clients are all built with the static
  `RestClient.builder()` (no observation registry), so no `http.client.requests` meter with a raw URI, issue key or
  Account id is exposed by turning the endpoint on. Tenant pools (`tenant-<site>`) are not beans, so not metered.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-016.1 (`TenantMetricsTest` bound/unbound/no catalog; health under `_none`), AC-016.2 (`workspaceTag()` in `vn.tsolve.common.tenant`), AC-016.3 (count, total time, `status=200`, scrape contains `workspace="a"`), AC-016.7 (`MetricsLabelPolicyIT`), AC-016.8 Caddy part (`caddy-hosts.test.sh`); the scrape itself is Task 25 |
| Completeness | pass | All Task 31 criteria implemented. Edge 102 accepted by the user: `exception` stays `none` because `GlobalExceptionHandler` resolves the error; the test asserts `status=500`/`outcome=SERVER_ERROR` with `workspace=a`. Jira App requests on `api.` count under `_none` until the Forge resolver (Task 21, `forge-security-chain` pending) stores the attribute, as the task says |
| Correctness | pass | CI on 1d821d69: `HttpMetricsLabelIT` 4/4, `MetricsLabelPolicyIT` 1/1 (shard it-other-a, green); `TenantMetricsTest` 4/4 fresh locally; unit shard failed on Maven Central HTTP 429 before compiling (re-run needed); no CRITICAL finding |
| Integration | pass | `TenantMetrics` matches the Interface Contracts signature (`public static Tag workspaceTag()`); metric names and labels match the Metrics table; finding 2 concerns the contract's robustness for future callers |

## Traceability

```
✓ AC-016.1  TenantMetricsTest.java, HttpMetricsLabelIT.java
✓ AC-016.2  TenantMetricsTest.java
✓ AC-016.3  HttpMetricsLabelIT.java
✓ AC-016.4  WorkspaceGaugeCollectorIT.java
✓ AC-016.5  infra/tests/registry-db.test.sh, WorkspaceGaugeCollectorIT.java
✓ AC-016.6  WorkspaceGaugeCollectorIT.java
✓ AC-016.7  MetricsLabelPolicyIT.java, WorkspaceGaugeCollectorIT.java
✓ AC-016.8  infra/tests/caddy-hosts.test.sh
✗ AC-016.9 – AC-016.15  later tasks (33 and the alerting task), not in this PR
! ids in tests but not in the spec: AC-005.11 (pre-existing, not from this PR)
trace platform (STORY-016): 8/15 acceptance criteria have a test
```

Stage 1 (Task 31 criteria): AC-016.1 PASS, AC-016.2 PASS, AC-016.3 PASS, AC-016.7 PASS, AC-016.8 (Caddy) PASS. No
MISSING. EXTRA: none (the `www.` change is the user's decision "answers 404 directly").

## Issues

No CRITICAL finding. Informational, ranked:

1. **Medium** — `backend/src/main/java/vn/tsolve/common/tenant/TenantMetrics.java:68,90` — `resolveSiteName` lets an
   exception from the catalog lookup escape `workspaceTag()`. Failure: the Registry restarts while a worker job of a
   Workspace not yet cached records `tsolve_ai_calls_total` with `workspaceTag()` (AC-016.2 is the contract every
   module will call) — the business job fails because of a metrics label. Fix: catch `RuntimeException` around the
   lookup, return `_none` without caching it, log the class name only; add a `TenantMetricsTest` case.
2. **Medium (Task 32 code, shared scheduler)** — see Task 32 review finding 1: the gauge run can stall every other
   `@Scheduled` task of the web process.
3. **Low** — `backend/src/main/java/vn/tsolve/platform/config/TenantMetricsInstaller.java:37-49` — the permit for
   `/actuator/prometheus` lives in a platform metrics installer while `common/security/SecurityConfig.java:39-50`
   reads as "everything else denied"; the next person auditing access will not find it. Failure: someone tightens
   `SecurityConfig` believing `/actuator/*` is closed, or removes the installer and silently breaks the scrape. Fix:
   add `/actuator/prometheus` to the `permitAll` list in `SecurityConfig` (or move this chain there) with a comment
   pointing at the Caddy 404 and `ANY_HOST`.
4. **Low** — `infra/caddy/Caddyfile:41-44` — the named matcher `@metrics` sorts after every single-path `handle`
   (Caddy sorts same-name directives: single path matchers by specificity first, named matchers next). Today no host
   has a path route covering `/actuator/prometheus`, so it holds; but a future `handle /actuator/*` on a host would
   win and expose the endpoint, contrary to the design's "a later route cannot expose it". Fix:
   `handle /actuator/prometheus* { respond 404 }` (an inline path matcher, sorted ahead of any broader path).
5. **Info** — `backend/src/test/java/vn/tsolve/platform/MetricsLabelPolicyIT.java:39-50` — in this context no
   `tsolve.*` meter exists (the collector is off: no Registry URL), so the test checks `http.server.requests` only;
   the gauge labels are proven in `WorkspaceGaugeCollectorIT`. The scrape in `HttpMetricsLabelIT` runs as an ADMIN
   user; because `SecurityConfig` denies the path even to signed-in users, it still proves the new chain, but an
   anonymous scrape (what Prometheus sends) is not tested. Fix (optional): scrape without `@WithTSolveUser`.
6. **Info** — `AbstractMetricsIT` (the card's question): the extra Spring context (needed for
   `@AutoConfigureObservability` and the test catalog) costs little — `MetricsLabelPolicyIT`, which starts it, took
   3.4 s in CI shard it-other-a. Not worth merging into another base.
7. **Info** — tests cite edge ids 120, 121 (`asksTheCatalogOncePerWorkspace_edge_120`, `caddy-hosts` "edge 121")
   that are not in design.md's Edge Cases table (STORY-016 rows stop at #108). Fix: add the rows or drop the ids.

### Assumptions made

- AC-016.7 says "THE metrics SHALL carry no label other than …". Read as the tenant metrics (`tsolve_*`, HTTP), as the
  design's "Allowed labels" paragraph and the Task 31 test plan do. Built-in JVM, Hikari (`pool`), Tomcat, logback
  and Spring Security meters, newly exposed by this PR, keep their own labels; none carries personal data. If the
  user wants the literal reading, the spec wording needs a change (plan skill, Change Mode).

## Security review (STRIDE, this task)

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 0 | 0 | 2 |
| STRIDE | 0 | 0 | 0 | 0 |

Secrets: no secret in the diff (grep; CI gitleaks pass); only `.env.example` files tracked. Dependencies: one new
artifact, `micrometer-registry-prometheus` 1.13.6 from the Boot 3.3.5 BOM; no Maven audit tool is configured, none run.
Information disclosure: the endpoint is private to the stack network (above); labels carry site names only (user
decision), no email, UUID, Issue key or Account id. Elevation: the permit is exact-path. Code Low = findings 3 and 4.

## Test Report

See `task-31-tenant-metrics-tag-test-report.md`. Developer verify (card): `mvn spotless:check test` 3646 tests, 0
failures; `HttpMetricsLabelIT` 4/4, `MetricsLabelPolicyIT` 1/1, `caddy-hosts.test.sh` all passed. Reviewer: CI it-other-a
on 1d821d69 `HttpMetricsLabelIT` 4/4, `MetricsLabelPolicyIT` 1/1; local `TenantMetricsTest` 4/4. `gh pr checks 424`:
four IT shards pass, `backend-tests (unit)` fail on `HTTP Status: 429` from Maven Central (infrastructure; re-run).

## Status after the fix (PR #424)

Findings 1–5 are fixed in the PR's last commit (0765899e). Findings 6 and 7 are left open.

