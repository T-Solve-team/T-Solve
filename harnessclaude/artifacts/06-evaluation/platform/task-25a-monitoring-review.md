---
module: platform
feature: monitoring
task: 25
verdict: pass
attempt: 1
date: 2026-12-08
reviewer: tsolve-code-reviewer
iteration: 2
---

# Review: platform — Task 25, PR A: Redis down reaches the alert channel

## Summary
AC-014.7 and the scrape part of AC-016.8 are met. No Critical or High finding. Two Medium findings should be fixed
before the commit. The verdict covers PR A only (tests 1-9 of the plan); Task 25 stays open for PR B and PR C.
Reviewed: the uncommitted and untracked files of `feat/KAN-273-platform-monitoring` on base `cd4cce4b`.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-014.7: `rules/infra.yml:6`, `alerts.yml`, promtool, static test, developer's live run. AC-016.8: `prometheus.yml:8-19`, no published port; the Caddy 404 is Task 31 (`caddy-hosts.test.sh`, unchanged) |
| Completeness | pass | Plan tests 1-9 exist. No EXTRA behaviour beyond the card's decisions |
| Correctness | pass | promtool and static checks pass on re-run. M2: a missing series alerts after about 5 min, not 1 |
| Integration | pass | The merged `compose.staging.yml` + `compose.monitoring.yml` renders; service names, network and ports match. M1: env names leak into backend and worker |

## Traceability
`sdd.ts trace platform STORY-014 STORY-016`: 10/28 have a test. For this PR: AC-014.7 and AC-016.8 are covered. The
uncovered criteria belong to later PRs (AC-014.6, .8, AC-016.15) and to other tasks.

## Issues

Medium (fix before the commit):

1. `infra/compose.staging.yml:28-33` (unchanged file, affected by `staging.env.example:196-203`): backend and worker
   load the whole env file, so they now receive `GRAFANA_ADMIN_PASSWORD`, `GRAFANA_ALERT_WEBHOOK_URL` and
   `GRAFANA_BASIC_AUTH_HASH` (seen in the rendered config of both services). The file's own rule blanks secrets the
   backend does not use.
   Fix: add the three names with `""` to `x-no-unrelated-secrets`.
2. `infra/monitoring/rules/infra.yml:6`: when Alloy dies, no stale marker is written. `max_over_time(redis_up[1m])` is
   empty after 1 min but `absent(redis_up)` stays empty for the 5 min lookback, so nothing is recorded in between
   (confirmed with promtool at 1 min 30 s after the last sample). A running "Redis unreachable" alert would also
   resolve in that gap if Alloy died during a Redis outage. The card's decision is 1 minute and "a missing series
   counts as down". `rules/infra-test.yml:61` checks only at 10 min, so the test cannot see it.
   Fix: see "Open point"; add an `eval_time: 3m30s` case to the "stops arriving" test.

Low (do not block):

3. `infra/monitoring/rules/infra.yml:6`: with an empty Prometheus the alert condition is true until the first
   `redis_up` sample (confirmed with promtool at 15 s). Whether Grafana is up early enough to send it was not checked;
   `monitoring.test.sh:158-163` waits for quiet and clears the sink, so it cannot show it.
4. `infra/scripts/deploy.sh:32`: `MANUAL_RE` lists neither `compose.monitoring.yml` nor `monitoring/`, so CD gives no
   warning when PR B or C changes a rule and the server keeps the old one. README section 13 says to re-run by hand.
   Fix (later PR; the script is reinstalled by hand): add both paths.
5. `infra/tests/monitoring.test.sh:176`: the comment says the group interval is Grafana's default of 5 minutes;
   `alerts.yml` sets 1 minute. Fix: correct the comment.
6. `infra/compose.monitoring.yml:25`: the remote-write receiver has no authentication, so any container on `tsolve`
   can write `redis_up`. Not reachable from outside. Acceptable for the MVP.
7. `infra/staging.env.example` (memory section): the header's 12.4 GB total does not count the 1.15 GB of the three
   monitoring services, and their `*_MEM_LIMIT` names are not listed. Fix: update the comment.

## Open point: `or absent(redis_up)`

- Dead Alloy takes about 5 min: confirmed. `absent_over_time(redis_up[1m])` fixes it.
- False alert at stack start: `absent_over_time` does **not** fix it (it is also true with no sample yet).
- Proposed expression, which in a promtool trial stayed silent at a fresh start and recorded after a dead collector:
  `(max_over_time(redis_up[1m]) == 0) or (absent_over_time(redis_up[1m]) and on() count(up offset 1m))`.
  `up` exists for the backend and worker jobs even when they are down, so the gate means "Prometheus has been scraping
  for a minute". The "stops arriving" test then needs an `up` input series. Not verified: a Prometheus restart after a
  gap of 1-5 min may still record it until the first sample.

## Security Review — platform — 2026-12-08
Scope from the card: exposed ports, secrets, Redis and webhook credentials. No dependency audit (container images
only, no audit tool used).

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 1 (issue 1) | 0 |
| Dependencies | not run | not run | not run | not run |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 1 (issue 6) |

Checked and fine: the overlay publishes no port; the Redis password reaches Alloy through the environment, not the
command line; Alloy's HTTP server keeps its loopback default; the webhook URL is empty in both env examples and no
Discord URL is in `infra/` or `.env.example`; Grafana sign-up is off and Caddy does not route to Grafana or
Prometheus; the passwords in the test script are test-only values for a throwaway stack.

## Test Report
See `task-25a-monitoring-test-report.md`. Proposed feature status: keep `monitoring` open (not `passing`) until PR B
and PR C are done. No status was changed.

## Assumptions made
- "1 minute for Redis" applies to a missing series as well as to `redis_up == 0`.
