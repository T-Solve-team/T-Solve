#!/usr/bin/env bash
# Creates the demo Workspaces of demo-workspaces.json that do not exist yet (infra/README.md, "Demo Workspaces").
# Set TSOLVE_ENVIRONMENT=dev or staging in the stack's env file.
# Locally use TSOLVE_COMPOSE_FILE=docker-compose.yml and TSOLVE_ENV_FILE=.env.
set -euo pipefail

if (( $# > 1 )) || [[ $# == 1 && ${1-} != --reset ]]; then
    echo "Usage: run-seed.sh [--reset]" >&2
    exit 2
fi

root="$(cd "$(dirname "$0")/../.." && pwd)"
compose_file="${TSOLVE_COMPOSE_FILE:-$root/infra/compose.staging.yml}"
export TSOLVE_ENV_FILE="${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}"

if [[ ! -f "$TSOLVE_ENV_FILE" ]]; then
    echo "seed: no env file (set TSOLVE_ENV_FILE). Backend and worker unchanged." >&2
    exit 1
fi
# Read literal assignments only. Never execute the env file or strip embedded quotes.
setting() {
    local value
    value="$(sed -n "s/^$1=//p" "$TSOLVE_ENV_FILE")" || return 1
    value="${value%$'\r'}"
    case "$value" in
        \"*\"|\'*\') value="${value:1:-1}" ;;
    esac
    printf '%s' "$value"
}
environment="$(setting TSOLVE_ENVIRONMENT)"
if [[ ( "$environment" != dev && "$environment" != staging ) || ${TSOLVE_ENVIRONMENT-$environment} != "$environment" ]]; then
    echo "seed: set TSOLVE_ENVIRONMENT to dev or staging in the env file and remove conflicting overrides. Backend and worker unchanged." >&2
    exit 1
fi
if ! grep -Eq "^DB_MIGRATION_PASSWORD=[\"']?[^\"'[:space:]]" "$TSOLVE_ENV_FILE"; then
    echo "seed: DB_MIGRATION_PASSWORD is missing or empty. Backend and worker unchanged." >&2
    exit 1
fi

seed_file="$root/infra/seed/demo-workspaces.json"
if [[ ! -f "$seed_file" ]]; then
    echo "seed: missing demo-workspaces.json. Backend and worker unchanged." >&2
    exit 1
fi
if [[ -n "${MSYSTEM:-}" ]]; then
    # Git Bash must convert only the host path, leaving the container path intact.
    seed_file="$(cygpath -m "$seed_file")"
    export MSYS2_ARG_CONV_EXCL="TSOLVE_SEED_FILE=;$seed_file"
fi

dc() { docker compose -f "$compose_file" --env-file "$TSOLVE_ENV_FILE" "$@"; }
seed() {
    # Reuse the ops service's credentials and network without starting any dependencies.
    dc run --rm -T --no-deps \
        -e SPRING_PROFILES_ACTIVE=seed -e TSOLVE_ENVIRONMENT="$environment" -e TSOLVE_SEED_FILE=/app/demo-workspaces.json \
        -v "$seed_file:/app/demo-workspaces.json:ro" ops
}
if (( $# == 0 )); then
    seed
    exit
fi

step="settings"
state="unchanged"
# Do not relay Compose diagnostics, SQL errors, object keys or raw application logs.
exec 3>&2 2>/dev/null
trap 'if (( $? != 0 )); then echo "seed reset failed at $step. Backend and worker: $state." >&3; fi' EXIT

require() {
    local key="$1" value
    step="checking $key"
    value="$(setting "$key")"
    [[ $value =~ [^[:space:]] && $value != *$'\n'* && ${!key-$value} == "$value" ]]
    printf -v "$key" '%s' "$value"
}
for key in DB_MIGRATION_USER DB_MIGRATION_PASSWORD DB_NAME KEYCLOAK_DB_NAME \
    REGISTRY_DB_NAME REGISTRY_DB_USER REGISTRY_DB_PASSWORD CATALOG_SECRET_KEY \
    JOBS_DB_NAME JOBS_DB_USER JOBS_DB_PASSWORD TENANT_DB_NAME_PREFIX \
    FILE_STORAGE_BUCKET FILE_STORAGE_ACCESS_KEY FILE_STORAGE_SECRET_KEY; do
    require "$key"
done
if [[ $environment == staging ]]; then
    require REGISTRY_DB_URL
    require JOBS_DB_URL
    step="checking staging database URLs"
    [[ $REGISTRY_DB_URL == "jdbc:postgresql://db:5432/$REGISTRY_DB_NAME" &&
       $JOBS_DB_URL == "jdbc:postgresql://db:5432/$JOBS_DB_NAME" ]]
fi
step="checking database identifiers"
for db in "$REGISTRY_DB_NAME" "$JOBS_DB_NAME" "$KEYCLOAK_DB_NAME" "$DB_NAME" "$TENANT_DB_NAME_PREFIX"; do
    [[ $db =~ ^[a-zA-Z0-9_]{1,63}$ ]]
done
[[ $REGISTRY_DB_NAME != postgres && $REGISTRY_DB_NAME != "$JOBS_DB_NAME" &&
   $REGISTRY_DB_NAME != "$KEYCLOAK_DB_NAME" && $REGISTRY_DB_NAME != "$DB_NAME" ]]
step="checking Garage settings"
[[ $FILE_STORAGE_BUCKET =~ ^[A-Za-z0-9._-]+$ &&
   $FILE_STORAGE_ACCESS_KEY =~ ^[A-Za-z0-9._-]+$ && $FILE_STORAGE_SECRET_KEY =~ ^[A-Za-z0-9._-]+$ ]]

# Inside the stack's network: the staging Garage has no port on the host.
storage() {
    AWS_ACCESS_KEY_ID="$FILE_STORAGE_ACCESS_KEY" AWS_SECRET_ACCESS_KEY="$FILE_STORAGE_SECRET_KEY" \
        docker run --rm --network "$network" -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY \
        rclone/rclone:v1.70.3 "$1" --s3-provider Other --s3-env-auth --s3-region garage \
        --s3-endpoint http://garage:3900 ":s3:$FILE_STORAGE_BUCKET" >/dev/null
}
sql() { dc exec -T db psql -X -w -Atq -v ON_ERROR_STOP=1 -U postgres -d "$1" -c "$2"; }

step="checking Docker Compose"
services="$(dc --profile ops config --services)"
grep -qx db <<<"$services"
grep -qx ops <<<"$services"
managed=false
if grep -qx backend <<<"$services" && grep -qx worker <<<"$services"; then
    managed=true
else
    # Local Compose has neither service. Never try to kill host processes.
    [[ $environment == dev && $services != *backend* && $services != *worker* ]]
fi
step="checking bucket access"
garage="$(dc ps -q garage)"
[[ -n $garage ]]
network="$(docker inspect -f '{{range $name, $_ := .NetworkSettings.Networks}}{{$name}}{{end}}' "$garage")"
[[ -n $network ]]
storage lsd
step="checking db service and database names"
actual="$(dc exec -T db printenv REGISTRY_DB_NAME JOBS_DB_NAME KEYCLOAK_DB_NAME DB_NAME)"
[[ $actual == "$(printf '%s\n' "$REGISTRY_DB_NAME" "$JOBS_DB_NAME" "$KEYCLOAK_DB_NAME" "$DB_NAME")" ]]
ready="$(sql "$REGISTRY_DB_NAME" 'SELECT "db_name" FROM "tenant_workspace", "workspace_email",
    "workspace_signup", "signup_email_code" LIMIT 0; SELECT 1')"
[[ $ready == 1 ]]

if $managed; then
    step="stopping backend and worker"
    state="stop incomplete, check compose ps"
    dc stop backend worker >/dev/null
    state="stopped"
else
    step="checking for local backend or worker connections"
    active="$(sql postgres "SELECT count(*) FROM \"pg_stat_activity\" WHERE \"datname\" IN ('$REGISTRY_DB_NAME','$JOBS_DB_NAME')")"
    [[ $active == 0 ]]
    state="host processes unmanaged, keep stopped"
fi

step="reading Workspace databases"
# A malformed value (including embedded newlines) must never turn into separate names in Bash.
names="$(sql "$REGISTRY_DB_NAME" "SELECT CASE WHEN \"db_name\" ~ '^[A-Za-z0-9_]{1,63}$'
    THEN \"db_name\" ELSE '!' END FROM \"tenant_workspace\" ORDER BY \"db_name\"")"
databases=()
if [[ -n $names ]]; then
    mapfile -t databases <<<"$names"
fi
step="validating all Workspace database names"
for db in "${databases[@]}"; do
    case "$db" in
        postgres|template0|template1|tsolve_template|"$DB_NAME"|"$REGISTRY_DB_NAME"|"$JOBS_DB_NAME"|"$KEYCLOAK_DB_NAME")
            exit 1 ;;
    esac
    # TenantDatabaseProvisioner appends the Workspace UUID without hyphens.
    [[ $db == "$TENANT_DB_NAME_PREFIX"* && ${db#"$TENANT_DB_NAME_PREFIX"} =~ ^[0-9a-f]{32}$ && ${#db} -le 63 ]]
done
# Keep the Registry as the retry list until every database and role has gone.
for db in "${databases[@]}"; do
    step="dropping Workspace database"
    sql postgres "DROP DATABASE IF EXISTS \"$db\" WITH (FORCE)" >/dev/null
    step="dropping Workspace role"
    sql postgres "DROP ROLE IF EXISTS \"$db\"" >/dev/null
done
step="emptying Registry"
# C004 forbids truncating operator_audit_entry. Preserve the audit and Liquibase metadata.
sql "$REGISTRY_DB_NAME" 'TRUNCATE "workspace_email", "tenant_workspace", "workspace_signup",
    "signup_email_code"' >/dev/null
step="emptying bucket"
storage delete

# Backend startup runs Registry Liquibase. Locally the seed profile does this itself.
if $managed; then
    step="starting backend and applying Registry changelog"
    state="backend start incomplete, worker stopped"
    dc up -d --no-deps --wait backend >/dev/null
    step="starting worker"
    state="backend running, worker start incomplete"
    dc up -d --no-deps --wait worker >/dev/null
    state="running"
fi
step="seeding demo Workspaces"
seed | awk 'match($0, /Workspace [a-z0-9-]+ (created|already exists, skipped|failed in contributor [A-Za-z0-9_$]+\.)$/) {
    print substr($0, RSTART)
}'
echo "Seed reset complete. Backend and worker: $state."
