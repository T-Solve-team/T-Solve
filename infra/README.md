# Staging deploy (one VPS, Docker Compose)

One Compose project runs everything: Caddy (HTTPS), Postgres (pgvector), Redis, Garage (file storage), Keycloak, the
backend (web), the Platform Console (`console`, the backend image), the worker and the web app. Ollama and Docling run on a separate GPU server, reached through the `gpu-tunnel` service
(SSH). Only Caddy faces the internet (80, 443). Files:

| File | What |
|---|---|
| `compose.staging.yml` | the stack |
| `staging.env.example` | template of the one env file |
| `caddy/Caddyfile`, `caddy/Dockerfile` | hosts, routing, wildcard DNS-01 TLS and edge limits; Caddy with the rate-limit and Cloudflare DNS modules |
| `keycloak/staging/` | realm files and the Google redirect URIs (`README.md`) |
| `postgres/init/10-tsolve-dbs.sh` | idempotently creates the roles, databases, `tsolve_template` and `CONNECT` revokes (initdb and `db-init`) |
| `garage/garage.toml` | Garage settings, local and staging (no secret in it) |
| `scripts/garage-init.sh` | idempotently makes the node layout, the private bucket and its read/write key (`garage-init`) |
| `scripts/registry-adopt-workspace.sh` | adopts the existing Workspace into the Tenant Registry |
| `scripts/seed-first-admin.sh` | creates the first admin Account |
| `ops/workspace.sh` | creates, suspends and reactivates a company Workspace, and resends the first-Admin invitation (section 15) |

Hosts (all under `TSOLVE_DOMAIN`): `<slug>.<domain>` (company site and `/api`), `admin.<domain>` (Platform Console;
its `/api` is answered by `console`), `login.<domain>` (Keycloak, `/admin` blocked), `api.<domain>` (Jira app and health
only).

Sizing: the memory limits add up to about 7.7 GB (db 2g, keycloak 1.5g, backend 1.5g, console 1g, worker 1g, garage
256m, redis 192m, caddy 128m, web 64m, gpu-tunnel 64m); with the `local-ai` profile Ollama adds 6g, meant for a 16 GB
box. Change them in the env file (`*_MEM_LIMIT`; Redis and Garage also have `REDIS_CPUS` and `GARAGE_CPUS`).

Database connections: `max_connections` is 300. Each Workspace takes `TENANT_DB_POOL_MAX` in backend and in worker, and
2 in console: at pool 5 there is room for 20 Workspaces, at staging's 10 for 11.

## 1. Prerequisites

- A VPS with Docker Engine and the Compose plugin 2.23.1 or newer (`docker compose version`;
  `compose.monitoring.yml` needs it), about 16 GB RAM, ports 80 and 443 (tcp, and 443 udp) open to the internet, and
  nothing else listening on them.
- DNS A records to the VPS for: `<domain>`, `www.<domain>`, `login.<domain>`, `admin.<domain>`, `api.<domain>`,
  `grafana.<domain>`, and a **DNS-only (not proxied)** wildcard record `*.<domain>`. Caddy obtains a wildcard
  certificate for `*.<domain>` via Cloudflare DNS-01 (`CLOUDFLARE_API_TOKEN`, scoped to Zone:Read and Zone:DNS:Edit on
  this zone only), and keeps separate certificates for the fixed hosts (`tls force_automate`).
- A Google OAuth client with these Authorized redirect URIs (details: `keycloak/staging/README.md`):
  - `https://login.<domain>/realms/tsolve/broker/google-<slug>/endpoint`
  - `https://login.<domain>/realms/tsolve-ops/broker/google-operators/endpoint`

## 2. Clone

```bash
sudo mkdir -p /srv/tsolve && sudo chown "$USER" /srv/tsolve
git clone https://github.com/<org>/T-Solve.git /srv/tsolve/src
cd /srv/tsolve/src        # all commands below run from here
```

## 3. Create the env file

```bash
mkdir -p /srv/tsolve/staging
cp infra/staging.env.example /srv/tsolve/staging/.env
chmod 600 /srv/tsolve/staging/.env
```

Fill in `[FILL]` entries and keep `SEARCH_DEV_SCOPE` empty. Use `openssl rand -hex 32` for ordinary `[GEN]` secrets.
Use `uuidgen` for UUIDs and `echo "GK$(openssl rand -hex 12)"` for `FILE_STORAGE_ACCESS_KEY`.
Run `openssl rand -base64 32` separately for `WORKSPACE_SECRET_KEY` and `CATALOG_SECRET_KEY`. Back up both keys.
`TSOLVE_DEMO_WORKSPACE_ID` must match any existing `workspace.workspace_id`. The adoption script rejects a mismatch.
The Registry row stores the Workspace's Google domain and `TSOLVE_DEMO_ORG_ID`. Compose reads this one file.

No container gets the whole file. `backend`, `worker`, `console` and `ops` receive only the names `compose.staging.yml` lists for
them, so a name that is in the file but in no list has no effect: add a new backend setting to `x-backend-env`, or to one
service when it is a secret only that service uses. `infra/tests/service-env.test.sh` fails while a setting the backend
reads is missing from the lists.

To keep the file elsewhere, also run `export TSOLVE_ENV_FILE=/path/to/.env` in your shell. Shorthand used below:

```bash
dc() { docker compose -f infra/compose.staging.yml --env-file "${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}" "$@"; }
```

## 4. Start

On a new server, first create Garage's two volumes (`compose.staging.yml` does not create them, so a missing one stops
`up` instead of starting an empty store). A server that already runs Garage follows section 14 instead.

```bash
docker volume create tsolve-staging_garage-meta
docker volume create tsolve-staging_garage-data
```

For an empty database, follow **New server** below before starting the full stack.
With the `gpu` profile, prepare the tunnel keys and known hosts in section 5 before starting `gpu-tunnel`.
The backend waits for healthy Caddy, PostgreSQL, Redis and Keycloak services.
Both `db-init` and `garage-init` must exit successfully. The worker waits for a healthy backend.
Check running services and completed jobs with `dc ps -a`.

On an empty volume, PostgreSQL runs `postgres/init/10-tsolve-dbs.sh` during initialization.
The one-shot `db-init` service reruns it on a full `dc up`.
The script creates missing roles, databases and `tsolve_template` with pgvector. It reapplies grants and `CONNECT` restrictions.
Existing passwords stay unchanged. After editing a password in the env file, change it in PostgreSQL too
(`dc exec db psql -U postgres -c "ALTER ROLE tsolve PASSWORD '...'"`).
Never reset a server volume.

CD updates `backend`, `console`, `worker` and `web` with `--no-deps`. Section 12 covers conditional Caddy recreation.
Add new variables to `/srv/tsolve/staging/.env` **before** merging.
For changes to `compose.staging.yml` or `postgres/init/`, check the manual warning after deployment.
Run `dc up -d --wait` on the VPS to apply those changes and rerun `db-init`.
Changes to the `db` service can cause brief database downtime.

`db-init` also gives the Registry user the `pg_read_all_stats` grant on every run, so an existing volume gets it with
that `dc up`; without the grant the Workspace database size metric is missing.

Once `backend` has started with `REGISTRY_DB_URL` and `CATALOG_SECRET_KEY` (so Liquibase has created `tenant_workspace`)
and `TSOLVE_DEMO_WORKSPACE_ID` is set in `/srv/tsolve/staging/.env`, adopt the existing Workspace into the Registry with
`infra/scripts/registry-adopt-workspace.sh`. It is idempotent and copies the Jira site from the tenant `workspace` table
when present (never typed by hand). Locally, `docker-compose.yml` has no `backend` container yet, so point the same
script at a compose file with `db` and `backend` services and an env file holding `CATALOG_SECRET_KEY` and the other
required variables: `TSOLVE_COMPOSE_FILE=<compose-file> TSOLVE_ENV_FILE=<env-file> infra/scripts/registry-adopt-workspace.sh`.

### New server (an empty volume)

The backend skips unregistered databases. The adoption script migrates a new `DB_NAME` before adding its Registry row.

1. `dc up -d --wait db`, then `dc up db-init` (creates `DB_NAME`, owned by `DB_MIGRATION_USER`).
2. `dc up -d --build --wait backend` (creates `tenant_workspace` in the Registry database).
3. `infra/scripts/registry-adopt-workspace.sh`: it migrates `DB_NAME`, writes `tenant_identity`, takes `DB_USER`'s writes
   on it away and adds the Registry row. It needs `DB_MIGRATION_USER` and `DB_MIGRATION_PASSWORD`. If it stops part-way,
   run it again. No restart is needed.
4. Create the first admin (section 6), then start the rest with `dc up -d --build --wait`.

### Tenant routing: once, before and after the deploy that turns it on (KAN-254)

The backend and worker open each Workspace database with its Registry credentials.
Automatic deployment requires successful push CI for the current `main` head. Check these on the VPS **before** merging.

1. The previous task (KAN-461, background work bound to a Workspace) is deployed.
2. `/srv/tsolve/staging/.env` has every name of the new `staging.env.example`, `TENANT_DB_*` included (CD fails
   otherwise).
3. The Registry holds one row, bluefin's. Do not insert a row by hand before routing is deployed.
4. bluefin's stored password matches `DB_PASSWORD` under the deployed `CATALOG_SECRET_KEY`. The running image has no
   `verify`, so build the pull request's head in a separate folder (never check it out in `/srv/tsolve/src`). Run this as
   the owner of `/srv/tsolve/src`: it fetches by the remote's name, so a token in the URL does not show in `ps`. The
   variables are passed by name, so no value reaches a command line:

   ```bash
   envfile="${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}"
   git -C /srv/tsolve/src fetch origin pull/<pr-number>/head
   mkdir /tmp/tsolve-verify
   git -C /srv/tsolve/src archive FETCH_HEAD backend | tar -x -C /tmp/tsolve-verify
   docker build -t tsolve-backend:verify /tmp/tsolve-verify/backend
   (
     set -eu
     value() { sed -n "s/^$1=//p" "$envfile" | tail -n 1; }
     export CATALOG_SECRET_KEY="$(value CATALOG_SECRET_KEY)" DB_PASSWORD="$(value DB_PASSWORD)"
     export TSOLVE_DEMO_WORKSPACE_ID="$(value TSOLVE_DEMO_WORKSPACE_ID)"
     export STORED_DB_PASSWORD="$(dc exec -T db psql -U postgres -d "$(value REGISTRY_DB_NAME)" -Atc \
       "SELECT db_password FROM tenant_workspace WHERE workspace_id = '$TSOLVE_DEMO_WORKSPACE_ID'")"
     docker run --rm --network none --entrypoint java \
       -e CATALOG_SECRET_KEY -e TSOLVE_DEMO_WORKSPACE_ID -e DB_PASSWORD -e STORED_DB_PASSWORD \
       tsolve-backend:verify -cp /app/app.jar -Dloader.main=vn.tsolve.platform.registry.RegistryPasswordCli \
       org.springframework.boot.loader.launch.PropertiesLauncher verify
   )
   docker image rm tsolve-backend:verify
   rm -rf /tmp/tsolve-verify
   ```

   It prints `OK`. **On anything but `OK`, do not merge.**

After the CD run: it does not recreate `db` and only warns "manual step needed" for the compose file. Run
`dc up -d --wait db keycloak`. **The database and Keycloak restart** (a short outage for the app and sign-in);
`dc exec db psql -U postgres -c "SHOW max_connections"` then gives 300. Check the backend and the worker: each of these
answers `{"status":"UP"...}`, and then sign in on bluefin again:

```bash
dc exec backend wget -qO- http://127.0.0.1:8080/actuator/health
dc exec worker wget -qO- http://127.0.0.1:8080/actuator/health
```

To roll back, redeploy the previous version: the SHA in the `previous:` line of `/srv/tsolve/staging/deploy.log` (section
12, "Redeploy or roll back").

### Workspace database ownership: once, before the deploy that migrates as the owner role (KAN-255)

The new backend migrates every Workspace database as `DB_MIGRATION_USER`. bluefin's database (`DB_NAME`) is owned by
`DB_USER`, so without this step the backend does not start. The step makes the owner role own the database and its
objects and leaves `DB_USER` with read and write access.

**It also turns the row guard on for bluefin.** A table's owner skips the row policies; `DB_USER` no longer will. So the
step writes bluefin's Registry id into `tenant_identity`, without which the app would see no row.

Run it **just before the merge**, at a quiet time. From the step until the new backend is up,
**do not restart or recreate `backend`** (no `dc up`, no reboot): the old version migrates as `DB_USER`, which can no
longer do that, so it would not start. If the merge is put off, undo the step.

It needs `DB_MIGRATION_USER` and `DB_MIGRATION_PASSWORD` in the env file and in the `db` container (section 4), and the
`dc` shorthand of section 3. The commands read every name and password inside the `db` container.

1. Back up the database (the dump holds personal data; delete it once the deploy is accepted):

   ```bash
   (umask 077; dc exec -T db sh -c 'pg_dump -Fc "$DB_NAME"' > /srv/tsolve/staging/before-kan255.dump)
   ```

2. Check, changing nothing:

   ```bash
   dc exec -T db sh -s <<'EOF'
   set -eu
   q() { psql -X -v ON_ERROR_STOP=1 -Atq "$@"; }
   echo "databases owned by DB_USER:"
   q -d postgres -c "SELECT datname FROM pg_database WHERE pg_get_userbyid(datdba) = '$DB_USER'"
   echo "Registry rows (id|db_name|db_user):"
   q -d "$REGISTRY_DB_NAME" -c "SELECT workspace_id, db_name, db_user FROM tenant_workspace"
   echo "tenant_identity:"
   q -d "$DB_NAME" -c "SELECT tenant_id FROM tenant_identity"
   echo "accounts:"
   q -d "$DB_NAME" -c "SELECT count(*) FROM app_user"
   echo "owner login:"
   PGPASSWORD="$DB_MIGRATION_PASSWORD" q -h db -U "$DB_MIGRATION_USER" -d postgres -c "SELECT current_user"
   EOF
   ```

   Go on only if: the first list is `DB_NAME` alone; there is one Registry row, with `db_name` = `DB_NAME` and
   `db_user` = `DB_USER`; `tenant_identity` is empty or equals that row's id; and the owner login prints the owner role
   (if it fails, the password in the env file is not the role's: section 4). Note the number of accounts.

3. Hand over. It is one transaction: on any error nothing changes, and it is safe to run again.

   ```bash
   dc exec -T db sh -s <<'EOF'
   set -eu
   ws="$(psql -X -v ON_ERROR_STOP=1 -Atq -d "$REGISTRY_DB_NAME" -v db="$DB_NAME" <<'SQL'
   SELECT workspace_id FROM tenant_workspace WHERE db_name = :'db';
   SQL
   )"
   psql -X -v ON_ERROR_STOP=1 -1 -d "$DB_NAME" \
     -v db="$DB_NAME" -v run="$DB_USER" -v own="$DB_MIGRATION_USER" -v ws="$ws" <<'SQL'
   SET lock_timeout = '10s';
   ALTER DATABASE :"db" OWNER TO :"own";
   -- Tables, views and sequences (a column's own sequence follows its table), then routines and types
   SELECT format('ALTER TABLE %s OWNER TO %I', c.oid::regclass, :'own') FROM pg_class c
    WHERE c.relnamespace = 'public'::regnamespace AND c.relowner = :'run'::regrole
      AND c.relkind IN ('r', 'p', 'v', 'm', 'S')
      AND NOT (c.relkind = 'S' AND EXISTS (SELECT 1 FROM pg_depend d WHERE d.classid = 'pg_class'::regclass
               AND d.objid = c.oid AND d.deptype IN ('a', 'i')))
   \gexec
   SELECT format('ALTER ROUTINE %s OWNER TO %I', p.oid::regprocedure, :'own') FROM pg_proc p
    WHERE p.pronamespace = 'public'::regnamespace AND p.proowner = :'run'::regrole
   \gexec
   SELECT format('ALTER TYPE %s OWNER TO %I', t.oid::regtype, :'own') FROM pg_type t
    WHERE t.typnamespace = 'public'::regnamespace AND t.typowner = :'run'::regrole AND t.typtype IN ('e', 'd')
   \gexec
   -- What a provisioned Workspace's runtime user has
   GRANT CONNECT ON DATABASE :"db" TO :"run";
   GRANT USAGE ON SCHEMA public TO :"run";
   GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO :"run";
   GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO :"run";
   ALTER DEFAULT PRIVILEGES FOR ROLE :"own" IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO :"run";
   ALTER DEFAULT PRIVILEGES FOR ROLE :"own" IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO :"run";
   INSERT INTO tenant_identity (tenant_id) VALUES (:'ws'::uuid) ON CONFLICT (singleton) DO NOTHING;
   REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON tenant_identity FROM :"run";
   -- Stops with "division by zero" (and changes nothing) when tenant_identity holds another id
   SELECT 1 / count(*) AS identity_ok FROM tenant_identity WHERE tenant_id = :'ws'::uuid;
   SQL
   EOF
   ```

4. Verify:

   ```bash
   dc exec -T db sh -s <<'EOF'
   set -eu
   q() { psql -X -v ON_ERROR_STOP=1 -Atq "$@"; }
   ws="$(q -d "$DB_NAME" -c "SELECT tenant_id FROM tenant_identity")"
   echo "database owner:"
   q -d postgres -c "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = '$DB_NAME'"
   echo "objects still owned by DB_USER:"
   q -d "$DB_NAME" -c "SELECT (SELECT count(*) FROM pg_class WHERE pg_get_userbyid(relowner) = '$DB_USER')
     + (SELECT count(*) FROM pg_proc WHERE pg_get_userbyid(proowner) = '$DB_USER')"
   echo "owner connects:"
   PGPASSWORD="$DB_MIGRATION_PASSWORD" q -h db -U "$DB_MIGRATION_USER" -d "$DB_NAME" -c "SELECT current_user"
   echo "accounts DB_USER sees without, then with, the Workspace id:"
   PGPASSWORD="$DB_PASSWORD" q -h db -U "$DB_USER" -d "$DB_NAME" -c "SELECT count(*) FROM app_user"
   PGOPTIONS="-c app.tenant_id=$ws" PGPASSWORD="$DB_PASSWORD" \
     q -h db -U "$DB_USER" -d "$DB_NAME" -c "SELECT count(*) FROM app_user"
   EOF
   ```

   Expected: the owner role; `0`; the owner role; `0`; then the number of accounts from step 2. Then sign in on bluefin
   and open a list that has data. After the merge, check the backend and the worker as in the KAN-254 block above.

**Undo** (also before rolling back to a version older than this change, which migrates as `DB_USER`): give everything in
this database back, then redeploy the previous version if the new one is already deployed. The `tenant_identity` row
stays; `DB_USER` owns the tables again, so the row guard no longer applies to it. Do not use `REASSIGN OWNED BY` the
owner role: it would also take away every other Workspace's database.

```bash
dc exec -T db sh -s <<'EOF'
set -eu
psql -X -v ON_ERROR_STOP=1 -1 -d "$DB_NAME" -v db="$DB_NAME" -v run="$DB_USER" -v own="$DB_MIGRATION_USER" <<'SQL'
SET lock_timeout = '10s';
ALTER DATABASE :"db" OWNER TO :"run";
SELECT format('ALTER TABLE %s OWNER TO %I', c.oid::regclass, :'run') FROM pg_class c
 WHERE c.relnamespace = 'public'::regnamespace AND c.relowner = :'own'::regrole
   AND c.relkind IN ('r', 'p', 'v', 'm', 'S')
   AND NOT (c.relkind = 'S' AND EXISTS (SELECT 1 FROM pg_depend d WHERE d.classid = 'pg_class'::regclass
            AND d.objid = c.oid AND d.deptype IN ('a', 'i')))
\gexec
SELECT format('ALTER ROUTINE %s OWNER TO %I', p.oid::regprocedure, :'run') FROM pg_proc p
 WHERE p.pronamespace = 'public'::regnamespace AND p.proowner = :'own'::regrole
\gexec
SELECT format('ALTER TYPE %s OWNER TO %I', t.oid::regtype, :'run') FROM pg_type t
 WHERE t.typnamespace = 'public'::regnamespace AND t.typowner = :'own'::regrole AND t.typtype IN ('e', 'd')
\gexec
GRANT CONNECT ON DATABASE :"db" TO :"run";
ALTER DEFAULT PRIVILEGES FOR ROLE :"own" IN SCHEMA public REVOKE SELECT, INSERT, UPDATE, DELETE ON TABLES FROM :"run";
ALTER DEFAULT PRIVILEGES FOR ROLE :"own" IN SCHEMA public REVOKE USAGE, SELECT ON SEQUENCES FROM :"run";
SQL
EOF
```

`scripts/seed-first-admin.sh` and `scripts/registry-adopt-workspace.sh` work before and after the hand-over: they
connect as `DB_USER` and name the Workspace (`TSOLVE_DEMO_WORKSPACE_ID`) for the row guard. Use the versions of this
change; the older ones are refused or copy no Jira site after the hand-over. This step does not cover a new server (an
empty volume): see "New server" above.

## 5. AI: the GPU server

`COMPOSE_PROFILES` in the env file picks where the AI runs: `gpu` (staging) or `local-ai` (Ollama on this VPS, CPU,
no Docling). The backend and the worker reach the GPU server at `gpu.internal` through `gpu-tunnel`. When the GPU
server is down, the Chatbot answers MSG06, Wiki conversion falls back to plain text and embeddings fail (the index
job is retried); nothing else stops.

**On the GPU server** (both bound to loopback only; they have no auth):

```bash
# Ollama on 127.0.0.1:11434 (its default address) with the two models
ollama pull bge-m3 && ollama pull "$OLLAMA_CHAT_MODEL"
# docling-serve on 127.0.0.1:5001 (CUDA image; without Docker: pip install "docling-serve" and
#   docling-serve run --host 127.0.0.1 --port 5001)
docker run -d --name docling --restart unless-stopped --gpus all -p 127.0.0.1:5001:5001 \
  quay.io/docling-project/docling-serve:v1.38.1
```

Create a user for the tunnel (not root) and limit its key in `~/.ssh/authorized_keys` to the two ports:

```
restrict,port-forwarding,permitopen="127.0.0.1:11434",permitopen="127.0.0.1:5001" ssh-ed25519 AAAA... tsolve-staging
```

**On this VPS**:

```bash
install -d -m 700 /srv/tsolve/staging/gpu-tunnel
ssh-keygen -t ed25519 -N '' -C tsolve-staging -f /srv/tsolve/staging/gpu-tunnel/id_ed25519
# Pin the host key; compare the fingerprint with `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` on the GPU server
ssh-keyscan -p "$GPU_SSH_PORT" "$GPU_SSH_HOST" > /srv/tsolve/staging/gpu-tunnel/known_hosts
ssh-keygen -lf /srv/tsolve/staging/gpu-tunnel/known_hosts
chmod 600 /srv/tsolve/staging/gpu-tunnel/*
```

Set `GPU_SSH_*`, `OLLAMA_BASE_URL=http://gpu.internal:11434` and `DOCLING_BASE_URL=http://gpu.internal:5001` in the
env file. CD leaves the tunnel unchanged. Start it manually and apply the settings to the backend and worker.

```bash
dc up -d --wait gpu-tunnel
dc exec worker wget -qO- http://gpu.internal:11434/api/ps    # both models listed
dc exec worker wget -qO- http://gpu.internal:5001/health
dc up -d backend worker
```

With `local-ai` instead, pull the models into the `ollama-data` volume (not part of `up`; again after a model change):

```bash
dc --profile models run --rm ollama-pull
```

## 6. Create the first admin

Accounts are never created by sign-in. Set `FIRST_ADMIN_EMAIL` and `FIRST_ADMIN_NAME` in the env file (the script also
reads `TSOLVE_DEMO_WORKSPACE_ID` there), then:

```bash
infra/scripts/seed-first-admin.sh
```

It inserts an ACTIVE account with the ADMIN role and does nothing if the email already exists (safe to repeat).
Use an address on the company's Google domain.

## 7. Smoke checks

```bash
D=<domain>; S=<slug>
curl -fsS https://api.$D/actuator/health                                   # {"status":"UP"}
curl -fsS https://$S.$D/ | head -c 200                                     # the web app's index.html
curl -fsS https://login.$D/realms/tsolve/.well-known/openid-configuration | grep -o '"issuer":"[^"]*"'
curl -s -o /dev/null -w '%{http_code}\n' https://login.$D/admin/           # 404 (blocked)
dc ps -a                                                                   # healthy services, both init jobs exited 0
```

Then open `https://<slug>.<domain>` and sign in with the first admin's Google account.

## 8. Update

**A server that ran Garage before KAN-249: do the one-time switch of section 14 first.** Until then, run no plain `dc up`.

CD checks out a detached commit. For a CD checkout, use section 12 to deploy the selected commit.
For a manual checkout on `main`, run these commands.

```bash
git pull
dc up -d --build --wait
```

Compose rebuilds the changed images and recreates only the changed services (`console` runs the backend's image, so it
is updated with it). Liquibase migrates at backend start.

## 9. Keycloak Admin Console (SSH tunnel)

The console is not reachable on `login.<domain>`. Keycloak listens on the VPS loopback only (`127.0.0.1:8081`):

```bash
ssh -L 8081:127.0.0.1:8081 <user>@<vps>
# then open http://localhost:8081/admin/master/console/   (plain /admin/ answers 404)
```

The keycloak service sets `KC_HOSTNAME_ADMIN=http://localhost:8081`, so the console builds its own links on the
tunnel address (`http://localhost:8081`), not on `login.<domain>` where Caddy answers 404. Keep the local port 8081.

The bootstrap admin is not created by the stack: create one once with
`dc exec keycloak /opt/keycloak/bin/kc.sh bootstrap-admin user` (it asks for a password), or set
`KC_BOOTSTRAP_ADMIN_USERNAME` and `KC_BOOTSTRAP_ADMIN_PASSWORD` on the keycloak service for the first start.

## 10. Reset a realm

The realm import runs with `IGNORE_EXISTING`: a realm that already exists in the database is skipped, so editing
`realm-*.json` has no effect on a running system. Change values in the Admin Console, or delete the realm there
(Realm settings, Action, Delete) and restart Keycloak to import the file again:

```bash
dc restart keycloak
```

Deleting a realm deletes its users and sessions, and also the Organization and identity provider of every company the
ops script created (section 15): the file does not bring those back. On a server with companies, change the value in the
Admin Console instead.

**"Back to sign-in" link (BUG-655).** A realm imported before KAN-648 still sends this link to the demo company. Set it
once on the running server:

1. Admin Console (section 9), realm `tsolve`, Clients > `tsolve-web` > Settings: set "Home URL" to `https://<domain>/`
   and save. Change nothing else.
2. `dc up -d --no-deps --wait keycloak` gives the theme its new fallback address, for pages where Keycloak does not know
   the client. If the container is recreated, sign-in is down while it restarts.
3. Check, without signing in. The wrong redirect address opens the error page on purpose:

   ```bash
   curl -s "https://login.<domain>/realms/tsolve/protocol/openid-connect/auth?client_id=tsolve-web&response_type=code&redirect_uri=https%3A%2F%2Fwrong.invalid%2F" | grep -o 'class="ts-link" href="[^"]*"'
   ```

   The link must be `https://<domain>/`, not the site of a company.

## 11. Logs and housekeeping

```bash
dc logs -f --tail 200 backend          # or worker, keycloak, caddy, db, ollama
dc ps
docker stats --no-stream
```

Each container keeps at most 3 files of 10 MB. Stop without losing data: `dc down`. `dc down -v` also deletes the
volumes (database, Redis, models, certificates): only for a full reset.

## 12. Continuous deploy (CD)

`.github/workflows/cd-staging.yml` deploys staging by itself. It starts when the `CI` workflow finishes successfully
for a push to `main` (never for a pull request), or by hand ("Run workflow", optional `sha`). A GitHub-hosted job
connects over SSH with a dedicated deploy key and sends the commit SHA. The key can run one program only,
`/usr/local/sbin/tsolve-deploy` (source: `infra/scripts/deploy.sh`), which:

1. refuses a SHA that is not on `origin/main`, checks the commit out in `/srv/tsolve/src` (detached) and prints the
   previous commit (the one in `DEPLOYED`, the last successful deploy);
2. fails, naming the variables, when `/srv/tsolve/staging/.env` lacks a name that `staging.env.example` has (it never
   prints values);
3. builds `backend` and `web`, then `up -d --wait --no-deps backend worker web`, and `console` too when the commit's
   compose file has it (so the compose file of the new commit does apply to these); recreates `caddy` when
   `infra/caddy/` changed, or when no valid `DEPLOYED` exists;
4. checks `/actuator/health` for `UP`, `/` for 200 and `/api/v1/me` for 401 with `MSG07`.
   SSH deployments use the fixed API and site URLs in `deploy.sh`. Changing `TSOLVE_DOMAIN` alone leaves those checks unchanged.
   The script prunes dangling images and records the SHA in `/srv/tsolve/staging/DEPLOYED`.
   It logs each step in `/srv/tsolve/staging/deploy.log`.
5. last, recreates the monitoring services when `compose.monitoring.yml` or `monitoring/` differs from the commit in
   `/srv/tsolve/staging/MONITORING`, or when that file is missing. If they do not start, the run is red at the step
   `monitoring`, the application stays deployed, and the next deploy tries again.

A run for a push that is no longer the head of `main` (a late CI run) is skipped with a notice and stays green.

### Trust model

- The forced command only limits a stolen key to "deploy a commit of `main`".
- The protection of `main` (required reviews and checks) is the real boundary: every deploy builds and runs code from
  `main` (Dockerfiles, and the compose file for backend, console, worker and web) as a member of the `docker` group, which is
  root-equivalent on the VPS and can read `.env`.
- `~deploy/.ssh/authorized_keys` is owned by `deploy`, so anyone who gets a shell as `deploy` can change the key's
  options. Recommended: a root-owned `AuthorizedKeysFile` for this user (`/etc/ssh/authorized_keys/%u`, mode 644, owned
  by root). Otherwise accept this limit.
- The script lives in `/usr/local/sbin`, outside `/srv/tsolve` (which belongs to the login user), so `deploy` cannot
  replace it.
- The `staging` environment's deployment-branch rule "main only" is load-bearing (setup step 3): without it, any branch
  could use the secrets.

Liquibase runs at backend startup. Model pulls, first admin creation and rollback remain manual.
GitHub queues deployments in one concurrency group. The VPS script refuses a second simultaneous run.

### One-time setup

1. On the VPS, as root: `install -o root -g root -m 755 infra/scripts/deploy.sh /usr/local/sbin/tsolve-deploy`. The
   `deploy` user must not be able to write it.
2. The `deploy` user (member of the `docker` group, owner of `/srv/tsolve/src` and `/srv/tsolve/staging`) gets the
   key. On your machine: `ssh-keygen -t ed25519 -f tsolve-deploy -C tsolve-cd-staging -N ""`. In
   `~deploy/.ssh/authorized_keys` add the public key on one line:

   ```
   restrict,command="/usr/local/sbin/tsolve-deploy" ssh-ed25519 AAAA... tsolve-cd-staging
   ```

   (See "Trust model" for who may edit this file.)
3. In GitHub, Settings, Environments: create `staging`. **Required:** set Deployment branches to "Selected branches" and
   allow only `main`. Then add two **secrets**, `STAGING_SSH_KEY` (the private key file) and
   `STAGING_SSH_KNOWN_HOSTS`, and two **variables** (not secrets: GitHub masks a secret's value in the log, so the user
   name `deploy` turned into `***`):

   ```
   gh variable set STAGING_SSH_USER --env staging --repo T-Solve-team/T-Solve --body deploy
   gh variable set STAGING_SSH_HOST --env staging --repo T-Solve-team/T-Solve --body tsolve.io.vn
   ```

   Old secrets of the same names: delete them only at the end of the rollout below. Then delete the private key from
   your machine.
4. For `STAGING_SSH_KNOWN_HOSTS` (the host, `tsolve.io.vn`, has an RSA host key only) run
   `ssh-keyscan -t rsa <host>`, and compare the fingerprint of the scanned line (pipe it to `ssh-keygen -lf -`) with
   `ssh-keygen -lf /etc/ssh/ssh_host_rsa_key.pub` run on the server. Paste the line only when they match. Windows
   OpenSSH's `ssh-keyscan` may fail with an unsupported key exchange: use the one from Git Bash. In Windows PowerShell
   5.1, `Tee-Object` and `>` write UTF-16, which `ssh` cannot read: write the file with
   `Set-Content -Encoding ascii known_hosts` (or paste the line into the secret directly).
5. Docker for the deploy user: **never run docker with `sudo` on the VPS; the `deploy` user runs docker directly** (it is
   in the `docker` group). A `sudo docker ...` leaves root-owned files behind and the next deploy cannot write them
   (BUG-207: `open .../buildx/.lock: permission denied`). The script keeps Docker's config and buildx state in
   `/srv/tsolve/staging/.docker`, which only it uses, and fails at the step `docker config` when that folder, a file in
   it, or `/srv/tsolve/staging` is not writable by the user. Fix with
   `sudo chown -R deploy:deploy /srv/tsolve/staging/.docker` (and the same for `/srv/tsolve/staging`). The new folder
   starts empty: `docker compose build` uses the default builder and needs no `docker buildx create`. Because the folder
   is new, the `compose` and `buildx` plugins must be installed **system-wide**
   (`/usr/libexec/docker/cli-plugins` or `/usr/local/lib/docker/cli-plugins`, from `docker-compose-plugin` and
   `docker-buildx-plugin`): per-user plugins in `~deploy/.docker/cli-plugins` are not seen, and the step `docker config`
   fails when either is missing. Check with
   `ls /usr/libexec/docker/cli-plugins /usr/local/lib/docker/cli-plugins ~deploy/.docker/cli-plugins`. Do not link
   plugins into `.docker` (the writable check follows the link to a root-owned file).

### Jira App (Forge development)

The job `jira-app` of `cd-staging.yml` runs when a push to `main` changes `jira-app/TSolve_JiraApp/`. It runs the lint and
the tests, writes `https://api.tsolve.io.vn` into `manifest.yml` (in the job only), deploys the latest `main` to the Forge
`development` environment and upgrades the app on `bdang798.atlassian.net`. New scopes are accepted there without a
prompt, so check them in the pull request. It does not wait for the backend deploy, and never touches Forge `production`:
deploy that by hand (`jira-app/TSolve_JiraApp/README.md`).

Setup, once: the Forge app's owner creates an API token at <https://id.atlassian.com/manage-profile/security/api-tokens>,
and a repository admin adds two secrets to the `staging` environment (each command asks for the value):

```
gh secret set FORGE_EMAIL --env staging --repo T-Solve-team/T-Solve
gh secret set FORGE_API_TOKEN --env staging --repo T-Solve-team/T-Solve
```

To deploy without a push: Actions, "CD staging", "Run workflow", target `jira-app`. When the token expires, the step
"Deploy to Forge development" fails: create a new one and set the secret again.

After each release of the app to Forge `production`, set two variables in the server's `.env` and recreate `backend`:
`JIRA_APP_LATEST_MAJOR` (the newest major version; Workspace Settings then shows "Update available" to a site with an
older one) and, once, `JIRA_APP_INSTALL_URL` (the install link of the developer console, "Distribution"; it gives the
button "Install Jira App"). Empty is safe: neither is shown.

### Redeploy or roll back

Actions, "CD staging", "Run workflow", target `staging`, and enter the `sha`: a commit, or a release tag such as
`v1.0.0` (empty means the latest `main`). The commit must be on `main`.

To roll back:

1. Pick the version: the previous SHA from the run summary or `deploy.log`, or an older release tag.
2. Look for migrations it does not know:
   `git diff --stat <older>..<deployed> -- backend/src/main/resources/db`. **Liquibase changesets are forward-only: a
   rollback does not undo them**, and the older code then runs on the newer schema. New tables and nullable columns are
   safe. When a changeset dropped, renamed or tightened something the older code uses, do not roll back: fix forward
   with a new commit.
3. Run the workflow with that version. It runs the same smoke checks as every deploy.
4. If that version's compose file has no `console` service, the deploy leaves the old `console` container running (with
   the provisioning secrets and its jobs). Remove that one container on the VPS:
   `docker stop tsolve-staging-console-1 && docker rm tsolve-staging-console-1`. Never `down -v` or `--remove-orphans`.
5. Stop the next merge from deploying `main` again: `gh workflow disable cd-staging.yml`. Do this after step 3: a disabled
   workflow cannot be run by hand either.
6. Read the "manual step needed" warning of the run: the files it names are not rolled back by CD either.
7. When the fix is on `main`: `gh workflow enable cd-staging.yml`, then run it with an empty `sha`.

### Production

"CD production" (`.github/workflows/cd-production.yml`, KAN-15) promotes one version by hand, after an approval. **It is
not set up yet: there is no production server.** Until the steps below are done, a run stops at its first job and deploys
nothing.

It deploys the same commit that ran on staging, with the same script and the same compose file, on a **second server**.
Production cannot share the staging server: both stacks need ports 80 and 443. The server builds its own images, as
staging does (there is no registry). Migrations also work as on staging: the backend applies the Registry changelog and
every Workspace database's changelog when it starts, and the smoke checks fail when it does not come up.

Set up, once:

1. Decide the domains. Staging runs on `tsolve.io.vn` today. If production takes that name, move staging to another one
   first (sections 3 and 10).
2. Prepare the server as in sections 1 to 6, with `/srv/tsolve/production` in place of `/srv/tsolve/staging`: its own
   `.env` with **new** secrets, none copied from staging.
3. As root, write `/etc/tsolve-deploy.conf` (mode 644, owner root), with a real Workspace site of production:

   ```
   TSOLVE_STATE_DIR=/srv/tsolve/production
   TSOLVE_SMOKE_API=https://api.<production domain>
   TSOLVE_SMOKE_SITE=https://<workspace>.<production domain>
   ```

4. Install the script and a **new** deploy key (setup steps 1, 2, 4 and 5 above, comment `tsolve-cd-production`).
5. In GitHub, Settings, Environments: create `production`. **Required:** "Required reviewers" (the lead), "Prevent
   self-review" if a second person can approve, and Deployment branches limited to `main`. The workflow refuses to run
   without the reviewers and the branch rule. Then add the secrets `PRODUCTION_SSH_KEY` and
   `PRODUCTION_SSH_KNOWN_HOSTS` and the variables `PRODUCTION_SSH_USER` and `PRODUCTION_SSH_HOST`.

Promote: check the version on staging, then Actions, "CD production", "Run workflow" with `version` (a new `vX.Y.Z`) and
`sha` (the commit staging runs). The commit must be on `main` with a green CI run. After the approval it is deployed, and
only then the tag and the GitHub Release with generated notes are created. If only the job `release` fails, re-run that
job: production is already deployed.

If the deploy job is red at the step `monitoring`, the new version is already running, but no tag or release is created
(decided 24/12/2026, KAN-263). Fix the cause, then run the workflow again with the same `version`, and the same `sha` or,
if the fix is a new commit, that commit.

Roll back: run it with an older `version` and an empty `sha`; the approval is needed again and no release is created. The
migration rules of "Redeploy or roll back" apply.

### When the script changes

A merged PR does not change the script the key runs. After `infra/scripts/deploy.sh` changes, reinstall it as root (the
`install` command of step 1) from the checked-out repo.

Rollout of the BUG-207 change (the own `DOCKER_CONFIG` and the `docker config` step), in this order:

1. Set the two variables `STAGING_SSH_USER` and `STAGING_SSH_HOST` (setup step 3) **before** the merge.
2. Merge the PR. The first run may still fail: the VPS runs the old installed script (it has already checked out the new
   commit).
3. On the VPS, reinstall the script from `/srv/tsolve/src`:
   `git -C /srv/tsolve/src fetch origin main`, then
   `git -C /srv/tsolve/src show origin/main:infra/scripts/deploy.sh | sudo install -o root -g root -m 755 /dev/stdin /usr/local/sbin/tsolve-deploy`.
4. "Run workflow" (Actions, "CD staging").
5. Only after a green run, delete the two old secrets:
   `gh secret delete STAGING_SSH_USER --env staging --repo T-Solve-team/T-Solve` and the same for `STAGING_SSH_HOST`
   (a revert of the PR needs them until then).

Rollout of the KAN-600 change (the `console` service), in this order. **Reinstall before the merge:** the old script
does not start `console`, but it does recreate Caddy, so `admin.` would answer 502.

1. On the VPS, install the script from the pull request's branch:
   `git -C /srv/tsolve/src fetch origin <branch>`, then
   `git -C /srv/tsolve/src show FETCH_HEAD:infra/scripts/deploy.sh | sudo install -o root -g root -m 755 /dev/stdin /usr/local/sbin/tsolve-deploy`.
   The new script also deploys commits without `console`.
2. Merge. CD builds the image, starts `console` and recreates Caddy.
3. Check: `dc ps` shows `console` healthy, and the Operator can sign in on `admin.<domain>`.

Production uses the same script and compose file: its next release starts `console` too, so reinstall there first.

Rollout of the KAN-263 change (CD applies the monitoring files): merge, then reinstall the script (the two commands of
step 3 of the BUG-207 rollout), then "Run workflow". That run has no `MONITORING` file yet, so it recreates the
monitoring services once. Check: the run is green, its log has a line `monitoring applied:` (without it the old script is
still installed), and Grafana, Alerting lists every rule of `monitoring/alerts.yml`.

Rollout of the KAN-262 change (wildcard certificate via Cloudflare DNS-01), **before merging**:

1. Create a Cloudflare API token with **Zone:Read** and **Zone:DNS:Edit** scoped to this zone only, add
   `CLOUDFLARE_API_TOKEN=<token>` (no quotes, no trailing spaces) to `/srv/tsolve/staging/.env`, and verify it against
   Cloudflare (`curl -s "https://api.cloudflare.com/client/v4/zones?name=tsolve.io.vn" -H "Authorization: Bearer <token>"`;
   the `result` list must hold the zone, which proves the token has rights on this zone; it does not test DNS:Edit).
   A malformed or empty token stops Caddy from starting and is printed in Caddy's log; a token Cloudflare refuses breaks
   wildcard issuance (the five fixed subdomains `admin.`, `login.`, `api.`, `www.` and `grafana.` keep their own
   certificates via `tls force_automate`).
2. Add a **DNS-only (not proxied)** A record for `*.tsolve.io.vn` pointing to the VPS. Proxying through Cloudflare ends
   TLS at Cloudflare and makes per-IP rate limiting see Cloudflare addresses instead of clients.
3. Keep `TSOLVE_SITE_HOSTS` in `/srv/tsolve/staging/.env` while rollback to an older commit is possible: older compose
   files require it, and an extra variable does no harm.
4. Merge. CD rebuilds and recreates Caddy automatically (compiling the new image takes a few minutes while the old
   container serves). Afterward, create a Workspace and open `https://<site>.tsolve.io.vn` without restarting Caddy.
   Existing company sites lose HTTPS from the Caddy recreate until the wildcard certificate is issued. If CD goes red
   after about a minute, check the Caddy log (`dc logs --tail 50 caddy`), then rerun "CD staging".

If the merge comes before the token: the deploy stops and the sites stay up, but a Caddy restart or VPS reboot then
takes every host down, and the nightly backup misses the Garage files. Add the token (step 1), then rerun
"CD staging".

Token rotation (Edge #47): create a new Cloudflare token with the same zone-scoped rights, verify it with the zone
query of step 1, update `CLOUDFLARE_API_TOKEN` in `/srv/tsolve/staging/.env`, run
`dc up -d --no-deps --force-recreate --wait caddy`, check `dc logs --tail 50 caddy` for errors, and then revoke the
old token in Cloudflare.

### "Manual step needed" warning

Backend, console, worker and web are deployed (the new compose file applies to them), but `compose.staging.yml` (for the other
services), a `keycloak/(staging/)realm-*.json` file, `keycloak/themes/`, `postgres/init/`, `garage/` or
`scripts/garage-init.sh` changed and CD did not apply it. With no valid `DEPLOYED` file the warning lists every such
file. Read the change (`git -C /srv/tsolve/src diff <previous> <sha> -- <file>`) and apply it by hand as in sections 4,
8 and 10 (for the compose file, `dc up -d --wait`; for a realm file, set the changed value in the Admin Console, because
a realm reset loses the companies; after a change to `garage/` or
`garage-init.sh`, `dc up -d --force-recreate --wait garage` and `dc run --rm garage-init`). Until the one-time switch of
section 14 is done, run no `dc up` that can reach `garage` (also `dc up -d backend worker`, which starts it as a
dependency).

## 13. Monitoring (Prometheus, Alloy, Grafana, Loki)

`infra/compose.monitoring.yml` overlays `infra/compose.staging.yml` on the same `tsolve` network (no host port is
published). Grafana shows three provisioned dashboards ("T-Solve platform": backend, worker, PostgreSQL, Redis memory,
clients and command rate, Garage, Keycloak; "Tenant load": one Workspace's requests, errors, users, jobs, AI calls,
storage and Jira synchronisation; "Workspace creation log": the Console's log lines of one reference id) and container
logs from Loki. Alloy reads the logs through
`docker-socket-proxy`, the only service that mounts `/var/run/docker.sock` (read-only; POST and every write are off).
The proxy allows CONTAINERS (list, inspect, logs, and also export and archive) and NETWORKS; EVENTS, `_ping` and
`version` are on by default. Because inspect shows every container's environment, the proxy sits only on the internal
network `docker-api`, shared with Alloy and nothing else (not on `tsolve`). Caddy and Keycloak logs are kept in Loki
for 15 days, redacted in Alloy first: no client IP and no query string for Caddy; no email and no token-like value
(`code`, `session_code`, `code_id`, `state`, access, refresh and id tokens, bearer, JWT) for Keycloak. The public host `grafana.<base>` needs a DNS record like the other hosts. Operators sign in with Google through the realm
`tsolve-ops` (only the emails in `PLATFORM_OPERATOR_EMAILS` and `GRAFANA_ADMIN_EMAILS` get in; role Viewer, plus server administration for `GRAFANA_ADMIN_EMAILS`; `docs/runbooks/grafana-operators.md`). That is the only
sign-in: Caddy adds no password of its own, and Grafana accepts no HTTP basic authentication.

Loki keeps logs for 15 days and accepts at most 0.05 MB/s on average (about 67.5 GiB before compression over
16 days including the deletion delay). During a log flood or load test, lines may arrive late or be lost, so
if you have a larger disk, you can raise `ingestion_rate_mb` in `monitoring/loki.yml`.

1. **Before merging**, add these names from `infra/staging.env.example` to `/srv/tsolve/staging/.env` (`deploy.sh`
   fails while any name is missing):
   - `GRAFANA_ADMIN_USER`
   - `GRAFANA_ADMIN_PASSWORD` (step 2 fails while it or the user is empty; read on Grafana's first start only)
   - `GRAFANA_ALERT_WEBHOOK_URL` (your Discord webhook URL, or empty if no channel is configured yet)
   - `PG_MONITOR_USER` and `PG_MONITOR_PASSWORD` (the role of step 4): both empty until step 4 creates the role, then
     both set together. A half-set pair makes `db-init` exit 1, which keeps keycloak, backend and worker from starting
     on a plain `dc up` (CD uses `--no-deps`, so it is not affected).
     Monitoring Compose accepts a partial pair. An empty password selects the superuser credentials.
     A password alone pairs that password with `postgres`. Set both fields or leave both empty.
   - `GRAFANA_OIDC_CLIENT_SECRET` (`openssl rand -hex 32`; must not be empty, compose refuses it). The running realm
     `tsolve-ops` needs the client `grafana` with the same value: see "The Keycloak client `grafana`" in
     `docs/runbooks/grafana-operators.md`.

   For the Operator sign-in also check: your email is in `PLATFORM_OPERATOR_EMAILS`; the Google OAuth client has the
   redirect URI `https://login.<base>/realms/tsolve-ops/broker/google-operators/endpoint`; the consent screen allows the
   account; DNS resolves `grafana.<base>`.

   The Workspace alert thresholds are optional (commented in the example, so `deploy.sh` does not require them):
   `ALERT_STALE_SYNC_HOURS` (default 24), `ALERT_JOBS_WAITING` (default 100) and `ALERT_JOBS_WAITING_MINUTES`
   (default 15, never shorter than `TENANT_METRICS_INTERVAL_MINUTES`). To apply a change of the env file, run the
   command of step 2: CD looks only at the files of the repository.
2. **Start the monitoring stack.** CD does it: the first deploy, and every deploy that changes `compose.monitoring.yml`
   or `monitoring/` (section 12). By hand, on the VPS in `/srv/tsolve/src`, for example after a change of the env file:

   ```bash
   docker compose -f infra/compose.staging.yml -f infra/compose.monitoring.yml \
     --env-file "${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}" up -d --force-recreate --wait prometheus loki docker-socket-proxy alloy grafana
   ```

3. **Fire the "Redis unreachable" alert once and restore** (brief Redis outage on staging):

   ```bash
   dc stop redis
   # Wait ~2 minutes for the "Redis unreachable" firing message in the alert channel.
   dc start redis
   # Wait for the resolved message in the alert channel, then check `dc ps` shows redis healthy.
   ```

4. **Create the monitoring role once** (KAN-273, the other alerts). `db-init` creates the role itself on the next plain
   `dc up` (or `dc up db-init`) once both values are in `.env`; to have it sooner, or before step 2 is repeated, run
   the grant by hand (if `db-init` ran first, `CREATE ROLE` fails with "already exists": skip it). Alloy's PostgreSQL
   server check uses this read-only role; the jobs check uses `JOBS_DB_USER`. Generate a hex password (`openssl rand -hex 32`), put it in the server `.env` as
   `PG_MONITOR_PASSWORD`, with `PG_MONITOR_USER=tsolve_monitor` in the same edit (set both together), and type it at
   the `\password` prompt (it stays out of the shell history):

   ```bash
   dc exec db psql -U postgres
   ```

   ```sql
   CREATE ROLE tsolve_monitor LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE NOREPLICATION;
   \password tsolve_monitor
   GRANT pg_monitor TO tsolve_monitor;
   GRANT CONNECT ON DATABASE postgres TO tsolve_monitor;
   ```

   While `PG_MONITOR_USER` and `PG_MONITOR_PASSWORD` are both empty, Alloy falls back to the `postgres` superuser; once
   both are set it uses the role. Then repeat step 2. Alloy also needs `GARAGE_METRICS_TOKEN` and
   `JOBS_DB_USER` / `JOBS_DB_PASSWORD` from the same `.env`.

5. **Fire each other alert once on staging** (each stop is a brief outage; do one at a time and restore):
   - Jobs database: `ALTER DATABASE <JOBS_DB_NAME> WITH ALLOW_CONNECTIONS false;` and terminate its sessions; wait ~2
     minutes for "Jobs database unreachable"; set `ALLOW_CONNECTIONS true` again.
   - Redis memory: `dc exec redis redis-cli CONFIG SET maxmemory <a little above the current use>`; wait for "Redis
     memory near its limit"; restore the old `maxmemory`.
   - Service down: `dc stop worker` (then backend, db, keycloak, one after the other); each firing message names the
     service after ~3 minutes; `dc start` it again.
   - AI not answering: `sudo systemctl stop` the GPU tunnel, ask the Chatbot three questions, and wait for the firing
     message; start the tunnel, ask again until most calls of the last 10 minutes succeed, and see the resolved one.
   - Garage. Run step 2 after the switch in section 14, then run `dc stop garage`.
     Expect "Garage unreachable" after a minute of failed scrapes at `garage:3903`. A missing series raises no alert.
     Restore Garage with `dc start garage`.
   - Nightly backup failed fires when Alloy reads `tsolve_backup_last_run_success 0` from the last run (section 16).
     It also fires when the last run is older than 26 hours.
     A missing series raises no alert. Check the timer and the timestamp after installation.
   - Workspace jobs waiting: make more than `ALERT_JOBS_WAITING` jobs wait in one Active Workspace (lower it first, as
     below, if needed); wait `ALERT_JOBS_WAITING_MINUTES` plus one metrics refresh for one firing message; let the jobs
     drain and wait for the resolved message.
   - Workspace stale sync: set `ALERT_STALE_SYNC_HOURS` low in `.env`, run `up -d` (step 2), see the firing message;
     restore the value, run `up -d` again and see the resolved message.
     Once an Active Workspace has been connected to Jira for that long, the alert also fires for each sync that has
     never succeeded.

6. **Check the Operator sign-in once** (after step 2; record the results in the PR):
   - M1: open the dashboard URL for a Workspace (`https://grafana.<base>/d/tenant-load?var-workspace=<site name>`, the
     Console's link). There is no Grafana login form; Google and TOTP sign-in open
     "Tenant load" on that Workspace with its data over time, and the profile shows the role Viewer.
   - M2: an account the consent screen allows but that is not in `PLATFORM_OPERATOR_EMAILS` gets a sign-in error, no
     dashboard and no Grafana user.
   - M3: `dc stop keycloak`, open the URL in a private window: sign-in fails, no dashboard. `dc start keycloak`; M1 works
     again.
   - M4 (optional): empty `PLATFORM_OPERATOR_EMAILS` and recreate Grafana: M1 is refused and the break-glass steps of
     `docs/runbooks/grafana-operators.md` still get the admin in. Restore the list and recreate again.
   - M5: a panel without its series (Jira sync of a Workspace with no Jira) shows "No data".

## 14. Garage: the one-time switch to `compose.staging.yml` (KAN-249)

**Until this switch is done, run no plain `dc up`** (section 8's update and section 5's `dc up -d backend worker`
included): it reaches `garage` and would skip the checks below.

For the server that runs Garage from `/srv/tsolve/staging/garage/compose.garage.yml`. The new `garage` service reuses
its two volumes, its key and its bucket. **Never `down -v`, never `docker rm -v`, never `docker volume rm`, and no
`--remove-orphans` before the old container is gone.**

**Before the merge**, add to `/srv/tsolve/staging/.env` (CD fails on a missing name or an empty required value):
`GARAGE_RPC_SECRET`, `GARAGE_ADMIN_TOKEN`, `GARAGE_METRICS_TOKEN`, `GARAGE_CAPACITY`, `GARAGE_MEM_LIMIT`,
`GARAGE_CPUS`, `REDIS_CPUS` and the `FILE_STORAGE_*` names of `staging.env.example` that are not there yet. Copy the
server's current rpc secret (`rpc_secret`), access key, secret and bucket; never generate new ones for these. The old
setup has no admin API, so generate `GARAGE_ADMIN_TOKEN` and `GARAGE_METRICS_TOKEN` (`openssl rand -hex 32` each).
`FILE_STORAGE_ENDPOINT` is `http://garage:3900`, the name of the new service.

**After the merge**, checks first (they change nothing in Docker or the store):

```bash
cd /srv/tsolve/src
docker volume ls | grep garage          # tsolve-staging_garage-meta and tsolve-staging_garage-data
docker ps --format '{{.Names}}  {{.Image}}' | grep garage                      # <old> = the old container's name
docker inspect -f '{{range .Mounts}}{{.Name}} {{.Destination}}{{println}}{{end}}' <old>
docker inspect -f '{{index .Config.Labels "com.docker.compose.project"}}' <old>   # tsolve-staging
# Keep the rights as they are now (mode 600; the secret key is not printed without --show-secret)
(umask 077; { docker exec <old> /garage key info <FILE_STORAGE_ACCESS_KEY>
  docker exec <old> /garage bucket info <FILE_STORAGE_BUCKET>; } > /srv/tsolve/staging/garage/before-switch.txt)
cat /srv/tsolve/staging/garage/before-switch.txt                              # note whether website access is on
```

Stop and ask when: a volume name differs or is not mounted at `/var/lib/garage/meta` / `data`; the old image is newer
than the one in `compose.staging.yml`; or the key has rights on **another** bucket (`garage-init` removes them, and
something else may use them). Owner on `FILE_STORAGE_BUCKET`, `createBucket` and website access are removed on purpose.

Switch (file access is down for about a minute):

```bash
docker stop <old> && docker rm <old>    # the container only; its volumes stay
dc up -d --wait garage
dc run --rm garage-init                 # prints what it changed; it must end with "done"
dc up -d --wait --no-deps redis         # applies REDIS_CPUS; sessions stay on redis-data
dc up -d --wait --no-deps backend worker
```

Check: `dc ps` shows `garage`, `redis`, `backend` and `worker` healthy, `dc exec garage /garage bucket info
<FILE_STORAGE_BUCKET>` shows the old objects, and a file stored before the switch still opens in the web app. Then
reinstall the deploy script (section 12, "When the script changes"). If `garage-init` fails, nothing in the store was
deleted: fix the env value it names and run it again, or go back to the old Garage (if the checks printed another
project name than `tsolve-staging`, use that one after `-p`):

```bash
dc rm -sf garage                        # the new container only; the volumes stay
# The old file is an override, not a whole project: the piped lines give it the `backend` image and the network it expects
printf 'services:\n  backend:\n    image: tsolve-backend:staging\nnetworks:\n  tsolve:\n' |
  docker compose -p tsolve-staging -f - -f /srv/tsolve/staging/garage/compose.garage.yml up -d --no-deps garage
```

Do not add `compose.staging.yml` to that command: it would mix the new `garage` settings into the old container.
Compose may warn about orphan containers (the other services): leave them.

Rights that `garage-init` already removed do not come back with this: restore them by hand from
`/srv/tsolve/staging/garage/before-switch.txt`.

## 15. Company Workspaces: create, suspend, reactivate

`infra/ops/workspace.sh` starts the one-off `ops` service (the backend image with the `ops` profile) and passes its
arguments on. Run it on the VPS from the repo folder, with the stack up; it uses `compose.staging.yml` and
`/srv/tsolve/staging/.env` (or `TSOLVE_ENV_FILE`), and the image CD built last.

```bash
infra/ops/workspace.sh create --site acme --admin-email admin@acme.test --google-domain acme.test --company-name "Acme Ltd"
infra/ops/workspace.sh suspend --site acme
infra/ops/workspace.sh reactivate --site acme
infra/ops/workspace.sh resend-invitation --site acme
```

`resend-invitation` queues the first Admin's invitation email again; it is refused once that Admin has signed in.

`create` prints the company's address and queues the invitation email, which the worker sends. Exit code 0 means done,
1 refused or failed (the output names the rule or the step), 2 wrong usage. With the wildcard DNS record (`*.<domain>`)
and `CLOUDFLARE_API_TOKEN` configured, the new host answers over HTTPS immediately with no Caddy restart.

Each command that names a site writes one Operator Audit entry. If the entry cannot be written, the command keeps its
result but exits 1: the output says the action is not in the Operator Audit, so read it before you run the command
again. The `ops` profile refuses a command without `TSOLVE_OPS_ACTOR`, which `workspace.sh` sets to the OS user. On the
VPS that is the shared `deploy` user, so an entry does not name a person (accepted limit).

### Demo Workspaces (dev and staging)

`infra/seed/run-seed.sh` creates the Workspaces of `infra/seed/demo-workspaces.json` through the same provisioning as
`workspace.sh create`. It leaves a Workspace whose site name exists unchanged and says so, stops at the first failure
and prints no address or password. The env file must hold `TSOLVE_ENVIRONMENT=dev` or `TSOLVE_ENVIRONMENT=staging`;
with any other value the script and the backend both refuse, before any database is touched. Each new Workspace queues
the invitation email of its first Admin, so check that the addresses in the file are yours before you run it on a stack
that sends email.

The seed runs contributors in their declared order only for a newly created Workspace. A contributor receives its
own `modules.<module>` section. Missing or null sections are skipped.

Each demo Workspace gets two Departments with their Spaces, two Projects per Department with a Project Manager, Ticket
Resolvers (one of them in both Departments), a Knowledge Manager and an Employee. To fill an empty local stack, start
the data services and run one command from the repo root; a second run changes nothing:

```bash
TSOLVE_COMPOSE_FILE=docker-compose.yml TSOLVE_ENV_FILE=.env bash infra/seed/run-seed.sh
```

To sign in as a demo person, their address must be an account of the sign-in provider. Change the addresses and the Jira
project keys in `demo-workspaces.json` to ones you have. Once the Workspace is connected to Jira, its people sync
replaces the demo Roles and members with those of Jira.

**Warning — `--reset` deletes every registered Workspace in the selected environment, including non-demo Workspaces,
and every object in its bucket. This cannot be undone.** Use a dedicated bucket and keep other operators, deploys
and traffic off the stack until the seed finishes. Check the Compose project, env file, database prefix and bucket first.

Use the stack's literal `NAME=value` settings. Set `TSOLVE_ENVIRONMENT` to exactly `dev` or `staging` and explicitly set
`TENANT_DB_NAME_PREFIX`, `DB_NAME`, `REGISTRY_DB_NAME`, `JOBS_DB_NAME` and `KEYCLOAK_DB_NAME`. The Registry must
already be migrated. The script checks the running `db` service, the provisioning, Registry and Jobs settings,
and access to `FILE_STORAGE_BUCKET` of the running `garage` service with `FILE_STORAGE_ACCESS_KEY` and
`FILE_STORAGE_SECRET_KEY`. The bucket is reached from a container on the stack's network, never over a host port.

From the repo root, choose **one** command. Locally, build the current `ops` image, start the data services as in
“Company Workspaces” below. The script stops and restarts a `backend` or `worker` that runs in local Compose. Stop the
ones that run on the host yourself, and restart them after success: the script refuses active Registry or Jobs
connections.

```bash
# Local dev
TSOLVE_COMPOSE_FILE=docker-compose.yml TSOLVE_ENV_FILE=.env bash infra/seed/run-seed.sh --reset

# Staging, using the default stack and /srv/tsolve/staging/.env
bash infra/seed/run-seed.sh --reset
```

On staging the script stops `backend`, `worker` and `console`. It checks **all** Registry names before the first drop.
Only the configured prefix followed by a 32-digit hexadecimal Workspace ID is eligible. An adopted database such
as `DB_NAME` blocks the reset. Never broaden the prefix to force a match. The script drops each database and its
role, clears Workspace, email, signup and signup-code rows, then empties the bucket. It preserves the append-only
Operator Audit, Liquibase history, Keycloak and Jobs. Old tenant jobs may retry and fail because the new Workspaces
have new IDs. Check for existing Keycloak Organizations that could block reuse of a demo domain.

Normal backend startup runs Registry Liquibase before the worker starts and the seed runs. Locally the seed
process runs Registry Liquibase itself. On failure, read the reported step and service state. If no drop occurred,
you can restart stopped services. After a partial reset, keep traffic off, fix the cause and rerun `--reset`.
The Registry keeps the list until all drops succeed, missing databases and roles are harmless on retry, and
an empty Registry still triggers bucket cleanup. A plain seed would skip partially populated Workspaces.

### Orphan databases

A failed `create` undoes its own work. If the undo failed too (the output says so), a database stays that no Registry
row (`tenant_workspace`) names. Make sure no `create` is running, then list this environment's Workspace databases
(those starting with `TENANT_DB_NAME_PREFIX`) that are not in its Registry (locally, write `docker compose` for `dc` and
set `TSOLVE_ENV_FILE=.env`, which must then set `TENANT_DB_NAME_PREFIX`). Names ending in `_old` or `_new` belong to a
restore of one Workspace and can be the only copy of its data: both commands leave them alone (see
[the restore runbook](../docs/runbooks/restore-workspace.md)).

```bash
prefix="$(sed -n 's/^TENANT_DB_NAME_PREFIX=//p' "${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}" | tail -n 1)"
dc exec -T -e PREFIX="$prefix" db sh -s <<'EOF'
set -eu
: "${PREFIX:?TENANT_DB_NAME_PREFIX is not in the env file}"
registered="$(psql -X -Atq -U postgres -d "$REGISTRY_DB_NAME" -c 'SELECT db_name FROM tenant_workspace')"
echo "SELECT datname FROM pg_database WHERE starts_with(datname, :'p')" |
  psql -X -Atq -U postgres -d postgres -v p="$PREFIX" |
  grep -Fxv -e "$registered" | grep -Ev '_(old|new)$' || true
EOF
```

Drop one by hand; its role has the same name. This cannot be undone. Put the name from the list above in `name=`; the
command refuses a name without this environment's prefix, one of a restore or one the Registry holds:

```bash
prefix="$(sed -n 's/^TENANT_DB_NAME_PREFIX=//p' "${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}" | tail -n 1)"
dc exec -T -e PREFIX="$prefix" -e name="<name>" db sh -s <<'EOF'
set -eu
: "${PREFIX:?TENANT_DB_NAME_PREFIX is not in the env file}"
case "$name" in "$PREFIX"*) ;; *) echo "refused: $name does not start with $PREFIX" >&2; exit 1 ;; esac
case "$name" in *_old|*_new) echo "refused: $name belongs to a restore" >&2; exit 1 ;; esac
held="$(echo "SELECT 1 FROM tenant_workspace WHERE db_name = :'n'" |
  psql -X -Atq -v ON_ERROR_STOP=1 -U postgres -d "$REGISTRY_DB_NAME" -v n="$name")"
[ -z "$held" ] || { echo "refused: the Registry holds $name" >&2; exit 1; }
echo 'DROP DATABASE :"n" WITH (FORCE); DROP ROLE IF EXISTS :"n";' | psql -X -U postgres -d postgres -v n="$name"
EOF
```

---

## 16. Nightly backup

At 02:00 server time plus up to ten minutes, `tsolve-backup.timer` runs as `deploy` from the CD checkout.
Under `BACKUP_DIR/YYYY-MM-DD` (UTC) it writes a compressed PostgreSQL archive per database (Registry, Jobs,
Keycloak and each registered Workspace) and `objects/<workspace UUID>/` from Garage. The local files are private but unencrypted.
Only restic sends data off-server, encrypted and deduplicated. A failed item is named in the journal and the other
files still go to R2. Snapshots are tagged `complete` or `partial`, and restic keeps seven daily and four weekly snapshots of each
tag, pruning a tag only on a night of that kind. Local folders older than seven days are deleted only after a
complete night that reached R2, so watch the disk while nights fail. On a partial retry the earlier local copy stays
in place. Redis and the env file are excluded.

"Nightly backup failed" fires when the last run failed or is older than 26 hours. An environment that never ran a
backup has no metric and stays silent. A killed run can leave a stale restic lock, after which `forget` fails every
night: check that no backup is running, then run `restic unlock` with the env file's repository settings.

The service reads the staging env file. For production, add a drop-in (`sudo systemctl edit tsolve-backup.service`)
with `[Service]` and `Environment=TSOLVE_ENV_FILE=/srv/tsolve/production/.env`, set `BACKUP_DIR` and
`BACKUP_TEXTFILE_DIR` in that file to production's own two folders, and use them in step 2.

1. Create a dedicated private R2 bucket for this environment and an Object Read & Write token scoped to that
   bucket alone. Before CD, add all seven names from the backup block of `infra/staging.env.example` to the server
   env file. Set the HTTPS endpoint, bucket, S3 access key ID and secret, and a new random `RESTIC_PASSWORD`.
   Two people must keep offline copies of the restic password, `CATALOG_SECRET_KEY`, `WORKSPACE_SECRET_KEY` and
   the env file, separate from all dumps and the R2 bucket. Keep the env file mode 600.
2. From `/srv/tsolve/src`, prepare the directories (adjust both paths if overridden). Start or recreate the
   monitoring stack as in section 13 step 2 to pick up the read-only metrics mount, and configure the alert webhook.

   ```bash
   sudo install -d -o deploy -g deploy -m 700 /srv/tsolve/staging/backups
   sudo install -d -o deploy -g deploy -m 755 /srv/tsolve/staging/backup-metrics
   sudo install -m 644 infra/systemd/tsolve-backup.{service,timer} /etc/systemd/system/
   sudo systemctl daemon-reload
   sudo systemctl enable --now tsolve-backup.timer
   sudo systemctl start tsolve-backup.service
   sudo journalctl -u tsolve-backup.service -n 30
   systemctl list-timers tsolve-backup.timer
   ```

3. Confirm the first snapshot ID in the journal and check `tsolve_backup_last_run_success{job="backup"}` is 1
   and `tsolve_backup_last_run_timestamp_seconds` is recent in Grafana Explore. Fix any named failure and rerun
   the service. See [RESTORE.md](RESTORE.md) for the staging drill, its timing record and server recovery,
   and [restore-workspace.md](../docs/runbooks/restore-workspace.md) to restore one Workspace in place.

---

## Edge limits

Caddy refuses a request before it reaches the backend (platform AC-014.9 to AC-014.11). The values are optional names in
`/srv/tsolve/staging/.env`; after a change run `dc up -d --no-deps --force-recreate --wait caddy`.

| Name | Default | Effect |
|---|---|---|
| `EDGE_MAX_BODY_BYTES` | 105906176 (101 MiB) | a larger body gets 413. One Wiki upload holds up to ten files of `FILE_STORAGE_MAX_BYTES` (10 MB) in one request: keep it above their sum |
| `EDGE_TIMEOUT_SECONDS` | 60 | closes a connection that sends no complete header, stalls in a body or a response, or stays idle that long. A transfer that keeps moving and the event stream are not cut |
| `EDGE_RATE_PER_IP` | 300 | requests of one client address (one /64 for IPv6) on all hosts together per window; above it 429 with `Retry-After` |
| `EDGE_RATE_PER_SITE` | 3000 | requests of all clients to one site per window; above it 429 with `Retry-After` |
| `EDGE_RATE_WINDOW_SECONDS` | 10 | length of the sliding window |

- An office behind one address shares one `EDGE_RATE_PER_IP`: raise it when real users get 429.
- The load test sends about 1 request per second per virtual user, so 90 users on one runner pass the default. Raise both
  rates before the run, put them back after it, and name the values in the report.
- The first start builds the image on the server (the Go compiler, a few minutes); later deploys reuse it. When
  `caddy/Dockerfile` changes, change the image tag in `compose.staging.yml` in the same commit.
- Tests: `bash infra/tests/edge-limits.test.sh` and `bash infra/tests/caddy-hosts.test.sh` (Docker must be running).

---

## Local development (whole stack)

From the repo root copy `.env.example` to `.env` and fill the [data plane variables](#local-data-plane-variables-env).
Set `COMPOSE_FILE=docker-compose.yml` to keep the data ports private. Keep the template's two Compose lines for
the host workflow below (`docker compose up -d db db-init redis`, optionally adding `keycloak fake-google`).

- Set `TSOLVE_LOGIN_ORIGIN=http://login.localhost`, `TSOLVE_ADMIN_ORIGIN=http://admin.localhost`,
  `TSOLVE_SITE_ORIGIN_TEMPLATE=http://{slug}.localhost`, `TSOLVE_WEB_BASE_URL=http://localhost/` and
  `FILE_STORAGE_PUBLIC_URL_PATTERN=http://{site}.localhost`.
- Fill `WORKSPACE_SECRET_KEY`, `CATALOG_SECRET_KEY` (separate Base64 keys of 32 bytes), `SIGNUP_TOKEN_SECRET`,
  `KEYCLOAK_WEB_CLIENT_SECRET`, `KEYCLOAK_CONSOLE_CLIENT_SECRET`, `KEYCLOAK_ADMIN_CLIENT_SECRET`,
  `GRAFANA_OIDC_CLIENT_SECRET`, `PLATFORM_OPERATOR_EMAILS`, `CORS_ALLOWED_ORIGINS`, `TSOLVE_JIRA_APP_ID`,
  `FORGE_JWKS_URI` and `OLLAMA_CHAT_MODEL`. Compose supplies the internal database, Redis, Garage, Docling and Ollama addresses.

Run `docker compose up` (or `docker compose up -d --build --wait`). The first start downloads `bge-m3` and the chat
model. Check `http://api.localhost/actuator/health`, then run the [local workspace create command](#company-workspaces-the-ops-script)
and open `http://acme.localhost` or `http://admin.localhost`. Caddy serves HTTP on loopback port 80. The imported
Keycloak realms still register port 8080 callbacks, so use the host workflow for interactive sign-in.

## Local development (data plane)

The local data plane (PostgreSQL, Redis, Garage) lives in `docker-compose.yml` (no published port on `db`, `redis` or
`garage`) plus `compose.host-dev.yml` (publishes `127.0.0.1:5432` (or `DB_PORT`), `:6379` and the Garage S3 port
`:3900` for a backend running on the host; never the Garage admin or RPC port). `.env.example` turns `compose.host-dev.yml` on by default through
`COMPOSE_FILE=docker-compose.yml:compose.host-dev.yml` and `COMPOSE_PATH_SEPARATOR=:` (the same two lines work on Windows
and elsewhere). Remove `compose.host-dev.yml` from `COMPOSE_FILE` when every service runs inside Docker.

### Start

```bash
cp .env.example .env                    # fill in the variables below (never commit .env)
docker compose up -d db db-init         # PostgreSQL + roles, databases, tsolve_template (pgvector) and CONNECT revokes
docker compose up -d redis garage garage-init    # sessions and file storage
```

Compose reads the whole file, so every required variable below must be set even to start `db` alone. The commands that
generate the Garage and file storage values are in the root [README step 0](../README.md#run-locally).

For a backend on the host set `FILE_STORAGE_ENDPOINT=http://localhost:3900` and `FILE_STORAGE_PUBLIC_URL_PATTERN` (see
`.env.example`).

To also start local Keycloak (with fake Google):

```bash
docker compose up -d db db-init redis keycloak fake-google
```

Check the result: the databases in `psql`, `redis` and `garage` healthy and `garage-init` exited 0, and the bucket:

```bash
docker compose exec db psql -U postgres -c '\l' -c '\du'
docker compose ps -a redis garage garage-init
docker compose logs garage-init
docker compose exec garage /garage bucket info tsolve-files      # your FILE_STORAGE_BUCKET
```

### Company Workspaces (the ops script)

`workspace.sh` requires `DB_MIGRATION_PASSWORD` in the env file and runs `ops` with `--no-deps`.
Set the Registry, Jobs, `CATALOG_SECRET_KEY` and sign-in values in `.env`.
Set `TENANT_DB_HOST` for the host worker.
Set `TSOLVE_SITE_ORIGIN_TEMPLATE=http://{slug}.localhost:8080`. Compose sets `TENANT_DB_HOST=db` inside `ops`.
Run these commands from the repo root in Git Bash on Windows.

```bash
docker compose up -d db db-init redis keycloak fake-google
docker compose --profile ops build ops      # again after every backend change
TSOLVE_COMPOSE_FILE=docker-compose.yml TSOLVE_ENV_FILE=.env infra/ops/workspace.sh create --site acme \
  --admin-email admin@acme.test --google-domain acme.test --company-name "Acme Ltd"
```

`suspend --site acme`, `reactivate --site acme` and `resend-invitation --site acme` run the same way.
Local `create` skips Keycloak provisioning. Compose clears `KEYCLOAK_ADMIN_CLIENT_SECRET`, `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` inside `ops`.

The invitation email is sent by the worker, which runs on the host and needs the file storage:

```bash
docker compose up -d garage garage-init
cd backend && SPRING_PROFILES_ACTIVE=worker SERVER_PORT=8090 mvn spring-boot:run
```

It reads the mail settings of `.env`: `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`,
`SPRING_MAIL_PASSWORD`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE`,
`SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_REQUIRED`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_SSL_CHECKSERVERIDENTITY` and
`TSOLVE_SMTP_FROM` (see `.env.example`). Without a host, no mail is sent.

### One-time reset for an existing local volume

Before KAN-249 the local `db` container used `tsolve` as the superuser. PostgreSQL cannot demote the bootstrap superuser,
so if you already have a `tsolve-db-data` volume from before KAN-249, recreate it once:

```bash
docker compose down -v
docker compose up -d db db-init
```

Local data is lost and Keycloak imports both realms again. **A server volume is never reset.**

The same one-time reset is needed for a volume from before KAN-255, where `DB_USER` still owns `DB_NAME`: `db-init`
never changes the owner of an existing database, and the backend now migrates (and with `dev` also connects) as
`DB_MIGRATION_USER`, which cannot connect to that database.

### Which database user the backend uses

- With the `dev` profile it connects as the owner role (`DB_MIGRATION_*`), which owns the tables and so skips the row
  guard.
- Without `dev` it connects as `DB_USER` and only Liquibase uses the owner role. Without tenant routing `DB_USER` sees
  no row, so use `dev` or turn routing on.

**Rule:** any realm change goes into `infra/keycloak/realm-*.json`, never only into the local database, so recreating the
volume always reproduces the same Keycloak setup.

### Local data plane variables (`.env`)

| Variable | Purpose | Default |
|---|---|---|
| `COMPOSE_FILE`, `COMPOSE_PATH_SEPARATOR` | Enables `compose.host-dev.yml` (`127.0.0.1:5432`, `6379`, `3900`) by default | `docker-compose.yml:compose.host-dev.yml` · `:` |
| `REDIS_PASSWORD` | Redis password (no spaces, no `$`) | required |
| `GARAGE_RPC_SECRET` | Garage's internal secret (`garage` only) | required |
| `GARAGE_ADMIN_TOKEN` | Garage Admin API (`garage` and `garage-init`; never the backend) | required |
| `GARAGE_METRICS_TOKEN` | Protects Garage's `/metrics` (no published port) | required |
| `GARAGE_CAPACITY` | Size of the node layout, read only while the node has none | `1G` |
| `FILE_STORAGE_ACCESS_KEY`, `FILE_STORAGE_SECRET_KEY` | The key `garage-init` imports; read and write on the bucket only | required |
| `FILE_STORAGE_BUCKET` | The private bucket `garage-init` creates | required |
| `POSTGRES_PASSWORD` | Superuser `postgres` password (used by `db` and `db-init` only) | required |
| `DB_MIGRATION_USER`, `DB_MIGRATION_PASSWORD` | Owner role (`LOGIN`, `CREATEDB`, `CREATEROLE`, no superuser/`BYPASSRLS`) | required |
| `DB_NAME`, `DB_USER`, `DB_PASSWORD` | App database (owned by the owner role) and its non-privileged runtime user | required |
| `KEYCLOAK_DB_NAME`, `KEYCLOAK_DB_USER`, `KEYCLOAK_DB_PASSWORD` | Keycloak database and user | `keycloak` · `keycloak` · required |
| `TSOLVE_LOGIN_ORIGIN` | Keycloak hostname for local sign-in | required, use `http://localhost:8180` |
| `KEYCLOAK_WEB_CLIENT_SECRET`, `KEYCLOAK_CONSOLE_CLIENT_SECRET`, `KEYCLOAK_ADMIN_CLIENT_SECRET`, `GRAFANA_OIDC_CLIENT_SECRET` | Client secrets for the local realm imports | required |
| `JOBS_DB_NAME`, `JOBS_DB_USER`, `JOBS_DB_PASSWORD` | JobRunr database and user | `tsolve_local_jobs` · required · required |
| `REGISTRY_DB_NAME`, `REGISTRY_DB_USER`, `REGISTRY_DB_PASSWORD` | Tenant Registry database and its owner user | `tsolve_local_registry` · required · required |
