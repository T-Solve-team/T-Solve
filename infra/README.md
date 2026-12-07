# Staging deploy (one VPS, Docker Compose)

One Compose project runs everything: Caddy (HTTPS), Postgres (pgvector), Redis, Keycloak, the backend (web), the
worker and the web app. Ollama and Docling run on a separate GPU server, reached through the `gpu-tunnel` service
(SSH). Only Caddy faces the internet (80, 443). Files:

| File | What |
|---|---|
| `compose.staging.yml` | the stack |
| `staging.env.example` | template of the one env file |
| `caddy/Caddyfile` | hosts and routing |
| `keycloak/staging/` | realm files and the Google redirect URIs (`README.md`) |
| `postgres/init/10-tsolve-dbs.sh` | creates the databases and users |
| `scripts/registry-adopt-workspace.sh` | adopts the existing Workspace into the Tenant Registry |
| `scripts/seed-first-admin.sh` | creates the first admin Account |

Hosts (all under `TSOLVE_DOMAIN`): `<slug>.<domain>` (company site and `/api`), `admin.<domain>` (Platform Console and
`/api`), `login.<domain>` (Keycloak, `/admin` blocked), `api.<domain>` (Jira app and health only).

Sizing: the memory limits add up to about 6.5 GB (db 2g, keycloak 1.5g, backend 1.5g, worker 1g, redis 192m,
caddy 128m, web 64m, gpu-tunnel 64m); with the `local-ai` profile Ollama adds 6g, meant for a 16 GB box. Change them
in the env file (`*_MEM_LIMIT`).

## 1. Prerequisites

- A VPS with Docker Engine and the Compose plugin, about 16 GB RAM, ports 80 and 443 (tcp, and 443 udp) open to the
  internet, and nothing else listening on them.
- DNS A records to the VPS for: `<domain>`, `www.<domain>`, `login.<domain>`, `admin.<domain>`, `api.<domain>` and
  every company host (`<slug>.<domain>`). No wildcard is needed: Caddy gets one certificate per host.
- A Google OAuth client with these Authorized redirect URIs (details: `keycloak/staging/README.md`):
  - `https://login.<domain>/realms/tsolve/broker/google-<slug>/endpoint`
  - `https://login.<domain>/realms/tsolve-ops/broker/google-operators/endpoint`

## 2. Clone

```bash
sudo mkdir -p /srv/tsolve && sudo chown "$USER" /srv/tsolve
git clone https://github.com/<org>/T-Solve.git /srv/tsolve/repo
cd /srv/tsolve/repo        # all commands below run from here
```

## 3. Create the env file

```bash
mkdir -p /srv/tsolve/staging
cp infra/staging.env.example /srv/tsolve/staging/.env
chmod 600 /srv/tsolve/staging/.env
```

Edit it: the `[GEN]` values are secrets you generate (`openssl rand -hex 32`; the UUIDs with `uuidgen`; `WORKSPACE_SECRET_KEY` with `openssl rand -base64 32`, which the backend needs to start and which encrypts the Jira token, so back it up), the `[FILL]`
values are yours (domain, slug, Google client, emails). Keep `SEARCH_DEV_SCOPE` empty. The Workspace UUID in
`TSOLVE_DEMO_WORKSPACE_ID` (used by `infra/scripts/registry-adopt-workspace.sh`) is the Workspace's Registry id and must
equal `workspace.workspace_id` in the Workspace's own database (the script refuses a mismatch),
and the Workspace's Google domain and `TSOLVE_DEMO_ORG_ID` live in its Registry row. Compose reads this one file.

To keep the file elsewhere, also run `export TSOLVE_ENV_FILE=/path/to/.env` in your shell. Shorthand used below:

```bash
dc() { docker compose -f infra/compose.staging.yml --env-file "${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}" "$@"; }
```

## 4. Start

```bash
dc up -d --build --wait
```

The first run builds the backend and the web image (several minutes) and starts the services in order: db, redis,
keycloak (imports both realms), backend (runs Liquibase), worker. `--wait` returns when every service is healthy.
`dc ps` shows the state.

The databases are created by `postgres/init/10-tsolve-dbs.sh` **only when the `db-data` volume is empty** (first
start). Changing a database password in the env file later does not change it in Postgres: change it there too
(`dc exec db psql -U postgres -c "ALTER ROLE tsolve PASSWORD '...'"`), or reset the volume (loses all data).

The Registry database is the exception for a volume made before it existed: run `infra/scripts/registry-db-init.sh`
on the VPS (after the merge, before the deploy that sets `REGISTRY_DB_*` and `CATALOG_SECRET_KEY`; recreate `db`
first so it holds the variables): `dc up -d db && dc exec -T db sh -s < infra/scripts/registry-db-init.sh`. It is
idempotent and leaves an existing role (and its password) as it is. A developer runs the same script against the local
`db`; there is no separate local compose file.

**An existing volume where the script ran before must re-run it** to give the Registry user the `pg_read_all_stats`
grant; without the grant the Workspace database size metric is missing.

Once `backend` has started with `REGISTRY_DB_URL` and `CATALOG_SECRET_KEY` (so Liquibase has created `tenant_workspace`)
and `TSOLVE_DEMO_WORKSPACE_ID` is set in `/srv/tsolve/staging/.env`, adopt the existing Workspace into the Registry with
`infra/scripts/registry-adopt-workspace.sh`. It is idempotent and copies the Jira site from the tenant `workspace` table
when present (never typed by hand). Locally, `docker-compose.yml` has no `backend` container yet, so point the same
script at a compose file with `db` and `backend` services and an env file holding `CATALOG_SECRET_KEY` and the other
required variables: `TSOLVE_COMPOSE_FILE=<compose-file> TSOLVE_ENV_FILE=<env-file> infra/scripts/registry-adopt-workspace.sh`.

### Tenant routing: once, before and after the deploy that turns it on (KAN-254)

The backend and the worker then open each Workspace's database with the user and password of its Registry row. CD
deploys every merge to `main`, so check these on the VPS **before** the merge:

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

## 5. AI: the GPU server

`COMPOSE_PROFILES` in the env file picks where the AI runs: `gpu` (staging) or `local-ai` (Ollama on this VPS, CPU,
no Docling). The backend and the worker reach the GPU server at `gpu.internal` through `gpu-tunnel`. When the GPU
server is down, the Chatbot answers MSG06, Wiki conversion falls back to plain text and embeddings fail (the index
job is retried); nothing else stops.

**On the GPU server** (both bound to loopback only; they have no auth):

```bash
# Ollama on 127.0.0.1:11434 with the two models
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
env file. `deploy.sh` restarts only backend, worker and web, so start the tunnel once, then let the two read the env:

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

Accounts are never created by sign-in. Set `FIRST_ADMIN_EMAIL` and `FIRST_ADMIN_NAME` in the env file, then:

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
dc ps                                                                      # every service healthy
```

Then open `https://<slug>.<domain>` and sign in with the first admin's Google account.

## 8. Update

```bash
git pull
dc up -d --build --wait
```

Compose rebuilds the changed images and recreates only the changed services. Liquibase migrates at backend start.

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

Deleting a realm deletes its users and sessions. This stack has no company provisioning (the web process runs without
the `ops` profile): a new company means editing the env file, the realm file and the Caddy hosts by hand, and this
stack serves one Workspace (adopted into the Registry with `infra/scripts/registry-adopt-workspace.sh`).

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
3. builds `backend` and `web`, then `up -d --wait --no-deps backend worker web` (so the compose file of the new commit
   does apply to these three); recreates `caddy` when `infra/caddy/` changed, or when no valid `DEPLOYED` exists;
4. runs the smoke checks (`api.<domain>/actuator/health` UP, `<slug>.<domain>/` 200, `<slug>.<domain>/api/v1/me` 401
   with `"code":"MSG07"`), removes dangling images (`docker image prune -f`, never volumes), writes the SHA to
   `/srv/tsolve/staging/DEPLOYED` and a line per step to `/srv/tsolve/staging/deploy.log`.

A run for a push that is no longer the head of `main` (a late CI run) is skipped with a notice and stays green.

### Trust model

- The forced command only limits a stolen key to "deploy a commit of `main`".
- The protection of `main` (required reviews and checks) is the real boundary: every deploy builds and runs code from
  `main` (Dockerfiles, and the compose file for backend, worker and web) as a member of the `docker` group, which is
  root-equivalent on the VPS and can read `.env`.
- `~deploy/.ssh/authorized_keys` is owned by `deploy`, so anyone who gets a shell as `deploy` can change the key's
  options. Recommended: a root-owned `AuthorizedKeysFile` for this user (`/etc/ssh/authorized_keys/%u`, mode 644, owned
  by root). Otherwise accept this limit.
- The script lives in `/usr/local/sbin`, outside `/srv/tsolve` (which belongs to the login user), so `deploy` cannot
  replace it.
- The `staging` environment's deployment-branch rule "main only" is load-bearing (setup step 3): without it, any branch
  could use the secrets.

There is no automatic migrate, seed or rollback: Liquibase runs at backend start (section 8); the AI models and the
first admin stay manual (sections 5 and 6). One deploy runs at a time (a second one fails at once).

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

### Redeploy or roll back

Actions, "CD staging", "Run workflow", and enter the `sha` (empty means the latest `main`). To roll back, enter the
previous SHA from the run summary or `deploy.log`; it must still be on `main`. A rollback does not undo database
migrations.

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

### "Manual step needed" warning

Backend, worker and web are deployed (the new compose file applies to them), but `compose.staging.yml` (for the other
services), a `keycloak/(staging/)realm-*.json` file, `keycloak/themes/` or `postgres/init/` changed and CD did not apply
it. With no valid `DEPLOYED` file the warning lists every such file. Read the change (`git -C /srv/tsolve/src diff <previous> <sha> -- <file>`) and apply
it by hand as in sections 4, 8 and 10 (for the compose file, `dc up -d --wait`; a realm file needs a realm reset).
