#!/usr/bin/env bash
# KAN-271. Default is daemon-free. --stack destroys the local dev Workspaces and bucket.
set -euo pipefail
cd "$(dirname "$0")/../.."
script=infra/seed/run-seed.sh
fail() { echo "FAIL $1" >&2; exit 1; }

if [[ $# == 1 && $1 == --stack ]]; then
    export TSOLVE_COMPOSE_FILE=docker-compose.yml TSOLVE_ENV_FILE=.env TSOLVE_ENVIRONMENT=dev
    [[ $(grep '^TSOLVE_ENVIRONMENT=' .env | tr -d '\r') == TSOLVE_ENVIRONMENT=dev ]] || fail 'local dev .env required'
    db() { docker compose -f docker-compose.yml exec -T db psql -X -Atq -U postgres -v ON_ERROR_STOP=1 -d "$1" -c "$2"; }
    registry="$(docker compose -f docker-compose.yml exec -T db printenv REGISTRY_DB_NAME)"
    old="$(db "$registry" 'SELECT "db_name" FROM "tenant_workspace"')"
    [[ -n $old ]] || fail 'seed once before the walkthrough'
    # Use a marker in every old prefix so the bucket check cannot pass vacuously.
    pick() { sed -n "s/^$1=//p" .env | tail -1 | tr -d '\r'; }
    unset AWS_PROFILE AWS_SESSION_TOKEN
    export AWS_DEFAULT_REGION=garage AWS_REGION=garage AWS_PAGER=""
    AWS_ACCESS_KEY_ID="$(pick FILE_STORAGE_ACCESS_KEY)"
    AWS_SECRET_ACCESS_KEY="$(pick FILE_STORAGE_SECRET_KEY)"
    export AWS_ACCESS_KEY_ID AWS_SECRET_ACCESS_KEY
    endpoint="$(pick FILE_STORAGE_ENDPOINT)"
    bucket="$(pick FILE_STORAGE_BUCKET)"
    [[ -n $AWS_ACCESS_KEY_ID && -n $AWS_SECRET_ACCESS_KEY && $bucket =~ ^[A-Za-z0-9._-]+$ ]] || fail 'Garage settings'
    [[ $endpoint == http://localhost:3900 || $endpoint == http://127.0.0.1:3900 ]] || fail 'local Garage required'
    ids="$(db "$registry" 'SELECT "workspace_id" FROM "tenant_workspace"')"
    while read -r id; do
        echo marker | aws s3 cp - "s3://$bucket/$id/reset-check" --endpoint-url "$endpoint" >/dev/null 2>&1
    done <<<"$ids"
    output="$(bash "$script" --reset)" || fail 'AC-012.8 reset'
    [[ $output == *'bluefin-demo created'* && $output == *'northwind-demo created'* && $output != *skipped* ]] ||
        fail 'AC-012.5 skipped Workspace'
    [[ $(db "$registry" 'SELECT "site_name" FROM "tenant_workspace" ORDER BY 1') == $'bluefin-demo\nnorthwind-demo' ]] ||
        fail 'AC-012.8 fresh demo Workspaces'
    databases="$(db postgres 'SELECT "datname" FROM "pg_database"')"
    if grep -Fx -f <(echo "$old") <<<"$databases"; then fail 'AC-012.8 old database'; fi
    while read -r id; do
        count="$(aws s3api list-objects-v2 --bucket "$bucket" --prefix "$id/" --endpoint-url "$endpoint" \
            --query 'length(Contents || `[]`)' --output text 2>/dev/null)"
        [[ $count == 0 ]] || fail 'AC-012.8 old prefix'
    done <<<"$ids"
    echo 'ok AC-012.5 AC-012.8 local walkthrough'
    exit
fi
(( $# == 0 )) || fail 'usage: seed-reset.test.sh [--stack]'

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export TSOLVE_ENV_FILE="$work/test.env" TSOLVE_COMPOSE_FILE=infra/compose.staging.yml
export calls="$work/calls" secret="private-$RANDOM" PATH="$work:$PATH"
unset TSOLVE_ENVIRONMENT TENANT_DB_NAME_PREFIX REGISTRY_DB_NAME JOBS_DB_NAME KEYCLOAK_DB_NAME DB_NAME \
    REGISTRY_DB_URL JOBS_DB_URL FILE_STORAGE_BUCKET FILE_STORAGE_ENDPOINT FILE_STORAGE_ACCESS_KEY FILE_STORAGE_SECRET_KEY \
    DB_MIGRATION_USER DB_MIGRATION_PASSWORD CATALOG_SECRET_KEY REGISTRY_DB_USER REGISTRY_DB_PASSWORD \
    JOBS_DB_USER JOBS_DB_PASSWORD fail_rm fail_db active local_stack containers
cat >"$work/docker" <<'STUB'
#!/usr/bin/env bash
echo "docker $*" >>"$calls"
echo "$secret user@example.test" >&2
case "$*" in
    *'config --services'*) printf 'db\nops\nbackend\nworker\n'; if [[ -z $local_stack ]]; then echo console; fi ;;
    *'ps -q --status running '*) if [[ -n $containers ]]; then echo app-id; fi ;;
    *'printenv REGISTRY_DB_NAME'*) printf 'registry\njobs\nkeycloak\napp\n' ;;
    *'SELECT 1'*) [[ -z $fail_db ]] || exit 1; echo 1 ;;
    *pg_stat_activity*) echo "$active" ;;
    *'FROM "tenant_workspace"'*) printf '%s\n' "$names" ;;
    *'ps -q garage'*) echo garage-id ;;
    'inspect '*garage-id) echo stack_net ;;
    'run --rm --network stack_net '*rclone/rclone:1.70.3\ *) # the exact image: there is no v1.70.3 on Docker Hub (BUG-592)
        [[ $AWS_ACCESS_KEY_ID == "$secret-id" && $AWS_SECRET_ACCESS_KEY == "$secret-key" ]] || exit 9
        if [[ "$*" == *' delete '* && -n $fail_rm ]]; then exit 1; fi ;;
    *'run --rm'*) echo "$secret user@example.test"; echo 'Workspace bluefin-demo created' ;;
esac
STUB
chmod +x "$work/docker"
[[ $(command -v docker) == "$work/docker" ]] || fail 'stub missing'

fixture() {
    cat >"$TSOLVE_ENV_FILE" <<EOF
TSOLVE_ENVIRONMENT=$1
DB_MIGRATION_USER=owner
DB_MIGRATION_PASSWORD=$secret
DB_NAME=app
KEYCLOAK_DB_NAME=keycloak
JOBS_DB_NAME=jobs
JOBS_DB_URL=jdbc:postgresql://db:5432/jobs
JOBS_DB_USER=jobs
JOBS_DB_PASSWORD=$secret
REGISTRY_DB_NAME=registry
REGISTRY_DB_URL=jdbc:postgresql://db:5432/registry
REGISTRY_DB_USER=registry
REGISTRY_DB_PASSWORD=$secret
CATALOG_SECRET_KEY=$secret
TENANT_DB_NAME_PREFIX=tsolve_staging_ws_
FILE_STORAGE_ENDPOINT=http://garage:3900
FILE_STORAGE_BUCKET=demo
FILE_STORAGE_ACCESS_KEY=$secret-id
FILE_STORAGE_SECRET_KEY=$secret-key
EOF
}
run() {
    : >"$calls"
    rc=0
    out="$(bash "$script" --reset 2>&1 </dev/null)" || rc=$?
    log="$(cat "$calls")"
    [[ $out$log != *"$secret"* && $out$log != *@* ]] || fail 'AC-012.8 secret in output or argv'
}
for mode in production prod DEV '' 'd"ev'; do
    fixture "$mode"
    if [[ -z $mode ]]; then sed -i '1d' "$TSOLVE_ENV_FILE"; fi
    run
    [[ $rc != 0 && -z $log && $out == *TSOLVE_ENVIRONMENT* ]] || fail "AC-012.9 refused $mode"
done
echo 'ok AC-012.9 invalid environments never call tools'
fixture staging
TSOLVE_ENVIRONMENT=production run
[[ $rc != 0 && -z $log ]] || fail 'AC-012.9 conflicting shell environment'
sed -i '/^FILE_STORAGE_SECRET_KEY=/d' "$TSOLVE_ENV_FILE"
run
[[ $rc != 0 && -z $log ]] || fail 'AC-012.8 missing credential'
fixture staging
fail_db=1 run
[[ $rc != 0 && $log != *'stop backend'* && $log != *DROP* && $out == *unchanged* ]] ||
    fail 'AC-012.8 unavailable database'
one=tsolve_staging_ws_11111111111111111111111111111111
two=tsolve_staging_ws_22222222222222222222222222222222
for bad in tsolve_local_ws_11111111111111111111111111111111 registry jobs postgres keycloak "$one;"; do
    export names="$one"$'\n'"$bad"
    run
    [[ $rc != 0 && $log == *'ORDER BY "db_name"'* && $log != *DROP* && $log != *TRUNCATE* && $log != *' delete '* &&
        $out == *stopped* ]] || fail 'AC-012.8 validate all names before dropping any'
done
echo 'ok AC-012.8 foreign, protected and malformed database names'
export names="$one"$'\n'"$two" fail_rm=1
run
[[ $rc != 0 && $out == *bucket* && $out == *stopped* && $log != *SPRING_PROFILES_ACTIVE=seed* ]] || fail 'AC-012.8 bucket failure'
unset fail_rm
names=''
run
[[ $rc == 0 && $log != *DROP* && $log == *' delete '* ]] || fail 'AC-012.8 retry with empty Registry'
names="$one"$'\n'"$two"
run
[[ $rc == 0 ]] || fail "AC-012.8 reset failed $out"
[[ $log != *operator_audit_entry* && $log != *jobrunr* && $log != *email_outbox* ]] || fail 'AC-012.8 audit and Jobs'
for step in 'SELECT 1' 'stop backend worker console' 'FROM "tenant_workspace"' \
    "DROP DATABASE IF EXISTS \"$one\" WITH (FORCE)" "DROP ROLE IF EXISTS \"$one\"" \
    "DROP DATABASE IF EXISTS \"$two\" WITH (FORCE)" "DROP ROLE IF EXISTS \"$two\"" \
    'TRUNCATE' ' delete ' '--wait backend' '--wait worker' '--wait console' 'run --rm' 'SPRING_PROFILES_ACTIVE=seed'; do
    [[ $log == *"$step"* ]] || fail "AC-012.8 missing or out of order $step"
    log="${log#*"$step"}"
done
grep -Eq ' delete .*--s3-endpoint http://garage:3900 :s3:demo$' "$calls" ||
    fail 'AC-012.8 bucket arguments'
grep -q ' rclone/rclone:1\.70\.3 ' "$calls" || fail 'BUG-592 the rclone image tag must exist'
echo 'ok AC-012.8 reset order, retry and no secrets'
# The stub has no foreign keys: PostgreSQL refuses to truncate workspace_signup without the tables that reference it.
for table in provisioning_attempt provisioning_attempt_step; do
    grep -A2 'TRUNCATE "' "$calls" | grep -q "\"$table\"" || fail "BUG-834 reset must truncate $table"
    grep -B2 'LIMIT 0' "$calls" | grep -q "\"$table\"" || fail "BUG-834 readiness check must read $table"
done
echo 'ok BUG-834 the reset empties the provisioning attempts'

fixture dev
sed -i 's/tsolve_staging_ws_/tsolve_local_ws_/' "$TSOLVE_ENV_FILE"
names="${one/staging/local}"
export local_stack=1 active=1
run
[[ $rc != 0 && $log != *DROP* ]] || fail 'AC-012.8 active host process'
active=0
run
[[ $rc == 0 && $log == *DROP* && $log == *'run --rm'* && $log != *' stop '* && $log != *' up '* ]] ||
    fail 'AC-012.8 local host services'
export containers=1
run
[[ $rc == 0 && $log == *' stop backend worker'*DROP*'--wait backend'*'--wait worker'* && $log != *console* ]] ||
    fail 'AC-012.8 local containers'
active=1
run
[[ $rc != 0 && $log != *DROP* ]] || fail 'AC-012.8 host process beside the local containers'
echo 'ok AC-012.8 local Compose with the apps on the host or in containers'
