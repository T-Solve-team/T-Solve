---
module: platform
date: 2026-11-04
total_tasks: 32
owner: Dev
iteration: 1
---

# Tasks: platform — iteration 1 (local stack, Workspaces and the staging demo of 15/11; DevOps Phase A)

Spec: `artifacts/03-modules/platform/spec.md` · Design: `artifacts/04-plans/platform/iteration-1/design.md`
(master: `artifacts/04-plans/platform/design.md`).

Rewritten on 4/11 for the multi-tenant HLA (database per Workspace, Registry, Jobs database, row guard, Garage, Redis,
provisioning service; KAN-98). Task numbers are shared with iteration 2 (Tasks 23–26 are there). Backend tests name the
criterion: `…_AC_002_13`; infrastructure checks are scripts in `infra/tests/*.test.sh` whose log lines start with the AC
id. "Edge #n" refers to the Edge Cases table of the design.

**Size rule:** each task fits one QA card and one developer card, about 8 production files and 12 planned tests at most;
a bigger one is split here.

**Order rule (feedback first):** a task that a person can see or try comes before plumbing. Each task names "After this
task you can …"; a plumbing task names the visible task it serves.

**Wave order (Hiếu, 22/11; KAN-384; replaces the old sequence for Tasks 3–10):** multi-tenant support comes first, and
it is tried on staging instead of the local stack — the staging site `bluefin` (slug in `infra/scripts/deploy.sh`,
domain `bluefin.tsolve.io.vn`). The local stack (Task 11), the wildcard DNS (Task 14) and the GHCR part of Task 2 wait.
Items of one wave run in parallel; "after" names the items that must be on `main` first.
- **Wave 1.** (1) Task 6a-1, one Workspace holder (KAN-384), then Task 6a-2, the Workspace fallbacks removed (KAN-385;
  after 6a-1 is merged; it can overlap with item 2) — nothing visible; staging smoke only: after 6a-1 sign in on
  bluefin, a wiki upload, a tracker suggestion job; after 6a-2 also a review email queued. (2) Task 3a, the Registry
  database (KAN-251; Task 3b is its staging script), with the local init-script part of Task 1 and a one-off staging script (the init script runs only
  on an empty volume) — `psql` shows `tenant_workspace` and `workspace_email`, locally and on staging.
- **Wave 2.** (3) Task 5, the row guard built and tested, not switched on (KAN-253; after item 2) — nothing changes on
  staging; `RowGuardIT` and `ConventionGuardIT` pass. (4) Task 4, the catalog with bluefin adopted (KAN-252; after
  items 1 (both 6a-1 and 6a-2) and 2), planned on 24/11 as four tasks, merged and deployed in this order: 4a-1 the catalog
  (`WorkspaceCatalog`, nothing visible), 4a-2 bluefin adopted (one Registry row copied from the env file and the tenant
  `workspace` table; wiki files open), 4b sign-in, Jira App and `/me` read the catalog (`NoWorkspaceLookup`,
  `ConfigJiraWorkspaceLookup`, `StubWorkspaceStatusLookup` go), 4c the worker reads the catalog (`worker-mock` goes) —
  bluefin still signs in, answers Jira App calls and runs its jobs, now found through its Registry row.
- **Wave 3** (both after items 1 and 4). (5) The rest of Task 6, as two tasks merged and deployed in this order: 6-1,
  the background database work bound to a Workspace (new sub-task), then 6-2, the routing `DataSource` and the
  per-Workspace pools (KAN-254) — nothing visible on staging (bluefin keeps its one database); `TenantRoutingIT` shows
  two databases.
  (6) The rest of the web resolver, Task 10 (KAN-258): `MSG151` / `MSG150` before `MSG07`, anonymous site requests
  bound (10a) — on staging an unknown site answers 404 `MSG151`. `TenantIsolationIT` (10b) needs item 5's two
  databases, so it merges after item 5.
- **Wave 4** (after waves 2 and 3). (7) The row guard switched on for bluefin on staging, a task planned when wave 3 is
  merged (no number yet): backup first; new owner and runtime roles (the app user owns the database today,
  `infra/postgres/init/10-tsolve-dbs.sh:14`); the `tenant_identity` row; the policies; the one-row `workspace` table
  (`035-workspace-info.sql`, primary key `workspace_id`) on the allow-list — bluefin works as before, and `psql` as the
  runtime user with no tenant setting sees no row. Before FORCE: re-check the Task 4a-2 adopt script's read of the tenant
  `workspace` row (jira_site_address, jira_cloud_id) — with the guard forced and no tenant bound, it reads 0 rows and
  bluefin would silently get no Jira site. Also here: bluefin's Registry `db_user` is still staging's app user, which owns
  the tables (Task 6-2 routes with the row as it is, so AC-001.32 stays unmet on staging until this task): create
  bluefin's runtime user and update the row (password re-encrypted) before the guard is switched on.
- **Before wave 5** (Hiếu; KAN-475). Task 11a, the startup migrator, split out of Task 11: before Tasks 7 – 10 and 12
  (provisioning, KAN-255 – 257 and 260, is cut for now); it blocks the second staging Workspace `northwind` (KAN-97).
- **Wave 5.** (8) Task 7 (7a and 7b since 06/12; WP-11 order: Task 27 first, see iteration 2), provisioning, in parallel with the rest of `identity` KAN-247 (identity Task 14) — plumbing
  for items 9 and 10; (9) Task 8a, the invitation queue on the worker's web job queue, and Task 8b, the real invitation email; (10) Task 9, the ops script — create a Workspace by hand on
  staging; then Task 12, the demo seed — a second Workspace on staging.
- **Separate lane:** the Jira App Tasks 18–21, after items 4 and 5. Not reordered: Tasks 1, 2, 11, 13–17 and 22–24.

**Other modules (blockers, not tasks of this module):**
- `identity` (KAN-247) implements `FirstAdminCreator`. `InvitationJobQueue` is implemented in `platform` on the worker's
  `WebJobQueue` (decision of 14/12, KAN-256; the first version of 4/11 used a JobRunr storage of its own): it is Task 8a
  here, and the real email of the job is Task 8b (`platform` owns the handler; `identity` implements a new
  `AccountEmailLookup`). Task 7 declares both ports and tests with doubles in test sources only. Tasks 9, 12 and 15 start
  the real backend in the `ops` / `seed` profile, which refuses to start without both beans (AC-013.15), so they wait for
  Task 8a and for `identity` KAN-247.
- `docker-compose.yml` and `.env.example` are edited by Tasks 1, 6a-2, 10, 11, 14, 16 and 19 here (Tasks 14 and 19 only add names to `.env.example`; Task 6a-2 only removes names), by Task 6-2 (`.env.example`, `TENANT_DB_*`) and by `identity` Task 10 (Redis
  host, session variables): rebase on each other's branch and do not overwrite another module's variable.
- The Spring Boot bump to 3.5.x (DevOps A2) is not a task of this module.

---

## Task 1: Local data plane: PostgreSQL roles and databases, Redis, Garage — KAN-249

**Story:** STORY-008, STORY-001
**Feature:** local-data-plane
**Assignee:** Trần Trung Hiếu (KAN-94); Jira sub-task KAN-249
**After this task you can:** start the local data plane with the command of `infra/README.md`, open `psql` and list the
app, Keycloak, Jobs, Registry and template databases, and see the private bucket in Garage.
**Covers:** AC-008.10, AC-008.11, AC-008.6 (data-plane part), AC-001.26 and AC-001.33 (each database user connects to
its own database only), AC-001.32 (the app, Keycloak, Jobs and Registry users are neither superuser nor `BYPASSRLS`),
AC-007.15 (private bucket), AC-010.11 (the limits and health checks of staging Redis and Garage; Task 13 checks them on
the server).
**Design:** Roles and grants; Redis; Infrastructure (`db-init`, Garage, local ports); Configuration; Key Decisions
(07/12).
**Two PRs (Hiếu, 07/12; Q10), merged in this order, one feature:** PR 1 PostgreSQL (it unblocks KAN-255), PR 2 Redis and
Garage. The feature stays open until PR 2 is merged.
**Common to both:** `DB_NAME`, `DB_USER` and `DB_PASSWORD` stay and nothing that reads them changes (Q2);
`FILE_STORAGE_ROOT` and `TSOLVE_DATABASES` are in no compose or env file. `docker-compose.yml` publishes no port for
`db`, `redis` or `garage`; `compose.host-dev.yml` publishes them on `127.0.0.1` only and is on by default through
`.env.example` (Q3; Task 11 flips that default).
**Dependencies:** none (coordinate `docker-compose.yml` / `.env.example` with `identity` Task 10)
**Estimated size:** medium (each PR)
**CI (07/12; Q8, 10/12):** the role, grant and template checks are a backend IT (`DataPlaneRolesIT`, run by CI). From
PR 2, the `infra` job of `.github/workflows/ci.yml` also runs `data-plane.test.sh --static` (compose and file checks
only, no `.env`), and its filter adds `docker-compose.yml`, `compose.host-dev.yml` and `.env.example`. The runtime
checks are still run by hand and their output goes into the PR.

### PR 1: PostgreSQL roles and databases (`db-init`), local and staging

**After this PR you can:** run `docker compose up -d db db-init`, on an empty volume or on one that already has the
superuser `postgres`, open `psql` and see the owner role, the app, Keycloak, Jobs and Registry databases with their
users, and `tsolve_template` with `vector`.
**Description:**
- `infra/postgres/init/10-tsolve-dbs.sh` keeps its name and becomes idempotent: it creates a role, database, extension,
  grant or revoke only when missing and never changes an existing password. It creates what "Roles and grants" of the
  design lists, including `REVOKE CONNECT … FROM PUBLIC` (also on `postgres` and `template1`, with `CONNECT` on
  `postgres` granted to the owner). It reads the connection from the `PG*` variables, refuses to run when a required
  variable of the design's list is unset or empty and names it, stops on an existing T-Solve user that is `SUPERUSER` or
  `BYPASSRLS` (naming role and attribute), and prints no password (`\getenv`).
- `docker-compose.yml`: `db` has the superuser `postgres` with `POSTGRES_PASSWORD` from `.env` (Q5),
  `max_connections = 300`, the init folder mounted, no literal password and no published port; new one-shot `db-init`
  (same image and script, `PGHOST=db`, every `up`, after `db` is healthy); `keycloak` depends on it
  `service_completed_successfully`; `keycloak-db-init` is removed.
- `compose.host-dev.yml` (new): `127.0.0.1:5432` for `db`. `.env.example`: `POSTGRES_PASSWORD`, `DB_MIGRATION_USER`,
  `DB_MIGRATION_PASSWORD`, `JOBS_DB_NAME`, `COMPOSE_FILE=docker-compose.yml:compose.host-dev.yml` and
  `COMPOSE_PATH_SEPARATOR=:` (Decided in planning: the same two lines work on Windows and elsewhere), and the comments
  that name the removed service.
- Staging (Q7): `infra/compose.staging.yml` gets the same `db-init` (Keycloak, backend and worker depend on it) and the
  `DB_MIGRATION_*` names on `db`; `infra/staging.env.example` adds them and loses the `registry-db-init.sh` comment.
- `infra/README.md` (exists, the staging runbook): a local section (start command, variable table, the one-time
  `docker compose down -v`, the `COMPOSE_FILE` switch) and the staging lines that name `registry-db-init.sh`. The rule:
  a realm change goes into `infra/keycloak/realm-*.json`, never only into the database. Root `README.md` "Run locally"
  matches the new start command and users.
- `PostgresTestBase` (Q1): mounts the script, passes the new variables and exposes the owner user, its password and the
  template name `tsolve_template`.
- Removed: `infra/scripts/registry-db-init.sh`, `infra/tests/registry-db.test.sh` (their checks move below).
**Before the merge (Hiếu):** add `DB_MIGRATION_USER` and `DB_MIGRATION_PASSWORD` to the staging `.env` (CD fails on a
missing name). **After the deploy (Hiếu):** CD starts only backend, worker and web (`--no-deps`) and warns "Manual step
needed", so run `dc up -d --wait` once (`infra/README.md` section 12); `db-init` then runs on the existing volume.
**Local (every developer, once):** `docker compose down -v` (local data is lost; the realms are imported again; Q6). A
server volume is never reset.
**Edge rows:** #73, #74, #75, #14.
**Tests (`DataPlaneRolesIT` on `PostgresTestBase`, CI):** the owner role has `LOGIN`, `CREATEDB`, `CREATEROLE` and is
not superuser or `BYPASSRLS`; the four databases exist; `tsolve_template` has `vector` and the owner can create a
database from it; each of the four users connects to its own database and is refused on the others (AC-001.26,
AC-001.33); none is superuser or `BYPASSRLS` (AC-001.32); on `postgres` the owner connects and the app, Keycloak, Jobs
and Registry users are refused, and all of them are refused on `template1`; an existing user that is `SUPERUSER` or
`BYPASSRLS` stops the script, which names the role and the attribute. The other ITs on `PostgresTestBase` pass in CI.
**Tests (`infra/tests/data-plane.test.sh`, by hand):** an unset or empty required variable stops the script, which names
it and creates nothing (#73); an existing volume ends in the same state as a new one (#74); a second run, even with
other passwords, changes nothing and the first passwords still work (#75); no password in the output (#14); compose
wiring (no `ports:` on `db` in `docker-compose.yml`, every port of `compose.host-dev.yml` bound to `127.0.0.1`); the
compose files hold no password and `.env.example` no value for a credential (AC-008.6).
**Files:**
- Modify: `infra/postgres/init/10-tsolve-dbs.sh`, `docker-compose.yml`, `.env.example`, `infra/compose.staging.yml`,
  `infra/staging.env.example`, `infra/README.md`, `README.md`
- Create: `compose.host-dev.yml`
- Delete: `infra/scripts/registry-db-init.sh`, `infra/tests/registry-db.test.sh`
- Test: `infra/tests/data-plane.test.sh` (create), `backend/src/test/java/vn/tsolve/platform/DataPlaneRolesIT.java`
  (create), `backend/src/test/java/vn/tsolve/support/PostgresTestBase.java`
**Done when:** `data-plane.test.sh` passes on a new and on an existing volume, CI is green, and a developer can do the
walkthrough above from `infra/README.md` alone.

### PR 2: Redis volume and Garage, local and staging

**After this PR you can:** run `docker compose up -d redis garage garage-init`, see Redis and Garage healthy and
`garage-init` completed, and see the private bucket `FILE_STORAGE_BUCKET`; and, after the one-time switch below, see
staging run Garage from `infra/compose.staging.yml` with the files it already holds.
**Description:**
- `docker-compose.yml`: `redis` gets a named volume and loses its published port (pinned image, `appendonly yes`,
  `requirepass`, `noeviction` and health check are already there); `garage` (pinned `dxflrs/garage`, single node, data
  and metadata volumes, no published port); one-shot `garage-init`.
- `infra/scripts/garage-init.sh`, run by `garage-init` in its own small container with curl and a shell (the Garage
  image has none), calls Garage's Admin API v2 on the internal network (Q8). Each step checks first: assign and apply
  the layout only if the node has no role; create the private bucket if missing (no anonymous access, no website);
  import the key `FILE_STORAGE_ACCESS_KEY` / `FILE_STORAGE_SECRET_KEY` if missing; allow it read and write on that
  bucket only. It exits non-zero on any failure.
  - An existing key whose stored secret differs from `FILE_STORAGE_SECRET_KEY` (read with
    `GetKeyInfo?showSecretKey=true`, compared in the shell, never echoed, no `set -x`) stops it: non-zero exit naming the
    variable and the key id, nothing changed (Q1).
  - An existing key ends with exactly read and write on that bucket: owner, rights on any other bucket and
    `createBucket` are removed, and each removed right is logged (bucket alias and key id, never a secret). The key and
    its files are kept (Q2).
  - Website access on an existing `FILE_STORAGE_BUCKET` is turned off and logged (Q3).
- `infra/garage/garage.toml`: no secret in the file (`GARAGE_RPC_SECRET`, `GARAGE_ADMIN_TOKEN` and
  `GARAGE_METRICS_TOKEN`, the `[admin]` `metrics_token`, come from the environment, Q9, G3); no `root_domain` in
  `[s3_api]`, so Garage reads the Workspace hosts as path-style (RESEARCH-005, Task 17). No port is published for the
  metrics; KAN-273 PR B reads them.
- `compose.host-dev.yml`: `127.0.0.1:6379` (Redis) and `127.0.0.1:3900` (Garage S3); never the admin or RPC port.
  `.env.example`: `GARAGE_RPC_SECRET`, `GARAGE_ADMIN_TOKEN`, `GARAGE_METRICS_TOKEN`, `GARAGE_CAPACITY` (Decided in
  planning: the name of the layout capacity). `infra/README.md`: the commands that generate the Garage key, secret and
  tokens, and the new rows.
- Staging (G1): `infra/compose.staging.yml` gets `garage` and `garage-init` (the same `infra/garage/garage.toml` and
  `infra/scripts/garage-init.sh` as locally), no `ports:`, with a health check and restart policy as the other services
  (`garage-init` is one-shot like `db-init`); backend and worker blank the three Garage secrets with the other
  unrelated secrets. Limits (Q6): `garage` has `mem_limit: ${GARAGE_MEM_LIMIT:-256m}` (the server's value today) and
  `cpus: ${GARAGE_CPUS:-1}`; `redis` gets `cpus: ${REDIS_CPUS:-1}` (its data is on `redis-data`, so the recreate loses
  nothing). `infra/staging.env.example` gets the Garage names (the four above, the `FILE_STORAGE_*` names it lacks,
  `GARAGE_MEM_LIMIT` and `GARAGE_CPUS`) and `REDIS_CPUS`, next to the `*_MEM_LIMIT` lines for the limits, with no value
  for a secret.
- `infra/scripts/deploy.sh`: `MANUAL_RE` adds `infra/garage/` and `infra/scripts/garage-init.sh`, because CD never
  reruns `garage` or `garage-init` (Q7).
- Staging data (G2, Q4): the server already runs Garage from the server-only file
  `/srv/tsolve/staging/garage/compose.garage.yml`. The new service reuses its keys and its volumes, declared
  `external: true` with the names `tsolve-staging_garage-meta` and `tsolve-staging_garage-data`, so a missing volume
  stops `up` instead of starting an empty store. The builder keeps the image version and `garage.toml` settings able to
  read the existing data (fixture `garage.staging-before.toml`).
- `infra/README.md`, staging: the one-time switch. First the checks: `docker volume ls` (the two names),
  `garage key info <FILE_STORAGE_ACCESS_KEY>` and `garage bucket info` (was website access on); stop and ask if the key
  has rights on another bucket, because `garage-init` removes them. Then stop and remove the old container but keep its
  volumes, start `garage` and `garage-init`, check the bucket and that an existing file opens. Never `down -v`; never
  `--remove-orphans` before the old container is dealt with; do not run the plain `dc up -d --wait` of section 12
  before the switch. For a new server: the two `docker volume create` commands.
**Before the merge (Hiếu):** add to the staging `.env` `GARAGE_RPC_SECRET`, `GARAGE_ADMIN_TOKEN`,
`GARAGE_METRICS_TOKEN`, `GARAGE_CAPACITY`, `GARAGE_MEM_LIMIT`, `GARAGE_CPUS`, `REDIS_CPUS` and the `FILE_STORAGE_*`
names it lacks, with the server's current values for the keys and secrets it already has (CD fails on a missing name).
**After the merge (Hiếu):** run the switch steps of `infra/README.md` once, checks first; CD does not start Garage.
**Edge rows:** #46 (bucket init fails → `garage-init` exits non-zero; that backend and worker then do not start is
checked in Task 11).
**Tests (`infra/tests/data-plane.test.sh`, 12 more checks, T13–T24, and the PR 1 checks T9–T11 extended):** the script
first requires Docker Compose >= 2.24 and fails with a clear message otherwise; the runtime checks use an isolated
project with `infra/tests/fixtures/data-plane.isolate.yml` (`container_name: !reset null`), and `garage` and
`garage-init` have no `container_name` (Q5). Redis refuses a client without the password, has
`noeviction` and keeps a key after the container is recreated (AC-008.10); no `ports:` on `redis` or `garage` in
`docker-compose.yml`, and `compose.host-dev.yml` binds only `127.0.0.1` and not the Garage admin or RPC port; the bucket
exists and an unsigned read gets 403 (AC-007.15); the imported key has exactly read and write on that bucket, no owner
and no `createBucket`; a second `garage-init` run changes nothing (key rights and website access included); a failing
step (wrong admin token) exits non-zero (#46); on a store set up as staging's today
(`infra/tests/fixtures/garage.staging-before.toml`, a key that also owns the bucket and reads a second one, website
access on), the extra rights and website access are removed and named in the output, the old object still reads, and a
different secret in the env stops the run with nothing changed (Q1–Q3); no run prints a secret; `garage.toml` and the
compose files hold no secret and `.env.example` and `infra/staging.env.example` no value for one (AC-008.6); the
metrics endpoint refuses a request without `GARAGE_METRICS_TOKEN` and answers with it; in
`infra/compose.staging.yml`, `garage` and `garage-init` have no `ports:`, `garage` has a memory limit, `cpus`, health
check and restart policy, `redis` has `cpus`, and the two Garage volumes are `external: true` with the server names;
`docker compose config` of the staging file passes with an env file holding the new names; the `MANUAL_RE` line of
`deploy.sh` matches `infra/garage/garage.toml` and `infra/scripts/garage-init.sh` and not `infra/scripts/deploy.sh`
(checked here, not in `deploy-docker-config.test.sh`; Q7). `--static` runs T14, T20, T21, T22, T23 step 1 (the toml
against the fixture) and T24, and CI runs it (Q8). The checks on the server itself stay in Task 13.
**Files:**
- Create: `infra/garage/garage.toml`, `infra/scripts/garage-init.sh`
- Modify: `docker-compose.yml`, `compose.host-dev.yml`, `.env.example`, `infra/compose.staging.yml`,
  `infra/staging.env.example`, `infra/scripts/deploy.sh`, `.github/workflows/ci.yml`, `infra/README.md`,
  `README.md`, `e2e/README.md`, `backend/AGENTS.md`, `docs/runbooks/chatbot-session-check.md`
- Test: `infra/tests/data-plane.test.sh`, `infra/tests/fixtures/garage.staging-before.toml` (create),
  `infra/tests/fixtures/data-plane.isolate.yml` (create)
**Done when:** `data-plane.test.sh` passes (both parts), its static part is green in CI, a developer can do the
walkthrough above from `infra/README.md` alone, and (after the merge) Hiếu has done the switch and a file stored before
it still opens.

---

## Task 2: CI for the backend and images on GHCR — KAN-250

**Story:** STORY-010
**Feature:** ci-images
**Assignee:** Trần Trung Hiếu (KAN-6, KAN-8, KAN-9); Jira sub-task KAN-250
**After this task you can:** open a pull request and see the `backend` check (`mvn -B verify`) beside the frontend one;
merge to `main` and find `tsolve-backend` and `tsolve-frontend` in GHCR tagged `sha-<commit>` and `staging`.
**Covers:** AC-010.1, AC-010.2.
**Design:** Infrastructure — Images; Key Decisions (P9).
**Description:** `backend` job in `ci.yml` (Temurin 21, Maven cache, `mvn -B verify` with Testcontainers; path filter
`backend/**`, `infra/postgres/**`). `backend/Dockerfile` + `.dockerignore` (Maven build stage, Java 21 JRE, non-root,
`HEALTHCHECK` on `/actuator/health`, `-XX:MaxRAMPercentage=75`). `images.yml` on `main`: build and push
`tsolve-backend` and `tsolve-frontend` (the `tsolve-caddy` job is added by Task 14) to `ghcr.io/<owner>`. Manual after the
merge (Hiếu): mark frontend, backend, PR title and gitleaks as required checks.
**Tests:** a pull request run shows the check; the image starts and answers `/actuator/health` (smoke step in
`images.yml`); a red backend test blocks the merge (manual check, recorded in the PR).
**Files:**
- Modify: `.github/workflows/ci.yml`
- Create: `.github/workflows/images.yml`
- Create: `backend/Dockerfile`, `backend/.dockerignore`
**Dependencies:** none
**Estimated size:** small
**Done when:** the PR of this task shows the backend check green and, after the merge, both images are in GHCR.

---

## Task 3a: Registry schema, password cipher and `registryDataSource` — KAN-251

**Story:** STORY-001
**Feature:** registry-db
**Assignee:** Trần Trung Hiếu (KAN-98); Jira sub-task KAN-251
**After this task you can:** start the backend against the compose stack of Task 1 with `REGISTRY_DB_URL` set and see
`tenant_workspace` and `workspace_email` created, empty, in `tsolve_<env>_registry` (`psql \dt`).
**Covers:** AC-001.15, AC-001.16, AC-001.17, AC-001.18 (Registry changelog), AC-001.19, AC-001.24, AC-001.25,
AC-001.27 (Registry part), AC-001.33 (the Registry changelog creates nothing in the Jobs database), AC-008.4 (the
Registry changelog applied at startup, the worker never runs Liquibase).
**Design:** Data Model — Tenant Registry DB; Key Decisions R1, R8; Configuration.
**Description:** `catalog/catalog-master.xml`, `C001-registry-tenant-workspace.sql` (table `tenant_workspace`, key
`workspace_id`), `C002-registry-workspace-email.sql` (table `workspace_email`); `PasswordCipher` (AES-256-GCM, 12-byte
nonce, Workspace id as associated data, `v1:` prefix, key `CATALOG_SECRET_KEY`; a fixed failure message with no secret,
no ciphertext and no cause chain); `RegistryDataSourceConfig` (`registryDataSource`, `registryTransactionManager`,
`JdbcClient`, Liquibase for the catalog changelog as the Registry user at startup of the web process). Decided in
planning: the Registry beans load only when `REGISTRY_DB_URL` is not blank (like `StorageConfig`); once it is set, a
missing or invalid `CATALOG_SECRET_KEY` refuses startup and names the variable; Task 5 drops the gate when routing makes
the Registry required. One Registry user, `REGISTRY_DB_USER`, owner of `tsolve_<env>_registry`, migrates and reads; a
DML-only runtime user is split off in Task 1's role work. The beans must leave Boot's primary `DataSource` and the
tenant `liquibase` bean in place (edge #72; see `EmailOutboxConfiguration`). `RegistryRepository` is Task 4's.
`PostgresTestBase` is a new JVM-shared holder (Testcontainers `pgvector/pgvector:pg16` running the real
`infra/postgres/init` script; the existing Jobs and tenant fixtures cannot be reused). Adds `spring-boot-starter-jdbc`
and the Testcontainers artifacts to `backend/pom.xml` if missing.
**Edge rows:** #13 (key missing → startup refuses; wrong key → only that Workspace fails), #14 (no password in any log
line; the log-capture test is finished in Task 6-2), #72 (the Registry beans leave the primary `DataSource` and the tenant
Liquibase in place).
**Tests (13):** `PasswordCipherTest` (4): round trip with a `v1:` value and no plaintext, a ciphertext copied to another
row does not decrypt, wrong key or tampered or malformed value refuses with a message holding no secret, missing or
invalid key names `CATALOG_SECRET_KEY` (AC-001.24, AC-001.25, Edge #13, #14); `RegistryChangelogIT` (9, through
`PostgresTestBase`): `tenant_workspace` columns, types, keys, unique and status check (AC-001.15), `workspace_email`
lower-case key and foreign key (AC-001.16), only the allowed tables (AC-001.17), empty tables and a second start changes
nothing (AC-001.19), nothing created in the Jobs database (AC-001.33), the web process applies the catalog changelog as
the owner at startup (AC-008.4, AC-001.18, AC-001.27), the Registry beans leave the primary `DataSource` and the tenant
Liquibase in place (Edge #72), the worker never runs the catalog changelog (AC-008.4), and a blank `REGISTRY_DB_URL`
leaves the Registry beans off (the gate).
**Files:**
- Create: `backend/src/main/resources/db/changelog/catalog/catalog-master.xml`, `C001-registry-tenant-workspace.sql`,
  `C002-registry-workspace-email.sql`
- Create: `backend/src/main/java/vn/tsolve/platform/registry/PasswordCipher.java`, `RegistryDataSourceConfig.java`
- Modify: `backend/pom.xml` (only if missing)
- Modify: `infra/postgres/init/10-tsolve-dbs.sh` (the Registry part: the Registry database and its owner user, for local
  and test)
- Modify: `backend/src/main/resources/application.yml`, `.env.example` (`REGISTRY_DB_*` and `CATALOG_SECRET_KEY`)
- Test: `backend/src/test/java/vn/tsolve/support/PostgresTestBase.java`
- Test: `backend/src/test/java/vn/tsolve/platform/registry/PasswordCipherTest.java`, `RegistryChangelogIT.java` (same
  package as the classes they test)
**Dependencies:** Task 1 (init script)
**Estimated size:** medium (8 production files, 13 tests)
**Done when:** the test classes pass in `mvn verify` and the walkthrough above shows the two tables; the web process
applies the catalog changelog at startup and the worker never runs Liquibase; a missing `CATALOG_SECRET_KEY` fails
startup naming the variable once `REGISTRY_DB_URL` is set.

---

## Task 3b: Registry database on the existing staging volume — KAN-386

**Story:** STORY-001
**Feature:** registry-staging-script
**Assignee:** Trần Trung Hiếu (KAN-98); Jira sub-task: new, key to be added later
**After this task you can:** run the staging script against the existing staging volume and see
`tsolve_staging_registry` and its owner user created (`psql \l`, `\du`), with the other databases untouched; running it
again changes nothing.
**Covers:** AC-001.15 (the Registry database exists on a volume made before Task 3a), AC-001.32 (the Registry user has
no superuser and no `BYPASSRLS`), AC-008.5 (the new variables are set where staging reads them).
**Design:** Roles and grants; Configuration; Infrastructure.
**Description:** `infra/scripts/registry-db-init.sh`, an idempotent one-off script: it refuses to run without
`POSTGRES_USER` and `POSTGRES_PASSWORD` (the superuser variables), creates `REGISTRY_DB_NAME` (default
`tsolve_staging_registry`) owned by `REGISTRY_DB_USER`, and that user (LOGIN, no superuser, no `BYPASSRLS`, no
`CREATEDB`, no `CREATEROLE`), on the EXISTING volume, because the init script runs only on an empty one. A second run
leaves an existing role as it is, never alters its password and never prints it. Local developers run the same script
against the local `db` (a runbook line in `infra/README.md`; no new compose file).
**Edge rows:** #73 (refuses without the superuser variables), #74 (creates the Registry on an existing volume with the
same end state as the init script), #75 (a second run changes nothing), #14 (no password in the output).
**Tests (4 checks, run by hand with Docker; the output goes into the PR):** `infra/tests/registry-db.test.sh`: S1 refuses
without `POSTGRES_USER` or `POSTGRES_PASSWORD`, naming it, and creates nothing (edge #73); S2 creates the Registry
database and user on an existing volume, the user has the right attributes and connects, the other databases are
unchanged, no password in the output (edge #74); S3 a second run, even with another `REGISTRY_DB_PASSWORD`, leaves the
database and role rows identical and the original password working (edge #75); S4 the end state equals that of the init
script on a fresh volume (edge #74).
**Files:**
- Create: `infra/scripts/registry-db-init.sh`
- Modify: `infra/compose.staging.yml`, `infra/staging.env.example` (`REGISTRY_DB_*` and `CATALOG_SECRET_KEY`)
- Modify: `infra/README.md` (runbook line for the script, staging and local)
- Test: `infra/tests/registry-db.test.sh`
**Dependencies:** Task 3a (the init script's Registry part and the variable names)
**Estimated size:** small (4 production files, 4 checks)
**Done when:** `bash infra/tests/registry-db.test.sh` passes S1–S4 and its output is pasted in the PR; staging still
starts after the script has run and the variables are set.

**Folded into `db-init` (Hiếu, 07/12; KAN-249):** Task 1 PR 1 removes `registry-db-init.sh` and `registry-db.test.sh`,
because the idempotent `10-tsolve-dbs.sh` now also runs on an existing volume. The checks of edges #73, #74, #75 and
#14 move to `infra/tests/data-plane.test.sh`. The text above records what Task 3b built.

---

## Task 4: The Workspace catalog, bluefin adopted, and every lookup reading the catalog (split into 4a-1, 4a-2, 4b and 4c) — KAN-252

Planned in two steps on 24/11 (KAN-252; step-1 questions Q1 to Q9 answered by Hiếu: Q1 to Q7 with the recommended
option, Q8 replaced, Q9 = A). Done as one task it would be about 17 production files and 40 tests, so it is four tasks.
They are merged and deployed **in this order**, so that the Registry row exists before anything reads it. Each is one QA
card and one developer card; 4a-1 stays on KAN-252 and branch `feat/KAN-252-platform-workspace-catalog`; 4a-2, 4b and 4c
get new Jira sub-tasks and their own branches (`<type>/KAN-<n>-platform-…`), created by the orchestrator. The adopt
script is its own task (4a-2) because 4a would otherwise hold 21 tests and 6 production files. A dependency line of another
task that says "Task 4" means 4a-1 to 4c unless it names one: Task 18 needs 4a-1 only; Tasks 6 and 10 need all four.

**Story:** STORY-004 (4a-1, 4b, 4c), STORY-001 (4a-2)
**Spec changed first (Change Mode, 24/11; Hiếu approves each before its code):** `platform` AC-004.29 and the contract
method `findActive()` (Q2); `worker` AC-002.11 and AC-003.2 retired, AC-002.12 reworded, AC-003.3 added (Q5);
`be-foundation` AC-003.7 retired (Q6). 4a-1 needs `sdd.ts approve platform`; 4b needs `sdd.ts approve be-foundation`;
4c needs `sdd.ts approve worker`.

**Decisions of the plan (design R17 to R20, Edge rows #76 to #85):** the adopt script is idempotent and runs once per
environment; its Jira site is copied from bluefin's own tenant `workspace` table, never typed (Q8); the lookups answer
empty when no Registry bean exists and the code gate stays (Q4; dropping it is a later task, see Task 6-2); no cache (Task 10 may add one); `dev`
keeps `DevWorkspaceLookup`; `MockWorkerTenantService` moves to test sources as `FixedWorkerTenantService` (Q7).

**Pre-deploy checklist (Hiếu, on the VPS, before 4a-2 is run; a checklist, not a blocker for coding):**
1. `TSOLVE_DEMO_WORKSPACE_ID` = field 3 of the old `TSOLVE_STUB_WORKSPACES` value (a UUID, not a secret);
   `REGISTRY_DB_*` and `CATALOG_SECRET_KEY` are set (Task 3b); `DB_NAME`, `DB_USER`, `DB_PASSWORD` are bluefin's.
2. Does bluefin's tenant `workspace` table have its row? (`select jira_site_address, jira_cloud_id from workspace;` in
   bluefin's database.) If yes, the script copies both Jira columns. If no, bluefin's row has no Jira site, and Jira App
   calls for bluefin stay refused until the Admin does Setup (UC-10; linking is Task 18).
3. Is `TSOLVE_STUB_JIRA_SITES` set on the VPS? If it is set **and** the tenant row is empty, the Jira App works today
   and stops working at 4b: run Setup before 4b, or accept it. Never hand-type a cloud id into the Registry (Edge #79).
4. `TSOLVE_STUB_WORKSPACE_READY` is `false` or absent (4b removes the stub; with `true` and the real lookup both
   present `/me` fails today).
5. Before 4c: the worker container has `REGISTRY_DB_URL` and `CATALOG_SECRET_KEY` (4b makes them required in compose).

**Stale mentions to update outside the code PRs (listed here, not edited):** `.env.example:76` (inside the
`TSOLVE_STUB_WORKSPACES` comment; part of 4b); `docs/bug-log.md:344` (leave it as it is, the bug row is history);
`harnessclaude/artifacts/04-plans/jira-app/iteration-2/design.md:92,154` and `04-plans/workspace/design.md:585` (design
files of other modules; edit them through their own plan flow after 4b merges); `04-plans/platform/iteration-1/design.md:64`
(done in this plan).

**Existing tests that name the removed stand-ins** (each goes in the card of the task that removes the stand-in; the
dev card runs `grep -rn` for each removed name over `backend/src/test` before it finishes):
- 4b: delete `identity/signin/port/NoWorkspaceLookupTest`, `jiraapp/service/impl/ConfigJiraWorkspaceLookupTest`,
  `common/session/StubWorkspaceStatusLookupTest`; update `identity/dev/DevWorkspaceLookupTest`,
  `identity/keycloak/ProvisioningProfileTest`, `identity/mock/MockUserListSeederTest`,
  `jiraapp/service/impl/JiraIssueAccessImplTest` (it builds `ConfigJiraWorkspaceLookup` at about line 133, in
  `aJiraAppCallBoundByItsCloudIdIsSeenByTheHolder_AC_002_12`), `search/list/repository/TicketListRepositoryIT`
  (`TSOLVE_STUB_WORKSPACES`), `platform/NoWorkspaceFallbacksTest`. No change: `common/tenant/AcceptingKnownWorkspaces`
  and its three users, `ThreadLocalTenantContextTest`, `PlatformTenantScopeTest`.
- 4c: delete `worker/service/mock/MockWorkerTenantServiceTest` and `worker/config/WorkerMockConfigurationTest`; update the
  12 users of `MockWorkerTenantService` (`ReviewExpiryDispatchHandlerTest`, `ReviewExpiryJobHandlerTest`,
  `ReviewExpiryServiceImplTest`, `WorkerSuggestionJobQueueTest`, `EmailOutboxIT`, `ReviewNotificationEnqueueBugTest`,
  `ReviewNotificationEnqueuerTest`, `ReviewNotificationIT`, `TenantExecutionServiceImplTest`, `TenantJobServiceImplTest`,
  `WorkerJobTenantBindingTest`, `JobRunrTenantIT`) to the import and name of `FixedWorkerTenantService`; update
  `WorkerConfigurationTest`, `WebJobsIT`, `OutboxOnlyConfigurationTest`, `WebJobsConfigurationTest` (profile and
  `tsolve.worker.mock.*` / `TSOLVE_MOCK_ACTIVE_WORKSPACES`).

**The adopted row's `db_user`** owns the tables (AC-001.32): decided for Task 6, see the wave-4 bullet above.

**Note for identity Task 14 (KAN-247):** `claimEmail` has no caller until then (design R20). Its adapter for
`WorkspaceEmailRegistry` translates: identity's `claim` returns a boolean (`WorkspaceEmailRegistry.java:6`) while
`WorkspaceCatalog.claimEmail` returns void and throws `MSG155` (`WorkspaceCatalog.java:16`), so the adapter catches the
refusal and returns false; it also needs `release` (`UserCreationServiceImpl.java:151-154`), which the contract lacks
(a contract change by then). The backfill of bluefin's Account emails (lower-case `app_user` emails,
`INSERT … ON CONFLICT (email) DO NOTHING` for bluefin's id) is done at Task 14 time, in the same deploy as the adapter,
not in the adopt script: until the adapter is live `AcceptAllWorkspaceEmailRegistry` records nothing.

> **Changed 2026-12-23 (identity Task 14b, Hiếu).** The note above is history. No `release` is added to the contract:
> identity removes it from its port. The backfill covers every Workspace at each start of the web process, not bluefin
> once, and needs `WorkspaceCatalog.findAllIdsOldestFirst()` (AC-004.31), which identity Task 14b delivers.

---

## Task 4a-1: `WorkspaceCatalog` over the Registry: lookups, the Active list and the email rule — KAN-252

**Story:** STORY-004
**Feature:** workspace-catalog
**Assignee:** Trần Trung Hiếu (KAN-98); Jira sub-task KAN-252
**After this task you can:** (plumbing; serves 4a-2, 4b, 4c and Tasks 7, 10 and 21) see in `WorkspaceCatalogIT` the lookups
by id, site name and cloud id, the Active list, and the email rule: one email in one Workspace, whatever the case. On
staging nothing changes yet: the catalog bean exists once `REGISTRY_DB_URL` is set, and the Registry has no row.
**Covers:** AC-004.17, AC-004.18, AC-004.25, AC-004.26, AC-004.27, AC-004.28 (no endpoint: asserted with Task 7's
source scan), AC-004.29.
**Design:** Registry rules; Key Decisions R1, R19; Interface Contracts.
**Description:** the contract files exist on `main` (`platform/service/WorkspaceCatalog.java`, `dto/WorkspaceSummary.java`,
`dto/WorkspaceStatus.java`); this task adds `findActive()` to `WorkspaceCatalog` and creates `RegistryRepository` and
`WorkspaceCatalogImpl`. `RegistryRepository`: `JdbcClient` on `registryJdbcClient`; only the reads and the claim:
`findById`, `findBySiteName` (on `lower(?)`), `findByCloudId`, `findByStatus(ACTIVE)`, `insertEmailIfAbsent`
(`ON CONFLICT (email) DO NOTHING`), `emailOwner(email)`. It has no `insert` and no `updateStatus`: the IT writes its
fixture rows with plain JDBC as the Registry user (as `RegistryChangelogIT.insertWorkspace` does), and Task 7 adds
`insert` and `updateStatus` with their tests (decided with Hiếu, Q1). `WorkspaceCatalogImpl` maps a row to
`WorkspaceSummary` with no connection data; `claimEmail` trims and lower-cases, takes the id from
`TenantContext.requireWorkspaceId()` (nothing bound: `NoTenantException`, `MSG06`, nothing recorded), inserts, then reads
the owner: the same Workspace succeeds, another throws `BusinessRuleException` `MSG155` on `email`; `linkJiraSite`
throws `UnsupportedOperationException` until Task 18. Both beans are registered inside the gated
`RegistryDataSourceConfig` (`registryJdbcClient` and `registryTransactionManager` are not autowire candidates, so the
config fetches the client by name). The catalog only reads `TenantContext` and never calls `runIn`. Decided in
planning: no cache; `ObjectFileStorage.signedUrl` already reads the catalog through an `ObjectProvider`.
**Not covered:** `claimEmail` with a null or blank email: not validated here; identity Task 14 precondition (PR #324 review Minor 4).
**Edge rows:** #26 (race), #76 (`claimEmail` with nothing bound).
**KAN-551 Task 6 extension (AC-004.17, AC-004.18):** In `WorkspaceCatalogIT`, seed a nonzero version and verify
that the id, site name and cloud id lookups, `findActive()` and `findAll()` return the stored status and version
together. Change both in one SQL update and verify the next read reflects the pair. Keep the exact component
check and the checks for connection data below.
**Tests (13 new, 2 updated):**
- `WorkspaceCatalogIT` (`PostgresTestBase`; fixture rows written with plain JDBC; the context has no business
  `DataSource`; a `TenantContext` fixture fails the test if the catalog calls `runIn`), 13 tests: (1) `findById` returns
  id, site name, company name, status, Google domain, org id, Jira URL, cloud id and version, NULL columns map to empty, an unknown id is
  empty (AC-004.17); (2) `findBySiteName("BlueFin")` finds the row, an unknown name is empty (AC-004.17); (3)
  `findByCloudId` finds the row, an unknown or null cloud id is empty (AC-004.17); (4) no lookup returns connection
  data: `WorkspaceSummary` components are exactly the nine contract fields and no result's `toString()` holds the row's
  db name, user or password markers (AC-004.18); (5) `findActive` holds only ACTIVE rows and is empty for an empty
  Registry (AC-004.29); (6) `findActive` follows a status change (set by SQL) on the next call, no cache (AC-004.29);
  (7) the catalog never binds a Workspace: after each lookup, `findActive` and `claimEmail`, `currentWorkspaceId()` is
  unchanged (AC-004.27, AC-004.29); (8) a free email `" Ann@X.com "` is recorded as `ann@x.com` for the bound Workspace
  (AC-004.25); (9) the same email in another case for the same Workspace succeeds and changes nothing (AC-004.26); (10)
  the email in another Workspace gives `MSG155` on `email` and records nothing (AC-004.26); (11) race: two Workspaces
  claim one email in different cases at once (latch, 20 rounds): one row, the other `MSG155`, never
  `DataIntegrityViolationException` (Edge #26); (12) `claimEmail` with nothing bound throws `NoTenantException` and
  records nothing (Edge #76, AC-004.25); (13) a Registry failure (the `registryDataSource` closed) makes each lookup
  throw a `DataAccessException`, never an empty result: the catalog's part of Edge #80 (the existing
  `GlobalExceptionHandler.handleUnexpected` already answers 500 `MSG06`).
- No `WorkspaceCatalogImplTest`: its checks fold into `WorkspaceCatalogIT` (test 4) or are dropped (`linkJiraSite` refusing
  until Task 18 is no criterion).
- Update `RegistryChangelogIT`: the runner adds `AcceptingKnownWorkspaces` (a `TenantContext` bean, needed once the
  catalog bean exists); edge 72 also asserts a single `WorkspaceCatalog` bean; the blank-URL half of AC-001.25 edge 13
  also asserts there is no `WorkspaceCatalog` bean.
- Update `ObjectFileStorageIT`: its private `FakeWorkspaceCatalog` implements `findActive()`. QA's step adds
  `findActive()` to the `WorkspaceCatalog` contract so the tests compile.
**ITs to run:** `-Dit.test=WorkspaceCatalogIT,RegistryChangelogIT,ObjectFileStorageIT`, then `mvn spotless:check test`.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/registry/RegistryRepository.java`
- Create: `backend/src/main/java/vn/tsolve/platform/service/impl/WorkspaceCatalogImpl.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/service/WorkspaceCatalog.java` (`findActive()`),
  `backend/src/main/java/vn/tsolve/platform/registry/RegistryDataSourceConfig.java` (the two beans, inside the gate)
- Test: `backend/src/test/java/vn/tsolve/platform/WorkspaceCatalogIT.java`; modify
  `RegistryChangelogIT.java`, `ObjectFileStorageIT.java`
**Dependencies:** Tasks 3a, 6a-1 and 6a-2 (merged); `be-foundation` Task 1 (`BusinessRuleException` with a code and a
field); the platform spec approved (AC-004.29)
**Estimated size:** small (4 production files, 13 new tests)
**Done when:** `WorkspaceCatalogIT` passes with the race case and the Active list; the PR says that on staging nothing
changes until 4a-2.

---

## Task 4a-2: Adopt bluefin: its Registry row, and its wiki files open again — KAN-252

**Story:** STORY-001
**Feature:** registry-adopt-bluefin
**Assignee:** Trần Trung Hiếu (KAN-98); Jira sub-task: new, key to be added by the orchestrator
**After this task you can:** run `infra/scripts/registry-adopt-workspace.sh` on the VPS and see bluefin's row in
`tenant_workspace` (`psql`: ACTIVE, the site name, the Google domain, the org id, `schema_version` = bluefin's last
changeset, a `v1:` password that no log shows), then **open a wiki file on bluefin**: `ObjectFileStorage.signedUrl`
fails today with "No Workspace catalog is available" and works as soon as the catalog bean and the row exist. A second
run changes nothing. (Add the wiki file view to the staging smoke.)
**Covers:** AC-001.15 (the row), AC-001.17 (no business data in the row), AC-001.19 (adopting is not creating; nothing
else writes a Workspace), AC-001.24 (the password is encrypted for this Workspace id only).
**Design:** Key Decisions R17, R18; Data Model — Tenant Registry DB.
**Description:**
- `RegistryPasswordCli`: a plain `main` with no Spring context, run with `java -cp app.jar -Dloader.main=… PropertiesLauncher`;
  reads `CATALOG_SECRET_KEY`, the Workspace id and `DB_PASSWORD` from the environment and writes only the `v1:` value
  to stdout (for the script's pipe); a missing variable is named and nothing secret is printed.
- `infra/scripts/registry-adopt-workspace.sh`, in the style of `registry-db-init.sh` and `seed-first-admin.sh` (reads the
  env file without sourcing it, prints no secret). Inputs: `TSOLVE_DEMO_WORKSPACE_ID`, the site name,
  `TSOLVE_DEMO_GOOGLE_DOMAIN`, `TSOLVE_DEMO_ORG_ID`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`. Reads `schema_version` from
  bluefin's `databasechangelog`. **Jira site (Q8):** it does not ask for it; it copies `jira_site_address` (written as
  `jira_site_url`) and `jira_cloud_id` from bluefin's tenant `workspace` table when that row exists, **both or neither**,
  the cloud id in lower case; with no tenant row it writes the row without a Jira site and prints one line saying so.
  It never writes a cloud id with no tenant row (else AC-004.23 refuses the Admin's Setup in Task 18). It inserts with
  `ON CONFLICT (workspace_id) DO NOTHING`; a row that exists with other values is refused, the field named, nothing
  changed.
- `infra/README.md` runbook line (staging and local), `infra/staging.env.example` (`TSOLVE_DEMO_WORKSPACE_ID`, script only).
**Edge rows:** #77 (second run changes nothing), #78 (a different existing row is refused, the field named), #79 (no tenant
row, no cloud id), #14 (no password in any output).
**Tests (2 Java, 6 script checks):**
- `RegistryPasswordCliTest` (2): the output decrypts with `PasswordCipher` for that Workspace id only (AC-001.24); a
  missing variable is named and nothing secret is printed (Edge #14).
- `infra/tests/registry-adopt.test.sh` (by hand with Docker; the output goes into the PR): A1 refuses without a required
  variable, names it, writes nothing; A2 writes the row (ACTIVE, the fields above, `schema_version` = last changeset, a
  `v1:` password that decrypts) and prints no password (AC-001.15, AC-001.24); A3 a second run changes nothing
  (Edge #77); A4 an existing row with other values is refused, the field named, nothing changed (Edge #78); A5 a tenant
  `workspace` row with `jira_site_address` and an upper-case `jira_cloud_id` gives both Jira columns, the cloud id in
  lower case, and a row with an address but no cloud id gives neither (Edge #79); A6 an empty tenant `workspace` table
  gives both columns NULL and one explaining line (Edge #79).
**ITs to run:** `-Dtest=RegistryPasswordCliTest` (a unit test), then `bash infra/tests/registry-adopt.test.sh`.
**Staging after merge:** the checklist above, then run the script on the VPS; smoke: sign-in, a wiki file view, `psql`
showing the row.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/registry/RegistryPasswordCli.java`
- Create: `infra/scripts/registry-adopt-workspace.sh`
- Modify: `infra/README.md`, `infra/staging.env.example`
- Test: `backend/src/test/java/vn/tsolve/platform/registry/RegistryPasswordCliTest.java`, `infra/tests/registry-adopt.test.sh`
**Dependencies:** Task 4a-1 merged and deployed; Task 3b (the Registry database on staging)
**Estimated size:** small (2 production files and 2 docs, 2 tests and 6 checks)
**Done when:** `bash infra/tests/registry-adopt.test.sh` passes A1 to A6 and its output is in the PR; on staging the
row exists and a wiki file opens.

---

## Task 4b: Sign-in, Jira App and `/me` read the catalog; the Workspace stand-ins go — KAN-252

**Story:** STORY-004
**Feature:** catalog-lookups
**Assignee:** Trần Trung Hiếu (KAN-98); Jira sub-task: new, key to be added by the orchestrator
**After this task you can:** sign in on `bluefin.tsolve.io.vn` with bluefin found through its Registry row (and `/me`
answering `workspaceReady` from the real lookup), and, if the row has a cloud id, make a Jira App call that resolves to
bluefin. The env stand-ins `TSOLVE_STUB_WORKSPACES`, `TSOLVE_STUB_JIRA_SITES` and `TSOLVE_STUB_WORKSPACE_READY` no
longer exist. Staging smoke: sign-in on bluefin, a review email queued, a wiki upload and view, and a Jira App call only
if the row has a cloud id.
**Covers:** AC-004.17 (through the identity and jira-app ports), AC-002.14 (`runIn` accepts the catalog's id and refuses
another), be-foundation AC-003.4 (once AC-003.7 is retired, the only rule), jira-app AC-001.2 and AC-001.3 (traced
through the renamed tests below).
**Design:** Key Decisions R19; Registry rules.
**Description:**
- Create `identity/signin/port/PlatformWorkspaceLookup` (`@Profile("!dev")`, over `ObjectProvider<WorkspaceCatalog>`):
  `findBySiteHost` lower-cases the host, strips the port, gets the label through `TSOLVE_SITE_ORIGIN_TEMPLATE` (`{slug}`)
  and calls `findBySiteName`; `findById`; a `WorkspaceSummary` maps to `WorkspaceRef(id, host, googleDomain, status,
  slug = siteName, orgId or null)`; no catalog bean, or a host outside the template, answers empty; a Registry failure is
  not caught (Edge #80).
- Create `jiraapp/service/impl/CatalogJiraWorkspaceLookup`: `findByCloudId(cloudId).map(id)`; empty with no catalog or a
  null cloud id; a Suspended Workspace still resolves (the 403 of AC-006.4 is Task 7/10's). **It stays unconditional and
  takes `ObjectProvider<WorkspaceCatalog>`**: five jira-app services and `workspace.JiraAppTokenServiceImpl` inject
  `JiraWorkspaceLookup` in every context, and a required parameter would break every full-context test with the Registry
  gate off (Edge #83).
- `identity/signin/SignInConfig`: `KnownWorkspaces` stays over identity's `WorkspaceLookup`, which now reads the catalog
  outside `dev` (javadoc only). Delete `NoWorkspaceLookup`, `ConfigJiraWorkspaceLookup`, `StubWorkspaceStatusLookup`.
- Config: `application.yml` loses `tsolve.stub.workspaces` and `workspace-ready`; `.env.example` loses
  `TSOLVE_STUB_WORKSPACES`, `TSOLVE_STUB_JIRA_SITES`, `TSOLVE_STUB_WORKSPACE_READY` and the comment mentions (line 76
  too), and points to the local Registry and the adopt script; `infra/staging.env.example` loses `TSOLVE_STUB_WORKSPACES`;
  `infra/compose.staging.yml` makes `REGISTRY_DB_URL` and `CATALOG_SECRET_KEY` required (`:?`) in `backend` and `worker`
  (the code gate stays; dropping it is a later task, after the ITs run on production routing); `infra/README.md`, `infra/keycloak/staging/README.md` (the org id lives in the
  Registry row), `e2e/README.md` (the READY line).
**Edge rows:** #80, #81, #83, #86; #87 is an accepted risk until Task 6-2 (no test here).
**Tests (15 new with #86 and the two pins, 8 updated or deleted):**
- `PlatformWorkspaceLookupTest` also holds `blankTemplateWithACatalogFailsStartup_edge86` (Edge #86): an
  `ApplicationContextRunner` with the real cycle (catalog, `TenantContext`, `KnownWorkspaces`, `WorkspaceLookup`) fails
  startup naming `TSOLVE_SITE_ORIGIN_TEMPLATE` when the template is blank or has no `{slug}`; it starts with a valid
  template; with no catalog bean nothing changes. A constructor-time check (circular reference) must stay red. Give
  the runners of existing ITs that create a `WorkspaceCatalog` bean the template property, as `CatalogLookupsIT` does.
- `PlatformWorkspaceLookupTest` (6): a host in any case and with a port maps every field; an unknown host, a host outside
  the template or a blank host is empty (Edge #81); a Suspended Workspace comes through as SUSPENDED; `findById` maps every
  field; with no catalog bean both methods are empty; a Registry failure propagates, never empty (Edge #80; the QA card
  checks that the existing handler turns it into 500 `MSG06` and adds the line to a filter or controller test if not).
- `CatalogJiraWorkspaceLookupTest` (4): keep the method suffixes `_AC_001_2` and `_AC_001_3` of
  `ConfigJiraWorkspaceLookupTest`, so that `sdd.ts trace jira-app` shows no test fewer: a known cloud id gives its id; an
  unknown or null one is empty; no catalog is empty; a Spring context with the Registry gate off has exactly one
  `JiraWorkspaceLookup` (Edge #83).
- `CatalogLookupsIT` (`PostgresTestBase`, one row; proves all lookups read the catalog), 3: `WorkspaceLookup.findBySiteHost`
  finds the row; `JiraWorkspaceLookup.workspaceOf(cloudId)` finds it; `TenantContext.runIn` accepts the row's id and
  refuses another (AC-002.14).
- `NoWorkspaceFallbacksTest` (1, updated): `REMOVED_NAMES` gets `NoWorkspaceLookup`, `ConfigJiraWorkspaceLookup`,
  `StubWorkspaceStatusLookup`, `TSOLVE_STUB_WORKSPACES`, `tsolve.stub.workspaces`, `TSOLVE_STUB_JIRA_SITES`,
  `TSOLVE_STUB_WORKSPACE_READY`, `tsolve.stub.workspace-ready`; the "(kept)" comment goes.
- Delete and update the others as listed under "Existing tests that name the removed stand-ins" (4b).
**ITs to run:** `-Dit.test=CatalogLookupsIT,TicketListRepositoryIT`, plus the sign-in and session ITs that start the full
context (`grep -l WorkspaceLookup` over `*IT.java`).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/signin/port/PlatformWorkspaceLookup.java`,
  `backend/src/main/java/vn/tsolve/jiraapp/service/impl/CatalogJiraWorkspaceLookup.java` (QA step 2 adds both as
  unannotated skeletons throwing `UnsupportedOperationException("4b")`; the dev completes them)
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/SignInConfig.java`, `backend/src/main/resources/application.yml`
- Delete: `identity/signin/port/NoWorkspaceLookup.java`, `jiraapp/service/impl/ConfigJiraWorkspaceLookup.java`,
  `common/session/lookup/StubWorkspaceStatusLookup.java`
- Modify: `.env.example`, `infra/staging.env.example`, `infra/compose.staging.yml`, `infra/README.md`,
  `infra/keycloak/staging/README.md`, `e2e/README.md`
- Test: `backend/src/test/java/vn/tsolve/identity/signin/port/PlatformWorkspaceLookupTest.java`,
  `jiraapp/service/impl/CatalogJiraWorkspaceLookupTest.java`, `platform/CatalogLookupsIT.java`; update the tests listed above
**Dependencies:** Tasks 4a-1 and 4a-2 merged and deployed (the row exists); `be-foundation` spec re-approved (AC-003.7
retired)
**Estimated size:** medium (about 7 production files plus config and docs, 15-16 new tests, 8 updated). Size-rule
exception, kept as one task (QA answers Q1 = A): the production side stays within the rule; two of the extra tests are
one-method pins in existing classes (the Edge #83 full-context check and the Edge #86 startup check); one deploy removes
all three env names at once, so there is no deploy where the Jira App reads the catalog but sign-in still reads
`TSOLVE_STUB_WORKSPACES` (two sources of truth). The PR text explains the count.
**Skeletons (QA step 2, Q5 = A):** QA adds `PlatformWorkspaceLookup` and `CatalogJiraWorkspaceLookup` as unannotated
skeletons (no Spring annotation, no `@Profile`; constructors as above; methods throw `UnsupportedOperationException("4b")`)
so the tests fail for the real reason; the dev adds the annotations and the behaviour.
**Not covered here:** the callback's answer to a Registry failure (Task 10, Q3 = A); the single-database guard (#87, Task 6-2).
**Done when:** the three new test classes and `NoWorkspaceFallbacksTest` pass, the updated tests pass, and the staging
smoke above passes after the deploy.

---

## Task 4c: The worker reads the catalog; `worker-mock` goes — KAN-252

**Story:** STORY-004
**Feature:** catalog-worker-tenant
**Assignee:** Trần Trung Hiếu (KAN-98); Jira sub-task: new, key to be added by the orchestrator
**After this task you can:** on staging, see the worker container run a tracker suggestion job and send a review email
for bluefin, with the Workspace taken from the Registry: the profile `worker-mock` and the variables
`TSOLVE_MOCK_ACTIVE_WORKSPACES` and `TSOLVE_MOCK_SUSPENDED_WORKSPACES` no longer exist, and a Suspended Workspace gets
no job.
**Covers:** worker AC-002.12 (reworded: no real `WorkerTenantService` → startup fails), worker AC-003.1 and AC-003.3,
platform AC-004.29, AC-002.14, AC-002.15 (`runIn` through the holder), GBR-38 (a Suspended Workspace runs no job).
**Design:** Key Decisions R19; Edge rows.
**Description:** `CatalogWorkerTenantService` in `worker/service/impl`, `@Service` with
`@ConditionalOnProperty(prefix="tsolve.worker", name="enabled", havingValue="true")`, over `WorkspaceCatalog` and
`TenantContext`: `activeWorkspaceIds` comes from `findActive()` (a failure throws, never an empty list, worker
AC-003.3); `isWorkspaceActive` from `findById` with status ACTIVE; `enqueueWorkspaceId` returns a bound id only if it is
Active, on any thread, and when nothing is bound the single Active id, or empty when there is none or more than one
(the rule of Task 6a-2 and BUG-164; this replaces the earlier sentence of this task, "never the single Active one");
`enqueueWorkspaceId` also propagates a Registry failure (never empty); the constructor takes `WorkspaceCatalog` directly, so
without a catalog bean startup fails naming `WorkspaceCatalog` (R19, 24/11);
`runIn` and `currentWorkspaceId` delegate to `TenantContext`. A `WorkerTenantService` bean must never exist in the web
process (`OutboxOnlyConfiguration` and `WebJobsConfiguration` say so), hence the same condition as `WorkerConfiguration`;
on staging that is the worker container only. Delete `MockWorkerTenantService`, `WorkerMockConfiguration` and
`application-worker-mock.yml`; the mock moves to test sources as `vn.tsolve.worker.support.FixedWorkerTenantService` with
the same behaviour (the new name keeps `NoWorkspaceFallbacksTest`'s scan green); `WorkerTenantService` javadoc loses
"mock"; compose runs the worker with `SPRING_PROFILES_ACTIVE: worker`; `backend/Dockerfile` (comment),
`backend/README-worker.md`, `.env.example` and `infra/staging.env.example` lose the mock variables.
**Edge rows:** #82, #84, #85.
**Tests (12 new, 16 updated or deleted):**
- `CatalogWorkerTenantServiceTest` (10): `activeWorkspaceIds` equals the Active list and is empty when none (worker
  AC-003.1); it throws when the catalog cannot list (Edge #84, worker AC-003.3); `isWorkspaceActive` true for Active,
  false for Suspended or unknown, and it throws when `findById` fails; `enqueueWorkspaceId` throws the Registry failure
  too (unbound and bound); `enqueueWorkspaceId` with an Active Workspace bound returns it on a request thread and on
  a plain thread; with a Suspended one bound it is empty (Edge #82); with an unknown one bound it is empty; unbound with a
  single Active it returns that one (BUG-164); unbound with none or two it is empty; `runIn` refuses an unknown id
  (AC-002.14) and binds a Suspended one (AC-002.15); `currentWorkspaceId` is the holder's.
- `WorkerConfigurationTest` (2, replaces `WorkerMockConfigurationTest`): with the worker enabled and a catalog bean there is
  exactly one `WorkerTenantService`, the catalog one, and without a catalog startup fails (worker AC-002.12); with the web
  outbox only there is no `WorkerTenantService` bean (Edge #85).
- Update the 12 users of `MockWorkerTenantService` and the profile or property tests listed under "Existing tests that
  name the removed stand-ins" (4c). `JobRunrTenantIT`, `WebJobsIT` and `WorkerConfigurationTest` drop the profile and get
  a test `WorkspaceCatalog` bean.
- `WorkerJobTenantBindingTest` moves onto the catalog chain (not `FixedWorkerTenantService`): `CatalogWorkerTenantService`
  over a Mockito `WorkspaceCatalog`, the holder's `KnownWorkspaces` = `id -> catalog.findById(id).isPresent()`; the
  "two lists disagree" case becomes "a job for a Workspace the catalog does not know is refused and does not run".
- Not covered by a JUnit test: compose `SPRING_PROFILES_ACTIVE: worker` (manual `docker compose config`), doc wording, and
  the staging smoke.
**ITs to run:** `-Dit.test=EmailOutboxIT,JobRunrTenantIT,WebJobsIT,ReviewNotificationIT`.
**Staging after merge:** a tracker suggestion job and a review email sent by the worker.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/worker/service/impl/CatalogWorkerTenantService.java`; QA step 2 first adds it as
  an unannotated skeleton `(WorkspaceCatalog, TenantContext)` whose methods throw `UnsupportedOperationException("4c")`, so
  the tests compile and are red for the right reason; the developer adds the annotations and bodies
- Modify: `backend/src/main/java/vn/tsolve/worker/service/WorkerTenantService.java` (javadoc), `infra/compose.staging.yml`,
  `backend/Dockerfile` (comment), `backend/README-worker.md`, `.env.example`, `infra/staging.env.example`
- Delete: `worker/service/mock/MockWorkerTenantService.java`, `worker/config/WorkerMockConfiguration.java`,
  `backend/src/main/resources/application-worker-mock.yml`
- Test: `backend/src/test/java/vn/tsolve/worker/service/impl/CatalogWorkerTenantServiceTest.java`,
  `worker/support/FixedWorkerTenantService.java`, `worker/config/WorkerConfigurationTest.java`; update the tests listed above
**Dependencies:** Task 4b merged and deployed (compose requires the Registry variables in the worker); `worker` spec
re-approved
**Estimated size:** medium (1 production class plus deletions and config, 12 new tests, 16 updated)
**Done when:** the new tests and `-Dit.test=EmailOutboxIT,JobRunrTenantIT,WebJobsIT,ReviewNotificationIT` pass, and the
staging smoke above passes after the deploy.

---

## Task 5: Tenant changelog: `tenant_identity`, the row guard and the convention guard test — KAN-253

**Story:** STORY-001, STORY-003
**Feature:** row-guard
**Assignee:** Trần Trung Hiếu (KAN-98); Jira sub-task KAN-253
**After this task you can:** apply the tenant changelog to an empty database and see, with `\d+` and `pg_policies`, that every
table has the policy `tenant_guard` and that a runtime user sees no row until `app.tenant_id` equals `tenant_identity`.
**Covers:** AC-001.18 (tenant changelog), AC-001.20, AC-001.21, AC-001.22, AC-001.23, AC-001.27 (tenant part),
AC-001.28 (the table; Task 7 writes the row), AC-001.29, AC-001.30, AC-001.31, AC-001.32 (guard test side),
AC-003.10 (no policy that compares a `workspace_id` column).
**Design:** The row guard; Data Model — Workspace DB (changesets), Roles and grants, Convention guard test data;
Key Decisions R4, R5, R6.
**Description:** the three platform changesets in the tenant changelog: `tenant_identity` (singleton primary key),
`tenant_guard_ok()` (reads `public.tenant_identity` by its full name), and the last-run policy installer: an inline XML
changeSet at the end of the master (`runAlways`, `runOnChange`, `runOrder="last"`) that runs the SQL file
`053-platform-tenant-guard-policies.sql`, because Liquibase 4.27.0 reads `runOrder` only in XML. If a test shows that
`runOrder` does not reorder across includes, stop: the `TenantMigrator` fallback (Task 7) becomes its own task.
`ConventionGuardIT` with `ALLOW_LIST` and the fixed `LEGACY_ALLOW_LIST` (the 12 tables of AC-001.21 as changed 23/11);
`RowGuardIT` with a runtime user (neither owner nor `BYPASSRLS`, never granted TRUNCATE) made by a test-only fixture
(`TenantGuardDatabase`: the database owned by the app user, the runtime role and its grants as decision R6 says, the
`tenant_identity` row, then the revoke). The test-only table `isolation_probes` is created by the tests, not the
changelog. **Prerequisite (KAN-253, Q6):** `dashboard-audit` adds a one-line `COMMENT ON TABLE audit_log_entry IS
'tsolve:append-only'` changeset as a quick change before the guard test is written; it is not part of this task.
Staging does not change: Liquibase runs there as the table owner and there is no `FORCE`, so the guard filters nothing
until wave 4 (the three changesets do run at the next deploy; they fail only if a staging table has another owner).
**Edge rows (Critical/High):** #6 (runtime user cannot disable RLS, drop the policy or write `tenant_identity`),
#7 (role attributes), #8 (missing, renamed or second policy), #9 (empty setting is "unset"), #10 (no row or a second row
in `tenant_identity`), #12 (the allow-list only shrinks). #3 and #5 are in Task 6-2.
**Tests (12: 9 in `ConventionGuardIT`, 3 in `RowGuardIT`; the test plan is `prompts/handoffs/KAN-253-task-5-qa.md`):** guard fails for a scratch table with no policy, a policy named otherwise, another condition, a
second policy (AC-001.31, Edge #8); a table breaking AC-001.20 is named (AC-001.22); allow-list rule (Edge #12);
`id` defaulted by SQL and by JPA (AC-001.23); runtime user: no rows and refused writes when the setting is unset, empty
or another Workspace's, rows when it matches (AC-001.30, Edge #9); `tenant_identity` empty → no rows (Edge #10);
a malformed setting reads no row or raises 22P02, never a row (Edge #9, Q4); refusals in Edge #6, including a
`pg_temp.tenant_identity` that cannot shadow the table (Q5); superuser / `BYPASSRLS` / owner check (Edge #7, AC-001.32); no policy compares `workspace_id`
(AC-003.10).
**Files:**
- Create (3): `backend/src/main/resources/db/changelog/changes/051-platform-tenant-identity.sql`,
  `052-platform-tenant-guard-function.sql`, `053-platform-tenant-guard-policies.sql` (a plain SQL body, run by the
  XML changeSet; no formatted header)
- Modify (1): `backend/src/main/resources/db/changelog/db.changelog-master.xml` (includes for 051 and 052 after 050; the
  inline `053` changeSet last; the changeset owner is `be-foundation`, P1). Production total: 4 files
- Test: `backend/src/test/java/vn/tsolve/common/tenant/ConventionGuardIT.java`, `RowGuardIT.java`,
  `TenantGuardDatabase.java` (the fixture), `backend/src/test/resources/db/changelog/guard-order-test.xml` (includes the
  main master, then one changeSet that creates a probe table, to prove the installer runs last)
**Wave order (22/11, KAN-384):** wave 2, item 3 — built and tested here, not switched on. It is switched on for
bluefin on staging in wave 4, after routing (Task 6-2).
**Dependencies:** Tasks 1 and 3 (init script, `PostgresTestBase`)
**Estimated size:** medium
**Done when:** both ITs pass and `isolation_probes` appears nowhere in `src/main`.

---

## Task 6a-1: One Workspace holder: `ThreadLocalTenantContext` for requests, Jira App calls and jobs (no routing) — KAN-384

**Story:** STORY-002
**Feature:** one-tenant-holder
**Assignee:** Trần Trung Hiếu (KAN-99); Jira sub-task KAN-384
**After this task you can:** (plumbing, wave 1 item 1; serves Tasks 4, 6, 10 and 6a-2; nothing visible) see on staging
that bluefin works as before — sign in on bluefin, upload a wiki file, run a tracker suggestion job — while the
request, the Jira App call and the job read their Workspace from the one holder.
**Covers:** AC-002.11 (holder side: the binding is restored in `finally`, so a request that ends with an exception
leaves none; the filter side stays in Task 10), AC-002.12, AC-002.13, AC-002.14 (against the interim Workspace list,
see the description), AC-002.15, AC-002.16.
**Design:** The binding; iteration-1 design "Wave order and Task 6a"; Key Decision P5 (`runIn` binds only).
**Description:**
- **One holder.** `ThreadLocalTenantContext` (bean in `common/tenant`, implements the existing `TenantContext`, keeps
  the id in a static `ThreadLocal`; `@Primary`, so every injection of `TenantContext` gets it) is the only per-thread
  binding. `runIn` refuses another Workspace while one is bound and does not run the action (AC-002.13), refuses an id
  that `KnownWorkspaces` does not know (AC-002.14), binds, runs, and restores the previous binding in `finally`, also
  when the action throws (AC-002.12); a Suspended Workspace binds (AC-002.15). `requireWorkspaceId()` with none bound
  throws `NoTenantException` and logs the calling class and method (AC-002.16; the global handler answers 500 `MSG06`).
  No transaction in `runIn` and no package-private `bind`/`unbind` (P5 as changed for Task 6: `runIn` stays bind
  only).
- **Delegates.** identity `TenantScope` is implemented by `PlatformTenantScope`, which calls `TenantContext`; it
  replaces `LocalTenantScope` (bean in `SignInConfig`; the ~30 callers keep their `runIn` calls). The worker's
  `MockWorkerTenantService.runIn` and `currentWorkspaceId` call `TenantContext`; its own `ThreadLocal` goes. Its
  request-thread check in `enqueueWorkspaceId` stays until Task 6a-2.
- **Who binds.** Requests: `WebSessionFilter` (`scope.runIn(session Workspace, chain)`, unchanged). Jira App calls:
  the cloudId path of `ConfigJiraWorkspaceLookup` (`tenantScope.runIn`, unchanged). Jobs: `TenantExecutionServiceImpl`
  → `WorkerTenantService.runIn` (unchanged; the job test covers it).
- **Kept until Task 6a-2.** `StubTenantContext` and `TSOLVE_STUB_WORKSPACE_ID` stay in the code: with the holder
  `@Primary` the stub is never injected, so its removal changes no behaviour; so do the `OutboxWorkspace` fallback,
  `TSOLVE_TRACKER_DEV_WORKSPACE_ID` and the other users of `TenantContext`. Kept until Task 4: the Workspace list on
  the env stubs (`TSOLVE_STUB_WORKSPACES`, exactly one entry, `TSOLVE_STUB_JIRA_SITES`, `TSOLVE_MOCK_ACTIVE_WORKSPACES`
  with the `worker-mock` profile). No database change, no routing, Registry, catalog or row guard.
- **Decided in planning (builder check):** `KnownWorkspaces` (`boolean exists(UUID)`, `common/tenant`) is the port of
  the existence check. Until Task 4 it is a bean in `SignInConfig` over identity's `WorkspaceLookup.findById`
  (`NoWorkspaceLookup` from `TSOLVE_STUB_WORKSPACES`; `DevWorkspaceLookup` in `dev`); both staging backends read that
  variable from the shared env file. Task 4 answers it from `WorkspaceCatalog.findById`.
- **Risk to check (QA card).** With the holder `@Primary`, code that reads `TenantContext` on a thread nobody binds
  (start-up, `@Async`, a scheduler) got the stub id before and throws `MSG06` now. Its users today:
  `ObjectFileStorage` / `StorageConfig`, `WikiUploadServiceImpl`,
  `common/session/lookup/{ViewableSpaceLookup,WrittenTicketLookup}`, `OutboxOnlyConfiguration`,
  `WorkerMockConfiguration`. The QA card checks that each is reached only from a bound request or job and hands the
  list to Task 6a-2, with a test for each user that runs on a thread with no binding (an unbound user would throw
  `MSG06` once the holder is `@Primary`). The staging smoke runs after the merge of 6a-1 (staging deploys from `main`);
  if it fails, the fix is one more commit on a new `fix/` branch, found by a debugger card.
**Edge rows (Critical):** #2 (a request throws after binding; the next request on the same thread starts unbound), #4
(`runIn(B, …)` inside A's request throws and the action does not run — also through identity `TenantScope`, since
there is one holder).
**Tests (about 12, four new classes):** `ThreadLocalTenantContextTest`: a different Workspace refused and the action
not run (AC-002.13, Edge #4); the same Workspace allowed, none bound → runs and restores (AC-002.12); restored after
an exception (AC-002.12, Edge #2); an unknown id refused (AC-002.14); Suspended allowed (AC-002.15); none bound →
`requireWorkspaceId` throws `NoTenantException` with the call site logged (AC-002.16). `PlatformTenantScopeTest`:
identity `runIn` / `currentWorkspaceId` and `TenantContext` read and write the same binding; `runIn(B)` through
`TenantScope` inside a `TenantContext` binding of A throws (Edge #4). `WorkerJobTenantBindingTest`: code inside a job
run by `TenantExecutionServiceImpl` reads `TenantContext` and identity `TenantScope` and sees the job's Workspace, and
none after the job (Edge #2). `WebSessionFilterTenantContextTest`: a request bound by `WebSessionFilter` is seen by
`TenantContext`; after a handler throws, the next request on the same thread sees none (AC-002.11 holder side,
Edge #2).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/common/tenant/ThreadLocalTenantContext.java`, `NoTenantException.java`,
  `KnownWorkspaces.java`; `backend/src/main/java/vn/tsolve/identity/signin/port/PlatformTenantScope.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/signin/SignInConfig.java`;
  `backend/src/main/java/vn/tsolve/worker/service/mock/MockWorkerTenantService.java`,
  `worker/service/WorkerTenantService.java` (javadoc only)
- Delete: `backend/src/main/java/vn/tsolve/identity/signin/port/LocalTenantScope.java`
- Test: create `backend/src/test/java/vn/tsolve/common/tenant/ThreadLocalTenantContextTest.java`,
  `backend/src/test/java/vn/tsolve/identity/signin/port/PlatformTenantScopeTest.java`,
  `backend/src/test/java/vn/tsolve/worker/service/impl/WorkerJobTenantBindingTest.java`,
  `backend/src/test/java/vn/tsolve/identity/session/WebSessionFilterTenantContextTest.java`; delete
  `LocalTenantScopeTest`; update `MockWorkerTenantServiceTest` and the tests that build a `LocalTenantScope` double
  (`MockSignedInCallerFilterTest`, `UserListServiceImplTest`, `JiraAppQuestionServiceImplTest`,
  `ProvisioningProfileTest`)
**Dependencies:** none (wave 1, parallel with Task 3a, which shares `application.yml`, `.env.example` and
`infra/staging.env.example`: whoever merges second rebases and keeps the other's names)
**Estimated size:** medium — 7 production Java files (4 created, 3 modified) and 1 deleted; 4 new test classes, about
12 tests. Own branch and PR: `refactor/KAN-384-platform-one-tenant-binding` (branch name kept).
**Done when:** the four new test classes and the updated ones pass in the quick local checks and CI is green on the
PR; `LocalTenantScope` appears nowhere in `backend/`; after the merge the staging smoke on bluefin passes (sign-in, a
wiki upload, a tracker suggestion job).

---

## Task 6a-2: Remove the Workspace fallbacks: stub context, outbox Workspace, tracker dev id — KAN-385

**Story:** STORY-002
**Feature:** no-workspace-fallbacks
**Assignee:** Trần Trung Hiếu (KAN-99); Jira sub-task KAN-385
**After this task you can:** (plumbing, wave 1 item 2, after Task 6a-1 is merged; serves Tasks 4, 6 and 10) see on
staging that bluefin works as before — sign in on bluefin, queue a review email, run a tracker suggestion job, upload
a wiki file — with no Workspace id in the environment but the one entry of `TSOLVE_STUB_WORKSPACES`.
**Covers:** no criterion of its own. AC-002.12 – AC-002.16 are delivered by Task 6a-1; this task makes every
`TenantContext` user read that holder and none read a fallback, and its tests trace to the same ids.
**Design:** The binding; iteration-1 design "Wave order and Task 6a".
**Description:**
- **Removed.** `StubTenantContext` and `TSOLVE_STUB_WORKSPACE_ID` (`tsolve.stub.workspace-id`); the `OutboxWorkspace`
  fallback — the bean and the `RequestTenant` of `OutboxOnlyConfiguration` and its users `WebJobsConfiguration` and
  `ReviewNotificationEnqueuer` (on `main` since KAN-366 / KAN-370); `TSOLVE_TRACKER_DEV_WORKSPACE_ID`
  (`tsolve.tracker.dev-workspace-id`) — `WorkerSuggestionJobQueue` reads the bound Workspace from `TenantContext`; the
  request-thread check of `MockWorkerTenantService.enqueueWorkspaceId` (it existed only because the stub answered on
  every thread).
- **Moved to the bound Workspace.** Every remaining user of `TenantContext` — `ObjectFileStorage` / `StorageConfig`,
  `WikiUploadServiceImpl`, `common/session/lookup/{ViewableSpaceLookup,WrittenTicketLookup}`, `OutboxOnlyConfiguration`,
  `WorkerMockConfiguration`, `WebJobsConfiguration`, `ReviewNotificationEnqueuer`, the session lookups — is reached
  only from a bound request or job (the list from Task 6a-1's QA card); one that runs on an unbound thread gets its
  Workspace passed in or is bound by its caller. Most inject `TenantContext` by type and need no code change; the
  production files that change are the ones listed below.
- **Kept until Task 4.** The Workspace list on the env stubs, as in Task 6a-1. No database change.
**Edge rows (Critical):** none of its own (#2 and #4 are Task 6a-1). Check: no `TenantContext` user on an unbound
thread (start-up, `@Async`, a scheduler) is left, since the stub no longer answers there.
**Tests (about 8):** `OutboxOnlyConfigurationTest`, `WorkerMockConfigurationTest`: the beans start with no stub
Workspace and with none bound; `WorkerSuggestionJobQueueTest`, `ReviewNotificationEnqueueBugTest`: the Workspace comes
from the binding, not from an env id, and a queue call with nothing bound refuses (`MSG06`) instead of using a default;
`MockWorkerTenantServiceTest`: `enqueueWorkspaceId` always filters a bound id by Active on any thread (request or not),
and when unbound keeps the single-Active rule (returns the single Active id, else empty — required by
`ReviewNotificationEnqueueBugTest` BUG-164); a context test that no bean of
`StubTenantContext` or `OutboxWorkspace` exists and that the removed properties are read nowhere.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/worker/service/impl/ReviewNotificationEnqueuer.java`,
  `worker/config/OutboxOnlyConfiguration.java`, `worker/config/WorkerMockConfiguration.java`,
  `worker/config/WebJobsConfiguration.java`, `worker/service/impl/TenantExecutionServiceImpl.java` (only if it names a
  removed fallback), `worker/service/mock/MockWorkerTenantService.java`;
  `backend/src/main/java/vn/tsolve/tracker/service/impl/WorkerSuggestionJobQueue.java`;
  `backend/src/main/resources/application.yml` (and `application-worker*.yml` if they name a removed key);
  `.env.example`, `infra/staging.env.example`, `infra/README.md` (the removed names only); `infra/compose.staging.yml`
  only if it names a removed variable
- Delete: `backend/src/main/java/vn/tsolve/platform/service/impl/StubTenantContext.java`,
  `backend/src/main/java/vn/tsolve/worker/service/OutboxWorkspace.java`
- Test: delete `StubTenantContextTest`; update `OutboxOnlyConfigurationTest`, `WorkerMockConfigurationTest`,
  `WorkerSuggestionJobQueueTest`, `ReviewNotificationEnqueueBugTest`, `MockWorkerTenantServiceTest`
**Dependencies:** Task 6a-1 merged (wave 1; it may overlap with Task 3a / KAN-251, which shares `application.yml`,
`.env.example` and `infra/staging.env.example`: whoever merges second rebases and keeps the other's names)
**Estimated size:** medium — 7 production Java files modified and 2 deleted (9 touched, one over the 8-file rule; the
files of `TenantContext` users that need a real change, if the QA card of Task 6a-1 finds any, add to it: say so before
coding), 3 – 5 configuration files, about 8 tests. Own branch and PR: `refactor/KAN-385-platform-no-workspace-fallbacks`
(created after Task 6a-1 is merged).
**Done when:** the updated test classes pass in the quick local checks and CI is green on the PR; `StubTenantContext`,
`OutboxWorkspace`, `TSOLVE_STUB_WORKSPACE_ID` and `TSOLVE_TRACKER_DEV_WORKSPACE_ID` appear nowhere in `backend/`,
`.env.example` or `infra/`; staging still runs bluefin with one entry in `TSOLVE_STUB_WORKSPACES`; after the merge the
staging smoke on bluefin passes (sign-in, a review email queued, a tracker suggestion job, a wiki upload).

---

## Task 6-1: Bind the background database work to a Workspace — KAN-461

**Story:** STORY-002
**Feature:** background-work-bound
**Assignee:** Trần Trung Hiếu (KAN-99); Jira sub-task KAN-461; the owners of search, chatbot and
ticket-repository review the PR
**After this task you can:** (plumbing, wave 3 item 5, first half; serves Task 6-2) see on staging that bluefin works as
before, while the publish listener, the embedding catch-up, the conversation retention and the preview cleanup run bound
to bluefin.
**Covers:** no criterion of its own. It uses `runIn` (AC-002.12) so that no background work reaches the tenant database
unbound once routing is on (AC-002.20 and AC-002.21 are delivered by Task 6-2). One `docs/bug-log.md` row,
`BUG-<next free id>`: "background database work runs with no Workspace bound and fails once routing is on". The tests
carry that bug id, not a `platform` AC id: they live in other modules' test paths, where AC ids mean those modules'
criteria.
**Design:** iteration-1 design "Task 6: background work bound, then routing"; The binding.
**Description:**
- `TicketsPublishedListener`: read `currentWorkspaceId()` in `on()` (the publishing thread), then run the embedding
  inside `runIn` of that id on the executor thread; with nothing bound it behaves as today. A failure stays the existing
  warn line.
- `EmbeddingCatchUpJob`, `ConversationRetentionJob`, `PreviewCleanupJob`: one run per Active Workspace
  (`WorkspaceCatalog.findActive()` through `ObjectProvider`), each inside `TenantContext.runIn`. With no catalog bean
  (ITs, local runs without a Registry) one unbound run, as today. A failure in one Workspace is logged without ids and
  the loop goes on. The `ponytail:` comment of `ConversationRetentionJob` goes.
- **Decided in planning:** a failure of `findActive()` itself propagates (the run fails and the next one retries); it is
  never read as an empty list (as Edge #84).
- **Decided in planning (builder check):** in `dev` with a Registry set, `runIn` refuses an id that
  `DevWorkspaceLookup` does not know; that Workspace's run is logged and skipped, with no extra code.
- **Unchanged, reasons in the PR text:** `InProcessSuggestionJobQueue` (the bean exists only with the worker and web jobs
  off, so it never runs on staging, and its webhook caller binds no Workspace either, BUG-342); the rewrite pool of
  `SolutionFormAiImpl` (`rewrite` uses only the AI client and Redis, no tenant database work).
- **Check (QA card, before coding):** no other background thread and no unbound HTTP path (Jira App chain and webhook,
  sign-in chain, anonymous site requests) reaches the tenant database; report any to the orchestrator, because it would
  fail after Task 6-2. Check too that the code gate allows the four files (search, chatbot and ticket-repository paths:
  each module's status and approved spec).
**Edge rows (Critical/High):** #88.
**Tests (about 8, in the existing test classes, each named with the bug id):** `TicketsPublishedListenerTest`: the
executor thread sees the publisher's Workspace; unbound behaves as before. For each of the three jobs: one bound run per
Active Workspace (a Suspended one is not listed), a failing Workspace does not stop the next; with no catalog bean one
unbound run.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/search/embedding/service/impl/TicketsPublishedListener.java`,
  `backend/src/main/java/vn/tsolve/search/embedding/service/impl/EmbeddingCatchUpJob.java`,
  `backend/src/main/java/vn/tsolve/chatbot/conversation/service/impl/ConversationRetentionJob.java`,
  `backend/src/main/java/vn/tsolve/ticket/service/impl/PreviewCleanupJob.java`; `docs/bug-log.md`
- Test (update for the new constructors and add the cases): under `backend/src/test/java/vn/tsolve/`:
  `search/embedding/service/impl/TicketsPublishedListenerTest`, `EmbeddingCatchUpJobTest`,
  `TicketEmbeddingServiceImplTest` (it builds the listener), `chatbot/conversation/service/impl/ConversationRetentionJobTest`,
  `chatbot/conversation/ConversationRetentionJobIT`, `ticket/service/impl/PreviewCleanupJobTest`
**Dependencies:** Tasks 4a-1 to 4c and 6a-2 merged and deployed
**Estimated size:** small (4 production files, about 8 tests). One QA card and one developer card. Own branch and PR:
`fix/KAN-461-platform-bind-background-work`.
**Done when:** the updated test classes pass in the quick local checks, CI is green on the PR, the bug row names the PR,
and the PR is merged and deployed on staging (Task 6-2 deploys only after this).

---

## Task 6-2: Tenant routing: one pool per Workspace, the tenant setting — KAN-254

**Story:** STORY-002, STORY-001
**Feature:** tenant-routing
**Assignee:** Trần Trung Hiếu (KAN-99); Jira sub-task KAN-254
**After this task you can:** (plumbing, wave 3 item 5, second half; serves Tasks 7–10 and the wave-4 switch-on) run
`TenantRoutingIT` and see one JPA query go to Workspace A's database and another to B's, and a misrouted connection
read nothing.
**Covers:** AC-002.1 (`TenantContext` stays the one interface; its holder is Task 6a-1), AC-002.20 – AC-002.25,
AC-001.25 (the pool of a Workspace with a bad key is refused).
**Design:** iteration-1 design "Task 6: background work bound, then routing"; The binding; Database routing; Key
Decisions P5, R2, R3, R15.
**Description:** routing only.
- `common/tenant`: `TenantBinding` (package-private static holder; Task 6a-1's `ThreadLocal` moves into it), the port
  `TenantDataSources` (`DataSource poolOf(UUID)`), `TenantRoutingDataSource` (throws `NoTenantException` before opening a
  connection when none is bound; a checkout outside a transaction sets `app.tenant_id` and resets it on close),
  `TenantAwareJpaTransactionManager` (`set_config('app.tenant_id', ?, true)` in `doBegin`).
- `runIn` stays **bind only**: no transaction (P5 as changed); transactions stay with the services' `@Transactional`.
  `WebSessionFilter` is not edited. No package-private `bind`/`unbind`.
- `platform/registry`: `TenantPoolRegistry` implements the port (lazy Hikari pools, `TENANT_DB_POOL_MAX` default 5,
  `minimumIdle 0`, `idleTimeout` 10 minutes; a pool that fails to open is not cached and the log names the site name,
  never the password); `TenantDataSourceConfig` (the primary `DataSource`, the `transactionManager`, the JPA
  properties of R15 and `ddl-auto: none`). `RegistryRepository.findConnection(UUID)` returns `db_name`, `db_user`,
  `db_password` and `site_name`; it is platform-internal, not on `WorkspaceCatalog` (AC-004.18).
- **Where routing is on:** only when the Registry is configured **and** the profile is not `dev`. Otherwise Boot's single
  `DataSource` and `ddl-auto: validate` stay, and `TwoTenantDatabases` keeps serving the ITs. The Registry gate stays;
  moving the ITs to production routing and dropping the gate is a later task (not numbered).
- **Tenant Liquibase:** where routing is on, `spring.liquibase.url`, `user` and `password` come from `DB_HOST`,
  `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`, so bluefin migrates as today. **Decided in planning (builder
  check):** they apply under the same gate, never unconditionally in `application.yml`: the ITs set
  `DB_HOST=unused` and are migrated through the primary `DataSource`.
- Configuration: `TENANT_DB_HOST` (required where routing is on; startup fails naming it, AC-008.5), `TENANT_DB_PORT`
  (default 5432), `TENANT_DB_POOL_MAX` (default 5; staging 10), for backend and worker;
  where routing is on, `TenantDataSourceConfig` registers the bean `dbHealthContributor`, a
  `DataSourceHealthIndicator` on the Registry pool, so Boot's db health check backs off and never asks the router.
  `ignore-routing-data-sources: true` alone stops startup ("Beans must not be empty": the router is then the only
  autowirable `DataSource`).
- bluefin is routed with its Registry row as it is (its `db_user` owns the tables; wave 4 changes that).
- **Password check (N1, Hiếu, 25/11):** `RegistryPasswordCli` gets a `verify` mode (argument `verify`; a ninth
  production file, accepted over the size guide). It decrypts the stored value for the Workspace id, compares it with
  `DB_PASSWORD` and prints only `OK` (exit 0) or `FAIL` (exit non-zero). It never prints the password, the key or the
  stored value, including on an error. Without the argument it encrypts as today (the adopt script is unchanged).
  **Decided in planning (builder check):** it stays a plain `main` with no database access; the stored value comes in
  the variable `STORED_DB_PASSWORD` beside `CATALOG_SECRET_KEY`, `TSOLVE_DEMO_WORKSPACE_ID` and `DB_PASSWORD`; a
  missing variable is named; a wrong key or a malformed value prints `FAIL` with no exception message.
- **`max_connections` (N2, Hiếu, 25/11):** `infra/compose.staging.yml` goes from `max_connections=100` to 300 (R2,
  Edge #15).
**Edge rows (Critical/High):** #3 (pooled connection of a finished transaction shows no row to a request with no
Workspace), #5 (injected misroute reads and writes nothing), #13 (wrong `CATALOG_SECRET_KEY`: only that Workspace
fails, others work), #14 (no password in any log line, log capture), #15 (25 Workspaces, backend and worker, stay below
`max_connections`), #17 (one Workspace database down, Registry down), #20 (health does not ask the router), #23
(the context starts with nothing bound), #89 (bluefin's row password, pre-deploy check). #2 and #4 are in Task 6a-1,
#88 in Task 6-1.
**Must close #87 (accepted Critical risk since Task 4b):** with routing in place, a second Registry row must reach only
its own database (edge #5 in `TenantRoutingIT`, with two rows); this task's hand-off repeats "one Registry row until
routing; do not insert a row by hand before Task 6-2".
**Tests (12 plus 1 updated):** `ThreadLocalTenantContextTest` (+1): `runIn` opens no transaction and the routing
`DataSource` reads the same binding (AC-002.1). `RegistryPasswordCliTest` (+1, parameterized, Edge #89): `verify`
prints exactly `OK` (exit 0) for the matching password and exactly `FAIL` (exit 1) for another password, another valid
key, another Workspace id or a malformed or truncated value, with empty stderr and no password, key or stored value in
any output; the existing Edge #14 test gains two rows (`verify` without `STORED_DB_PASSWORD`, or with a key that is not
32 bytes: the variable is named on stderr, stdout empty, exit 1). `TenantPoolRegistryTest` (2): the #15 sum, read from
the compose file, `infra/staging.env.example` and `application.yml` (a missing value fails by name), stays within
`max_connections` − 3; routing is on only with a Registry outside `dev` and then needs `TENANT_DB_HOST` (AC-002.20,
AC-008.5). `TenantRoutingIT` (8) on `TwoWorkspaceDatabases`: JPA, native and JDBC queries of A reach A's database and
B's reach B's (AC-002.20, closes #87); a pool opens on first use with `maximumPoolSize` 5, `minimumIdle` 0 and
`idleTimeout` 10 minutes, caps the backends and is shared by concurrent first uses (AC-002.22, #16); a transaction
stays on its database and `runIn(B)` inside it is refused (AC-002.23, AC-002.13); with `TENANT_DB_POOL_MAX=1`,
`app.tenant_id` is set inside and outside a transaction and cleared after (AC-002.24, AC-002.25, #3); an injected
misroute reads nothing and writes nothing (AC-002.25, #5); a wrong key for one Workspace refuses only that pool and logs
the site name without the password, captured at DEBUG (AC-001.25, #13, #14); one Workspace database down or the Registry
down fails closed without caching the failure, log captured at DEBUG (#17, #14); with nothing bound the context starts,
`db` health is UP from the Registry, every query throws before a connection and the port is never called (AC-002.21,
#23, #20). Updated: `RegistryChangelogIT` (Edge #72).
**Shared fixture (Task 10's `TenantIsolationIT` reuses it):** `common/tenant/TwoWorkspaceDatabases`. **Decided in
planning (builder check):** it builds two `TenantGuardDatabase`s (non-owner runtime role, Task 5's policies,
`tenant_identity` rows) and a Registry database from `PostgresTestBase` with the two rows and encrypted passwords.
**Files:**
- Create (6): `backend/src/main/java/vn/tsolve/common/tenant/TenantBinding.java`, `TenantDataSources.java`,
  `TenantRoutingDataSource.java`, `TenantAwareJpaTransactionManager.java`;
  `backend/src/main/java/vn/tsolve/platform/registry/TenantPoolRegistry.java`, `TenantDataSourceConfig.java`
- Modify (3): `backend/src/main/java/vn/tsolve/common/tenant/ThreadLocalTenantContext.java`,
  `backend/src/main/java/vn/tsolve/platform/registry/RegistryRepository.java`,
  `backend/src/main/java/vn/tsolve/platform/registry/RegistryPasswordCli.java` (`verify`)
- Config: `backend/src/main/resources/application.yml`, `.env.example`, `infra/staging.env.example`,
  `infra/compose.staging.yml` (`TENANT_DB_HOST: db` and the pool size for backend and worker; `max_connections=300`
  for `db`; `KC_DB_POOL_MAX_SIZE: "15"` for `keycloak` (R2 sum, Edge #15)), `infra/README.md` (the pre-deploy check of #89 and the `db` restart, see Pre-deploy and Staging notes)
- Test: create `backend/src/test/java/vn/tsolve/common/tenant/TenantRoutingIT.java`, `TwoWorkspaceDatabases.java`,
  `backend/src/test/java/vn/tsolve/platform/registry/TenantPoolRegistryTest.java`; extend
  `common/tenant/ThreadLocalTenantContextTest.java`; update `platform/registry/RegistryChangelogIT`
  (`keepsPrimaryDataSourceAndTenantLiquibase_edge_72`: with routing the primary is the router and the tenant Liquibase
  still runs through `spring.liquibase.url`); `CatalogLookupsIT` and `WorkspaceCatalogIT` load only
  `RegistryDataSourceConfig` and stay unchanged (`TenantDataSourceConfig` is not imported by it); extend `platform/registry/RegistryPasswordCliTest.java`
**Pre-deploy (Hiếu, on the VPS, before the merge, because CD deploys every merge to `main`):** Task 6-1 is deployed;
`TENANT_DB_HOST` reaches backend and worker (set in the compose file); the env file has every new name of
`infra/staging.env.example` (CD fails otherwise); bluefin's row password passes `verify` with the deployed
`CATALOG_SECRET_KEY` (#89; on anything but `OK` do not merge); still one Registry row. **Decided in planning (builder check):**
the running image has no `verify`, so the `infra/README.md` step builds the PR head from a separate checkout (not
`/srv/tsolve/src`) as `tsolve-backend:verify`, reads the stored value with `psql` from `tenant_workspace` into
`STORED_DB_PASSWORD`, and runs the CLI once (`docker run --rm --network none --entrypoint java`, variables passed by
name with `-e NAME`, never as `NAME=value` arguments), then removes the image and the checkout.
**Staging notes:** CD does not recreate `db`; it only warns "manual step needed" for the compose file. Right after the
CD run, on the VPS: `dc up -d --wait db`. **The database restarts** (a short outage for the app and Keycloak on
staging); then `SHOW max_connections` gives 300, and sign in on bluefin again.
**Dependencies:** Tasks 3a, 4a-1 to 4c, 5, 6a-2; **Task 6-1 merged and deployed on staging** (the row guard of Task 5 is
switched on after this task, in wave 4)
**Estimated size:** medium (9 production files plus config, 12 tests plus one updated; over the size guide, accepted in N1). One
QA card and one developer card. Branch `feat/KAN-254-platform-tenant-routing`.
**Done when:** `TenantRoutingIT` and `RegistryPasswordCliTest` pass (routing with a pool of one connection and with two
databases), CI is green on the PR, `verify` printed `OK` before the merge, and after the deploy and the `db` restart
bluefin signs in and works as before.

---

## Task 11a: Startup migrator: every Workspace database migrated at web startup — KAN-475

**Story:** STORY-008, STORY-001
**Feature:** startup-migrator
**Assignee:** Trần Trung Hiếu; Jira KAN-475
**After this task you can:** deploy a merge that adds a tenant changeset and see it applied to every Workspace database
in the Registry, its id in that row's `schema_version`; a broken database turns CD red and the log names its site.
**Covers:** AC-008.4, AC-008.9, AC-001.15 (the `schema_version` part: the version last applied is kept current).
**Design:** Startup migration (Task 11a); Database routing; Key Decisions R14.
**Description:** `TenantMigrator` (new, `applyAll()` only; Task 7 adds `apply(workspace)`): for **every** Registry row,
`ACTIVE` and `SUSPENDED`, one at a time, ordered by `site_name`, it applies `spring.liquibase.change-log`
(`classpath:db/changelog/db.changelog-master.xml`, the same path and changeset ids, so a database already migrated is a
no-op) as the row's `db_user` (decrypted `db_password`, `TENANT_DB_HOST` / `TENANT_DB_PORT`, a connection of its own,
`db_name` checked before it goes into the JDBC URL), then writes the id of the last tenant changeset into that row's
`schema_version`. The first failure (decrypt, connect or changeset) throws an error that names the site name, holds no
password, and stops the run: later databases are not touched, earlier ones stay migrated, the failed row keeps its old
`schema_version`. `TenantStartupMigrator` runs it during context startup, after the Registry changelog and before the
routing `DataSource` is ready (R14), so the web process never reports healthy after a failure. Where it runs (routing on
and not the `worker` profile) Boot's tenant Liquibase is off and the `tenantLiquibaseConnection` bean goes. With no
Registry URL or in the `dev` profile, behaviour stays as today. `application-worker.yml` sets
`spring.liquibase.enabled: false`: the worker never runs Liquibase.
**Check while building:** routing ITs whose Registry rows point at no real database would now fail at startup, and a
test that runs the `worker` profile may rely on Boot's Liquibase for its schema: fix the test setup, not the gate. The
staging health check (`start_period` and retries) must outlast the migration.
**Edge rows (Critical/High):** #44 (changelog fails on one Workspace → startup stops, names the site name, leaves the
others as they are).
**Tests (about 8):** `TenantStartupMigratorTest` (doubles): every row migrated, `SUSPENDED` included (AC-008.4); a
failure names the site name with no password in the message, and later rows are not touched (AC-008.9, Edge #44);
`schema_version` written only for a database that succeeded (AC-001.15); an empty Registry starts; no migrator bean in
the `worker` and `dev` profiles or with no Registry URL, and Boot's tenant Liquibase is off where it runs (AC-008.4).
`TenantStartupMigratorIT` (real PostgreSQL): two databases, each owned by its `db_user`, get the changelog and the last
changeset id; a second run applies nothing; one broken database fails the context start with its site name.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/tenantdb/TenantMigrator.java`, `TenantStartupMigrator.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/registry/RegistryRepository.java` (list every row's connection;
  write `schema_version`), `backend/src/main/java/vn/tsolve/platform/registry/TenantDataSourceConfig.java`,
  `backend/src/main/resources/application-worker.yml`
- Test: `backend/src/test/java/vn/tsolve/platform/TenantStartupMigratorTest.java`, `TenantStartupMigratorIT.java`
**Dependencies:** Tasks 3a, 4a-2, 6-2 (merged). Done before Tasks 7 – 10 and 12; blocks the second staging Workspace
`northwind` (KAN-97), whose hand-made database must be owned by its own `db_user`, with the `vector` extension created by
a superuser.
**Estimated size:** small
**Done when:** merged, CD green, bluefin still signs in.

---

## Task 7a: Provisioning service: create a Workspace in one all-or-nothing saga — KAN-255

**Story:** STORY-013, STORY-001, STORY-004
**Feature:** provisioning-core
**Assignee:** Trần Trung Hiếu (KAN-240); Jira sub-task KAN-255 (with Task 7b, one PR; its WP-11 parts belong to KAN-518)
**After this task you can:** (plumbing, serves Task 9 and the Console's approval) call `WorkspaceProvisioning.create` in
`WorkspaceProvisioningIT` and see a new database, its runtime user, the applied changelog, `tenant_identity`, the
Registry rows with the company name and `first_admin_account_id`, and the first Admin Account; and see a forced failure
leave nothing behind.
**Covers:** AC-013.1 (steps 1–6, the company name and the first Admin's id recorded, and the print of the address, via
the service), AC-013.6, AC-013.11 (resolution is tested again in Task 10), AC-013.13 (`create`; its refusals are Task 7b),
AC-013.14, AC-013.15 (the check; the real queue is Task 8a), AC-013.16, AC-013.17 and AC-013.18 (with a double port; the
real queue is Task 8a), AC-013.20, AC-013.22, AC-013.23, AC-013.24, AC-001.26 (the Workspace runtime user reaches only its
database), AC-001.28 (the row is written, then writes revoked), AC-001.32 (Workspace users), AC-001.35 (`company_name`
and `first_admin_account_id` written; the columns are Task 27), AC-004.28 (no REST endpoint creates a Workspace: source
scan).
**Design:** Provisioning; Issue Assist redesign (WP-11) — Provisioning; Roles and grants; Key Decisions R9, R10, R6.
**Description:** `WorkspaceProvisioning` (interface, `create(siteName, adminEmail, googleDomain, companyName)`; the other
methods come with Tasks 9 and 28), `WorkspaceProvisioningService` (`create` only; steps and compensation of the
design), `TenantDatabaseProvisioner` (role, `CREATE DATABASE … TEMPLATE tsolve_template`, grants, drop `WITH (FORCE)`),
`TenantMigrator.apply(workspace)` (added to Task 11a's class; owner user; returns the last changeset id for
`schema_version`), `FirstAdminCreator` and `InvitationJobQueue` (ports, no implementation
here), `WorkspaceRuleException` (extends `BusinessRuleException`). Step 4 stores the company name trimmed; step 6 stores
the Account id that `createFirstAdmin` returns in `first_admin_account_id` (WP-11). A start-up check refuses the `ops`
and Console profiles without a bean for each port (AC-013.15). This task also adds `insert(row)` (password already
encrypted) and `updateStatus` to `RegistryRepository` (left out of Task 4a-1), with their tests.
**Edge rows (Critical/High):** #57 (any step or
`createFirstAdmin` fails → compensation, nothing visible), #62 (no password or email in logs or the Jobs database), #64
(no port bean → refuses to start). Medium: #60, #61.
**Tests (about 12; ports are doubles in test sources):** happy path (every step, `schema_version` set, the pool of the
new Workspace opens, the company name stored trimmed, `first_admin_account_id` = the id the double returned,
AC_001_35); compensation after a failure at each of steps 2–6 and the failing step is named, with
`WorkspaceSignInProvisioner.remove` called once step 5 was reached (AC_013_23); `createFirstAdmin` receives the
lower-case email inside `runIn`; invitation queued once after the commit with ids only, a queue failure keeps the
Workspace (AC-013.17, AC-013.18); log capture (Edge #62); a source scan fails when a class outside the Console, `ops`
and `seed` calls the service (AC-013.20, AC-004.28).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/service/WorkspaceProvisioning.java`, `FirstAdminCreator.java`,
  `InvitationJobQueue.java`
- Create: `backend/src/main/java/vn/tsolve/platform/service/impl/WorkspaceProvisioningService.java`
- Create: `backend/src/main/java/vn/tsolve/platform/tenantdb/TenantDatabaseProvisioner.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/tenantdb/TenantMigrator.java` (`apply`)
- Create: `backend/src/main/java/vn/tsolve/platform/exception/WorkspaceRuleException.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/registry/RegistryRepository.java` (`insert`, `updateStatus`)
- Test: `backend/src/test/java/vn/tsolve/platform/WorkspaceProvisioningIT.java`, `ProvisioningSourceScanTest.java`
**Dependencies:** Tasks 3a, 4, 5, 6-2, 11a, 27 (the WP-11 columns); `be-foundation` Task 1. The real `FirstAdminCreator`
(`identity`, KAN-247) and `InvitationJobQueue` (`platform`, on the worker's `WebJobQueue`; Task 8a) are needed from Task 9 on.
**Estimated size:** medium
**Done when:** `WorkspaceProvisioningIT` passes including the compensation at every step.

**Note (from the Task 6-2 review, KAN-254):**
- `ProvisioningLock` takes the primary DataSource unbound and throws `NoTenantException` with routing on. Move it to the Registry pool (bound; its lock would cover one Workspace database only).
- Validate `db_name` before it goes into the JDBC URL (`TenantPoolRegistry`, review M1).

**Note (from the Task 11a review, KAN-475):**
- Fix the `schema_version` bug (BUG-414): the column must hold the newest non-runAlways changeset, in `TenantMigrator` and `registry-adopt-workspace.sh`.
- Add `!ops` to the startup migrator runner only; keep the bean.

---

## Task 7b: Provisioning rules: the refusals of `create`, with the field the Console needs — KAN-255

**Story:** STORY-013
**Feature:** provisioning-rules
**Assignee:** Trần Trung Hiếu (KAN-240; WP-11 parts KAN-518); Jira sub-task KAN-255 (one PR with Task 7a)
**After this task you can:** (plumbing, serves Task 9 and the Console's approval screen) call `create` with a taken site
name, an email of another Workspace, a Google domain of another Workspace or a blank company name in
`WorkspaceProvisioningRulesIT`, and see each refused before anything is created, with the field (`siteName`, `email`,
`googleDomain`, `companyName`) and `MSG155` / `MSG138` where the spec gives a code.
**Covers:** AC-013.2, AC-013.3, AC-013.4, AC-013.5, AC-013.13 (each refusal a `BusinessRuleException` with its field),
AC-013.19, AC-013.21, AC-013.25, AC-013.26.
**Design:** Provisioning (step 1); Issue Assist redesign (WP-11) — Provisioning.
**Description:** `WorkspaceRules` checks before step 1, in this order: site name (RFC 1123 label, reserved names
`admin`, `login`, `api`, `www`, `grafana`, `staging`, taken), email (format; another Workspace → `MSG155` on `email`,
GBR-16 in the script message), Google domain (missing or invalid, AC-013.21; another Workspace's, compared lower-case
→ `MSG138` on `googleDomain`), company name (missing, blank after trimming or over 200 characters → `companyName`). At
step 4 a unique violation on `workspace_email.email` maps to `MSG155`, on `tenant_workspace.google_domain` to `MSG138`
and on `site_name` to the taken-name refusal, before step 5 (no Keycloak object), and the saga undoes steps 1–3
(AC-013.19, AC-013.25). Two Workspaces may share a company name.
**Edge rows (Critical/High):** #58 (two creations for the same email or site name), #118 (two creations for the same
Google domain). Medium: #119 (company name of exactly 200 characters after trimming is accepted; 201 refused).
**Tests (about 11):** `WorkspaceRulesTest`: label, each reserved name, invalid email, invalid domain, company name blank,
200 and 201 characters, one field per refusal (AC_013_2, AC_013_3, AC_013_4, AC_013_21, AC_013_26);
`WorkspaceProvisioningRulesIT`: taken site name, email of another Workspace → `MSG155` (AC_013_5), Google domain of
another Workspace in another case → `MSG138` (AC_013_25), two Workspaces with one company name both created
(AC_013_26), race for one email and race for one Google domain → one created, the other refused at step 4 with no
`WorkspaceSignInProvisioner.provision` call and nothing left (AC_013_19, AC_013_25).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/service/impl/WorkspaceRules.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/service/impl/WorkspaceProvisioningService.java`,
  `backend/src/main/java/vn/tsolve/platform/exception/WorkspaceRuleException.java`
- Test: `backend/src/test/java/vn/tsolve/platform/WorkspaceRulesTest.java`, `WorkspaceProvisioningRulesIT.java`
**Dependencies:** Tasks 7a, 27 (the unique Google domain).
**Estimated size:** small
**Done when:** both test classes pass, including the two races.

---

## Task 7c: New ownership on a fresh volume and in local development — KAN-255

**Story:** STORY-001
**Feature:** new-server-ownership
**Assignee:** Trần Trung Hiếu (KAN-240); Jira sub-task KAN-255 (one PR with Tasks 7a, 7b and 7d)
**After this task you can:** run `docker compose down -v` once, then `up`, and see in `psql \l` that `DB_NAME` is owned
by `DB_MIGRATION_USER`; start the backend with `dev` and use `acme.localhost` and `beta.localhost` as before.
**Covers:** AC-001.26, AC-001.28 (the runtime user cannot write `tenant_identity`), AC-001.32 (the runtime user does not
own the tables a policy depends on), AC-001.33.
**Design:** Roles and grants — Who owns `DB_NAME` (ownership, init grants, safety net, `dev`, no routing, local volume;
answers Q1, Q2, Q4, Q5).
**Description:** `10-tsolve-dbs.sh`: `ensure_db` takes the user that gets `CONNECT` as a third argument; a new `DB_NAME`
is owned by `DB_MIGRATION_USER`; an existing one keeps its owner (no `ALTER DATABASE … OWNER`); on every run the grant
and default-privilege step inside `DB_NAME` and the revoke on `tenant_identity` when it exists and `DB_USER` does not own
it. New `application-dev.yml`: the datasource connects as the owner. `application.yml`: `spring.liquibase.user/password`
are the owner values; a context without `DB_MIGRATION_*` set starts as it does today (check the existing ITs). README
"Local development": the one-time `down -v` reset; `dev` runs as the owner; without routing use `dev` (otherwise no row
is visible). `.env.example` comments: `DB_USER` is the runtime user, `dev` uses `DB_MIGRATION_*`. `e2e/README.md`: one
note saying the same. Do not change the row guard or any policy.
**Edge rows (Critical/High):** #120 (an existing owner is not replaced), #121 (no write on `tenant_identity`).
**Tests (about 6):** `DataPlaneRolesIT`: `DB_NAME` is owned by the owner role and the other three by their own users;
the owner is refused on the Keycloak, Jobs and Registry databases and allowed on `DB_NAME`; `DB_USER` connects to
`DB_NAME` only (AC_001_26, AC_001_33); a table the owner creates is readable and writable by `DB_USER`, which cannot
`CREATE TABLE` in `public` or `TRUNCATE` (42501, AC_001_32); a second run exits 0 and keeps the owner, and a probe
database pre-created `OWNER DB_USER` (run with a `DB_NAME` override) keeps it, then is dropped; after the owner creates
`tenant_identity` and the script runs, `DB_USER` gets 42501 on INSERT (AC_001_28). `LocalDatabaseUsersTest`: with `dev`
the datasource user is the owner; without it the datasource user is `DB_USER` and the Liquibase user is the owner.
**Files:**
- Modify: `infra/postgres/init/10-tsolve-dbs.sh`, `backend/src/main/resources/application.yml`, `.env.example`,
  `infra/README.md` (Local development), `e2e/README.md`
- Create: `backend/src/main/resources/application-dev.yml`
- Test: `backend/src/test/java/vn/tsolve/platform/DataPlaneRolesIT.java` (modify), `LocalDatabaseUsersTest.java` (new,
  same folder)
**Dependencies:** Tasks 1, 5, 6-2.
**Estimated size:** small
**Done when:** `DataPlaneRolesIT` and `LocalDatabaseUsersTest` pass.

---

## Task 7d: New server: the first migration, `tenant_identity` and then the Registry row — KAN-255

**Story:** STORY-001
**Feature:** new-server-bootstrap
**Assignee:** Trần Trung Hiếu (KAN-240); Jira sub-task KAN-255 (one PR with Tasks 7a, 7b and 7c)
**After this task you can:** on an empty volume with routing on, start `db`, `db-init` and `backend`, run
`registry-adopt-workspace.sh` once, and see `DB_NAME` migrated, `tenant_identity` written, the Registry row there with
its `schema_version`, and `seed-first-admin.sh` working without a restart.
**Covers:** AC-001.28 (the row is written, then writes revoked), AC-001.32; fixes BUG-465.
**Design:** Roles and grants — Who owns `DB_NAME` (new server; answer Q3).
**Description:** `TenantBootstrapCli` (values by environment, none on argv, no password in the output; the
`RegistryPasswordCli` pattern): connected as `DB_MIGRATION_USER`, `TenantMigrator.apply` on `DB_NAME`, then in one
transaction `tenant_identity` = `TSOLVE_DEMO_WORKSPACE_ID` (`ON CONFLICT DO NOTHING`), refuse another id, revoke
`INSERT, UPDATE, DELETE, TRUNCATE` from `DB_USER`; print the last changeset id. `registry-adopt-workspace.sh`: the
fresh branch of the design (owner owns `DB_NAME`, no Registry row, and no `databasechangelog` or no identity row), then
the script goes on as today; refuse and point to the hand-over when the changelog is missing and `DB_USER` owns the
database. README section 4 "New server": the order `db`, `db-init`, `backend`, adopt, first Admin.
`TenantDatabaseProvisioner` stays unchanged.
**Edge rows (Critical/High):** #121, #122 (a stopped bootstrap finishes on a rerun), #123 (another identity is refused).
**Tests (about 8):** `TenantBootstrapCliIT` (shared `PostgresTestBase` container, its own probe database): migrates an
empty database, writes the identity and prints the changeset id; `DB_USER` then gets 42501 on writing
`tenant_identity` and sees no row without the tenant setting (BUG_465, AC_001_28); a second run succeeds and changes
nothing; a migrated database with no identity row gets it; another id is refused. `infra/tests/registry-adopt.test.sh`:
fresh database → bootstrap and Registry row (BUG-465); rerun → "already adopted; nothing changed"; refusal when
`DB_USER` owns the database with no changelog.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/tenantdb/TenantBootstrapCli.java`
- Modify: `infra/scripts/registry-adopt-workspace.sh`, `infra/README.md` (New server), `docs/bug-log.md` (BUG-465:
  Status, Fixed in, Test)
- Test: `backend/src/test/java/vn/tsolve/platform/tenantdb/TenantBootstrapCliIT.java` (new),
  `infra/tests/registry-adopt.test.sh` (modify)
**Dependencies:** Tasks 7c, 7a (`TenantMigrator.apply`), 4a-2.
**Estimated size:** small
**Done when:** `TenantBootstrapCliIT` and `registry-adopt.test.sh` pass, and the bug row is updated.

---

## Task 8a: Invitation job queue: `InvitationJobQueue` on the worker's web job queue — KAN-256

**Story:** STORY-013, STORY-001
**Feature:** invitation-job-queue
**Assignee:** Trần Trung Hiếu (KAN-240; Jira sub-task KAN-256)
**After this task you can:** (plumbing, serves Tasks 9, 12 and 15) call `WorkspaceProvisioning.create` in
`InvitationJobQueueIT` and see one waiting row in `jobrunr_jobs` of the Jobs database. Its payload is
`TenantJobRequest(workspaceId, "platform.first-admin-invitation", accountId)`, with no email. Then start the worker
context on the same database and see the placeholder handler run once inside the new Workspace and log only the two ids.
**Covers:** AC-013.15 (the `ops` profile has an `InvitationJobQueue` bean when web jobs are on, and refuses to start
without one); AC-013.17 (after the commit, one job holding the two ids; the email text is Task 8b); AC-013.18 (if the
enqueue fails, the Workspace is kept and the log line has no email; the worker's retry of the job is Task 8b).
AC-001.32 and AC-001.33 are not covered here: this task opens no Jobs connection of its own (the worker's
`JobRunrRuntime` does; `DataPlaneRolesIT` of Task 7c already cites both).
**Design:** Provisioning (step 7); Key Decisions R10 (reworded), H-Q3 (unchanged).
**Description:**
- `JobRunrInvitationJobQueue implements InvitationJobQueue` (`platform/service/impl/`). Its constructor takes
  `WebJobQueue` and `TenantContext`. `queueFirstAdminInvitation(workspaceId, accountId)` runs
  `tenantContext.runIn(workspaceId, () -> webJobQueue.enqueue(FirstAdminInvitationJobHandler.TYPE, accountId))`. The
  bean has the same `@ConditionalOnExpression` as `WebSuggestionJobQueue`: web jobs on, worker off. Without web jobs
  there is no bean, so `ProvisioningPortsCheck` stops the `ops` start and names `InvitationJobQueue` (AC-013.15).
- The queue does not catch errors. `WorkspaceProvisioningService` already catches a `RuntimeException` from the queue and
  logs only the exception's class name and the site name, so AC-013.18 and Edge #62 hold without a new exception type.
- `FirstAdminInvitationJobHandler implements TenantJobHandler` (`platform/service/impl/`, `@Component`, `TYPE =
  "platform.first-admin-invitation"`). In 8a it is a minimal handler: `execute(accountId)` logs the bound Workspace id and
  the Account id at INFO, with no email, and returns. Task 8b replaces its body. It must exist in 8a, or every job fails
  with "Unknown job handler type" and goes through all of JobRunr's retries.
- `application-ops.yml` (created here; Task 9 adds the rest): `tsolve.worker.web-jobs-enabled: true` and
  `tsolve.worker.enabled: false`. `ops` then always queues; a missing `JOBS_DB_URL` stops the start with the worker's
  own clear message (`WebJobsConfiguration`).
- Decided in planning: `TenantJobRequest` also stores the job type `platform.first-admin-invitation`. It is the job's
  kind, not data, so AC-013.17 ("only the Workspace id and the id of the first Admin Account") holds and no spec change
  is made (Hiếu, 2026-12-14, Q4 = A).
- No change to `WorkspaceProvisioningService`, to any `worker` file, to `pom.xml` (main already has `org.jobrunr:jobrunr`
  8.6.0; the Spring Boot starter is not used), to `application.yml` or to `.env.example` (`JOBS_DB_*` are there).
**Edge rows:** #62 (the payload holds ids only), #64 (the `ops` profile without web jobs refuses to start), #70 (the Jobs
database is down: the lazy runtime fails within `TSOLVE_WORKER_CONNECTION_TIMEOUT`, 3 s, and the Workspace is kept),
#71 (reworded: each call stores one job; `create` calls once), #71b (new: a caller has already bound another Workspace:
`runIn` refuses; on a resend the service logs it and the Workspace is kept, and through `create` step 6 refuses first and
the Workspace is undone).
**Tests (about 6):**
- `JobRunrInvitationJobQueueTest` (unit): enqueues with the type and the Account id while the given Workspace is bound;
  the binding is released afterwards; a `WebJobQueue` failure reaches the caller (AC_013_17, AC_013_18, Edge #71b).
- `FirstAdminInvitationJobHandlerTest` (unit, log capture): logs the two ids and no email.
- `InvitationJobQueueIT` uses the shared `WorkerJobsDatabase` container (AGENTS §8: no new container), in the style of
  `WebJobsIT`. With `WebJobsConfiguration` plus the new bean, `create` (double `FirstAdminCreator`) stores exactly one job
  after the commit, and its deserialized parameters equal `TenantJobRequest(newId, TYPE, accountId)` (AC_013_17, Edge
  #62). A worker context on the same database then runs the handler inside `newId`. With a Jobs URL that cannot be
  reached, `create` returns the Workspace and the log line has no email (AC_013_18, Edge #70).
- `ProvisioningPortsCheckTest` (extended): with `ops` + web jobs + Jobs settings the context starts; without the flag it
  refuses and names `InvitationJobQueue` (AC_013_15, Edge #64).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/service/impl/JobRunrInvitationJobQueue.java`,
  `backend/src/main/java/vn/tsolve/platform/service/impl/FirstAdminInvitationJobHandler.java`,
  `backend/src/main/resources/application-ops.yml`
- Test: `backend/src/test/java/vn/tsolve/platform/JobRunrInvitationJobQueueTest.java`,
  `FirstAdminInvitationJobHandlerTest.java`, `InvitationJobQueueIT.java`; modify `config/ProvisioningPortsCheckTest.java`
**Dependencies:** Task 7a (port and service, merged in #508). The worker's `WebJobQueue` (BUG-342) and
`WorkerJobsDatabase` are already on main. No worker review is needed: the code only calls a public worker interface.
**Estimated size:** small (3 production files)
**Done when:** the four test classes pass and the IT shows one job with ids only, run by the handler.

---

## Task 8b: The real first-Admin invitation email: subject, body and the worker's email outbox — KAN-256

**Story:** STORY-013
**Feature:** invitation-email
**Assignee:** Trần Trung Hiếu (KAN-240; Jira sub-task KAN-256). The `identity` side (the email lookup) is a small
change in `identity`'s files, written in the same PR; it needs the `identity` spec change below first.
**After this task you can:** create a Workspace with first Admin `admin@bluefin-demo.io.vn` on the local stack (with the
worker running) and see one row in `email_outbox` for that address, with the subject and body of AC-013.17, and the
mail arrive in the local mail catcher.
**Covers:** identity AC-010.11 (the email lookup), AC-013.17 (the email tells the Admin the address of the Workspace site and to sign in with Google), AC-013.18
(a mail that cannot be sent is retried by the worker's outbox and logged without the address; a failed job is retried by
JobRunr). It does not cover AC-001.33: see "Follow-up" in the hand-off of this plan change (the `email_outbox` table holds
recipients and bodies in the Jobs database).
**Design:** Provisioning (step 7, the handler); Key Decisions R10 (reworded), R10b (new).
**Description:**
- New port `AccountEmailLookup` (`platform/service/`, declared by `platform`, implemented by `identity`, called inside
  `TenantContext.runIn(workspaceId)`, the same shape as `FirstAdminCreator`): `String emailOf(UUID workspaceId, UUID
  accountId)`. It throws when no Workspace is bound, the bound one is not `workspaceId`, or the Account does not exist
  (the rule of `FirstAdminCreator.hasSignedIn`). Implementation: `identity/service/impl/AccountEmailLookupImpl.java`
  (reads the Account's email in the bound Workspace database; logs nothing about it). There is no `ProvisioningPortsCheck`
  start check for it (decided Q1 = A): AC-013.15 names only two ports, and in the worker constructor injection already
  stops the start and names the missing type.
- `FirstAdminInvitationJobHandler.execute(accountId)` (runs in the worker, inside the Workspace): reads the Admin's
  email with `AccountEmailLookup`, builds the site address from the Workspace's site name (`WorkspaceCatalog.findById`) and
  `TSOLVE_SITE_ORIGIN_TEMPLATE`, writes the subject and the body, and calls `EmailOutboxService.queue(new
  OutboundEmail(email, subject, bodyText, bodyHtml))` while the Workspace is bound (worker AC-004.1), as its last step, so
  a failure earlier queues nothing and a retry normally does not send twice (at-least-once: if JobRunr fails to record
  the success after the insert, the job runs again and a second email can be queued). The outbox sends it and retries. Nothing but the two ids
  is logged.
- The handler is `@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")`, like
  `DraftReminderEmailHandler`: `EmailOutboxService` exists only in the worker context, so without it the web context fails
  to start.
- If `TSOLVE_SITE_ORIGIN_TEMPLATE` is blank in the worker, the handler fails the job at run time (decided Q2 = A). The
  message names the variable and holds no address, nothing is queued, and JobRunr retries, so a fixed configuration
  recovers.
- `bodyHtml` HTML-escapes `{workspaceName}` (edge #71d): a name with `<`, `&` or a quote cannot inject markup. The subject
  and the plain-text body keep the raw name.
- The subject alone normalizes the name (edge #71e): control characters and line breaks become one space, the name is
  trimmed and cut so the whole subject is at most 255 characters (the outbox limit). The plain-text body and `bodyHtml`
  keep the full name. No change to the spec or to `WorkspaceRules`.
- Email text (English only; draft, Hiếu reviews). AC-013.17 gives only the content: the site address and to sign in with
  Google. No password, no token, no deadline, no support address. The handler fills `{workspaceName}` (from
  `WorkspaceCatalog.findById`) and `{siteAddress}` (built as above). `bodyHtml` is the same lines as plain paragraphs, with
  `{siteAddress}` as a link and nothing else added.
  - Subject: `Your T-Solve Workspace {workspaceName} is ready`
  - Body (plain text):
    ```
    Hello,

    The T-Solve Workspace "{workspaceName}" has been created for you, and you are its first Admin.
    Open the Workspace site: {siteAddress}
    Sign in with Google, using this email address.
    ```
  Example for the tests: recipient `admin@bluefin-demo.io.vn`, `{workspaceName}` = `Bluefin demo`, `{siteAddress}` built
  from site name `bluefin-demo`.
- Demo value: the first Admin of the demo Workspace `bluefin-demo` is `admin@bluefin-demo.io.vn` (Hiếu, 2026-12-14). It is
  a test and demo value, not a spec value; Task 12's seed file and `InvitationEmailIT` use it.
**Edge rows:** #62 (no email in the job or the logs), #70 (the Jobs database fails: the Workspace was already kept), new #71c (the Account's email cannot be read: the job fails and is retried, logs show the two
ids only), new #71d (the company name is HTML-escaped in `bodyHtml`), new #71e (a company name with control characters or a very long
name does not make the subject invalid).
**Tests (about 6):** `FirstAdminInvitationJobHandlerTest` (doubles for `AccountEmailLookup`, `WorkspaceCatalog` and
`EmailOutboxService`): one outbox call to the Admin's email, the subject is exactly `Your T-Solve Workspace Bluefin demo
is ready`, the body is exactly the draft text above with `Bluefin demo` and the built site address filled in (it holds the
address and the line "Sign in with Google, using this email address."), no log line holds the address (AC_013_17,
AC_013_18); a lookup failure is thrown so JobRunr retries (Edge #71c); the worker retries a failed job: the handler fails when the
Account's email cannot be read, the job stays failed and JobRunr retries it (AC_013_18); the handler never throws a message
that holds the email, because JobRunr stores a failed job's exception message in `jobrunr_jobs` (Edge #62); a blank
`TSOLVE_SITE_ORIGIN_TEMPLATE` fails the job with a message that names the variable, holds no address and queues nothing
(U7, Edge #71c); a company name `Bluefin & Co <b>demo</b>` is escaped in `bodyHtml` and raw in the subject and `bodyText`
(U3, Edge #71d); a name with line breaks or control characters gives a one-line subject, and a name of 200 code points
(astral characters) gives a subject of at most 255 characters (Edge #71e);
`AccountEmailLookupIT` (`identity`, one Workspace database): the right email, and a refusal for an unbound or wrong
Workspace and an unknown Account; `InvitationEmailIT` (`WorkerJobsDatabase`, worker context): `create` with the double
creator queues the job, the worker runs it, one `email_outbox` row exists for `admin@bluefin-demo.io.vn` with the draft
subject.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/service/AccountEmailLookup.java`,
  `backend/src/main/java/vn/tsolve/identity/service/impl/AccountEmailLookupImpl.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/service/impl/FirstAdminInvitationJobHandler.java` (the real body)
- Test: `backend/src/test/java/vn/tsolve/platform/FirstAdminInvitationJobHandlerTest.java`, `InvitationEmailIT.java`;
  `backend/src/test/java/vn/tsolve/identity/account/AccountEmailLookupIT.java`
**Dependencies:** Task 8a; the email text (the draft above, Hiếu reviews); a Change Mode on the `identity` spec (a new criterion in
STORY-010 for `emailOf`, next to AC-010.9 and AC-010.10) and a line in `platform` spec's Interface Contracts for the
port, both before any code (spec edits are not part of this plan change). `worker` Task for the email outbox
(`EmailOutboxService`) is already on main.
**Estimated size:** small to medium (2 production files created, 1 changed; about 6 tests)
**Done when:** the three test classes pass and the walkthrough shows the outbox row.

---

## Task 9: Ops script: create, suspend and reactivate a Workspace by hand (split into 9a and 9b) — KAN-257

Planned in two steps on 16/12 (KAN-257; plan check `prompts/handoffs/KAN-257-task-9-plan-check.md`, blocking gaps B1 to B4
closed below; decisions by Hiếu, 16/12). One branch `feat/KAN-257-platform-ops-script` and one PR, two task steps, each one
QA card and one developer card, **9a** first. 9a alone shows nothing to try, so there is no PR between them; the PR text says
the vertical slice is demonstrable only when 9b has landed. A dependency line of another task that says "Task 9" means 9a and
9b together unless it names one. Neither step adds `resend-invitation` (Task 28), the Operator Audit or the
`OperatorAuditTrail` start check (Task 29, iteration 2): QA does not test AC-013.27, AC-013.30 or AC-013.31 here.

**Story:** STORY-013

## Task 9a: Ops runner in Java: wiring, suspend and reactivate, events, `OpsRunner` — KAN-257

**Story:** STORY-013
**Feature:** ops-runner
**Assignee:** Trần Trung Hiếu (KAN-240); Jira sub-task KAN-257 (branch `feat/KAN-257-platform-ops-script`)
**After this task you can:** run the backend in the `ops` profile on the host (`mvn spring-boot:run
-Dspring.profiles.active=ops -Dspring-boot.run.arguments="create --site acme --admin-email admin@acme.test --google-domain
acme.test --company-name 'Acme Ltd'"`, with the local `.env`), see the address printed and the database and the Registry row in
`psql`, then `suspend --site acme` and `reactivate --site acme`. This is for the developer's own check; the script and the
container come with 9b.
**Covers:** AC-013.1 (the four options and the printed address, the Java side), AC-013.2 – AC-013.4 (each refusal exits
non-zero, one parameterized test), AC-013.5 and AC-013.6 (the runner maps the service's refusal and its undo failure to a
non-zero exit naming the rule or the step; the rules themselves are 7b and 7a), AC-013.7, AC-013.8, AC-013.9, AC-013.10,
AC-013.12 ("prints no password"), AC-013.21, AC-013.25, AC-013.26 (one `OpsRunnerIT` line each that the refusal reaches the
exit code with the rule named; the rules are enforced by `WorkspaceRules` and the service on main).
**Design:** Provisioning; Security chains; Key Decisions R9.
**Description:**
- Wiring (B1): `backend/src/main/java/vn/tsolve/platform/config/OpsProvisioningConfig.java`, `@Profile("ops")`, creates
  `TenantDatabaseProvisioner` (host and port from `tsolve.tenant-db.*`, the owner from `DB_MIGRATION_USER/PASSWORD`,
  `application.yml:88-95`; plus the template and the name prefix, see the variable bullet below) and
  `WorkspaceProvisioningService` (the Registry repository, the `PlatformTransactionManager`, the invitation queue of 8a, the
  `FirstAdminCreator` and the event publisher, the publisher being the last constructor parameter). It reuses the Registry beans
  the `ops` profile already starts with (`registryDataSource`, `RegistryRepository`) and the 8a queue; it adds no second
  Registry pool. `OpsProvisioningConfig` must not name the `WorkspaceProvisioning` type (`platform/config/` is not on the
  `ProvisioningSourceScanTest` allow-list); it reads `tenantDataSources` and `registryTransactionManager` by name.
- Interface and service (B2): `WorkspaceProvisioning` gets `suspend(siteName)` and `reactivate(siteName)` (spec contract,
  spec.md ~line 581; `resendFirstAdminInvitation` is Task 28). `RegistryRepository` gets a status update (Active to
  Suspended and back; returns whether a row changed, so a no-op is detected). `WorkspaceProvisioningService` gets an
  `ApplicationEventPublisher` in its constructor, so its four test call sites change: `AbstractWorkspaceProvisioningIT.java`
  (line 118), `InvitationJobQueueIT.java` (62, 121) and `InvitationEmailIT.java` (157). A no-op or unknown site is a
  `WorkspaceRuleException(null, "siteName", rule)`; `suspend` and `reactivate` trim and lower-case the site name, as `create` does.
- Events: `WorkspaceSuspended(UUID workspaceId)` and `WorkspaceReactivated(UUID workspaceId)` in `platform/dto/` (records,
  spec.md ~line 566), published in `TransactionSynchronization.afterCommit` as `create` does with its `TransactionTemplate`
  (design.md ~line 430); nothing published on a no-op.
- `OpsRunner` (`platform/seed/`, where `ProvisioningSourceScanTest.OPS_RUNNER` expects it; calls the service only through the
  `WorkspaceProvisioning` interface): parses `create`, `suspend`, `reactivate` and their options (`create`: `--site`,
  `--admin-email`, `--google-domain`, `--company-name`; WP-11), prints the address or the refusal, exits through
  `SpringApplication.exit` and an `ExitCodeGenerator`; like `RagEvalRunner`, it has a package-private constructor with an
  `IntConsumer` exit seam, which the test uses. Exit codes: 0 ok, 1 refusal or failed step, 2 usage. The failing step is named
  from the service's `IllegalStateException` message ("failed at step N", AC-013.6); refusals are `BusinessRuleException` /
  `WorkspaceRuleException`, and the runner prints the rule. When the refusal is a lost race (the service refuses after it had
  created the database) or a step fails, and the undo also fails, the runner prints an "undo also failed" note in both cases.
  No admin email appears in the output or the logs.
- `application-ops.yml` (Task 8a created it with the two `tsolve.worker.*` keys): add `spring.main.web-application-type:
  none`; the Jobs and Registry keys are already read from `application.yml:113-115`. One new non-secret variable,
  `TENANT_DB_NAME_PREFIX`, and an optional `TENANT_DB_TEMPLATE` (decided by Hiếu, 16/12): `application.yml` gets
  `tsolve.tenant-db.name-prefix: ${TENANT_DB_NAME_PREFIX:tsolve_local_ws_}` and `tsolve.tenant-db.template:
  ${TENANT_DB_TEMPLATE:tsolve_template}`. Both keys are added to `.env.example` (commented, defaults shown) and to
  `infra/staging.env.example` (active: `TENANT_DB_NAME_PREFIX=tsolve_staging_ws_`, `TENANT_DB_TEMPLATE=tsolve_template`) in
  this task (Hiếu, 16/12). (`TSOLVE_OPS_ACTOR` is Task 29.)
- The real `FirstAdminCreator` is the one in `identity` (KAN-247). `OpsRunnerIT` uses a test double for it, in test code
  only, never shipped.
**Edge rows:** #62 (the output and the logs hold no password), #63 (`suspend` twice, `reactivate` an Active one, an unknown
site name: a message, no second event; the service-level rules are tested in a service IT, `OpsRunnerIT` checks only the exit
code and the message; one named test per edge row).
**Tests (about 11):**
- `OpsRunnerIT` (about 8): create prints the address and exits 0, and stores one invitation job in the Jobs database
  (`createPrintsTheAddressAndQueuesOneInvitation_AC_013_1_AC_013_17`); each refusal exits non-zero with the rule named
  (parameterized, `eachRefusalExitsNonZero_AC_013_2_AC_013_3_AC_013_4_AC_013_5_AC_013_21_AC_013_25_AC_013_26`); a failed step
  exits non-zero and names the step (`aFailedStepNamesTheStep_AC_013_6`); no command deletes, renames or reads tenant data
  (AC-013.10); the output and the logs hold no password (`prints_no_password_AC_013_12_Edge_62`); the `ops` application
  starts with no web server and wires the provisioning beans (B1).
- `WorkspaceSuspendIT` (about 3, service level, new): `suspend` and `reactivate` publish one event each after the commit, none
  on a no-op or an unknown site (AC-013.8, AC-013.9, Edge #63).
- `ProvisioningSourceScanTest` stays unchanged and green.
**Files (about 8 production Java and YAML):**
- Create: `backend/src/main/java/vn/tsolve/platform/seed/OpsRunner.java`, `backend/src/main/java/vn/tsolve/platform/config/OpsProvisioningConfig.java`
- Create: `backend/src/main/java/vn/tsolve/platform/dto/WorkspaceSuspended.java`, `WorkspaceReactivated.java`
- Modify: `backend/src/main/java/vn/tsolve/platform/service/WorkspaceProvisioning.java`,
  `backend/src/main/java/vn/tsolve/platform/service/impl/WorkspaceProvisioningService.java`,
  `backend/src/main/java/vn/tsolve/platform/registry/RegistryRepository.java`
- Modify: `backend/src/main/resources/application-ops.yml` (created by Task 8a), `backend/src/main/resources/application.yml`
  (the two `tsolve.tenant-db` keys)
- Modify: `.env.example`, `infra/staging.env.example` (the two tenant-db variables)
- Test: `backend/src/test/java/vn/tsolve/platform/seed/OpsRunnerIT.java` (next to `OpsRunner`, an `ApplicationContextRunner` with
  the `IntConsumer` exit seam), `backend/src/test/java/vn/tsolve/platform/WorkspaceSuspendIT.java`; edit the four constructor
  call sites above
**Dependencies:** Tasks 7a, 7b, 8a (merged); `identity` KAN-247 (the real `FirstAdminCreator`; `AccountFirstAdminCreator` is
already on main, and `OpsRunnerIT` uses a test double either way, so KAN-247 is not a build dependency)
**Estimated size:** medium
**Done when:** `OpsRunnerIT` and `WorkspaceSuspendIT` pass and the host walkthrough above shows the address, the database
and the Registry row.

## Task 9b: Ops script: `workspace.sh`, the compose `ops` services and the runbook — KAN-257

**Story:** STORY-013
**Feature:** ops-script
**Assignee:** Trần Trung Hiếu (KAN-240); Jira sub-task KAN-257 (the same branch and PR as 9a)
**After this task you can:** run `infra/ops/workspace.sh create --site acme --admin-email admin@acme.test --google-domain
acme.test --company-name "Acme Ltd"` on the local stack, see the address printed and the database and the Registry row in
`psql`, suspend and reactivate it. A local `create` skips the Keycloak Organization (Q1 below). With `--admin-email` on the `bluefin` or `northwind` test domain (Hiếu's mail forwarder
notifies him), the worker started on the host sends the real first-Admin invitation mail through the SMTP of the local env,
and Hiếu checks that it arrives.
**Covers:** AC-013.1 (the script and its printed address), AC-013.2 – AC-013.4 (the script passes the messages and the exit
code through), AC-013.12 ("the owner credentials come from `.env`" and "no password printed"), AC-013.13 (the script holds no
logic). AC-013.11 (the next request after a create is served or refused) and AC-013.7's "the next request is refused with
`MSG150`" are tested only in `infra/tests/ops-script.test.sh`, which Task 11 adds once Tasks 10 and 11 exist; QA does not run
them for 9b.
**Design:** Provisioning; Infrastructure; Key Decisions R9.
**Description:**
- `infra/ops/workspace.sh` (AC-013.13: no `psql`, no `curl`, no logic; it only starts the container): picks local or staging
  through `TSOLVE_COMPOSE_FILE` / `TSOLVE_ENV_FILE`, as the registry-adopt workspace script does (Hiếu, 16/12), reads the owner
  credentials from that env file (`.env` locally), stops with a clear message when `DB_MIGRATION_PASSWORD` is missing, passes `JOBS_DB_URL`,
  `JOBS_DB_USER` and `JOBS_DB_PASSWORD` and the arguments to the `ops` service with `docker compose run --rm`, prints no
  password. The container's `HEALTHCHECK` fails for a no-web run and is harmless with `run --rm`; add `--no-healthcheck` or
  note it in the script. The builder may lower `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=75` for the short `ops` run.
- Local compose (B4, option A, Hiếu): an `ops` service in the root `docker-compose.yml`, profile-gated, that builds the
  backend image (`backend/Dockerfile`), `SPRING_PROFILES_ACTIVE=ops`, `env_file: .env`, and overrides `JOBS_DB_URL`,
  `REGISTRY_DB_URL` and `TENANT_DB_HOST` for the container network (`db`, not the host-style localhost values of
  `.env.example:104-107`). It has no ports and no `depends_on` beyond `db`, `db-init`. It leaves
  `KEYCLOAK_ADMIN_CLIENT_SECRET`, `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` empty (Hiếu, 16/12), because the container
  cannot reach Keycloak at `localhost:8180`; a local `create` therefore skips the Keycloak Organization.
- Real mail (Hiếu, 16/12): the local compose gets no mail service. The invitation job is sent by the worker, not by
  `ops`; the local `worker` service is Task 11, so until then the walkthrough starts the worker on the host
  (`SPRING_PROFILES_ACTIVE=worker`) and uses an `--admin-email` on the `bluefin` or `northwind` test domain; the mail goes out
  through the SMTP settings of the local env. [Open note for the builder: confirm which SMTP settings the local env reads
  (check what the Notification module and Task 8b already read; invent no key), and write the exact worker line in
  `infra/README.md`.]
- Staging compose (B3): an `ops` service in `infra/compose.staging.yml`, profile-gated, same image `tsolve-backend:staging`,
  `env_file`, on the staging network (`tsolve-staging_tsolve`) because `JOBS_DB_URL` there names the host `db`, no ports and
  no `depends_on` on Caddy. It does **not** use `x-no-unrelated-secrets`: `KEYCLOAK_ADMIN_CLIENT_SECRET`, `GOOGLE_CLIENT_ID`
  and `GOOGLE_CLIENT_SECRET` stay set, because `ProvisioningWiring.isConfigured` would otherwise wire the no-op sign-in
  provisioner and `create` would skip the Keycloak Organization (AC-013.22). It sets `SPRING_PROFILES_ACTIVE=ops` itself.
- Runbook (Edge #59): a paragraph in `infra/README.md` that lists the databases that are not in the Registry (orphan
  databases) and how to drop one by hand, plus the ops-script usage and how to start the worker on the host for the invitation mail.
**Edge rows:** #59 (runbook: lists databases not in the Registry), #62 (the script prints no password).
**Tests (about 4):** `infra/tests/ops-script.test.sh` is **not** a 9b file: Task 11 adds it, with the checks create →
resolves → suspend → refused → reactivate → served (AC-013.7, AC-013.11), because it needs Tasks 10 and 11. 9b adds
`infra/tests/ops-script-static.test.sh` (no stack needed; Hiếu, 16/12), and QA also runs `bash -n` / `shellcheck` where
installed: (1) the script fails with a clear message when `.env` lacks
`DB_MIGRATION_PASSWORD` (AC-013.12); (2) `grep` finds no `psql` and no `curl` in `workspace.sh` and it only starts the
container (AC-013.13); (3) `docker compose config` shows the `ops` service in both compose files, the local one with the
three Keycloak and Google values empty and the staging one with them kept; (4) the README has the orphan-database paragraph (Edge #59).
**Files (about 5):**
- Create: `infra/ops/workspace.sh`, `infra/tests/ops-script-static.test.sh`
- Modify: `docker-compose.yml` (the `ops` service), `infra/compose.staging.yml` (the `ops` service),
  `infra/README.md` (`infra/staging.env.example` and `.env.example` are Task 9a)
**Dependencies:** Task 9a; Tasks 1, 2 (the stack and the backend Dockerfile that `workspace.sh` runs). Task 11 depends on
Task 9b for `ops-script.test.sh` and adds that file; Tasks 10 and 11 are not build dependencies of 9b. Coordinate
`docker-compose.yml` with Task 11 (it adds `backend`, `worker`, `caddy` to the same file).
**Estimated size:** small
**Done when:** the walkthrough above works on the local stack, the staging `ops` service shows in `docker compose config`
with the three secrets set, and `ops-script-static.test.sh` and the four checks pass.

---

## Task 10: Tenant Resolver of the web app and the isolation test (split into 10a and 10b) — KAN-258

Planned in two steps on 25/11 (KAN-258; step-1 questions Q1 to Q10 answered by Hiếu, all with the recommended option).
Two PRs (Q1), each one QA card and one developer card: **10a** the resolver, on KAN-258 and branch
`feat/KAN-258-platform-web-resolver`, now; **10b** `TenantIsolationIT`, on KAN-460, a sub-task of KAN-99,
with its own branch, after Task 6-2 is merged. A dependency line of another task that says "Task 10" means 10a unless it
names 10b.

**Story:** STORY-002, STORY-005 (10a); STORY-002 (10b)
**Spec changed first (Change Mode, 25/11; Hiếu approves it before the code):** `platform` AC-002.2 names the base domain
of `TSOLVE_SITE_ORIGIN_TEMPLATE` (Q4). No `PlatformProperties`, no `TSOLVE_BASE_DOMAIN` and no `TSOLVE_ENVIRONMENT` in
this task.

## Task 10a: Tenant Resolver of the web app — KAN-258

**Story:** STORY-002, STORY-005
**Feature:** web-tenant-resolver
**Assignee:** Trần Trung Hiếu (KAN-99); Jira sub-task KAN-258
**After this task you can:** on staging, from the VPS, run `docker compose exec backend wget -S -O- --header
'Host: nosuch.tsolve.io.vn' http://127.0.0.1:8080/api/v1/me` and see 404 `MSG151` instead of 401, while bluefin works as
before (Q10). With a local Registry, `curl -H 'Host: <site>.localhost' localhost:8080/api/v1/me` answers 401 `MSG07` for
an Active Workspace, 404 `MSG151` for an unknown one and 403 `MSG150` for a Suspended one.
**Covers:** AC-002.2 – AC-002.10, AC-002.11 (the filter unbinds when a request ends; the holder side is Task 6a-1),
AC-002.13 (a differing `X-Forwarded-Host` fails closed), AC-002.17, AC-002.19, AC-013.11 (the next request after a
create), AC-005.7 (except the AC-002.19 paths on `api.`, which Task 20's chain closes) and the host part of AC-005.8
(`/api/v1/jira-app/**` on any host but `api.` is closed; the chain itself is Task 20).
**Design:** How a request or job gets its Workspace; The binding; The web resolver (Task 10); Security chains (1); Key
Decisions "Resolver cache", "T10 request binding", "T10 resolver activation", "T10 base domain", "T10 host header",
"T10 refusals", "T10 Jira App paths".
**Description:**
- `HostClassifier` / `HostKind` (`platform/web`): takes the base domain from `TSOLVE_SITE_ORIGIN_TEMPLATE` (the host part
  after `{slug}.`: `localhost` locally, `tsolve.io.vn` on staging) and classifies the raw `Host` header, without case and
  port: a site label, `login.` / `api.` / `admin.`, or no Workspace site (404 `MSG151` without a lookup: bare, `www.`,
  `staging.`, deep, foreign or missing host, invalid label).
- `TenantResolverFilter` + `TenantFilterConfig`: registered before Spring Security (order in Security chains (1)).
  Active only when the `WorkspaceCatalog` bean exists (`ObjectProvider`, Q3); with no catalog it passes every request
  through and logs one line at start-up. With a catalog and a template that gives no base domain, start-up fails naming
  `TSOLVE_SITE_ORIGIN_TEMPLATE` (as Edge #86).
- Order of the checks: AC-002.19 paths pass; `Host` classified; for a site label one `findBySiteName` (no cache, Q9):
  unknown → 404 `MSG151`, Suspended → 403 `MSG150`; then `/api/v1/jira-app/**` on any host but `api.` → 404 `MSG06`
  (Q8; a host that is no Workspace site has already answered `MSG151`, AC-002.6); on `api.` any other path → 404
  `MSG06`; else a site binds with `bindRequest` for the whole request and unbinds in `finally`; `login.`, `api.` and
  `admin.` bind nothing.
- Every refusal is `application/problem+json` on every path, sign-in and callback included (Q6). A Registry failure
  answers 500 `MSG06` with no JDBC URL in the body or the log (From Task 4b, Q3 = A).
- Raw `Host` only (Q5): `X-Forwarded-Host`, `Forwarded` and Workspace ids are ignored. If another component then binds
  or checks a different Workspace from `X-Forwarded-Host`, `runIn` refuses (AC-002.13) or the session check answers
  `MSG123`. No identity change.
- `ThreadLocalTenantContext` (Q2, Q9): public `bindRequest(UUID)` returning an `AutoCloseable` that unbinds; no
  transaction, no existence check; it throws when a Workspace is already bound. Only `TenantResolverFilter` may call it
  (source-scan test). `runIn` skips the `KnownWorkspaces` check when the same id is already bound.
- `SecurityProblemWriter` gets the two codes with the SRS texts (Q7; no `ProblemResponses`). Source:
  `Documents\Report\UpdatedFiles\System_Messages.docx` (8/11), rows 116 and 117:
  - `MSG150`: "This workspace is suspended. Please contact your company administrator."
  - `MSG151`: "This workspace does not exist. Check the address."
- Contract: the description of the shared `Problem` response names `MSG150` (403) and `MSG151` (404);
  `npm run generate:api` leaves no diff.
- `README.md` (local run): with a local Registry, `dev`'s `acme` and `beta` answer 404 `MSG151` unless adopted with
  `infra/scripts/registry-adopt-workspace.sh`.
**Edge rows (Critical/High):** #1 (forwarded headers and Workspace ids ignored), #2 (unbound after an exception), #18
(404 / 403 before any 401), #19 (host variants), #20 (health on `localhost:8080`), #86 (template, resolver side), #90
(Jira App paths and the `api.` host, encoded paths included). #17 (Registry down → `MSG06`; shared with Task 6, this
task owns the resolver's answer). Medium: #22 (logs hold host and code only), #91 (no catalog bean).
**Tests (12):**
- `HostClassifierTest` (3, parameterized): `classifiesHostVariants_AC_002_3_AC_002_4` (Edge #19: upper case, port,
  trailing dot, 64-char label, `-acme`; an `xn--` label is allowed); `classifiesNonSiteHosts_AC_002_6_AC_002_10_AC_002_17`
  (bare, `www.`, `staging.`, deep, foreign, missing host; `login.`, `api.`, `admin.`; `<site>.localhost` with any port);
  `readsTheBaseDomainFromTheTemplate_AC_002_2` (staging and local templates; blank, no `{slug}`, `{slug}` not the first
  label refused, Edge #86).
- `TenantResolverFilterTest` (6): binds from `Host` only, `login.` / `api.` / `admin.` bind nothing, and with
  `X-Forwarded-Host: b.` the request stays in A where `runIn(B)` throws (AC-002.2, AC-002.3, AC-002.10, AC-002.13,
  Edge #1); a chain that throws leaves the thread unbound for the next request (AC-002.11, Edge #2); unknown, bad label
  and Suspended answer the problem body with the SRS text, the chain is never called, no lookup for a bad label, the
  callback path too, and a row added after a first refusal resolves on the next request (AC-002.4 – AC-002.7, AC-002.9,
  AC-013.11, Edge #18); health and API-docs paths pass on any host without a lookup, and with no catalog bean every
  request passes (AC-002.19, Edge #20, #91); Registry down at `/api/v1/auth/callback` → 500 `MSG06`, no JDBC URL in body
  or log, refusal logs hold host and code only (Edge #17, #22); `/api/v1/jira-app/**` on a site, `login.` or `admin.`
  host and any other path on `api.` → 404 `MSG06`, percent-encoded variants included (AC-005.7, AC-005.8, Edge #90).
- `TenantFilterOrderTest` (1): the registration order is below Spring Security's, and a POST with no CSRF token on an
  unknown host answers `MSG151`, not `MSG07` (AC-002.8).
- `ThreadLocalTenantContextTest` (+1): `bindRequest` binds, refuses a second bind and unbinds on `close`; `runIn` with
  the bound id does not ask `KnownWorkspaces` (Edge #2).
- `RequestBindingSourceScanTest` (1): only `TenantResolverFilter` calls `bindRequest`.
**ITs to run:** none new; the existing full-context ITs run without a catalog bean and must stay green on CI.
**Files (6 production Java, 1 contract, 1 README):**
- Create: `backend/src/main/java/vn/tsolve/platform/web/HostClassifier.java`, `HostKind.java`, `TenantResolverFilter.java`
- Create: `backend/src/main/java/vn/tsolve/platform/config/TenantFilterConfig.java`
- Modify: `backend/src/main/java/vn/tsolve/common/tenant/ThreadLocalTenantContext.java` (**shared with Task 6**, which
  moves the static into `TenantBinding` and keeps `bindRequest`; whoever merges second rebases)
- Modify: `backend/src/main/java/vn/tsolve/common/security/SecurityProblemWriter.java`
- Modify: `frontend/openapi/tsolve-api.yaml`, `README.md`
- Test: `backend/src/test/java/vn/tsolve/platform/web/HostClassifierTest.java`, `TenantResolverFilterTest.java`,
  `TenantFilterOrderTest.java`, `RequestBindingSourceScanTest.java`;
  `backend/src/test/java/vn/tsolve/common/tenant/ThreadLocalTenantContextTest.java` (extend)
**Staging pre-deploy checklist (Hiếu, on the VPS, before the merge deploys; not a blocker for coding):**
1. The bluefin adopt script has run (Task 4a-2): `tenant_workspace` has bluefin's row. With 0 rows bluefin itself
   answers 404 `MSG151`.
2. `TSOLVE_SITE_ORIGIN_TEMPLATE` has the form `https://{slug}.tsolve.io.vn`.
3. Hiếu or Đặng Tấn Bình confirms that the staging Forge `baseUrl` is `https://api.tsolve.io.vn`, and re-points it if
   not (Q8): on bluefin's host the Jira App paths answer 404 `MSG06` after this task.
4. After the deploy: the `wget` of "After this task you can" answers 404 `MSG151`, then the bluefin smoke (sign-in, a
   wiki upload).
**Dependencies:** Tasks 4, 6a-1 and 6a-2 (merged; wave 3 item 6, parallel with Task 6)
**Estimated size:** medium
**Done when:** the 12 tests and the existing ones pass (full suite on CI), `generate:api` leaves no diff, and the staging
checks of item 4 pass.

## Task 10b: Tenant isolation through the web resolver — KAN-460

**Story:** STORY-002
**Feature:** web-tenant-isolation
**Assignee:** Trần Trung Hiếu (KAN-99); Jira sub-task KAN-460, its own branch
`test/KAN-460-platform-web-isolation`
**After this task you can:** see CI green on `TenantIsolationIT`: a request on A's Workspace site reads only A's row from
A's database, by a JPA query and by a native query.
**Covers:** AC-002.18.
**Design:** Database routing; The web resolver (Task 10).
**Description:** a test only. `TenantIsolationIT` creates two databases with the `PostgresTestBase` test base (not
through provisioning; wave order, 22/11), applies the tenant changelog, writes the two Registry rows, and starts the
application with Task 6-2's production routing, so the path is `Host` → `TenantResolverFilter` → routing `DataSource`.
If Task 6-2 brings a two-Workspace test fixture, this test reuses it.
**Edge rows:** #1 through real routing (a request on A's host naming B in a header or parameter reads only A's row).
**Tests (2):** `TenantIsolationIT`: `aSiteRequestReadsOnlyItsRow_byJpa_AC_002_18`,
`aSiteRequestReadsOnlyItsRow_byNativeQuery_AC_002_18`, each for A and for B.
**Files (no production file):**
- Test: `backend/src/test/java/vn/tsolve/common/tenant/TenantIsolationIT.java` (plus a probe endpoint in test sources
  only)
**From the Task 10a review (26/11, findings 2 and 3; tests to add):**
- `TenantIsolationIT`: a request with `Host: a.` and `X-Forwarded-Host: b.` returns only A's rows.
- A `RANDOM_PORT` real-Tomcat test: `/api/v1/jira%2Dapp/x` and `/api/v1/jira-app;x/y` on a site host (here or in Task 20).
**Dependencies:** Tasks 10a and 6-2 (merged)
**Estimated size:** small
**Done when:** `TenantIsolationIT` passes on CI.

---

## Task 11: Local stack: the whole application behind Caddy on `*.localhost` — KAN-259

**Story:** STORY-008, STORY-009
**Feature:** local-compose
**Assignee:** Trần Trung Hiếu (KAN-94); Jira sub-task KAN-259
**After this task you can:** run `docker compose up`, create a Workspace with Task 9's script, and open
`http://acme.localhost` in a browser (and `login.`, `admin.`, `api.localhost` answering by their routing).
**Covers:** AC-008.1, AC-008.2, AC-008.3, AC-008.5, AC-008.6, AC-008.7, AC-009.2, AC-009.4, AC-009.5, AC-009.11 (local
routing).
**Design:** Infrastructure — Local; Configuration; Key Decisions R16.
**Description:** `docker-compose.yml`: add `backend`, `worker` (same image, `SPRING_PROFILES_ACTIVE=worker`, depends on
Redis and `garage-init`), `web`, `ollama` + one-shot `ollama-pull` (`bge-m3`, `OLLAMA_CHAT_MODEL`), `caddy`; health
checks; every credential from `.env`. `infra/caddy/Caddyfile.local`: `*.localhost`, `admin.localhost`, `login.localhost`,
`api.localhost` with the routing of the criteria, served on port 80 over HTTP only: site addresses written with the
scheme (`http://*.localhost`, …) or the global option `auto_https off`, because a bare `*.localhost` turns on automatic
HTTPS and redirects :80 to :443 (308), which breaks the signed URLs of Task 17 (`http://{site}.localhost`, no port). `.env.example` complete; `infra/README.md` lists variables and the start command.
**Edge rows:** #43 (a missing required variable → the backend refuses to start and names it), #45 (the web process is not healthy without Redis), #46 (`garage-init` fails → backend and worker do not start).
**Tests:** `infra/tests/local-stack.test.sh` (about 10 checks: all healthy; a created Workspace resolves on
`<site>.localhost`; `login.` and `api.` answer 404 outside their paths; `admin.` reaches the web app; backend reaches
Ollama; Edge #43 and #45; `.env.example` has no value).
**Files:**
- Modify: `docker-compose.yml`, `.env.example`, `infra/README.md`
- Create: `infra/caddy/Caddyfile.local`
- Test: `infra/tests/local-stack.test.sh`, `infra/tests/ops-script.test.sh` (create → resolves → suspend → refused →
  reactivate → served; AC-013.7, AC-013.11; moved here from Task 9)
**Dependencies:** Tasks 1, 2 (Dockerfile), 7, 9a, 9b, 10, 11a; `fe-foundation` web image; coordinate `docker-compose.yml` /
`.env.example` with `identity` Task 10
**Estimated size:** medium
**Done when:** a teammate starts the stack from `infra/README.md` and opens the Workspace site.

---

## Task 12: Demo seed: the two Workspaces, created through provisioning — KAN-260

**Story:** STORY-012
**Feature:** demo-seed-workspaces
**Assignee:** Trần Trung Hiếu (KAN-97); Jira sub-task KAN-260
**After this task you can:** run `infra/seed/run-seed.sh` on the local stack and open two Workspace sites; run it again and
see "already exists, skipped".
**Covers:** AC-012.1, AC-012.3, AC-012.4, AC-012.5 (skip part), AC-012.6 (provisioning failures).
**Design:** Seed data; Key Decisions P7.
**Description:** `SeedRunner` (profile `seed`, no web server) reads `infra/seed/demo-workspaces.json` (`TSOLVE_SEED_FILE`),
refuses unless `TSOLVE_ENVIRONMENT` is `dev` or `staging`, creates each Workspace through `WorkspaceProvisioning.create`
(each entry of the seed file has `siteName`, `adminEmail`, `googleDomain` and `companyName`; WP-11),
skips existing site names, exits non-zero naming the Workspace on a rule failure. `DemoSeedContributor` and
`SeedWorkspace` exist but no contributor is called yet (Task 23). `infra/seed/run-seed.sh` without `--reset`.
**Edge rows:** #54 (production or unset → non-zero, nothing written), #55 (a second run skips both).
**Tests (about 8):** `SeedRunnerTest`: production, `prod`, unset → non-zero and `create` never called (AC-012.3); second run
skips and says so (AC-012.5); a provisioning failure names the Workspace (AC-012.6); the production compose file, its
`.env` template and workflow hold no seed reference (AC-012.4; passes trivially until those files exist).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/seed/SeedRunner.java`, `SeedData.java`
- Create: `backend/src/main/java/vn/tsolve/platform/service/DemoSeedContributor.java`, `backend/src/main/java/vn/tsolve/platform/dto/SeedWorkspace.java`
- Create: `backend/src/main/resources/application-seed.yml` (with `tsolve.worker.web-jobs-enabled: true` and `tsolve.worker.enabled: false`, as `application-ops.yml`, or the `seed` process refuses to start), `infra/seed/demo-workspaces.json`, `infra/seed/run-seed.sh`
- Test: `backend/src/test/java/vn/tsolve/platform/SeedRunnerTest.java`
**Dependencies:** Tasks 7a, 7b, 8a, 9, 11; the real `FirstAdminCreator` (`identity` KAN-247) and `InvitationJobQueue` (Task 8a) (AC-013.15). The seed file's first Admin for `bluefin-demo` is `admin@bluefin-demo.io.vn` (demo value, 14/12); every Workspace the seed creates queues one invitation, which is a real email once Task 8b is built
**Estimated size:** small
**Done when:** the walkthrough above works on the local stack.

---

## Task 13: Application VPS and the staging stack — KAN-261

**Story:** STORY-010, STORY-008
**Feature:** staging-servers
**Assignee:** Trần Trung Hiếu (KAN-10, KAN-11, KAN-12); Jira sub-task KAN-261
**After this task you can:** SSH to the application VPS with a key, see the staging stack's containers healthy on the private
network, and see from the internet that only 22, 80 and 443 answer.
**Covers:** AC-008.8, AC-010.6 (hosts through `TSOLVE_SITE_ORIGIN_TEMPLATE`), AC-010.7, AC-010.8, AC-010.9, AC-010.10, AC-010.11,
AC-010.12, AC-001.33 and AC-001.26 (users reach only their own database, checked on the server).
**Design:** Infrastructure — Application VPS; Redis; Key Decisions P9, R14.
**Description:** Manual first (Hiếu): buy the application VPS (KVM, Ubuntu LTS, snapshots). `infra/scripts/bootstrap.sh`
(deploy user, key-only SSH, ufw 22/80/443, unattended upgrades, Docker + Compose, swap, log rotation, `/srv/tsolve`
layout; the `--role ai` variant is Task 22). `infra/compose.edge.yml` (PostgreSQL, private network only, no published
port; Caddy placeholder until Task 14). `infra/compose.staging.yml` (backend, worker, web by `:staging`, **its own
`db-init`** of Task 1 with its own `tsolve_<env>_owner`, **its own Redis**; Garage, `garage-init` and the Garage
names of `infra/staging.env.example` are already there from Task 1 PR 2,
`env_file /srv/tsolve/staging/.env`, memory and CPU limits, health checks, `restart: unless-stopped`, **no `ports:`**,
no Ollama). The Redis and Garage limits and health checks of AC-010.11 are already written by Task 1 PR 2; this task
checks them on the server. `infra-checks.yml` runs the two tests below.
**Edge rows (Critical/High):** #51 (Docker publishing PostgreSQL, Redis or Garage ports around ufw), #45 (staging
backend not healthy without Redis).
**Tests (about 12 checks):** `infra/tests/ports.test.sh` from a hosted runner (only 22/80/443 open, Edge #51);
`infra/tests/server.test.sh` over SSH (password login refused; `.env` mode 600 and owner; each database user reaches only
its own database; no container publishes a port except Caddy; Redis and Garage limits and health checks; the web
process does not start healthy with Redis stopped).
**Files:**
- Create: `infra/scripts/bootstrap.sh`, `infra/compose.edge.yml`, `infra/compose.staging.yml`,
  `.github/workflows/infra-checks.yml`
- Modify: `infra/README.md` (runbook, orphan-database check)
- Test: `infra/tests/ports.test.sh`, `infra/tests/server.test.sh`
**Dependencies:** Tasks 1, 2
**Estimated size:** medium
**Done when:** `infra-checks.yml` is green against the server.

---

## Task 14: Main Caddy: Cloudflare DNS, wildcard certificates, routing and edge limits — KAN-262

**Story:** STORY-009, STORY-014
**Feature:** edge-caddy
**Assignee:** Trần Trung Hiếu (KAN-13, KAN-95); Jira sub-task KAN-262
**After this task you can:** open `https://<seed site>.staging.tsolve.io.vn` over HTTPS behind basic authentication, see a
Workspace created after the deploy get HTTPS with no manual step, and get a 413 or 429 from a request over the edge limits.
**Covers:** AC-009.1, AC-009.2, AC-009.4, AC-009.5, AC-009.6, AC-009.7, AC-009.8, AC-009.9, AC-009.10, AC-009.11 (for staging;
production hosts later), AC-014.9, AC-014.10, AC-014.11 (DevOps step A5).
**Design:** Infrastructure — DNS, Edge limits; Signed URL host and routing (the route is added by Task 17); Tooling
decisions W2.
**Description:** Manual prerequisites (whoever controls `tsolve.io.vn`): move the nameservers to Cloudflare (free plan);
DNS-only records `tsolve.io.vn`, `*.tsolve.io.vn`, `*.staging.tsolve.io.vn` → application VPS; an API token with
Zone:DNS:Edit + Zone:Read on that zone only in `/srv/tsolve/edge/.env` as `CLOUDFLARE_API_TOKEN`. Then
`infra/caddy/Dockerfile` (xcaddy with `caddy-dns/cloudflare` and `mholt/caddy-ratelimit`, pinned); `infra/caddy/Caddyfile`
(DNS-01 wildcards, the shared routing snippet, `Host` passed unchanged, HTTP → HTTPS, HSTS, `lb_try_duration`, staging
`basic_auth` on sites, `admin.`, `login.` but not `api.`, `request_body max_size`, timeouts, rate-limit zones per client IP
and per site host from `EDGE_*`); `images.yml` builds `tsolve-caddy` when `infra/caddy/**` changes; the token-rotation runbook.
**Edge rows (Critical/High):** #47 (Cloudflare token expired at renewal), Medium: #48, #68, #69.
**Tests (about 12 checks):** `infra/tests/caddy-routing.test.sh` (each host and path, a Workspace created after the deploy
gets HTTPS, `www.`/`staging.` → 404, Edge #47, #48); `infra/tests/edge-limits.test.sh` (413 over `EDGE_MAX_BODY_BYTES`,
a file between the two limits passes the edge, a failing check if `EDGE_MAX_BODY_BYTES` ≤ `FILE_STORAGE_MAX_BYTES`, timeout,
429 with `Retry-After` per IP and per site, Edge #68, #69). If the checks exceed 12, move edge limits to a card of their own.
**Files:**
- Create: `infra/caddy/Dockerfile`, `infra/caddy/Caddyfile`
- Modify: `infra/compose.edge.yml`, `.github/workflows/images.yml`, `.env.example`, `infra/README.md` (DNS table, token rotation)
- Test: `infra/tests/caddy-routing.test.sh`, `infra/tests/edge-limits.test.sh`
**Dependencies:** Task 13; the manual DNS move
**Estimated size:** medium
**Done when:** both scripts pass against staging.

---

## Task 15: Deploy staging on every merge, with migrations, seed and the smoke test — KAN-263

**Story:** STORY-010
**Feature:** staging-cd
**Assignee:** Trần Trung Hiếu (KAN-14, KAN-200); Jira sub-task KAN-263
**After this task you can:** merge a pull request into `main` and watch staging update by itself, finishing with the smoke test.
**Covers:** AC-010.3, AC-010.4, AC-010.5, AC-010.6, AC-008.4 (tenant changelog on every Workspace before `up`).
**Design:** Infrastructure — Deploy; Key Decisions P9, R14.
**Description:** `infra/scripts/install-runner.sh` (deploy-only runner, non-root service, CPU/RAM capped, label
`tsolve-deploy`, runner group limited to `cd-staging.yml`). `cd-staging.yml` triggered by `workflow_run` of `images.yml` on
`main` only: pull → `migrate` profile (Registry changelog, then the tenant changelog for every Workspace through
`TenantMigrator.applyAll()`) → `up -d` → wait for health → `seed` profile → `infra/tests/smoke.test.sh` (`api.staging…/actuator/health`
UP; a seed site's page 200 with basic auth; its `/api/v1/me` → 401 `MSG07`; credential from a repository secret of the workflow, the plaintext of `STAGING_BASIC_AUTH_HASH`).
`application-migrate.yml` + `MigrateRunner`.
**Edge rows (Critical/High):** #49 (a pull request from a fork never reaches the self-hosted runner), #50 (a failing
migration stops before `up`, names the Workspace, old containers keep serving).
**Tests (about 8):** `MigrateRunnerTest` (stops at the first failing Workspace and names it); `cd-staging.yml` dry run for Edge #50;
a failing seed step fails the workflow and names the step, and the seed runs before the smoke test (AC-010.3, AC-010.5);
no trigger from pull requests (Edge #49).
**Files:**
- Create: `infra/scripts/install-runner.sh`, `.github/workflows/cd-staging.yml`
- Create: `backend/src/main/resources/application-migrate.yml`, `backend/src/main/java/vn/tsolve/platform/seed/MigrateRunner.java`
- Test: `infra/tests/smoke.test.sh`, `backend/src/test/java/vn/tsolve/platform/MigrateRunnerTest.java`
**Dependencies:** Tasks 2, 8, 10, 12, 13, 14; `be-foundation` Task 2 (401 `MSG07` on `/api/**` without a session)
**Estimated size:** medium
**Done when:** a merge to `main` ends with a green smoke test on staging.

**Note (24/12, KAN-263):** `deploy.sh` also applies the monitoring files (AC-010.13, AC-010.14), as its last step, so a
failure there leaves the application deployed. Test: `infra/tests/deploy-docker-config.test.sh`.

**Note (25/12, KAN-263; replaces the KAN-475 note):** when `up --wait` fails, `deploy.sh` does not print the backend's log: the
repository is public, so its CD logs are too. The failing Workspace is in the backend's log on the server (AC-010.5).

**Note (25/12, KAN-263):** built differently from the description above: no runner, registry, `migrate` profile or seed step (AC-010.2,
AC-010.3, AC-010.5 as changed on 25/12; design, Key Decisions "KAN-14 CD deviation").

---

## Task 16: File storage per Workspace in object storage, with signed URLs — KAN-264

**Story:** STORY-007
**Feature:** file-storage
**Assignee:** Đặng Nhật Minh (KAN-96); Jira sub-task KAN-264
**After this task you can:** store a file in a Workspace in `ObjectFileStorageIT` and read it back; get a signed URL for it
that the test downloads straight from Garage; the same URL fails after the TTL, and another Workspace's key gets nothing.
**Covers:** AC-007.1 – AC-007.15 (the signed URL as the service returns it; its route on a Workspace site is Task 17).
**Design:** Storage layout; Signed URL host and routing (R11); Tooling decisions W1; Key Decisions R10 – R13.
**Description:** `FileStorage`, `ObjectFileStorage` (AWS SDK v2 `s3`, path-style, one `PutObject` of known length,
object name `<workspaceId>/<uuid>`, key = the UUID only, `S3Presigner` signed for `FILE_STORAGE_PUBLIC_URL_PATTERN` with
the site name from `WorkspaceCatalog.findById`), `StoredFile`, `FileTooLargeException`, `InvalidFileKeyException` (extends
`NotFoundException`, 404 `MSG06`), `StorageConfig` (`tsolve.storage.*`). `GarageTestBase` starts the pinned Garage image
as a generic container with the bootstrap steps of `garage-init.sh` (layout, private bucket, imported key limited to
it); it may run that script (Admin API v2) instead of parsing Garage CLI output. Six production files.
**Edge rows (Critical/High):** #35 (traversal and malformed keys refused before any object call), #36 (A's key while B is
bound: `read`, `delete`, `signedUrl`), #37 (10 MB, +1 byte, 0 bytes), #38 (Garage down or broken connection during
`store`), #39 (expired or altered URL, unsigned request). Low: #42.
**Tests (about 10):** `ObjectFileStorageIT` (Edge #35, #37, #38, #39, #42; read and delete of a missing key; none bound throws;
no file on the local disk, AC-007.14; anonymous request refused, AC-007.15); `TenantIsolationIT` storage case (AC-007.11,
Edge #36).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/service/FileStorage.java`, `service/impl/ObjectFileStorage.java`,
  `dto/StoredFile.java`, `exception/FileTooLargeException.java`, `InvalidFileKeyException.java`, `config/StorageConfig.java`
- Modify: `backend/pom.xml` (W1), `backend/src/main/resources/application.yml`, `.env.example` (`FILE_STORAGE_PUBLIC_URL_PATTERN`)
- Test: `backend/src/test/java/vn/tsolve/platform/ObjectFileStorageIT.java`, `backend/src/test/java/vn/tsolve/support/GarageTestBase.java`
**Dependencies:** Tasks 1, 4, 6
**Estimated size:** medium
**Done when:** `ObjectFileStorageIT` passes and the isolation test shows A's file out of B's reach.

---

## Task 17: Signed-URL route on a Workspace site — KAN-265

**Story:** STORY-009, STORY-007
**Feature:** signed-url-route
**Assignee:** Đặng Nhật Minh (KAN-96); Jira sub-task KAN-265
**After this task you can:** download a stored file in a browser from its signed URL on the Workspace site
(`http://acme.localhost/<bucket>/…`), on staging too; see a 405 for any other method and a download, not a rendered page,
for a stored HTML file.
**Covers:** AC-009.2 (the `/<bucket>/*` route on a Workspace site), AC-007.12 and AC-007.15 (through Caddy).
**Design:** Signed URL host and routing (R11, R12); Infrastructure — Edge limits. Research: RESEARCH-005 (with a draft
of the route).
**Description:** The Caddy route (GET/HEAD of `/{$FILE_STORAGE_BUCKET}/*` to `garage:3900` with the original `Host`, no
path rewrite, other methods 405 with `Allow: GET, HEAD`, `nosniff` by `header_down`) added to `Caddyfile.local` and
`Caddyfile`, before the web-app route. The `(common)` log switches to `format filter` (`wrap json`) deleting
`X-Amz-Signature` and `X-Amz-Credential` from `request>uri`. `FILE_STORAGE_BUCKET` is passed, required, to the `caddy`
service of `docker-compose.yml` and `infra/compose.staging.yml`.
**Edge rows:** #39 (through Caddy), #40 (signature not in the Caddy access log), #41 (HTML/SVG downloaded, not rendered).
**Tests (about 6 checks):** `infra/tests/caddy-routing.test.sh` additions. The object is put and the URL presigned with the
`amazon/aws-cli` image on the compose network (put on `http://garage:3900`, presign for `http://acme.localhost`, region
`garage`). `aws s3 presign` has no path-style flag, so the test mounts an AWS config file (`AWS_CONFIG_FILE`) with
`[default]`, `s3 =`, `  addressing_style = path`; without it the URL may be virtual-hosted (`<bucket>.acme.localhost`)
and the GET fails for a reason unrelated to the route. Checks: signed GET 200 with `nosniff`,
`application/octet-stream` and the same bytes (an HTML file, Edge #41); HEAD with that URL is passed through, not
served: not 405, refused by Garage with 400 or 403 (only `GetObject` is presigned and the signature covers the method;
design R11); PUT/POST/DELETE 405; an altered signature and an unsigned request refused with 400 or 403 and no content
(Edge #39, D16); no `X-Amz-Signature=` in `docker logs caddy` nor in `docker logs garage` (Edge #40).
**Files:**
- Modify: `infra/caddy/Caddyfile.local`, `infra/caddy/Caddyfile`, `docker-compose.yml`, `infra/compose.staging.yml`
- Test: `infra/tests/caddy-routing.test.sh`
**Dependencies:** Tasks 1 (Garage locally and on staging, no `root_domain`), 11 (local Caddy on port 80), 14
(staging Caddy, `caddy-routing.test.sh`), 16
**Estimated size:** small
**Done when:** the signed-URL download works in a browser on a local Workspace site and `caddy-routing.test.sh` passes.

---

## Task 18: Link a Jira site to a Workspace — KAN-266

**Story:** STORY-004
**Feature:** jira-site-link
**Assignee:** Trần Trung Hiếu (KAN-98; used by UC-10 of `workspace`); Jira sub-task KAN-266
**After this task you can:** (serves `workspace` UC-10) call `linkJiraSite` in `WorkspaceCatalogIT` and see the normalised URL and
the `cloudId` stored on the bound Workspace, and a second Workspace refused with `MSG153`.
**Covers:** AC-004.19, AC-004.20, AC-004.21, AC-004.22, AC-004.23, AC-004.24.
**Design:** Registry rules (`linkJiraSite`); Key Decisions Q9.
**Description:** `linkJiraSite(siteUrl)` in `WorkspaceCatalog` and its implementation; `TenantInfoClient` /
`RestTenantInfoClient` (public-address guard, `https`, no redirects, 5 s timeouts, 64 KB cap); conditional `UPDATE … WHERE
jira_cloud_id IS NULL`, a unique violation → `MSG153`.
**Edge rows (Critical/High):** #24 (two Admins link the same site at once → one stored, the other `MSG153`, never a 500),
#25 (`http://`, a path, user info, a port, a host resolving to a private address → `MSG156`, no outbound call). Medium: #27.
**Tests (about 10):** `WorkspaceCatalogImplTest` (every URL rule, Edge #25; tenant-info unreachable stores nothing,
AC-004.22; second link refused, Edge #27); `WorkspaceCatalogIT` (race, Edge #24; `MSG153` does not name the other Workspace).
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/platform/service/WorkspaceCatalog.java`, `service/impl/WorkspaceCatalogImpl.java`
- Create: `backend/src/main/java/vn/tsolve/platform/client/TenantInfoClient.java`, `RestTenantInfoClient.java`
- Test: `backend/src/test/java/vn/tsolve/platform/WorkspaceCatalogImplTest.java`, `WorkspaceCatalogIT.java`
**Dependencies:** Tasks 4, 6
**Estimated size:** small
**Done when:** both test classes pass.

---

## Task 19: Verify the Forge Invocation Token (the verifier) — KAN-267

**Story:** STORY-005
**Feature:** forge-token
**Assignee:** Trần Trung Hiếu (KAN-105); Jira sub-task KAN-267
**After this task you can:** run `NimbusForgeTokenVerifierTest` and see a valid test token accepted and a forged, expired,
unsigned, wrong-audience or wrong-issuer token refused, with the key set fetched again once for an unknown key id.
**Covers:** AC-005.2, AC-005.3 (the verifier's refusals), AC-005.4.
**Design:** Security chains (2); Key Decisions P3.
**Description:** `spring-security-oauth2-jose` in `pom.xml` (approved, P3). `ForgeTokenVerifier` and `NimbusForgeTokenVerifier`
(`NimbusJwtDecoder.withJwkSource` over a caching `JWKSource` from `FORGE_JWKS_URL`, an unknown key id refetches once;
validators: timestamp, issuer `forge/invocation-token`, audience `ari:cloud:ecosystem::app/` + `FORGE_APP_ID`) returning
`VerifiedForgeCall` (claims only). First step, before any code or fixture: confirm from Atlassian's Forge Remote documentation
the claim paths of the `cloudId`, the principal's account id and the lifecycle body's `eventType` values, and record them in
the master design.
**Edge rows (Critical/High):** #28 (`alg: none`, HS256 with the public key, expired, wrong audience or issuer), #29 (key set
unreachable, unknown key id). Medium: #22 (logs hold no token).
**Tests (about 7):** `NimbusForgeTokenVerifierTest` (Edge #28, #29; logs hold no token, Edge #22).
**Files:**
- Modify: `backend/pom.xml`, `backend/src/main/resources/application.yml`, `.env.example` (`FORGE_APP_ID`, `FORGE_JWKS_URL`)
- Create: `backend/src/main/java/vn/tsolve/platform/forge/ForgeTokenVerifier.java`, `NimbusForgeTokenVerifier.java`,
  `VerifiedForgeCall.java`
- Test: `backend/src/test/java/vn/tsolve/platform/NimbusForgeTokenVerifierTest.java`
**Dependencies:** Task 10
**Estimated size:** small
**Done when:** the test class passes and the claim paths are recorded in the design.

---

## Task 20: Forge security chain on `api.`: the filter, the call context, the 404s — KAN-268

**Story:** STORY-005
**Feature:** forge-security-chain
**Assignee:** Trần Trung Hiếu (KAN-105); Jira sub-task KAN-268
**After this task you can:** call `api.localhost/api/v1/jira-app/...` with `curl`: 401 for a missing, forged or expired token,
and a Forge token sent to a Workspace site gets 404; any other path on `api.` gets 404.
**Covers:** AC-005.1, AC-005.3 (the 401 `ProblemDetail`, no handler, no Workspace lookup), AC-005.5, AC-005.6, AC-005.7, AC-005.8.
**Design:** Security chains (2); Key Decisions P3.
**Description:** `ForgeTokenFilter` (reads the `Authorization: Bearer` header, calls `ForgeTokenVerifier`, refuses with 401
without `code`), `ForgeCallContext` with its request-scoped implementation (the `cloudId` and the principal's account id for
that request only), `ForgeCallAuthentication`, and `ForgeSecurityConfig` (`@Order(1)`, host `api.<base>`, stateless, no CSRF,
no cookie; other paths on `api.` → 404 `MSG06`).
**Edge rows (Critical/High):** #30 (Forge token on a Workspace site, `login.` or `admin.`). Verifier rows #28 and #29 are
re-asserted through the HTTP chain.
**From the Task 10a review (26/11):** share one constant for the AC-002.19 path list between `SecurityConfig` and
`TenantResolverFilter` (finding 4). Task 10b added the `RANDOM_PORT` real-Tomcat test (`TenantResolverTomcatIT`, finding 2),
so this task keeps only the shared path-list constant.
**Tests (about 6):** `ForgeSecurityIT` (Edge #30, a refused token reaches no handler and no Workspace lookup, no `Set-Cookie` on
`api.`, other paths on `api.` → 404 `MSG06`, AC-005.7; the claims are visible only for the request, AC-005.5).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/platform/forge/ForgeTokenFilter.java`, `ForgeCallContext.java` (+ request-scoped
  impl), `ForgeCallAuthentication.java`
- Create: `backend/src/main/java/vn/tsolve/platform/config/ForgeSecurityConfig.java`
- Test: `backend/src/test/java/vn/tsolve/platform/ForgeSecurityIT.java`
**Dependencies:** Tasks 10, 19
**Estimated size:** small
**Done when:** the test class passes.

---

## Task 21: Tenant Resolver of the Jira App and the lifecycle endpoint — KAN-269

**Story:** STORY-006
**Feature:** jira-tenant-resolver
**Assignee:** Trần Trung Hiếu (KAN-101; contract agreed with Đặng Tấn Bình through the spec); Jira sub-task KAN-269
**After this task you can:** send a verified test token for a linked `cloudId` and see that Workspace's data; an unlinked one gets
403 `MSG152`, a Suspended one 403 `MSG150`; post an installed event and get 204 with nothing changed.
**Covers:** AC-006.1 – AC-006.5, AC-006.12, AC-006.14, AC-006.15, AC-006.16.
**Design:** How a request or job gets its Workspace (Jira rows); Lifecycle events.
**Description:** In `ForgeTokenFilter`: verified `cloudId` → `WorkspaceCatalog.findByCloudId` → bind; `MSG152` (`tracker_name` = `Jira`)
and `MSG150` as 403. `ForgeLifecycleController` (`POST /api/v1/jira-app/lifecycle`, no Workspace bound; installed and
uninstalled → 204, nothing changed; an installed event from an unlinked `cloudId` is logged). Tests use a test-only event
handler to prove nothing is recorded for a Suspended Workspace. Check Atlassian's retry rules for Forge Remote events: if a 4xx is
retried, tell Đặng Tấn Bình and raise a spec change before closing the task.
**Edge rows (Critical/High):** #31 (`cloudId` linked to no Workspace), #32 (Suspended Workspace: call 403, ticket event
recorded nowhere), #34 (calls from A's and B's Jira sites read only their own rows). Medium: #33.
**Tests (about 10):** `ForgeSecurityIT` additions (Edge #31, #32, `cloudId` only from the token, AC-006.2); `ForgeLifecycleIT` (Edge #33,
AC-006.12, AC-006.15, AC-006.16); `TenantIsolationIT` Jira App case (AC-006.14, Edge #34).
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/platform/forge/ForgeTokenFilter.java`, `frontend/openapi/tsolve-api.yaml`
- Create: `backend/src/main/java/vn/tsolve/platform/controller/ForgeLifecycleController.java`
- Test: `backend/src/test/java/vn/tsolve/platform/ForgeLifecycleIT.java`, `ForgeSecurityIT.java`,
  `backend/src/test/java/vn/tsolve/common/tenant/TenantIsolationIT.java`
**Dependencies:** Tasks 4, 7, 20
**Estimated size:** small
**Done when:** the three test classes pass and `npm run generate:api` leaves no diff.

---

## Task 22: AI VPS with Ollama behind WireGuard — KAN-270

**Story:** STORY-011
**Feature:** ai-vps
**Assignee:** Trần Trung Hiếu (KAN-203); Jira sub-task KAN-270
**After this task you can:** from the application VPS call the AI VPS and get a 1024-dimension embedding from `bge-m3`, also after
rebooting the AI VPS; see from the internet that port 11434 is closed.
**Covers:** AC-011.1 – AC-011.6.
**Design:** Infrastructure — Private link; Key Decisions P11, Q13.
**Description:** Manual first (Hiếu): buy the AI VPS sized for the KAN-140 models. `bootstrap.sh --role ai` (ufw: 22,
UDP 51820 only from the application VPS; no outgoing Internet except the setup downloads). `infra/scripts/wireguard-setup.sh
app|ai` (keys generated on the host in `/etc/wireguard`, mode 600, never committed; `wg0` 10.66.0.1 / 10.66.0.2;
`PersistentKeepalive`; `wg-quick@wg0` enabled). `infra/scripts/ollama-setup.sh` (pinned installer; `OLLAMA_HOST=10.66.0.2:11434`
written **before** the first start; ordering on `wg-quick@wg0`; ufw allows 11434 only on `wg0` from 10.66.0.1; pulls
`bge-m3` and `OLLAMA_CHAT_MODEL`; prompts and answers not logged). Staging `.env`: `OLLAMA_BASE_URL=http://10.66.0.2:11434`.
**Edge rows (Critical/High):** #52 (AI VPS reboot), #53 (the installer starts Ollama on `0.0.0.0` before the override).
**Tests (about 8 checks):** `infra/tests/ai-vps.test.sh` from the application VPS (1024-dimension embedding, a completion, again
after a reboot); `ports.test.sh` finds 11434 closed (Edge #53); `server.test.sh` on the AI VPS (AC-011.5, AC-011.6).
The chat-model pull and the completion check wait for KAN-140; the `bge-m3` parts do not.
**Files:**
- Modify: `infra/scripts/bootstrap.sh`, `infra/tests/ports.test.sh`, `infra/tests/server.test.sh`, `infra/README.md`
- Create: `infra/scripts/wireguard-setup.sh`, `infra/scripts/ollama-setup.sh`
- Test: `infra/tests/ai-vps.test.sh`
**Dependencies:** Task 13; KAN-140 model choice
**Estimated size:** medium
**Done when:** `ai-vps.test.sh` passes after a reboot.

---

## Task 23: Cross-module tenant-isolation IT — KAN-186

**Story:** STORY-015
**Feature:** cross-module-isolation
**Assignee:** Phạm Tùng Dương (KAN-186)
**After this task you can:** run `mvn -Dit.test=CrossModuleIsolationIT verify` and see an ACME session read no BETA row
through the Ticket List, ticket detail and feedback, Search, Chatbot and Review Queue.
**Covers:** AC-015.1 – AC-015.7
**Design:** KAN-186, Part 1.
**Description:** One IT on `TwoTenantDatabases` with a Redis Testcontainer and a real ACME Workspace session; the same
data in `tenant_a` and `tenant_b`; AI clients mocked; row counts in `tenant_b` before and after each request.
**Tests (about 9):** one per AC-015.2 – AC-015.6, AC-015.3 for detail and feedback, AC-015.7 for each endpoint
(parameterised), all names citing the id; AC-015.1 in the class setup check (a request reaches `tenant_a`).
**Files:**
- Test: `backend/src/test/java/vn/tsolve/platform/isolation/CrossModuleIsolationIT.java` (and a fixture class beside it
  if the data set grows)
- No production code. If a test shows a leak, stop: it is a bug (log it in `docs/bug-log.md`), not a change here.
**Dependencies:** identity Task 26a (web session), search, chatbot, ticket-review APIs on `main`
**Estimated size:** medium
**Done when:** `mvn verify` passes with the IT and `sdd.ts trace platform` lists AC-015.1 – AC-015.7 as tested.

---

## Task 24: Playwright E2E smoke on the local stack — KAN-186

**Story:** STORY-015
**Feature:** e2e-smoke
**Assignee:** Phạm Tùng Dương (KAN-186)
**After this task you can:** start the local stack, run `cd e2e && npm ci && npm run e2e`, and open the HTML report.
**Covers:** AC-015.8 – AC-015.12
**Design:** KAN-186, Part 2.
**Description:** Standalone `e2e/` package; a global setup that checks the stack and writes the missing dev data; sign-in
through Keycloak and the fake Google as Alice; the five pages; ACME's cookie on the BETA host; the HTML report; the run
recorded in `artifacts/06-evaluation/platform/`.
**Tests (about 7):** `e2e/tests/smoke.spec.ts` (AC-015.9, one test per page), `e2e/tests/site-bound-session.spec.ts`
(AC-015.10), `e2e/global-setup.ts` check (AC-015.11) with a unit-style test that the missing-service message names the
service; test titles cite the id.
**Files:**
- Create: `e2e/package.json`, `e2e/package-lock.json`, `e2e/playwright.config.ts`, `e2e/global-setup.ts`,
  `e2e/fixtures/dev-data.ts`, `e2e/tests/*.spec.ts`, `e2e/README.md`, `e2e/.gitignore`
- Modify: root `.gitignore` only if `e2e/.gitignore` is not enough
**Dependencies:** Task 23 not required; the local stack of `README.md` (Keycloak, fake Google, Redis, db)
**Estimated size:** medium
**Done when:** `npm run e2e` passes on the local stack and the report of the run is in
`artifacts/06-evaluation/platform/task-24-e2e-smoke-test-report.md`.
