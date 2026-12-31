# Restore a production Workspace on staging

**AC-014.4, AC-014.5 · Hiếu runs this drill.** Use an access-restricted staging stack at the backup's
application version. Block delivery to real mail, Jira and other production integrations. Use an approved
Workspace and test account. Keep the drill data off shared terminals and logs. No tracing or shell history
containing secrets. Two people keep the restic password, `CATALOG_SECRET_KEY`, `WORKSPACE_SECRET_KEY` and a copy
of the env file offline, separate from the dumps (no env file is backed up). The staging stack always uses its own
catalog key.

The nightly backup also holds the Keycloak database (accounts, Organizations, the Google clients with their secrets).
Never load a production copy of it into staging: this drill uses the staging Keycloak.

Use Bash from `/srv/tsolve/src` as `deploy`. Stop on any error. Start timing before the download and finish
after the browser checks. Use a fresh site, staging Keycloak Organization, test Google domain and approved
staging sign-in address. Arrange the wildcard DNS record `*.<domain>`, Caddy's `CLOUDFLARE_API_TOKEN` and sign-in
origins as in [README](README.md) sections 1, 3 and 15. Keep access restricted until verification. Never load the production Registry or Jobs dump
into staging.

## 1. Identify the source and rule out password reuse (edge 66)

In a password manager generate a new random 64-hex-character staging password. On the **production** host,
use the production Compose helper `dc` (README section 3 with the production paths). Confirm the source
Workspace opens a fresh database connection successfully and its credentials have not changed since the
snapshot. This matters because the CLI also reports a mismatch for an unreadable encrypted value. If unsure,
stop and reconcile the source with the backup owner first.

Run this read-only check with the selected UUID and Registry database. Enter the **new** password at the
hidden prompt. Only carry the UUID, names and password-manager entry to staging. The production key, stored
password and production env file stay on production.

```bash
set -euo pipefail
ws='<workspace-uuid>'
registry='<production-registry-db>'
source_row="$(dc exec -T db psql -XAtq -v ON_ERROR_STOP=1 -U postgres -d "$registry" -v ws="$ws" <<'SQL'
SELECT db_name, db_user, db_password FROM tenant_workspace WHERE workspace_id = :'ws'::uuid;
SQL
)"
IFS='|' read -r prod_db prod_user STORED_DB_PASSWORD <<<"$source_row"
[[ -n $prod_db && -n $prod_user && $STORED_DB_PASSWORD == v1:* ]] || exit 1
read -rsp 'New staging password: ' DB_PASSWORD
[[ $DB_PASSWORD =~ ^[a-f0-9]{64}$ ]] || exit 1
status=0
result="$(TSOLVE_DEMO_WORKSPACE_ID="$ws" DB_PASSWORD="$DB_PASSWORD" STORED_DB_PASSWORD="$STORED_DB_PASSWORD" \
  dc exec -T -e TSOLVE_DEMO_WORKSPACE_ID -e DB_PASSWORD -e STORED_DB_PASSWORD backend \
  java -Xmx64m -cp /app/app.jar -Dloader.main=vn.tsolve.platform.registry.RegistryPasswordCli \
  org.springframework.boot.loader.launch.PropertiesLauncher verify)" || status=$?
unset DB_PASSWORD STORED_DB_PASSWORD source_row
[[ $status == 1 && $result == FAIL ]] || exit 1
printf '\nDifferent password confirmed for %s | %s | %s\n' "$ws" "$prod_db" "$prod_user"
```

`OK` means reuse. Stop and generate another password. A CLI or connection error also stops the drill.
The check in step 4 must return `OK` for the **same new password** against the actual staging row.

## 2. Retrieve only last night's files

Now work only on **staging**. Replace placeholders, including the names from step 1. Use a temporary
read-only R2 token scoped to the source bucket. Get the password from an offline custodian. Use a private
directory outside the nightly backup tree. Never put credentials in command arguments.

```bash
set -euo pipefail
umask 077
SECONDS=0
export TSOLVE_ENV_FILE=/srv/tsolve/staging/.env
dc() { docker compose -f infra/compose.staging.yml --env-file "$TSOLVE_ENV_FILE" "$@"; }
setting() { grep "^$1=" "$TSOLVE_ENV_FILE" | tail -n 1 | cut -d= -f2-; }
ws='<workspace-uuid>'
prod_db='<production-db>'
prod_user='<production-user>'
[[ $ws =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]] || exit 1
[[ $prod_db =~ ^[a-zA-Z0-9_-]+$ && -n $prod_user ]] || exit 1
dest="$(mktemp -d /srv/tsolve/staging/drill.XXXXXXXX)"
export RESTIC_REPOSITORY='s3:https://<account-id>.r2.cloudflarestorage.com/<production-bucket>'
read -rsp 'Read-only R2 access key: ' AWS_ACCESS_KEY_ID
read -rsp 'Read-only R2 secret: ' AWS_SECRET_ACCESS_KEY
read -rsp 'Restic password: ' RESTIC_PASSWORD
export AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY RESTIC_PASSWORD
repo() {
  docker run --rm --user "$(id -u):$(id -g)" -v "$dest:/restore" \
    -e RESTIC_REPOSITORY -e RESTIC_PASSWORD -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY \
    restic/restic:0.18.1 --no-cache "$@"
}
repo snapshots
```

Pick a snapshot tagged `complete` and match its ID and time to the production journal. A run with a failure
creates a snapshot tagged `partial`. Confirm both paths with `repo ls`. An empty prefix is valid if it was empty on production.

```bash
snap='<snapshot-id>'
repo ls "$snap" "/backup/$prod_db.dump" "/backup/objects/$ws"
repo restore "$snap" --target /restore --include "/backup/$prod_db.dump" --include "/backup/objects/$ws"
unset RESTIC_PASSWORD AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY RESTIC_REPOSITORY
files="$dest/backup"
[[ -s "$files/$prod_db.dump" && -d "$files/objects/$ws" ]] || exit 1
```

## 3. Create an isolated staging database and prefix

Keep the source UUID because `tenant_identity` and object keys depend on it. The new prefix is in a
**different staging bucket and Garage instance**. Confirm this in the staging settings before proceeding.
Reserve the site and UUID for the drill. Stop on any collision, including an existing staging copy.
Use the staging database container and the staging Garage service only.

```bash
registry="$(setting REGISTRY_DB_NAME)"
owner="$(setting DB_MIGRATION_USER)"
db="drill_db_${ws//-/}"
role="drill_user_${ws//-/}"
site='<unused-staging-site>'
org='<staging-keycloak-organization-id>'
domain='<staging-google-domain>'
email='<lowercase-staging-test-email>'
[[ $db != "$prod_db" && $role != "$prod_user" ]] || exit 1
sql() { dc exec -T db psql -XAtq -U postgres -v ON_ERROR_STOP=1 -v ws="$ws" "$@"; }
count="$(sql -d "$registry" -v site="$site" -v domain="$domain" -v org="$org" <<'SQL'
SELECT count(*) FROM tenant_workspace WHERE workspace_id = :'ws'::uuid OR site_name = :'site'
  OR google_domain = :'domain' OR keycloak_organization_id = :'org';
SQL
)"
[[ $count == 0 ]] || exit 1
bucket="$(setting FILE_STORAGE_BUCKET)"
endpoint="$(setting FILE_STORAGE_ENDPOINT)"
[[ -n $bucket && $endpoint == http://garage:3900 ]] || exit 1
network="$(docker inspect -f '{{range $name, $_ := .NetworkSettings.Networks}}{{$name}}{{end}}' "$(dc ps -q garage)")"
garage() {
  AWS_ACCESS_KEY_ID="$(setting FILE_STORAGE_ACCESS_KEY)" AWS_SECRET_ACCESS_KEY="$(setting FILE_STORAGE_SECRET_KEY)" \
    docker run --rm --network "$network" -v "$files/objects/$ws:/in:ro" \
    -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY rclone/rclone:1.70.3 \
    --s3-provider Other --s3-env-auth --s3-region garage --s3-endpoint "$endpoint" "$@"
}
prefixes="$(garage lsf --dirs-only ":s3:$bucket")"
if grep -Fxq "$ws/" <<<"$prefixes"; then echo 'Prefix already in use' >&2; exit 1; fi

read -rsp 'Same new staging password: ' new_pw
[[ $new_pw =~ ^[a-f0-9]{64}$ ]] || exit 1
DRILL_PASSWORD="$new_pw" dc exec -T -e DRILL_PASSWORD db psql -X -U postgres -d postgres \
  -v ON_ERROR_STOP=1 -v db="$db" -v role="$role" -v owner="$owner" <<'SQL'
\getenv pw DRILL_PASSWORD
CREATE ROLE :"role" LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE PASSWORD :'pw';
GRANT :"role" TO :"owner";
CREATE DATABASE :"db" OWNER :"owner" TEMPLATE tsolve_template;
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"db" TO :"role";
SQL
dc exec -T db pg_restore --exit-on-error --single-transaction --no-owner --no-acl --no-comments \
  -U "$owner" -d "$db" <"$files/$prod_db.dump"
[[ "$(sql -d "$db" -c 'SELECT tenant_id FROM tenant_identity')" == "$ws" ]] || exit 1
sql -d "$db" -1 -v role="$role" -v owner="$owner" -v email="$email" <<'SQL'
GRANT USAGE ON SCHEMA public TO :"role";
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO :"role";
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO :"role";
ALTER DEFAULT PRIVILEGES FOR ROLE :"owner" IN SCHEMA public
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO :"role";
ALTER DEFAULT PRIVILEGES FOR ROLE :"owner" IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO :"role";
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON tenant_identity FROM :"role";
UPDATE app_user SET status = 'DEACTIVATED', keycloak_sub = NULL;
WITH test_admin AS (
  INSERT INTO app_user (email, full_name, status, created_at)
  VALUES (:'email', 'Restore drill', 'ACTIVE', now()) RETURNING id
)
INSERT INTO user_role (user_id, role, assigned_at) SELECT id, 'ADMIN', now() FROM test_admin;
SQL
garage copy --immutable /in ":s3:$bucket/$ws/"
garage check --download /in ":s3:$bucket/$ws/"
```

**Edge 67.** PostgreSQL and Garage are read at different moments. A concurrent upload or deletion can
leave a missing or extra object. Check an attachment known to predate both reads. Record any discrepancy
and try another snapshot if necessary.

## 4. Publish only staging connection data and verify it

Use the staging backend's existing key. Build one suspended row with the staging Organization, domain
and test account. Leave Jira unlinked. No production row is ever inserted, even temporarily. A uniqueness
error rolls back both inserts. Do not update or delete a conflicting Workspace.

```bash
password_cli() {
  TSOLVE_DEMO_WORKSPACE_ID="$ws" DB_PASSWORD="$new_pw" STORED_DB_PASSWORD="${stored:-}" \
    dc exec -T -e TSOLVE_DEMO_WORKSPACE_ID -e DB_PASSWORD -e STORED_DB_PASSWORD backend \
    java -Xmx64m -cp /app/app.jar -Dloader.main=vn.tsolve.platform.registry.RegistryPasswordCli \
    org.springframework.boot.loader.launch.PropertiesLauncher "$@"
}
stored="$(password_cli)"
[[ $stored == v1:* ]] || exit 1
# As in registry-adopt-workspace.sh, exclude the guard installer that runs on every migration.
version="$(sql -d "$db" <<'SQL'
SELECT id FROM databasechangelog WHERE id <> '053-platform-tenant-guard-policies'
ORDER BY orderexecuted DESC, dateexecuted DESC LIMIT 1;
SQL
)"
admin="$(sql -d "$db" -v email="$email" <<'SQL'
SELECT id FROM app_user WHERE email = :'email';
SQL
)"
[[ -n $version && -n $admin ]] || exit 1
STORED_DB_PASSWORD="$stored" dc exec -T -e STORED_DB_PASSWORD db psql -X -1 -U postgres -d "$registry" \
  -v ON_ERROR_STOP=1 -v ws="$ws" -v site="$site" -v org="$org" -v domain="$domain" -v db="$db" \
  -v role="$role" -v version="$version" -v admin="$admin" -v email="$email" <<'SQL'
\getenv encrypted STORED_DB_PASSWORD
INSERT INTO tenant_workspace (workspace_id, site_name, company_name, status, db_name, db_user, db_password,
  schema_version, google_domain, keycloak_organization_id, first_admin_account_id)
VALUES (:'ws', :'site', :'site', 'SUSPENDED', :'db', :'role', :'encrypted', :'version', :'domain', :'org', :'admin');
INSERT INTO workspace_email (email, workspace_id) VALUES (:'email', :'ws');
SQL

# AC-014.5 / edge 66. Re-read the row and verify its password against the candidate checked in step 1.
actual="$(sql -d "$registry" <<'SQL'
SELECT db_name, db_user, db_password FROM tenant_workspace WHERE workspace_id = :'ws'::uuid;
SQL
)"
IFS='|' read -r got_db got_user stored <<<"$actual"
[[ $got_db == "$db" && $got_db != "$prod_db" && $got_user == "$role" && $got_user != "$prod_user" ]] || exit 1
[[ "$(password_cli verify)" == OK ]] || exit 1
unset new_pw stored actual
bash infra/ops/workspace.sh reactivate --site "$site"
```

Sign in at the new staging host with the test account. Open the ticket list, a known ticket and a known
attachment. Check that unrelated staging sites and Registry rows are unchanged. Record `echo "$SECONDS"`
and the result below. Suspend the drill site with `bash infra/ops/workspace.sh suspend --site "$site"`.
Revoke the temporary R2 token and remove the private download after checking its exact path. Arrange
cleanup of only the new drill resources: the web process has claimed every restored email for the drill Workspace, so
delete its `workspace_email` rows in the Registry before its `tenant_workspace` row. On failure keep the site inaccessible, record the failed step,
and investigate before retrying. Never run a blanket reset or restore over an existing database.

## Drill record

| Operator | Date | Snapshot | Staging site | Elapsed time | Browser and isolation checks |
| --- | --- | --- | --- | --- | --- |
| Hiếu | — | — | — | Not yet run | Pending |

## Full server loss in the original environment

Use a clean replacement server for **the same environment only**. Recover the server configuration,
credentials, original catalog key and other application keys from separate custody. Follow README sections
3–4 to initialize the database roles, empty databases, template and Garage. Leave application traffic,
backend, console, worker, Keycloak and timers off. This backup excludes Redis, whose content is sessions only: everyone signs in again.

Use the step 2 restic helper with an authorized token and restore the complete successful snapshot,
without the two include filters. Use the original env file and Compose helper for this server.

```bash
repo restore "$snap" --target /restore
for kind in REGISTRY JOBS; do
  name="$(setting "${kind}_DB_NAME")"
  user="$(setting "${kind}_DB_USER")"
  dc exec -T db pg_restore -U "$user" -d "$name" --exit-on-error --single-transaction \
    --no-owner --no-acl <"$dest/backup/$name.dump"
done

# Keycloak: into the empty database, before the Keycloak service starts for the first time. A started Keycloak has
# already imported the realm files, and the restore would stop on its tables.
name="$(setting KEYCLOAK_DB_NAME || echo keycloak)"
user="$(setting KEYCLOAK_DB_USER || echo keycloak)"
dc exec -T db pg_restore -U "$user" -d "$name" --exit-on-error --single-transaction \
  --no-owner --no-acl <"$dest/backup/$name.dump"
```

Read `workspace_id, db_name, db_user` from the recovered Registry. Recreate each missing runtime role
and database using those names, the original migration owner and template. PostgreSQL role passwords
are outside `pg_dump`. If unavailable, generate fresh ones, encrypt each with the original key and UUID
using `RegistryPasswordCli` in the backend image, and update only that UUID's `db_password` before startup.
Restore each database and matching UUID prefix with the grants and identity checks in step 3. Skip the
drill's account changes and staging inserts. Verify the complete inventory before starting the backend.
Review pending Jobs for duplicate deliveries, then start the worker and `console`, check sign-in and
attachments, and resume monitoring and backups.
