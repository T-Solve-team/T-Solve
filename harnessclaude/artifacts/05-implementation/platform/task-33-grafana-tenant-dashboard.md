# Platform Task 33 — Grafana tenant dashboard and Workspace sign-in (KAN-524)

Module: platform · Feature: grafana-tenant-dashboard (Task 33) · Stories: AC-016 (dashboard and Grafana sign-in)

- done: Task 33 built; review passed (attempt 2); CI green. PR #607 ready to merge.
- open: before merge, `GRAFANA_OIDC_CLIENT_SECRET` in the staging server `.env` and the `grafana` client in the staging realm; Phạm Tùng Dương's review; live checks M1–M5.
- next: follow-up PR removes Caddy basic auth on `grafana.<base>` after sign-in is seen working (keep `header_up -Authorization` or set `GF_AUTH_BASIC_ENABLED=false`; completes AC-016.10; closes BUG-482; fixes design decision D5's "until Task 33"). Later: spec sync-metric names (spec.md ~641); Grafana sign-out does not end the Keycloak session; identity `operator-sign-in` status is stale.
- branch: feat/KAN-524-platform-tenant-dashboard
- PR: #607
- done: Grafana basic auth removed, review pass (KAN-584)
- open: server steps after merge, M3-M5 not confirmed
- next: merge and server steps in the PR body
- branch: fix/KAN-584-platform-grafana-basic-auth
- PR: #617 ready to merge
