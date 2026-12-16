# Session log: platform — Task 25: Platform monitoring (monitoring, KAN-273)

## History
- 4a92cbd8 feat(platform): alert the channel when redis is unreachable (KAN-273) (#452) — PR A
- ad61b048 feat(platform): alert on jobs database, garage, backup, redis memory and service down (KAN-273) (#572) — PR B
- 164db982 feat(infra): platform dashboard, grafana host and container logs (KAN-273) (#575) — PR C, merged 2026-12-16
- Wrap-up branch chore/KAN-273-platform-monitoring-wrapup (PR #579): after-merge review of #575 and its fixes

## Hand-off
1. Done: Task 25 PRs A, B and C merged (#575 last, 2026-12-16); after-merge review of #575 with its fixes in PR #579 (proxy isolation, `alloy-data`, Caddy/Keycloak log redaction in Alloy, DOWN panels).
2. Open: staging steps 2-4 after #579 merges (recreate prometheus/loki/proxy/alloy/grafana, recreate Caddy, `tsolve_monitor` role); Garage and backup alerts have no live signal yet; feature `monitoring` stays `pending`; open Low bugs BUG-482 to BUG-484.
3. Next: Task 24.
4. Branch: chore/KAN-273-platform-monitoring-wrapup (worktree T-Solve-wt-KAN-273).
5. PR: #579 (not merged).
