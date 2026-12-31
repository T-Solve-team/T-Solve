# Platform Task 40 — Grafana server administrator (KAN-721)

Module: platform · Feature: grafana-server-admin (Task 40) · Stories: AC-016 (Grafana server administration)

- done: Task 40 built; review passed (attempt 1, AC-016.10, .11, .18 checked in real sign-ins); Low findings 5 and 6 fixed in infra/README.md and docs/runbooks/grafana-operators.md; feature registered as passing. PR #925 ready to merge.
- open: VPS `docker compose version` >= 2.23.1; `GRAFANA_ADMIN_EMAILS` in the staging `.env`; Google account for the address; staging sign-in check.
- next: Medium findings 1-4 of the review (public dashboards and snapshots off, LDAP lock test, design.md update, Compose minimum) are not recorded as fixed in this wrap-up; confirm their status before merge.
- branch: feat/KAN-721-platform-grafana-admin
- PR: #925
