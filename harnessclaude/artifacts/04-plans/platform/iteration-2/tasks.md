---
module: platform
date: 2026-11-04
total_tasks: 19
owner: Dev
iteration: 2
---

# Tasks: platform — iteration 2 (module seed data, operations readiness after 15/11 (DevOps Phase B), and WP-11 of 06/12)

Spec: `artifacts/03-modules/platform/spec.md` · Design: `artifacts/04-plans/platform/iteration-2/design.md`
(master: `artifacts/04-plans/platform/design.md`).

Task numbers continue those of iteration 1. "Edge #n" refers to the Edge Cases table of the design. The size rule
and the order rule of iteration 1 apply. STORY-014 is built after 15/11 (DevOps Phase B: B3 – B5, B10), except its edge
limits (AC-014.9 – AC-014.11), which are in iteration 1, Task 14 (DevOps step A5).

---

## Task 23: Demo seed: module data through contributors, and the reset — KAN-271

**Story:** STORY-012
**Feature:** demo-seed-contributors
**Assignee:** Trần Trung Hiếu (KAN-97, S3); Jira sub-task KAN-271
**After this task you can:** run `infra/seed/run-seed.sh --reset` on the local stack and see both Workspaces created anew with
the data of every module that has a contributor; run it with `TSOLVE_ENVIRONMENT=production` and see it refused.
**Covers:** AC-012.2, AC-012.5 (the reset before the S3 seed), AC-012.6 (contributor failures), AC-012.7, AC-012.8, AC-012.9.
**Design:** Seed data; Key Decisions P7.
**Description:** `SeedRunner` calls every `DemoSeedContributor` in `order()`, each inside `TenantContext.runIn` of the new Workspace,
with the `modules.<module>` part of the seed file (module = package segment after `vn.tsolve.`); stops with a non-zero
exit naming the Workspace and the contributor on a failure. Extend `infra/seed/demo-workspaces.json` with the TS-005
sections for each module that has a contributor (the contributors themselves are each module's work: identity,
workspace, project-integration, ticket-repository, wiki). Add `--reset` to `run-seed.sh`: environment check first
(`dev` or `staging` only, else non-zero with nothing touched), then stop backend and worker, drop every Workspace
database named in the Registry, empty the Registry tables and the bucket (`aws s3 rm --recursive --endpoint-url $FILE_STORAGE_ENDPOINT`, the AWS CLI v2; not the MinIO client), re-apply the Registry changelog, start,
seed. Last step, once, by hand: run `infra/seed/run-seed.sh --reset` on the staging server before the S3 seed.
**Edge rows:** #54 (`--reset` and the seed with `TSOLVE_ENVIRONMENT` unset, `production` or `prod` → non-zero before anything is
touched), #56 (a contributor fails for Workspace 2 → stops, names Workspace 2 and the contributor).
**Tests (about 8):** `SeedRunnerTest`: order and binding with two test contributors, a failing contributor (Edge #56);
`infra/tests/seed-reset.test.sh` against the local stack: refused for `production`, `prod` and unset (Edge #54, AC-012.9);
a reset local stack re-seeded with the contributors run on freshly created Workspaces and no "already exists, skipped"
output (AC-012.5, AC-012.8); the databases and bucket prefixes of the old Workspaces are gone.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/platform/seed/SeedRunner.java`, `SeedData.java`
- Modify: `infra/seed/demo-workspaces.json`, `infra/seed/run-seed.sh`
- Test: `backend/src/test/java/vn/tsolve/platform/SeedRunnerTest.java`, `infra/tests/seed-reset.test.sh`
**Dependencies:** iteration 1 Tasks 12, 16 (the bucket); the AWS CLI v2 on the host that runs the script; contributors of the modules above
**Estimated size:** medium
**Done when:** the reset walkthrough above works and both test files pass.

---

## Task 24: Nightly backup, off-server copy and the restore drill — KAN-272

**Story:** STORY-014
**Feature:** backup-restore
**Assignee:** Trần Trung Hiếu (KAN-17, KAN-18); Jira sub-task KAN-272
**After this task you can:** see last night's backup in the Cloudflare R2 bucket (dumps of the Registry, Jobs and each Workspace
database and each Workspace's object prefix, encrypted by `restic`), and follow `infra/RESTORE.md` to bring one Workspace up on staging.
**Covers:** AC-014.1, AC-014.2, AC-014.3, AC-014.4, AC-014.5.
**Design:** Infrastructure — Operations; Tooling decisions W5.
**Description:** `infra/scripts/backup-db.sh` (the Workspace list from the Registry; one compressed custom-format dump per database;
a copy of each Workspace prefix; `restic` to R2 with a token limited to that bucket; `restic forget` keeps seven days;
exit non-zero naming the failed database or prefix and raise the alert; `CATALOG_SECRET_KEY` kept apart from the dumps,
Redis not backed up; variables `RESTIC_PASSWORD`, `BACKUP_R2_ENDPOINT`, `BACKUP_R2_BUCKET`, `BACKUP_R2_ACCESS_KEY`, `BACKUP_R2_SECRET_KEY` in `.env.example`); a nightly systemd timer; `infra/RESTORE.md` (restore one Workspace to staging under a new database
name, user and password, rewrite its Registry row for staging, the time taken recorded; dump and prefix are taken at
different moments, Edge #67). Manual: create the R2 bucket and token; two people keep the `restic` password offline.
**Edge rows (Critical/High):** #65 (one dump or prefix copy fails → non-zero, named, alert, other files still written),
#66 (a staging restore never carries a production database name, user or password). Medium: #67.
**Tests (about 8 checks):** `infra/tests/backup.test.sh` (one file per database and one copy per prefix; a failing dump is named
and the rest are written, Edge #65; no key in the dump directory, AC-014.3; Redis absent); the drill of `RESTORE.md` once
with its time recorded, and a check that the restored Registry row holds no production name, user or password (Edge #66,
AC-014.5).
**Files:**
- Create: `infra/scripts/backup-db.sh`, `infra/systemd/tsolve-backup.service`, `tsolve-backup.timer`, `infra/RESTORE.md`
- Modify: `.env.example`, `infra/README.md`
- Test: `infra/tests/backup.test.sh`
**Dependencies:** iteration 1 Tasks 13, 16; the R2 bucket and the `restic` password (manual)
**Estimated size:** medium
**Done when:** one backup is in R2 and the restore drill has been run once with its time written in `RESTORE.md`.

---

## Task 25: Monitoring and alerts: Alloy, Prometheus, Loki, Grafana — KAN-273

**Story:** STORY-014
**Feature:** monitoring
**Assignee:** Trần Trung Hiếu (KAN-19, KAN-20, KAN-202); Jira sub-task KAN-273
**After this task you can:** open `grafana.<base>` and see one dashboard for the backend, worker, PostgreSQL, Redis (memory, clients,
commands per second) and Garage; stop Redis and see the "Redis unreachable" alert reach the alert channel.
**Covers:** AC-014.6, AC-014.7, AC-014.8; WP-11: AC-016.8 (the scrape every 15 s on the private network; the Caddy 404
is Task 31), AC-016.15.
**Design:** Infrastructure — Operations; Redis; Tooling decisions W3; Issue Assist redesign (WP-11) — Monitoring
additions, decisions D5, D7.
**Description:** `infra/compose.monitoring.yml` (Grafana Alloy as the one collector for metrics and container logs, Prometheus, Loki,
Grafana), `infra/monitoring/alloy.river`, `prometheus.yml`, the dashboard and the alert rules as files (Grafana-managed
alerts, no separate alert-routing service): Redis unreachable, Jobs database unreachable, Garage unreachable, a failed
nightly backup, Redis memory near its limit. The backend and worker expose metrics (DevOps F4, owner Trần Hải Anh);
`grafana.<base>` route and basic authentication in the main `Caddyfile`; variables `GRAFANA_ADMIN_USER`, `GRAFANA_ADMIN_PASSWORD`, `GRAFANA_BASIC_AUTH_HASH`, `GRAFANA_ALERT_WEBHOOK_URL` in `.env.example`.
**WP-11 additions (06/12):** Prometheus scrapes `backend:8080/actuator/prometheus` and `worker:8080/actuator/prometheus`
every 15 seconds on the stack's private network (the endpoint is Task 31, which replaces F4; until it is merged the
targets are down and the check below waits for it). Alerts "service down" for the backend web process, the worker,
PostgreSQL and Keycloak when their health check fails for 2 minutes, on the same channel (AC-016.15). Each alert
condition is a Prometheus recording rule tested with `promtool test rules`, and the Grafana-managed alert fires on its
series (D7). The Caddy basic authentication of `grafana.<base>` and `GRAFANA_BASIC_AUTH_HASH` stay until Task 33
replaces them with the sign-in through `tsolve-ops` (D5).
**Edge rows (Critical/High):** #45 (a full Redis under `noeviction` fails writes loudly and the memory alert fires).
**Tests (about 6 checks):** `infra/tests/monitoring.test.sh`: every target is up; stopping Redis fires the alert within its
for-duration; stopping Garage and the Jobs database fire theirs; a simulated backup failure fires the backup alert; the
Redis memory alert fires near the limit (Edge #45). WP-11 (about 4 more): the backend and worker targets are scraped every
15 s and are not reachable from outside the stack network (AC_016_8); `promtool test rules` for the service-down rules
(2 minutes down → fires, 1 minute → not) and stopping the worker on staging fires "worker down" (AC_016_15).
**Files:**
- Create: `infra/compose.monitoring.yml`, `infra/monitoring/alloy.river`, `prometheus.yml`, `alerts.yml`, `dashboard.json`,
  `infra/monitoring/rules/services.yml`, `infra/monitoring/rules/services-test.yml`
- Modify: `infra/caddy/Caddyfile`, `.env.example`, `infra/README.md`
- Test: `infra/tests/monitoring.test.sh`
**Dependencies:** iteration 1 Tasks 13, 14; Task 31 (metrics endpoints; replaces F4); Task 24 for the backup-failure signal
**Estimated size:** medium
**Done when:** the Redis-unreachable alert is seen on the alert channel.
**Split (decided 2026-12-08, Hiếu):** three PRs. A: Redis unreachable reaches the alert channel (the Done-when above). B: the other alerts (Jobs database, Garage, backup on the stand-in metric `tsolve_backup_last_run_success`, Redis memory over 80 % for 30 s, service down). C: dashboard, `grafana.<base>`, logs to Loki. The alert channel is a Discord webhook.

---

## Task 26: Load-test script and one measured run on staging — KAN-274

**Story:** STORY-014
**Feature:** load-test
**Assignee:** Trần Trung Hiếu (KAN-202; Hiếu confirms the numbers); Jira sub-task KAN-274
**After this task you can:** run `k6 run infra/loadtest/tsolve.js` against staging and see a pass or a non-zero exit, and read the
report of one run.
**Covers:** AC-014.12, AC-014.13.
**Design:** Infrastructure — Operations; Tooling decisions W4.
**Description:** `infra/loadtest/tsolve.js` (sign-in, ticket list and a call of the Jira App path; 500 concurrent users; thresholds: 95th
percentile under 1 second, errors under 1 %; the numbers wait for Hiếu's confirmation), `infra/loadtest/README.md` (how to
run it, the staging basic-auth and seed Workspaces it uses, the stated edge-limit values it must stay under), and the report
of one run in `infra/loadtest/report-<date>.md`. The run goes through the edge limits of Task 14: the rates in `.env` are set so
that the test traffic is not refused, or the test says which limit it hit.
**Edge rows:** #68 (many users behind one address hit `EDGE_RATE_PER_IP`; the report names the values used).
**Tests (about 4 checks):** a run against staging exits 0 when the thresholds hold and non-zero when a threshold is missed
(run once with a threshold set impossibly low to prove it, AC-014.13); the report exists and names the numbers.
**Files:**
- Create: `infra/loadtest/tsolve.js`, `infra/loadtest/README.md`, `infra/loadtest/report-<date>.md`
- Test: `infra/tests/loadtest.test.sh`
**Dependencies:** iteration 1 Tasks 14, 15; Task 23 (seed data for the ticket list); Task 25 (to watch the run)
**Estimated size:** small
**Done when:** one report is committed and the script's exit code follows the thresholds.

---

# WP-11: the platform spec change of 06/12 (Issue Assist redesign; KAN-518)

Spec Changelog row 2026-12-06 (KAN-510, ADR-0006). Design: master `design.md`, section "Issue Assist redesign (WP-11)".
Planned on 06/12 (decisions D1–D9 of that section). Tasks 27–35 are new; the WP-11 parts of Tasks 7 (now 7a and 7b),
9, 12 and 25 are written into those tasks and ride in their own Jira sub-tasks (KAN-255, KAN-257, KAN-260, KAN-273).

**Priority, order and lanes** (agreed 06/12). Lanes 1–3 run in parallel; they share only `infra/caddy/Caddyfile` and
`.env.example`: rebase on each other and do not overwrite another task's lines.
- Lane 1, provisioning (backend): Task 27 → Task 7a → Task 7b → Task 8a → Task 9 → Task 28 → Task 29 → Task 12.
- Lane 2, hosts: Task 30 (first; it unblocks the sign-up of `platform-console`).
- Lane 3, metrics: Task 31 and Task 25 in parallel → Task 32 → Task 33 → Task 34.
- Lane 4, restore: Task 24 → Task 35 (also after Task 29 and `dashboard-audit`'s `TenantAuditLog`).
- P1: Tasks 30, 27, 7a, 7b, 8, 9 (they unblock `platform-console`). P2: Tasks 31 + 32, 25, 28. P3: Tasks 33, 34, 29,
  24, 35.

**PR split** (vertical slices first; one Jira sub-task of KAN-518 per PR): Task 30 (KAN-519) · Task 27 (KAN-520) ·
Task 28 (KAN-521) · Task 29 (KAN-522) · Tasks 31 + 32 (KAN-523; one slice, "metrics labelled per Workspace", may pass
~400 lines because it is one behaviour) · Task 33 (KAN-524) · Task 34 (KAN-525) · Task 35 (KAN-526).

**Waiting on other modules** (proposals given to the user on 06/12; none is in their spec yet): `identity`
`FirstAdminCreator.hasSignedIn` (Task 28's real run), `tsolve_active_users_24h` and the users sync metrics (panels of
Task 33, the alert of Task 34); `dashboard-audit` `TenantAuditLog` (Task 35); `platform-console` `OperatorAuditTrail`
(Task 29 merges only once its bean exists) and the dashboard link through `GRAFANA_TENANT_DASHBOARD_URL`; `ai`
`tsolve_ai_calls_total`; `project-integration` the projects sync metrics. A panel or alert whose metric is not
published yet shows "No data" and fires nothing; the task is still done.

---

## Task 27: Company name and first Admin in the catalog; count and list every Workspace — KAN-520

**Story:** STORY-001, STORY-004
**Feature:** catalog-company-name
**Assignee:** Trần Trung Hiếu (KAN-518); Jira sub-task KAN-520
**After this task you can:** see in `psql` on the staging Registry the columns `company_name` (bluefin's filled with its
site name) and `first_admin_account_id`, and the unique index on `google_domain`; and see `findAll()` and
`countByStatus()` return bluefin in `WorkspaceCatalogIT` (plumbing for the Console's overview and table).
**Covers:** AC-001.17, AC-001.35 (columns, backfill, unique Google domain, `WorkspaceSummary.companyName`), AC-004.30.
**Design:** Issue Assist redesign (WP-11) — Catalog; Data Model — Tenant Registry DB.
**Description:** Changeset `C003-registry-company-name.sql` in the catalog changelog: add `company_name` (nullable,
filled with `site_name` for every row, then `NOT NULL` and a check of 1–200 characters after trimming),
`first_admin_account_id UUID NULL`, and a unique index on `google_domain`; the changeset fails loudly (no silent
skip) if two rows share a Google domain. `WorkspaceSummary` gains `companyName` (every constructor call and test
fixture follows). `WorkspaceCatalog.findAll()` (Active and Suspended, ordered by `lower(company_name)`, then site
name) and `countByStatus()` (both statuses always present, 0 when none), reading the Registry only, never binding a
Workspace and returning no connection data. The adopt script `registry-adopt-workspace.sh` writes `company_name` too.
**Edge rows:** #93 (two rows with one Google domain at migration), #94 (no Workspace: counts 0, empty list).
**Tests (about 8):** `RegistryChangelogIT`: the columns and the unique index exist, a pre-existing row gets its site
name, a duplicate Google domain is refused by the database (AC_001_35); `WorkspaceCatalogIT`: `findAll` lists both
statuses ordered by company name ignoring case, `countByStatus` with none, one of each, and both statuses present
(AC_004_30), no connection field in `WorkspaceSummary` (AC_004_18 kept), nothing bound after the call;
`infra/tests/registry-adopt.test.sh` writes the company name.
**Files:**
- Create: `backend/src/main/resources/db/changelog/catalog/C003-registry-company-name.sql`
- Modify: `backend/src/main/resources/db/changelog/catalog/catalog-master.xml`
- Modify: `backend/src/main/java/vn/tsolve/platform/dto/WorkspaceSummary.java`, `service/WorkspaceCatalog.java`,
  `service/impl/WorkspaceCatalogImpl.java`, `registry/RegistryRepository.java`
- Modify: `infra/scripts/registry-adopt-workspace.sh`
- Test: `backend/src/test/java/vn/tsolve/platform/RegistryChangelogIT.java`, `WorkspaceCatalogIT.java`,
  `infra/tests/registry-adopt.test.sh`
**Dependencies:** none (Tasks 3a and 4a-1 are merged). Callers of the `WorkspaceSummary` constructor in other modules'
tests are updated in this task.
**Estimated size:** small
**Done when:** the migration has run on staging and bluefin's row shows its company name.

---

## Task 28: Resend the first-Admin invitation (service and ops script) — KAN-521

**Story:** STORY-013
**Feature:** resend-invitation
**Assignee:** Trần Trung Hiếu (KAN-518); Jira sub-task KAN-521
**After this task you can:** run `infra/ops/workspace.sh resend-invitation --site acme` on the local stack and see one more
waiting invitation job in the Jobs database; run it after the Admin has signed in and see it refused with `MSG140`.
**Covers:** AC-013.13 (`resendFirstAdminInvitation`), AC-013.27, AC-013.28, AC-013.29 (the port method declared and
called inside `runIn`; its implementation is `identity`'s).
**Design:** Issue Assist redesign (WP-11) — Resend the invitation.
**Description:** `FirstAdminCreator` gains `boolean hasSignedIn(UUID workspaceId, UUID accountId)`.
`WorkspaceProvisioningService.resendFirstAdminInvitation(siteName)`: look the Workspace up by site name (unknown →
`BusinessRuleException` on `siteName`); no `first_admin_account_id` → the same refusal; `hasSignedIn` inside
`TenantContext.runIn(workspaceId)` (a Suspended Workspace is asked the same way) → true: `MSG140`, nothing queued;
false: `InvitationJobQueue.queueFirstAdminInvitation(workspaceId, accountId)` once, nothing else changed. Every
enqueue through the worker's `WebJobQueue` already gets its own job id (Task 8a), so a resend only calls the port again;
one call stores one job (Edge #96) and the queue class does not change. `OpsRunner` gains `resend-invitation --site` (exit 0 with
"invitation queued", non-zero with the refusal). Test doubles of `FirstAdminCreator` in other modules' tests implement
the new method.
**Edge rows:** #95 (Admin signed in between the Console's row and the click → `MSG140`), #96 (two resends: two jobs, ids
only), #62 (no email in the job or the logs).
**Tests (about 9):** `ResendInvitationIT` (doubles for the two ports): not signed in → one job with the two ids
(AC_013_27); signed in → `MSG140`, no job (AC_013_28); unknown site, no recorded Admin id → refusal on `siteName`
(AC_013_28); `hasSignedIn` called inside `runIn` with the recorded ids, also for a Suspended Workspace (AC_013_29); a
queue failure is logged without the email and the call reports it; `OpsRunnerIT`: `resend-invitation` exit codes and
messages; `JobRunrInvitationJobQueueTest` (T28): two resends store two jobs (a test only; the class is unchanged).
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/platform/service/FirstAdminCreator.java`, `WorkspaceProvisioning.java`,
  `service/impl/WorkspaceProvisioningService.java`, `seed/OpsRunner.java`
- Test: `backend/src/test/java/vn/tsolve/platform/ResendInvitationIT.java`, `OpsRunnerIT.java`,
  `JobRunrInvitationJobQueueTest.java`
**Dependencies:** Tasks 7a, 8a, 9. The email the resend produces is real only after Task 8b. The real run on staging needs `identity`'s `hasSignedIn` (proposal of 06/12).
**Estimated size:** small
**Done when:** `ResendInvitationIT` passes and the walkthrough above works on the local stack with the `identity` bean.

---

## Task 29: Ops-script actions in the Operator Audit (`OperatorAuditTrail`) — KAN-522

**Story:** STORY-013
**Feature:** ops-operator-audit
**Assignee:** Trần Trung Hiếu (KAN-518); Jira sub-task KAN-522
**After this task you can:** run `workspace.sh suspend --site acme` and see one Operator Audit entry with the actor
`ops-script:<your user>`, the command, the site, "done" and the time, in the Console's Operator Audit; and start the `ops`
profile without a `platform-console` bean and see it refuse, naming `OperatorAuditTrail`.
**Covers:** AC-013.30, AC-013.31.
**Design:** Issue Assist redesign (WP-11) — Ops script in the Operator Audit.
**Description:** Port `OperatorAuditTrail.record(actor, action, siteName, result)` in `vn.tsolve.platform.service`
(implemented by `platform-console`). `OpsAuditRecorder` in the `ops` profile wraps every `OpsRunner` command: actor
`ops-script:` + the operating-system user (`workspace.sh` passes `$(id -un)` as `TSOLVE_OPS_ACTOR`; the runner refuses
a missing or blank actor); action = the command name; result `DONE`, `REFUSED: <rule>` or `FAILED: <step>`; no email in
clear (a refusal naming an email gives the rule only). A failed `record` keeps the command's result, prints "the action
is not in the Operator Audit" and exits non-zero. The start-up check of AC-013.15 gains `OperatorAuditTrail` for the
`ops` profile only (the Console records its own actions, so `WorkspaceProvisioning` records none). Until
`platform-console` ships its bean, this task stays on its branch: merging it would stop the ops script.
**Edge rows:** #97 (recording fails after a successful create), #98 (actor missing), #62 (no email in the entry).
**Tests (about 8):** `OpsAuditRecorderTest` (fake trail): one entry per command with each result shape (AC_013_30); no
email in any field for a refused `create` with an email of another Workspace; a failing trail → the command's result
kept, exit non-zero, the message (AC_013_31); `OpsStartupCheckIT`: the `ops` profile refuses to start without the bean
and names it (AC_013_31), the web profile starts without it; `WorkspaceProvisioning` calls no `OperatorAuditTrail`
(source scan).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/service/OperatorAuditTrail.java`,
  `backend/src/main/java/vn/tsolve/platform/seed/OpsAuditRecorder.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/seed/OpsRunner.java`, the start-up check class of Task 7a,
  `infra/ops/workspace.sh`
- Test: `backend/src/test/java/vn/tsolve/platform/OpsAuditRecorderTest.java`, `OpsStartupCheckIT.java`
**Dependencies:** Tasks 9, 28; merge after `platform-console` implements `OperatorAuditTrail`.
**Estimated size:** small
**Done when:** both test classes pass and, with the Console's bean, the walkthrough above shows the entry.

---

## Task 30: The bare base domain serves the sign-up; `www.` redirects — KAN-519

**Story:** STORY-002, STORY-009
**Feature:** base-domain-host
**Assignee:** Trần Trung Hiếu (KAN-518); Jira sub-task KAN-519
**After this task you can:** open a `/api/v1/…` path on the bare staging domain (`https://staging.tsolve.io.vn/api/v1/x`)
and reach the backend with no Workspace bound (404 `MSG06` for an unknown path, not `MSG151`); open
`https://www.staging.tsolve.io.vn/x?y=1` and land on `https://staging.tsolve.io.vn/x?y=1` (308).
**Covers:** AC-002.6 (the bare base domain is no longer refused), AC-002.26, AC-009.1 (bare and `www.` served),
AC-009.7, AC-009.12.
**Design:** Issue Assist redesign (WP-11) — The bare base domain.
**Description:** `HostKind.BaseDomain` in `HostClassifier` (host equals the base domain, without case and port);
`TenantResolverFilter` lets it through with no catalog lookup and nothing bound, like `admin.` (AC-002.10). `www.`,
`staging.` under a production base domain, deep hosts and foreign hosts stay `NotASite` (404 `MSG151`, AC-002.6).
Caddy: the block `{$TSOLVE_DOMAIN}` sends `/api/*` to the backend with the original `Host` (the `proxy_headers` snippet)
and every other path to the web app; `www.{$TSOLVE_DOMAIN}` answers `redir https://{$TSOLVE_DOMAIN}{uri} 308`.
Staging has no basic authentication on any host (accepted KAN-317 deviation; a public sign-up page must not ask for a
password), so AC-009.10 is not part of this task. The web app's sign-up routes are `platform-console` /
`fe-foundation` work; until they exist the bare domain shows the web app's 404 page.
**Edge rows:** #99 (Host with a port or upper case), #100 (`www.` must not reach the backend), #101 (on `localhost` the
bare host `localhost` is the base domain).
**Tests (about 8):** `HostClassifierTest`: bare, bare with port, bare upper case → `BaseDomain`; `www.`, deep, foreign
unchanged (AC_002_6, AC_002_26); `TenantResolverFilterTest`: the bare domain binds nothing, looks nothing up, reaches the
handler (AC_002_26); `infra/tests/caddy-hosts.test.sh` (`caddy adapt` + requests to a stub backend and web app):
`www.` → 308 with path and query, nothing proxied (AC_009_7); bare `/api/*` → backend with the original `Host`, `/` →
web app (AC_009_12).
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/platform/web/HostKind.java`, `HostClassifier.java`, `TenantResolverFilter.java`
- Modify: `infra/caddy/Caddyfile`
- Test: `backend/src/test/java/vn/tsolve/platform/web/HostClassifierTest.java`, `TenantResolverFilterTest.java`,
  `infra/tests/caddy-hosts.test.sh`
**Dependencies:** none.
**Estimated size:** small
**Done when:** the staging walkthrough above works after the deploy.

---

## Task 31: Metrics labelled per Workspace: `TenantMetrics`, HTTP metrics, the Prometheus endpoint — KAN-523

**Story:** STORY-016
**Feature:** tenant-metrics-tag
**Assignee:** Trần Trung Hiếu (KAN-518); Jira sub-task KAN-523 (one PR with Task 32)
**After this task you can:** `docker compose exec backend wget -qO- localhost:8080/actuator/prometheus | grep workspace=` on
staging and see `http_server_requests_seconds_count{…,workspace="bluefin",…}` grow as you browse bluefin, and
`workspace="_none"` for health checks; and see `https://bluefin.staging.tsolve.io.vn/actuator/prometheus` answer 404.
**Covers:** AC-016.1, AC-016.2, AC-016.3, AC-016.7 (the label check), AC-016.8 (the Caddy 404; the scrape is Task 25).
**Design:** Issue Assist redesign (WP-11) — Metrics labelled per Workspace.
**Description:** `micrometer-registry-prometheus` (version from the Spring Boot BOM) and `management.endpoints.web.exposure`
`health,info,prometheus`. `TenantMetrics.workspaceTag()` in `vn.tsolve.common.tenant`: `workspace` = the bound
Workspace's site name (through `WorkspaceCatalog.findById`, cached per Workspace id), `_none` when none is bound or no
catalog bean exists. The HTTP metric is recorded after the resolver has unbound the Workspace, so the resolver (and the
Forge resolver of Task 21, when built) stores the site name in the request attribute `tsolve.workspace`, and
`TenantServerRequestObservationConvention` (a subclass of Spring's default convention) adds the low-cardinality key
`workspace` from that attribute, `_none` without it. The worker process uses the same convention and `workspaceTag()`
(it labels its own job metrics, if any, through it; JobRunr's built-in metrics keep their own labels). Caddy: a
`@metrics path /actuator/prometheus` → `respond 404` in the `common` snippet of every public host.
**Edge rows:** #102 (request ends with an exception: the label is still set), #103 (an unknown site answered `MSG151`
gets `_none`, never the unknown label, so a scanner cannot create label values), #104 (no catalog bean: `_none`).
**Tests (about 9):** `TenantMetricsTest`: bound → site name, none → `_none`, no catalog → `_none` (AC_016_1, AC_016_2);
`HttpMetricsLabelIT` (MockMvc, two Workspaces): requests on A count under `workspace="a"`, a health call under `_none`,
an unknown site under `_none`, a request that throws keeps its label (AC_016_3); `MetricsLabelPolicyTest`: every
`tsolve_*` and HTTP meter has only the allowed tags and no tag value looks like an email or a UUID (AC_016_7);
`infra/tests/caddy-hosts.test.sh`: `/actuator/prometheus` → 404 on a site, `admin.`, `api.` and the bare domain
(AC_016_8).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/common/tenant/TenantMetrics.java`,
  `backend/src/main/java/vn/tsolve/platform/config/TenantServerRequestObservationConvention.java`
- Modify: `backend/pom.xml`, `backend/src/main/resources/application.yml`,
  `backend/src/main/java/vn/tsolve/platform/web/TenantResolverFilter.java`, `infra/caddy/Caddyfile`
- Test: `backend/src/test/java/vn/tsolve/common/tenant/TenantMetricsTest.java`,
  `backend/src/test/java/vn/tsolve/platform/HttpMetricsLabelIT.java`, `MetricsLabelPolicyTest.java`,
  `infra/tests/caddy-hosts.test.sh`
**Dependencies:** Task 30 (shares `caddy-hosts.test.sh`; either order, rebase).
**Estimated size:** small
**Done when:** the staging walkthrough above shows the label.

---

## Task 32: Workspace gauges: info, database and storage size, jobs waiting and failed — KAN-523

**Story:** STORY-016
**Feature:** workspace-gauges
**Assignee:** Trần Trung Hiếu (KAN-518); Jira sub-task KAN-523 (one PR with Task 31)
**After this task you can:** read on staging's `/actuator/prometheus` (inside the stack)
`tsolve_workspace_info{workspace="bluefin",status="ACTIVE"} 1`, bluefin's database and object-storage bytes and its jobs
waiting and failed in 24 hours, refreshed every `TENANT_METRICS_INTERVAL_MINUTES`.
**Covers:** AC-016.4, AC-016.5, AC-016.6, AC-016.7.
**Design:** Issue Assist redesign (WP-11) — Workspace gauges; decisions D2, D3.
**Description:** `WorkspaceGaugeCollector` (web process only, `@Scheduled` every `TENANT_METRICS_INTERVAL_MINUTES`,
default 15, first run at start-up) reads `findAll()` and per Workspace: database size with `pg_database_size(db_name)`
on the Registry pool (the Registry user gets `pg_read_all_stats`, D3: one idempotent grant in
`infra/postgres/init/10-tsolve-dbs.sh`, which `db-init` runs on every `compose up`, so an existing volume gets it too;
it stays neither superuser nor `BYPASSRLS`); object
bytes by listing the prefix `<workspaceId>/` (paged `ListObjectsV2`, sizes summed) through `FileStorage`'s S3 client;
jobs from the Jobs database (D2): `jobrunr_jobs` rows whose `jobAsJson` contains the Workspace id, state `ENQUEUED`
(waiting) and state `FAILED` with `updatedAt` in the last 24 hours (failed). It publishes `MultiGauge`s
`tsolve_workspace_info`, `tsolve_workspace_database_bytes`, `tsolve_workspace_object_storage_bytes`,
`tsolve_workspace_jobs_waiting`, `tsolve_workspace_jobs_failed_24h`, labelled `workspace` = site name (and `status` on
the info gauge); a removed row disappears at the next run. One failing reading drops only that Workspace's gauge until
the next good reading and logs the site name and the gauge (no password, no URL).
**Edge rows:** #105 (one Workspace database dropped by hand: its size gauge goes, others stay), #106 (Garage down:
storage gauges go, database and jobs stay), #107 (a job JSON that names two Workspace ids: counted for each; accepted),
#108 (a Suspended Workspace keeps its gauges with `status="SUSPENDED"`).
**Tests (about 10):** `WorkspaceGaugeCollectorIT` (Testcontainers PostgreSQL + Garage, two Workspaces): info gauge per
Workspace with its status (AC_016_4); database bytes > 0 and object bytes equal to the stored files (AC_016_5); jobs
waiting and failed in 24 h counted per Workspace from seeded `jobrunr_jobs` rows, an older failure not counted
(AC_016_5); one database unreachable → only its gauge missing, a log line without a password (AC_016_6); allowed labels
only (AC_016_7); `RegistryRolesIT`: the Registry user has `pg_read_all_stats` and is neither superuser nor `BYPASSRLS`
(AC_001_32 kept).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/metrics/WorkspaceGaugeCollector.java`,
  `backend/src/main/java/vn/tsolve/platform/metrics/JobCountReader.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/service/impl/ObjectFileStorage.java` (prefix size),
  `backend/src/main/resources/application.yml`, `infra/postgres/init/10-tsolve-dbs.sh`, `.env.example`
- Test: `backend/src/test/java/vn/tsolve/platform/WorkspaceGaugeCollectorIT.java`, `RegistryRolesIT.java`
**Dependencies:** Tasks 27 (`findAll`), 31.
**Estimated size:** medium
**Done when:** the staging walkthrough above shows the five gauges for bluefin.

---

## Task 33: Grafana "Tenant load" dashboard and sign-in through `tsolve-ops` — KAN-524

**Story:** STORY-016
**Feature:** grafana-tenant-dashboard
**Assignee:** Trần Trung Hiếu (KAN-518); Jira sub-task KAN-524
**After this task you can:** open `GRAFANA_TENANT_DASHBOARD_URL` with `{siteName}` = `bluefin`, pass the Caddy basic
authentication (still there, see below), sign in with Google as an allow-listed Operator through `tsolve-ops`, and see
bluefin's requests per minute, error rate, jobs and storage over time; sign in with an email outside the allow-list and
see the sign-in refused.
**Covers:** AC-016.9, AC-016.11, AC-016.10 except "the basic authentication of Grafana SHALL be removed", which a
follow-up PR completes (below).
**Design:** Issue Assist redesign (WP-11) — Grafana; decisions D5, D6. Where the design's Grafana paragraph differs
(realm file edit, `.env.example`, removal of basic authentication), this task is the newer text.
**Description:**
- Dashboard file `infra/monitoring/dashboards/tenant-load.json` (uid `tenant-load`), a second dashboard next to
  `dashboard.json`. There is no `dashboards/` folder yet and compose mounts single files into
  `/etc/grafana/dashboards`, so add a mount for it; the provider needs no change. The variable `workspace` comes from
  `label_values(tsolve_workspace_info, workspace)`; one panel over time per Console load number: requests per minute,
  error rate (5xx share over 5 minutes), users active in 24 hours, jobs waiting and failed, AI calls (`sum()`, both
  backend and worker publish them), storage (database + objects), last Jira synchronisation per `sync` (users,
  projects): age = `time()` - last success, result = last success against last failure.
- `GRAFANA_TENANT_DASHBOARD_URL` = `https://grafana.<base>/d/tenant-load?var-workspace={siteName}`: add it to
  `infra/staging.env.example`. `.env.example` already has the name and the backend already reads it.
- Sign-in (D6): the client `grafana` already exists (#434) in `infra/keycloak/realm-tsolve-ops.json` and
  `infra/keycloak/staging/realm-tsolve-ops.json`, with the redirect `.../login/generic_oauth`; no realm file changes.
  Its secret `GRAFANA_OIDC_CLIENT_SECRET` is given to no container yet: pass it to `keycloak` (required, `:?`) and to
  `grafana`, add the name to `staging.env.example` and `.env.example`, and blank it in the backend's
  `x-no-unrelated-secrets` list. `infra/tests/data-plane.test.sh` writes env fixtures and needs the new name.
  `deploy.sh` fails while a template name is missing from the server `.env`; `infra/README.md` section 13 lists the
  names to add before the merge.
- Grafana generic OAuth against the realm; `role_attribute_path` built at container start from
  `PLATFORM_OPERATOR_EMAILS` (allow-listed email with `email_verified` true → `Viewer`, else no role) with
  `role_attribute_strict = true`, so any other email is refused. Grafana has no separate "require a verified email"
  setting, so the check is part of the expression. Anonymous access off.
  `GF_AUTH_DISABLE_LOGIN_FORM: ${GRAFANA_DISABLE_LOGIN_FORM:-true}`. A realm that cannot be reached leaves the sign-in
  failing with no dashboard.
- `docs/runbooks/grafana-operators.md`: the Operator steps (add an email, restart Grafana) and the break-glass steps
  for the Grafana admin (`GRAFANA_DISABLE_LOGIN_FORM=false` from the server).
- **Not in this PR:** the Caddyfile and `GRAFANA_BASIC_AUTH_HASH` stay (D5). A small follow-up PR removes them after
  the sign-in is seen working on staging; it takes the test "no basic-auth line for `grafana.`", completes AC-016.10,
  and must keep `header_up -Authorization` or set `GF_AUTH_BASIC_ENABLED=false` (else the admin password can be guessed
  from the internet). BUG-482 stays Open until then.
**Edge rows:** #109 (an allow-listed email not verified → refused; Google sign-in cannot produce it here, because the
realm trusts the brokered email, so it is tested on the expression), #110 (`PLATFORM_OPERATOR_EMAILS` empty → nobody
signs in; the Grafana admin is kept for break-glass from the server only), #111 (a metric not yet published by another
module → panel shows "No data").
**Tests (about 10 checks, bash and Docker only, run in the CI infra job; no scripted login):**
- `infra/tests/grafana-dashboard.test.sh` (AC_016_9): the JSON parses with uid `tenant-load`; the variable `workspace`
  comes from `tsolve_workspace_info`; one panel per load number, and the file is mounted; the URL template in
  `staging.env.example` contains `{siteName}` and names this dashboard.
- `infra/tests/grafana-sso.test.sh` (AC_016_10, AC_016_11): the output of `grafana-oauth.sh` (two emails, lower-cased;
  an empty list gives no role; a quote or a bad entry is rejected; `email_verified` is in the expression); the compose
  settings (strict, anonymous off, login form off; the secret reaches Keycloak and Grafana).
**Manual staging steps** (record the results in the PR):
1. Before the merge: add `GRAFANA_OIDC_CLIENT_SECRET` to the server `.env`; check the Operator's email is in
   `PLATFORM_OPERATOR_EMAILS`, the Google OAuth client has the redirect URI
   `https://login.<base>/realms/tsolve-ops/broker/google-operators/endpoint`, the consent screen allows the account, and
   DNS resolves `grafana.<base>`.
2. The realm client. The import is `IGNORE_EXISTING`, so the running realm probably has no `grafana` client. Check:
   `curl -s -o /dev/null -w '%{http_code} %{redirect_url}\n' "https://login.<base>/realms/tsolve-ops/protocol/openid-connect/auth?client_id=grafana&response_type=code&scope=openid%20email&redirect_uri=https%3A%2F%2Fgrafana.<base>%2Flogin%2Fgeneric_oauth&code_challenge=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA&code_challenge_method=S256"`
   (302/303 to `.../broker/google-operators/login` = present; 400 = missing or wrong redirect URI). Missing: create it
   by hand in the Admin Console (SSH tunnel) with the values from the staging realm file and the new secret. Present:
   set its secret to the new value. Never delete the realm.
3. After the merge: CD does not start the monitoring overlay; run the command of `infra/README.md` section 13 step 2.
4. An allow-listed Operator signs in and the panels show bluefin data; an email outside the list is refused; with
   Keycloak stopped the sign-in fails and shows no dashboard (start Keycloak again).
**Files:**
- Create: `infra/monitoring/dashboards/tenant-load.json`, `infra/monitoring/grafana-oauth.sh` (builds the role path),
  `docs/runbooks/grafana-operators.md`
- Modify: `infra/compose.monitoring.yml`, `infra/compose.staging.yml`, `infra/staging.env.example`, `.env.example`,
  `infra/README.md` (section 13), `.github/workflows/ci.yml` (run the two new scripts next to
  `monitoring-config.test.sh`)
- Test: `infra/tests/grafana-dashboard.test.sh`, `infra/tests/grafana-sso.test.sh`,
  `infra/tests/data-plane.test.sh` (env fixtures)
**Dependencies:** Tasks 25, 32; the identity owner (Phạm Tùng Dương) reviews the client as created on staging and the
secret wiring.
**Estimated size:** medium (about 6 production files, about 10 tests)
**Done when:** the CI checks pass, and on staging an Operator signs in through `tsolve-ops` and sees bluefin's
dashboard, the refused and Keycloak-down cases are recorded in the PR (basic authentication still in front).

---

## Task 34: Tenant alerts: stale synchronisation and jobs piling up — KAN-525

**Story:** STORY-016
**Feature:** tenant-alerts
**Assignee:** Trần Trung Hiếu (KAN-518); Jira sub-task KAN-525
**After this task you can:** see "Workspace jobs piling up" reach the alert channel when more than `ALERT_JOBS_WAITING`
jobs wait for `ALERT_JOBS_WAITING_MINUTES` in an Active staging Workspace, and see it resolve once they drain; suspend
the Workspace and see no alert.
**Covers:** AC-016.12, AC-016.13, AC-016.14.
**Design:** Issue Assist redesign (WP-11) — Tenant alerts; decision D7.
**Description:** Prometheus recording rules in `infra/monitoring/rules/tenant.yml` (D7): `tsolve:workspace_sync_stale`
(per `workspace` and `sync`, the age of `tsolve_jira_sync_last_success_timestamp_seconds` above
`ALERT_STALE_SYNC_HOURS`, joined with `tsolve_workspace_info{status="ACTIVE"}`), `tsolve:workspace_jobs_piling`
(`tsolve_workspace_jobs_waiting` above `ALERT_JOBS_WAITING`, same join, held for `ALERT_JOBS_WAITING_MINUTES` in the
rule). Grafana-managed alerts in `infra/monitoring/alerts.yml`, "Workspace not
synchronising" (labels: site name, sync, age) and "Workspace jobs piling up" (site name, number; `for` = 0s) on
the recording-rule series, to the channel of KAN-20, resolving when the series is gone. The committed rules file holds
the defaults 24, 100, 15; `infra/monitoring/tenant-rules.sh` rewrites them from `.env` when Prometheus starts (compose
gives the defaults; a bad value falls back to the default and minutes below the gauge refresh interval are raised to it,
with a warning).
**Edge rows:** #112 (a Workspace never synchronised: no success timestamp → no alert; the Console shows it), #113 (the
Workspace is suspended while an alert fires → resolves), #114 (the gauge refresh of Task 32 against the wait in the
recording rule: the 15-minute wait spans at least one refresh).
**Tests (about 8 checks):** `promtool test rules infra/monitoring/rules/tenant-test.yml`: stale 25 h → fires, 23 h → not
(AC_016_12); 101 waiting for 15 minutes → fires, for 14 → not (AC_016_13); Suspended → none, condition gone → resolved
(AC_016_14); `infra/tests/monitoring.test.sh` on staging: the jobs alert fires once on the channel with test jobs and
resolves (DoD).
**Files:**
- Create: `infra/monitoring/rules/tenant.yml`, `infra/monitoring/rules/tenant-test.yml`,
  `infra/monitoring/tenant-rules.sh`
- Modify: `infra/compose.monitoring.yml`, `infra/monitoring/alerts.yml`, `infra/monitoring/prometheus.yml`,
  `.env.example`, `infra/staging.env.example`, `.github/workflows/ci.yml`
- Test: `infra/tests/monitoring.test.sh`, `infra/tests/monitoring-config.test.sh`
**Dependencies:** Tasks 25, 32; the sync metrics of `identity` and `project-integration` for AC-016.12 to fire on real data.
**Estimated size:** small
**Done when:** the `promtool` tests pass and the jobs alert has fired once on staging.

---

## Task 35: Restore one Workspace with its Admin's consent — KAN-526

**Story:** STORY-017
**Feature:** workspace-restore
**Assignee:** Trần Trung Hiếu (KAN-518); Jira sub-task KAN-526
**After this task you can:** suspend a staging Workspace, run `infra/ops/restore-workspace.sh --site acme --snapshot <id>
--consent-ref MAIL-2026-12-10`, and see its data as of the snapshot, the Workspace still Suspended, a
`WORKSPACE_RESTORED` entry in its Audit Log and one Operator Audit entry; run it on an Active Workspace and see it refused.
**Covers:** AC-017.1, AC-017.2, AC-017.3, AC-017.4, AC-017.5, AC-017.6, AC-017.7, AC-017.8.
**Design:** Issue Assist redesign (WP-11) — Restore one Workspace; decision D4.
**Description:** Split as D4: the shell script `restore-workspace.sh` checks `--consent-ref` (missing or blank → refused,
nothing touched); runs the backend's `ops` profile `restore-preflight --site` (Workspace known and Suspended, else
refused; prints the database name and Workspace id, no password); `restic` restores the Workspace's dump and prefix
copy from the snapshot to a temporary directory (no dump of that Workspace → refused); terminates the Workspace's
connections and runs `pg_restore --clean --if-exists` into the same database as the owner user (a `postgres:16` client
container on the stack network); `aws s3 sync --delete` copies the prefix back to `<workspaceId>/`; then `ops`
`restore-finish --site --snapshot-time --consent-ref`: apply the tenant changelog as the owner user, check
`tenant_identity` holds the Workspace's id (else fail), write `TenantAuditLog.record("WORKSPACE_RESTORED", actor,
detail)` inside `runIn` (detail: snapshot time and consent reference), then the Operator Audit entry through
`OperatorAuditTrail` (Task 29). A failing step names itself, keeps the snapshot files, leaves the Workspace Suspended,
exits non-zero; a failed Audit Log write says "restored but not recorded" and exits non-zero. The catalog row's
connection data is never changed. Port `TenantAuditLog` declared in `vn.tsolve.platform.service` (implemented by
`dashboard-audit`); the `ops` profile's start-up check names it. Runbook `docs/runbooks/restore-workspace.md`: getting
the written consent of an Active Admin, the consent reference, the run, re-running after a failure.
**Edge rows:** #115 (the Workspace reactivated in the Console between preflight and restore → finish refuses and says
so), #116 (snapshot older than the current tenant changelog → the changelog brings it forward), #117 (no password, key
or email printed or logged).
**Tests (about 10):** `RestoreOpsIT` (doubles for the two audit ports): preflight refuses Active and unknown (AC_017_3);
finish migrates, checks `tenant_identity`, writes one Audit Log entry inside `runIn` and one Operator Audit entry
(AC_017_1, AC_017_4); Audit Log failure → non-zero, "not recorded", Workspace Suspended (AC_017_5); a wrong
`tenant_identity` → fails, Suspended (AC_017_6); output and logs hold no password or email (AC_017_8);
`infra/tests/restore-workspace.test.sh` on the local stack with a real backup of Task 24: missing consent → refused
(AC_017_2); snapshot without the Workspace → refused (AC_017_3); a full restore changes only that Workspace's database
and prefix (AC_017_1); the runbook exists and names the consent steps (AC_017_7).
**Files:**
- Create: `infra/ops/restore-workspace.sh`, `docs/runbooks/restore-workspace.md`,
  `backend/src/main/java/vn/tsolve/platform/service/TenantAuditLog.java`,
  `backend/src/main/java/vn/tsolve/platform/seed/RestoreOpsCommands.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/seed/OpsRunner.java`, the start-up check class
- Test: `backend/src/test/java/vn/tsolve/platform/RestoreOpsIT.java`, `infra/tests/restore-workspace.test.sh`
**Dependencies:** Tasks 24 (the backup format), 9, 29; `dashboard-audit`'s `TenantAuditLog` for the real run.
**Estimated size:** medium
**Done when:** one Suspended staging Workspace has been restored and its Audit Log shows the entry (DoD).

---

## Task 36: Make Workspace creation work from the Platform Console — KAN-534

**Story:** STORY-013
**Feature:** console-workspace-create
**Assignee:** to be decided by Hiếu or the PM (planned in KAN-534 by Anh Tran Hai, KAN-518, WP-11)
Unblocks: platform-console Task 13 (KAN-535)
**After this task you can:** call `WorkspaceProvisioning.create(siteName, email, googleDomain, companyName)` from
the Console process outside the Sign-up claim transaction and get the new Active Workspace's id and site name.
**Covers:** AC-013.13 (Console caller), AC-013.15 (Console startup), AC-013.1, AC-013.22, AC-013.24 (through the
shared service), AC-013.6 and AC-013.23 (failure and undo). Preserve AC-013.17, AC-013.18 and AC-013.20.
**Design:** Master design, Provisioning and WP-11 Provisioning (Tasks 7a, 7b). See
[KAN-534 gap list](kan-534-workspace-create-gaps.md).
**Description:** Platform Task 36 owns the `console` Spring profile and the Console port check (Hiếu, D2, 2026-12-21).
D2 supersedes Q3 in `identity/design.md:752-753`, which still assigns the profile to identity Task 29.
Create the profile for a separate Console process (identity AC-001.61, `identity/spec.md:242`).
Move `ConsoleProvisioningConfig` from `!dev & !ops & !worker` to `console` (`ConsoleProvisioningConfig.java:22-24`).
Wire the database provisioner alongside the migrator. Reuse the owner setup from `OpsProvisioningConfig` without
starting the ops runner. Enable the real Keycloak adapter in `console` as well as `ops` when all three values are set
(`ProvisioningWiring.java:38-41`). Store the returned Organization id. Keep creation beans
and Keycloak provisioning secrets out of the Workspace web process; it keeps the database owner credentials
(AC-008.4). Preserve status actions and dev reads.

Run the Console part of `ProvisioningPortsCheck` under `console`. Fail startup and name the missing port if
`FirstAdminCreator` or `InvitationJobQueue` is absent. Keep the existing `ops` checks, including its audit port.
Update the old ownership notes in `ProvisioningPortsCheck.java:13-14` and `ProvisioningPortsCheckTest.java:24-25` (Q4).
Reuse the existing refusal fields (`siteName`, `googleDomain` with MSG138, `email` with MSG155), step 4 race
handling, compensation and invitation queue (AC-013.3, AC-013.5, AC-013.19, AC-013.25). Task 13 owns Sign-up state,
HTTP responses, Operator Audit, rejection and timeout reconciliation. It can compare the domain on the summary
returned by `WorkspaceCatalog.findBySiteName`.

**Step reporting (Hiếu, D1, 2026-12-21):** On a technical failure, `create` throws `WorkspaceCreationFailedException`
after undo. Its `int step()` returns the failed step (1–6). Step 0 covers the checks before step 1
(`WorkspaceProvisioningService.java:83-91`). There is nothing to undo at step 0. Keep field-specific refusals
separate and preserve suppressed undo failures. Replace the step text in `IllegalStateException`
(`WorkspaceProvisioningService.java:146-158`). Both the Console and `OpsRunner` read `step()` from the exception.
Remove the message parser in `OpsRunner.java:34,121-134`.

**Edge rows:** #64 (missing Console port), #57 (undo on failure). Reuse the existing tests for #58 and #118 (races)
and #60 (invitation failure after commit).
**Tests (about 5):** `createsFromConsole_AC_013_13_AC_013_1_AC_013_22_AC_013_24` calls the configured service
against PostgreSQL with a real database provisioner, checks the Active summary, Organization and first Admin ids
and one invitation after commit. `missingConsolePortNamesIt_AC_013_15` omits each port in turn.
`onlyConsoleCanCreateOverHttp_AC_013_20` checks that only an allow-listed Operator on `admin.` can reach creation
over HTTP. Check that the Workspace web context has no creation beans.
`failedSignInUndoesCreation_AC_013_6_AC_013_23` checks sign-in removal, no remaining rows, database or role and no
invitation. Assert that `WorkspaceCreationFailedException.step()` returns 5 after undo. Force a technical failure
before step 1 and assert that the same type reports 0. Update the shared service tests to assert `step()`.
Rerun `WorkspaceProvisioningIT`, `WorkspaceProvisioningRulesIT` and `OpsRunnerIT` for the shared behavior.
**Files:**
- Create: `backend/src/main/resources/application-console.yml` (`console` profile),
  `backend/src/main/java/vn/tsolve/platform/exception/WorkspaceCreationFailedException.java`,
  `backend/src/test/java/vn/tsolve/platform/ConsoleWorkspaceCreateIT.java`
- Modify: `backend/src/main/resources/application.yml`,
  `backend/src/main/java/vn/tsolve/identity/signin/port/ProvisioningWiring.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/config/ConsoleProvisioningConfig.java`,
  `backend/src/main/java/vn/tsolve/platform/config/OpsProvisioningConfig.java`,
  `backend/src/main/java/vn/tsolve/platform/config/ProvisioningPortsCheck.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/service/impl/WorkspaceProvisioningService.java`,
  `backend/src/main/java/vn/tsolve/platform/seed/OpsRunner.java`
- Test: `backend/src/test/java/vn/tsolve/platform/ConsoleWorkspaceCreateIT.java`,
  `backend/src/test/java/vn/tsolve/platform/WorkspaceProvisioningIT.java`,
  `backend/src/test/java/vn/tsolve/console/config/ConsoleProvisioningConfigTest.java`,
  `backend/src/test/java/vn/tsolve/platform/config/ProvisioningPortsCheckTest.java`
**Dependencies:** Task 27 and iteration 1 Tasks 7a, 7b, 8a and 9. Reuse identity's Keycloak adapter
(identity AC-001.60, AC-001.61) and `FirstAdminCreator`.
**Estimated size:** medium
**Done when:** `console` completes a real create without `ops`. Missing ports stop startup by name.
The Workspace web process has no creation beans and Workspace web requests cannot reach creation.
`WorkspaceCreationFailedException.step()` reports 5 after sign-in undo and 0 for a technical failure before step 1.
The shared service and ops regression tests pass.

---

## Task 37: Run the Platform Console as its own `console` service — KAN-600

**Story:** STORY-009
**Feature:** console-service
**After this task you can:** on staging, sign in on `admin.`, approve a Sign-up, suspend and reactivate a Workspace,
with every `/api/*` request answered by the `console` container.
**Covers:** AC-009.11; keeps AC-009.2, AC-009.5, AC-009.12 and AC-008.4; AC-013.15 (Console start-up). Also
platform-console AC-008.1, AC-008.2, AC-008.3, AC-009.2 and AC-004.7, and identity AC-001.61.
**Description:** A `console` service in the staging Compose file runs the backend image with the `console` profile
(Task 36) and `TENANT_DB_POOL_MAX: "2"`; only it (and `ops`) gets the Keycloak provisioning and Google credentials.
Caddy sends `/api/*` on `admin.` to it. The local stack gets no `console` service.
- Jobs: `application-console.yml` sets `outbox-enabled: true` (suspend and sign-up emails) and turns four jobs off with
  their existing settings; `signupCodeCleanupJob` and `WorkspaceGaugeCollector` are off by a profile condition.
  `ProvisioningTimeoutJob` runs in the web process and in the Console.
- BUG-539: add the suspend, reactivate and invitation paths with `{workspaceId}` to `SessionConfig.consolePaths()`.
- CD: `deploy.sh` adds `console` to the `up` line only when `config --services` lists it, so a rollback to a commit
  without the service still deploys.
**Out of scope:** monitoring of the Console (platform AC-016.8, AC-016.15): a follow-up task with its own spec change.
A local-stack `console` service.
**Edge cases** (numbers as used in the test names, local to this task): 1 a wrong method, path, host or role on the
three actions is refused; 2 a Console endpoint missing from the allow-list fails a test; 3 the Console runs none of the
six jobs; 4 the web process still runs them; 5 no other host reaches the Console; 6 CD updates `console`; 7 a commit
without the service still deploys.
**Tests (13; 1, 3, 5, 6, 8, 10, 11 are red first, the rest are guards):**
- `SessionConfigConsolePathsTest`: 1 `operatorReachesTheWorkspaceActions_AC_008_1_AC_008_2_AC_009_2_BUG_539`,
  2 `workspaceActionsRefuseEverythingElse_AC_011_1_edge_1_BUG_539`,
  3 `everyConsoleEndpointIsOnTheConsoleList_edge_2_BUG_539`.
- `ConsoleStartupIT` (one context per profile): 4 `consoleStartsWithTheRealCreationPorts_AC_013_15_AC_001_61`,
  5 `consoleQueuesEmailInTheJobsOutbox_AC_008_3`, 6 `consoleRunsNoneOfTheSixJobs_edge_3`,
  7 `workspaceWebStillRunsTheSixJobs_edge_4`. Start with `--spring.config.location=classpath:/`, pass every variable
  (as `OpsStartupIT.variables`), use real Garage, and do not assert the Console path list
  (`ConsolePathsTestConfig` overrides it).
- `infra/tests/caddy-hosts.test.sh` (not in CI: run by hand, output in the PR): 8 `AC-009.11 /api/* on admin. reaches
  the console, every other path the web app`, 9 `AC-009.2 AC-009.5 AC-009.12 AC-001.61 edge 5 no other host reaches the
  console`; the `AC-016.8` checks also count the `console` stub.
- `infra/tests/data-plane.test.sh`: 10 `T25 AC-001.61 AC-008.6 the console service`; add `console` to the
  `backend worker` loops of T7, T21, T22, T24, of `monitoring-config.test.sh` (edge 132) and of `grafana-sso.test.sh`.
- `infra/tests/deploy-docker-config.test.sh`: 11 `KAN-600 edge 6 CD updates console with backend, worker and web`,
  12 `KAN-600 edge 7 a commit without the console service still deploys`.
- `TenantPoolRegistryTest`: 13 update `connectionBudgetStaysBelowMaxConnections_edge_15` (master design edge 15) to
  three processes (backend, worker, console at its own `TENANT_DB_POOL_MAX`) and 20 Workspaces.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/identity/session/SessionConfig.java`,
  `backend/src/main/resources/application-console.yml`,
  `backend/src/main/java/vn/tsolve/console/config/SignupCodeConfig.java`,
  `backend/src/main/java/vn/tsolve/platform/metrics/WorkspaceGaugeCollector.java`
- Modify: `infra/compose.staging.yml` (the service; correct the credentials comment and the connection budget comment),
  `infra/caddy/Caddyfile`, `infra/scripts/deploy.sh`, `infra/staging.env.example` (`# CONSOLE_MEM_LIMIT=1g` commented
  out, else CD stops; the Workspace count in the pool comment)
- Docs: `infra/README.md` (sizing, sections 8 and 12), the BUG-539 row in `docs/bug-log.md`
- Test: `backend/src/test/java/vn/tsolve/identity/session/SessionConfigConsolePathsTest.java`,
  `backend/src/test/java/vn/tsolve/console/ConsoleStartupIT.java` (new),
  `backend/src/test/java/vn/tsolve/platform/registry/TenantPoolRegistryTest.java`, the `infra/tests/` scripts above
**Deploy order:** 1 KAN-601 is merged. 2 Hiếu reinstalls `deploy.sh` on the VPS from the PR branch (with the old
script the merge sends `admin.` to a container that does not exist). 3 Merge; CD starts `console`. 4 Staging checks:
Operator sign-in, a real approve, suspend and reactivate with their emails, `dc ps` healthy with the new image, memory
and PostgreSQL connections in limits. The next production release gets the service too (same Compose file and script).
**Dependencies:** Task 36; platform-console Task 18 (KAN-601).
**Go-live gate:** KAN-601 (platform-console Task 18) is merged before KAN-600 is merged or live.
**Estimated size:** large (at the PR size limit)
**Done when:** the staging checks above pass.

---

## Task 38: Gauge `tsolve_jira_connected` — KAN-614 (PR 1)

**Story:** STORY-016
**Feature:** jira-connected-gauge
**Acceptance criteria:** AC-016.7; identity AC-013.26, AC-013.27
**Description:** Register the gauge of the metrics table from identity's `JiraConnectionReader` (design "KAN-614").
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/platform/metrics/WorkspaceGaugeCollector.java`
- Test names cite platform ids only: identity's ids restart there and `sdd.ts trace` would read them as platform's.
- Test: the existing gauge collector tests in `backend/src/test/java/vn/tsolve/platform/`
  - `publishesOneConnectedSeriesPerWorkspace_AC_016_7`
  - `aFailedReadLeavesOutOnlyThatConnectedSeries_AC_016_7`
  - `publishesNoConnectedGaugeWithoutTheReader_AC_016_7`
  - `connectedGaugeCarriesOnlyTheWorkspaceLabel_AC_016_7`
**Dependencies:** identity Task 67
**Visible result:** `/actuator/prometheus` of the backend lists `tsolve_jira_connected` per Workspace.
**Estimated size:** small

## Task 39: Creation time in `WorkspaceSummary` — KAN-614 (PR 3)

**Story:** STORY-004
**Feature:** company-creation-date
**Acceptance criteria:** AC-004.30
**Description:** Read `created_at` into `WorkspaceSummary.createdAt` (design "KAN-614").
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/platform/dto/WorkspaceSummary.java`, `backend/src/main/java/vn/tsolve/platform/registry/RegistryRepository.java`
- Test: the existing catalog tests in `backend/src/test/java/vn/tsolve/platform/`
  - `listedWorkspacesCarryTheirCreationTime_AC_004_30`
  - `aLookedUpWorkspaceCarriesItsCreationTime_AC_004_30`
**Dependencies:** none. Platform Console Task 25 uses it.
**Visible result:** none on screen until platform-console Task 25.
**Estimated size:** small

## Task 40: Grafana server administrator for the emails of `GRAFANA_ADMIN_EMAILS` — KAN-721

**Story:** STORY-016
**Feature:** grafana-server-admin
**Acceptance criteria:** AC-016.10, AC-016.11, AC-016.18
**Description:** Design, "Grafana (Task 33; ...; Task 40)": the script reads the second list and puts `'GrafanaAdmin'`
before `'Viewer'`; compose passes `GRAFANA_ADMIN_EMAILS: ${GRAFANA_ADMIN_EMAILS:-}` and sets
`GF_AUTH_GENERIC_OAUTH_ALLOW_ASSIGN_GRAFANA_ADMIN: "true"`. `staging.env.example` gets the name as a commented line, so
`deploy.sh` does not require it (decided in planning). The runbook says how to add and remove a server administrator.
No realm file changes.
**Files:**
- Modify: `infra/monitoring/grafana-oauth.sh`, `infra/compose.monitoring.yml`, `infra/staging.env.example`,
  `docs/runbooks/grafana-operators.md`
- Test: `infra/tests/grafana-sso.test.sh`
  - `expect_roles` learns the result `GrafanaAdmin`; add `GRAFANA_ADMIN_EMAILS` to the `unset` line
  - `AC-016.18 a verified email of the admin list gets GrafanaAdmin`: trimmed, any case, also when it is in both lists,
    and when the Operator list is empty
  - `AC-016.10 an Operator outside the admin list stays Viewer` (edge 124), also with the admin list unset (edge 126)
  - `AC-016.11 an email in neither list, or unverified, gets no role` (edges 124, 127)
  - `AC-016.18 a bad admin-list entry cannot widen access and is named in a warning` (edge 125)
  - the compose check now wants `GF_AUTH_GENERIC_OAUTH_ALLOW_ASSIGN_GRAFANA_ADMIN` = `true` (today it refuses `true`)
    and `GRAFANA_ADMIN_EMAILS` passed to `grafana`
**Manual staging steps:** add `GRAFANA_ADMIN_EMAILS=admin@tsolve.io.vn` to the server `.env`; check that the address can
sign in with Google and that the OAuth consent screen allows it; after the merge recreate `grafana` as in the runbook
(or confirm that CD applied it, AC-010.13); sign in and see the Server administration menu.
**Dependencies:** Task 33
**Visible result:** the listed email sees Grafana's Server administration; other Operators stay Viewer.
**Estimated size:** small

---

## Task 41: Name and report the provisioning steps (KAN-725, PR 1)

**Story:** STORY-013
**Feature:** provisioning-progress-report
**Acceptance criteria:** AC-013.32–AC-013.36
**Description:** `ProvisioningProgress` receiver on `create`, step and reason enums, the reason chosen before messages are stripped (a failed catalog or database write at steps 4 to 6, database down included, is `DATABASE_WRITE`), one log line per step start and end.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/service/ProvisioningProgress.java`, `backend/src/main/java/vn/tsolve/platform/dto/ProvisioningStep.java`, `backend/src/main/java/vn/tsolve/platform/dto/ProvisioningReason.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/service/WorkspaceProvisioning.java`, `backend/src/main/java/vn/tsolve/platform/service/impl/WorkspaceProvisioningService.java`
- Test: `backend/src/test/java/vn/tsolve/platform/service/impl/WorkspaceProvisioningProgressTest.java`
- Planned tests:
  - "namesTheStepsByNumber_AC_013_32"
  - "reportsEveryStepStartAndEnd_AC_013_33"
  - "failedInvitationQueueIsAFailedStep_AC_013_33"
  - "choosesTheReasonForEachFailure_AC_013_33"
  - "reportsNoErrorMessage_AC_013_33"
  - "reportsLeftoverWhenUndoFails_AC_013_34"
  - "throwingReceiverChangesNothing_AC_013_35"
  - "logLineCarriesReferenceStepAndOutcome_AC_013_36"
  - "logLineHoldsNoEmailOrMessage_AC_013_36"
  - "referenceIsTheWorkspaceIdWithoutAReceiver_AC_013_36"
**Dependencies:** none
**Visible result:** in the backend log, one line per step with `ref=`.
**Estimated size:** medium

---

## Task 42: Grafana view "Workspace creation log" (KAN-725, PR 2)

**Story:** STORY-013
**Feature:** creation-log-view
**Acceptance criteria:** AC-013.37
**Description:** Provisioned dashboard with a textbox variable `ref` and a logs panel, opening on `now-15d` with the lines oldest first; mount it; say in the runbook how to open it. Confirm staging items 1-3 of the design.
**Files:**
- Create: `infra/monitoring/dashboards/provisioning-log.json`
- Modify: `infra/compose.monitoring.yml`, `docs/runbooks/grafana-operators.md`, `.github/workflows/ci.yml`, `infra/README.md`
- Test: `infra/tests/provisioning-log.test.sh` (the file checks of the dashboard and its mount)
- Planned tests:
  - "AC_013_37 dashboard has uid tsolve-provisioning-log and filters ref="
  - "AC_013_37 compose mounts the dashboard"
**Dependencies:** Task 41
**Visible result:** on staging, an Operator opens the view and sees the lines of one reference id.
**Estimated size:** small
