#!/usr/bin/env bash
# KAN-249 Task 1: PostgreSQL data plane, db-init and compose security checks (PR 1, T5..T11), Redis and Garage (PR 2,
# T13..T24). T1..T4 and T12 live in backend/src/test/java/vn/tsolve/platform/DataPlaneRolesIT.java.
#
# All checks, by hand (Git Bash on Windows or Linux; Docker, Compose >= 2.24, node and openssl):
#   MSYS_NO_PATHCONV=1 bash infra/tests/data-plane.test.sh
# Only the file and `docker compose config` checks (CI job `infra`; starts nothing, needs no .env):
#   bash infra/tests/data-plane.test.sh --static
# The runtime checks start only throwaway containers, volumes and networks (kan249dp*-<suffix>, dataplane-*).
set -u -o pipefail
export MSYS_NO_PATHCONV=1

MODE=full
case "${1:-}" in
  "") ;;
  --static) MODE=static ;;
  *)
    echo "usage: data-plane.test.sh [--static]"
    exit 2
    ;;
esac

# A value exported in the shell would win over the test env files in `docker compose`.
for v in $(compgen -e | grep -E '^(GARAGE_|FILE_STORAGE_|REDIS_|COMPOSE_)'); do unset "$v"; done

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
INFRA="$(cd "$HERE/.." && pwd)"
ROOT="$(cd "$INFRA/.." && pwd)"

SCRIPT="$INFRA/postgres/init/10-tsolve-dbs.sh"
BEFORE_SCRIPT="$HERE/fixtures/10-tsolve-dbs.before-KAN-249.sh"
LOCAL_COMPOSE="$ROOT/docker-compose.yml"
HOST_DEV_COMPOSE="$ROOT/compose.host-dev.yml"
STAGING_COMPOSE="$INFRA/compose.staging.yml"
LOCAL_ENV_EXAMPLE="$ROOT/.env.example"
STAGING_ENV_EXAMPLE="$INFRA/staging.env.example"
IMAGE="pgvector/pgvector:pg16"

SUFFIX="$$-$RANDOM"
NET="dataplane-net-$SUFFIX"
BARE="dataplane-bare-$SUFFIX"
V1="dataplane-v1-$SUFFIX"
V2="dataplane-v2-$SUFFIX"
WORK="$(mktemp -d)"

SUPER_PW="su-$RANDOM-$RANDOM-$RANDOM"
OWNER_PW="own-$RANDOM-$RANDOM-$RANDOM"
APP_PW="app-$RANDOM-$RANDOM-$RANDOM"
KC_PW="kc-$RANDOM-$RANDOM-$RANDOM"
JOBS_PW="jobs-$RANDOM-$RANDOM-$RANDOM"
REG_PW="reg-$RANDOM-$RANDOM-$RANDOM"

OWNER_PW2="own2-$RANDOM-$RANDOM-$RANDOM"
APP_PW2="app2-$RANDOM-$RANDOM-$RANDOM"
KC_PW2="kc2-$RANDOM-$RANDOM-$RANDOM"
JOBS_PW2="jobs2-$RANDOM-$RANDOM-$RANDOM"
REG_PW2="reg2-$RANDOM-$RANDOM-$RANDOM"

OWNER_USER="tsolve_owner"
APP_DB="tsolve_t"
APP_USER="tsolve_t_app"
KC_DB="keycloak"
KC_USER="keycloak"
JOBS_DB="tsolve_t_jobs"
JOBS_USER="tsolve_t_jobs"
REG_DB="tsolve_t_registry"
REG_USER="tsolve_t_registry"

GARAGE_TOML="$INFRA/garage/garage.toml"
GARAGE_BEFORE_TOML="$HERE/fixtures/garage.staging-before.toml"
ISOLATE="$HERE/fixtures/data-plane.isolate.yml"
DEPLOY="$INFRA/scripts/deploy.sh"
GARAGE_IMAGE="dxflrs/garage:v2.5.0"
CURL_IMAGE="curlimages/curl:8.11.1"

REDIS_PW="redis-$(openssl rand -hex 16)"
RPC_SECRET="$(openssl rand -hex 32)"
ADMIN_TOKEN="adm-$(openssl rand -hex 24)"
WRONG_ADMIN_TOKEN="wrongadm-$(openssl rand -hex 24)"
METRICS_TOKEN="met-$(openssl rand -hex 24)"
S3_ACCESS="GK$(openssl rand -hex 12)"
S3_SECRET="$(openssl rand -hex 32)"
S3_WRONG_SECRET="$(openssl rand -hex 32)"
FIXTURE_RPC_SECRET="$(sed -n 's/^rpc_secret = "\(.*\)"$/\1/p' "$GARAGE_BEFORE_TOML")"
HAND_SECRET=""
BUCKET="dp-files-$RANDOM"
OTHER_BUCKET="dp-other-$RANDOM"

DP="kan249dp-$SUFFIX"   # throwaway project of the local file, and prefix of the old-store volumes
DPS="kan249dps-$SUFFIX" # throwaway project of the staging file (the switch rehearsal, T23)
OLD_G="$DP-old-garage"
OLD_NET="$DP-old-net"
OLD_META="$DP-oldmeta"
OLD_DATA="$DP-olddata"
GNET="" # Docker network of the Garage under test

ALL_OUTPUTS=""
FAILURES=0
pass() { echo "ok   $1"; }
bad() {
  echo "FAIL $1"
  FAILURES=$((FAILURES + 1))
}
note() { printf '       %s\n' "$@"; }
report() { if [[ "$1" -eq 1 ]]; then pass "$2"; else bad "$2"; fi; }
winpath() { cygpath -m "$1" 2>/dev/null || echo "$1"; }

# Removes only what a throwaway project made, found by its Compose label; never `down -v` (a volume with a fixed name
# in a compose file would be somebody's data).
cleanup_project() {
  local ids
  ids="$(docker ps -aq --filter "label=com.docker.compose.project=$1" 2>/dev/null)"
  [[ -n "$ids" ]] && docker rm -f -v $ids >/dev/null 2>&1
  ids="$(docker volume ls -q --filter "label=com.docker.compose.project=$1" 2>/dev/null)"
  [[ -n "$ids" ]] && docker volume rm $ids >/dev/null 2>&1
  ids="$(docker network ls -q --filter "label=com.docker.compose.project=$1" 2>/dev/null)"
  [[ -n "$ids" ]] && docker network rm $ids >/dev/null 2>&1
}

cleanup() {
  if [[ "$MODE" == "full" ]]; then
    cleanup_project "$DP"
    cleanup_project "$DPS"
    docker rm -f -v "$BARE" "$V1" "$V2" "$OLD_G" >/dev/null 2>&1
    docker volume rm "$OLD_META" "$OLD_DATA" >/dev/null 2>&1
    docker network rm "$NET" "$OLD_NET" >/dev/null 2>&1
  fi
  rm -rf "$WORK"
}
trap cleanup EXIT

LC="$(winpath "$LOCAL_COMPOSE")"
HC="$(winpath "$HOST_DEV_COMPOSE")"
SC="$(winpath "$STAGING_COMPOSE")"
ISO="$(winpath "$ISOLATE")"
LENV="$(winpath "$WORK")/local.env"
SENV="$(winpath "$WORK")/staging.env"

# ---- helpers ---------------------------------------------------------------------------------------------------------
sql() { docker exec "$1" psql -U postgres -d "$2" -v ON_ERROR_STOP=1 -Atq -c "$3" 2>&1; }

wait_ready() {
  local ctr="$1" i
  for i in $(seq 1 400); do
    if docker exec "$ctr" pg_isready -h 127.0.0.1 -U postgres >/dev/null 2>&1; then
      return 0
    fi
  done
  return 1
}

psql_as() {
  local host="$1" user="$2" pw="$3" db="$4" stmt="$5"
  docker run --rm --network "$NET" -e PGPASSWORD="$pw" "$IMAGE" \
    psql -h "$host" -U "$user" -d "$db" -Atq -v ON_ERROR_STOP=1 -c "$stmt" 2>&1
}

no_password_in() {
  local out="$1" pw
  for pw in "$SUPER_PW" "$OWNER_PW" "$APP_PW" "$KC_PW" "$JOBS_PW" "$REG_PW" \
    "$OWNER_PW2" "$APP_PW2" "$KC_PW2" "$JOBS_PW2" "$REG_PW2" \
    "$REDIS_PW" "$RPC_SECRET" "$ADMIN_TOKEN" "$WRONG_ADMIN_TOKEN" "$METRICS_TOKEN" "$S3_SECRET" "$S3_WRONG_SECRET" \
    "$FIXTURE_RPC_SECRET" "$HAND_SECRET"; do
    [[ -n "$pw" ]] || continue
    if grep -qF -- "$pw" <<<"$out"; then return 1; fi
  done
  return 0
}

run_db_init() {
  # Usage: run_db_init <host> [extra docker -e flags...]
  local host="$1"
  shift
  docker run --rm --network "$NET" -i \
    -e PGHOST="$host" \
    -e PGUSER=postgres \
    -e PGPASSWORD="$SUPER_PW" \
    -e DB_MIGRATION_USER="$OWNER_USER" \
    -e DB_MIGRATION_PASSWORD="$OWNER_PW" \
    -e DB_NAME="$APP_DB" \
    -e DB_USER="$APP_USER" \
    -e DB_PASSWORD="$APP_PW" \
    -e KEYCLOAK_DB_NAME="$KC_DB" \
    -e KEYCLOAK_DB_USER="$KC_USER" \
    -e KEYCLOAK_DB_PASSWORD="$KC_PW" \
    -e JOBS_DB_NAME="$JOBS_DB" \
    -e JOBS_DB_USER="$JOBS_USER" \
    -e JOBS_DB_PASSWORD="$JOBS_PW" \
    -e REGISTRY_DB_NAME="$REG_DB" \
    -e REGISTRY_DB_USER="$REG_USER" \
    -e REGISTRY_DB_PASSWORD="$REG_PW" \
    "$@" \
    "$IMAGE" sh -s <"$SCRIPT" 2>&1
}

snap_all() {
  local ctr="$1"
  sql "$ctr" postgres "select oid, datname, pg_get_userbyid(datdba), encoding, datcollate, datctype, datistemplate, coalesce(datacl::text,'-') from pg_database order by datname"
  sql "$ctr" postgres "select oid, rolname, rolsuper, rolcreaterole, rolcreatedb, rolcanlogin, rolreplication, rolbypassrls, coalesce(rolpassword,'-') from pg_authid order by rolname"
}

norm_state() {
  local ctr="$1" d
  echo "-- roles --"
  sql "$ctr" postgres "select r.rolname, r.rolsuper, r.rolinherit, r.rolcreaterole, r.rolcreatedb, r.rolcanlogin, r.rolreplication, r.rolbypassrls, coalesce((select string_agg(g.rolname, ',' order by g.rolname) from pg_auth_members m join pg_roles g on g.oid=m.roleid where m.member=r.oid),'-') from pg_roles r where r.rolname not like 'pg_%' order by r.rolname"
  echo "-- databases --"
  sql "$ctr" postgres "select datname, pg_get_userbyid(datdba), encoding, datcollate, datctype, datistemplate, coalesce(datacl::text,'-') from pg_database order by datname"
  for d in "$APP_DB" "$KC_DB" "$JOBS_DB" "$REG_DB" tsolve_template; do
    echo "-- ext:$d --"
    sql "$ctr" "$d" "select extname from pg_extension order by extname"
  done
}

service_block() {
  local svc="$1" yaml="$2"
  awk -v s="  $svc:" '
    $0 == s { f=1; next }
    f && /^  [a-zA-Z0-9_-]+:/ { f=0 }
    f && /^[^ ]/ { f=0 }
    f { print }
  ' <<<"$yaml"
}

top_block() {
  awk -v s="$1:" '
    $0 == s { f=1; next }
    f && /^[^ ]/ { f=0 }
    f { print }
  ' <<<"$2"
}

# `docker compose config` volume mounts of a service block, one "type|source|target|read_only" per line.
mounts_of() {
  awk '
    function emit() { if (n) print t "|" s "|" g "|" r; n=0 }
    function val(line) { sub(/^[ -]*[a-z_]+: */, "", line); return line }
    /^    volumes:/ { p=1; next }
    p && /^    [^ -]/ { emit(); p=0 }
    p && /^      - / { emit(); n=1; t=""; s=""; g=""; r="false" }
    p && /^(      - |        )type:/ { t=val($0) }
    p && /^        source:/ { s=val($0) }
    p && /^        target:/ { g=val($0) }
    p && /^        read_only:/ { r=val($0) }
    END { emit() }
  ' <<<"$1" | tr '\\' '/' | tr -d '"\r'
}

# Published ports of a service block, one "host_ip:published:target" per line.
ports_of() {
  awk '
    function emit() { if (n) print h ":" pu ":" t; n=0 }
    /^    ports:/ { p=1; next }
    p && /^    [^ -]/ { emit(); p=0 }
    p && /^      - / { emit(); n=1; h=""; pu=""; t="" }
    p && /host_ip:/ { h=$NF }
    p && /published:/ { pu=$NF }
    p && /target:/ { t=$NF }
    END { emit() }
  ' <<<"$1" | tr -d '"\r'
}

# The Compose name of the volume that a mount source refers to, in a `config` output.
volume_name() { service_block "$2" "$(top_block volumes "$1")" | awk '/^    name:/ { print $2 }'; }

dcc() {
  local envf="$1"
  shift
  TSOLVE_ENV_FILE="$envf" docker compose --env-file "$envf" "$@"
}

dcc_t() {
  local secs="$1" envf="$2"
  shift 2
  TSOLVE_ENV_FILE="$envf" timeout "$secs" docker compose --env-file "$envf" "$@"
}

# Usage: env_with <in> <out> NAME=VALUE... (replaces or adds the names)
env_with() {
  local in="$1" out="$2" kv re=""
  shift 2
  for kv in "$@"; do re+="${re:+|}${kv%%=*}"; done
  grep -vE "^($re)=" "$in" >"$out"
  printf '%s\n' "$@" >>"$out"
}

write_env_files() {
  cat >"$WORK/local.env" <<EOF
TSOLVE_LOGIN_ORIGIN=http://localhost:8180
POSTGRES_PASSWORD=$SUPER_PW
DB_MIGRATION_USER=$OWNER_USER
DB_MIGRATION_PASSWORD=$OWNER_PW
DB_NAME=$APP_DB
DB_USER=$APP_USER
DB_PASSWORD=$APP_PW
KEYCLOAK_DB_PASSWORD=$KC_PW
KEYCLOAK_ADMIN_PASSWORD=kcadm
KEYCLOAK_WEB_CLIENT_SECRET=kcweb
KEYCLOAK_CONSOLE_CLIENT_SECRET=kccon
KEYCLOAK_ADMIN_CLIENT_SECRET=kcadmc
GRAFANA_OIDC_CLIENT_SECRET=kcgraf
JOBS_DB_NAME=$JOBS_DB
JOBS_DB_USER=$JOBS_USER
JOBS_DB_PASSWORD=$JOBS_PW
REGISTRY_DB_NAME=$REG_DB
REGISTRY_DB_USER=$REG_USER
REGISTRY_DB_PASSWORD=$REG_PW
REGISTRY_DB_URL=jdbc:postgresql://db:5432/$REG_DB
CATALOG_SECRET_KEY=test-catalog-key
REDIS_PASSWORD=$REDIS_PW
GOOGLE_CLIENT_ID=g
GOOGLE_CLIENT_SECRET=g
OLLAMA_CHAT_MODEL=m
$(garage_env)
EOF
  cat >"$WORK/staging.env" <<EOF
TSOLVE_DOMAIN=example.test
TSOLVE_SITE_HOSTS=demo.example.test
CLOUDFLARE_API_TOKEN=dummy-token-for-tests-0123456789abcdefghij
TSOLVE_DEMO_SLUG=demo
TSOLVE_DEMO_GOOGLE_DOMAIN=example.test
TSOLVE_DEMO_ORG_ID=00000000-0000-0000-0000-000000000001
POSTGRES_PASSWORD=$SUPER_PW
DB_MIGRATION_USER=$OWNER_USER
DB_MIGRATION_PASSWORD=$OWNER_PW
DB_NAME=$APP_DB
DB_USER=$APP_USER
DB_PASSWORD=$APP_PW
KEYCLOAK_DB_PASSWORD=$KC_PW
KEYCLOAK_WEB_CLIENT_SECRET=kcweb
KEYCLOAK_CONSOLE_CLIENT_SECRET=kccon
KEYCLOAK_ADMIN_CLIENT_SECRET=kcadmc
GRAFANA_OIDC_CLIENT_SECRET=kcgraf
JOBS_DB_NAME=$JOBS_DB
JOBS_DB_USER=$JOBS_USER
JOBS_DB_PASSWORD=$JOBS_PW
REGISTRY_DB_NAME=$REG_DB
REGISTRY_DB_USER=$REG_USER
REGISTRY_DB_PASSWORD=$REG_PW
REGISTRY_DB_URL=jdbc:postgresql://db:5432/$REG_DB
CATALOG_SECRET_KEY=test-catalog-key
REDIS_PASSWORD=$REDIS_PW
GOOGLE_CLIENT_ID=g
GOOGLE_CLIENT_SECRET=g
OLLAMA_CHAT_MODEL=m
$(garage_env)
EOF
}

garage_env() {
  cat <<EOF
GARAGE_RPC_SECRET=$RPC_SECRET
GARAGE_ADMIN_TOKEN=$ADMIN_TOKEN
GARAGE_METRICS_TOKEN=$METRICS_TOKEN
GARAGE_CAPACITY=2G
FILE_STORAGE_ENDPOINT=http://garage:3900
FILE_STORAGE_ACCESS_KEY=$S3_ACCESS
FILE_STORAGE_SECRET_KEY=$S3_SECRET
FILE_STORAGE_BUCKET=$BUCKET
FILE_STORAGE_PUBLIC_URL_PATTERN=http://{site}.localhost
EOF
}

# ---- T7, T10, T11: compose & env checks (no running Postgres needed) --------------------------------------------------
check_t7() {
  local lenv="$LENV" senv="$SENV" lc="$LC" sc="$SC" lout lrc sout src svc ok=1

  lout="$(TSOLVE_ENV_FILE="$lenv" docker compose -f "$lc" --env-file "$lenv" config 2>&1)"
  lrc=$?
  if [[ $lrc -ne 0 ]]; then
    ok=0
    note "local compose config failed (rc $lrc): $(tail -n 2 <<<"$lout")"
  else
    svc="$(service_block db-init "$lout")"
    if [[ -z "$svc" ]]; then
      ok=0
      note "local compose has no db-init service"
    else
      grep -q "pgvector/pgvector:pg16" <<<"$svc" || { ok=0; note "local db-init does not use pgvector/pgvector:pg16"; }
      grep -q "10-tsolve-dbs.sh" <<<"$svc" || { ok=0; note "local db-init does not reference 10-tsolve-dbs.sh"; }
      grep -q "PGHOST: db" <<<"$svc" || { ok=0; note "local db-init missing PGHOST: db"; }
      grep -A4 "depends_on:" <<<"$svc" | grep -q "condition: service_healthy" || { ok=0; note "local db-init does not wait on db service_healthy"; }
      if grep -q "^ *restart:" <<<"$svc"; then ok=0; note "local db-init has a restart policy"; fi
    fi
    svc="$(service_block keycloak "$lout")"
    grep -A6 "db-init:" <<<"$svc" | grep -q "condition: service_completed_successfully" || {
      ok=0
      note "local keycloak does not depend on db-init service_completed_successfully"
    }
    if grep -q "^  keycloak-db-init:" <<<"$lout"; then
      ok=0
      note "local compose still has keycloak-db-init"
    fi
    svc="$(service_block db "$lout")"
    grep -q "pg_isready" <<<"$svc" && grep -q "127.0.0.1" <<<"$svc" || { ok=0; note "local db healthcheck does not run pg_isready -h 127.0.0.1"; }
    grep -q "max_connections=300" <<<"$svc" || { ok=0; note "local db missing max_connections=300"; }
  fi

  sout="$(TSOLVE_ENV_FILE="$senv" docker compose -f "$sc" --env-file "$senv" config 2>&1)"
  src=$?
  if [[ $src -ne 0 ]]; then
    ok=0
    note "staging compose config failed (rc $src): $(tail -n 2 <<<"$sout")"
  else
    svc="$(service_block db-init "$sout")"
    if [[ -z "$svc" ]]; then
      ok=0
      note "staging compose has no db-init service"
    else
      grep -q "PGHOST: db" <<<"$svc" || { ok=0; note "staging db-init missing PGHOST: db"; }
      grep -A4 "depends_on:" <<<"$svc" | grep -q "condition: service_healthy" || { ok=0; note "staging db-init does not wait on db service_healthy"; }
      if grep -q "^ *restart:" <<<"$svc"; then ok=0; note "staging db-init has a restart policy"; fi
    fi
    for dep_svc in keycloak backend worker console; do
      svc="$(service_block "$dep_svc" "$sout")"
      grep -A6 "db-init:" <<<"$svc" | grep -q "condition: service_completed_successfully" || {
        ok=0
        note "staging $dep_svc does not depend on db-init service_completed_successfully"
      }
    done
  fi

  if [[ -e "$INFRA/scripts/registry-db-init.sh" ]]; then
    ok=0
    note "infra/scripts/registry-db-init.sh still exists"
  fi

  if [[ $ok -eq 1 ]]; then
    pass "T7 edge 74 db-init runs on every up before Keycloak, locally and on staging"
  else
    bad "T7 edge 74 db-init runs on every up before Keycloak, locally and on staging"
  fi
}

check_t10() {
  local wdir lenv lc hc out1 out2 rc1 rc2 svc ok=1
  wdir="$(cygpath -m "$WORK" 2>/dev/null || echo "$WORK")"
  lenv="$wdir/local.env"
  lc="$(cygpath -m "$LOCAL_COMPOSE" 2>/dev/null || echo "$LOCAL_COMPOSE")"
  hc="$(cygpath -m "$HOST_DEV_COMPOSE" 2>/dev/null || echo "$HOST_DEV_COMPOSE")"

  out1="$(TSOLVE_ENV_FILE="$lenv" docker compose -f "$lc" --env-file "$lenv" config 2>&1)"
  rc1=$?
  if [[ $rc1 -ne 0 ]]; then
    ok=0
    note "docker-compose.yml config failed (rc $rc1)"
  else
    for s in db db-init; do
      svc="$(service_block "$s" "$out1")"
      if grep -q "^ *ports:" <<<"$svc"; then
        ok=0
        note "$s publishes ports in docker-compose.yml"
      fi
    done
  fi

  if [[ ! -f "$HOST_DEV_COMPOSE" ]]; then
    ok=0
    note "compose.host-dev.yml does not exist"
  else
    out2="$(TSOLVE_ENV_FILE="$lenv" docker compose -f "$lc" -f "$hc" --env-file "$lenv" config 2>&1)"
    rc2=$?
    if [[ $rc2 -ne 0 ]]; then
      ok=0
      note "compose with compose.host-dev.yml failed (rc $rc2)"
    else
      local pub_count hip_count
      pub_count="$(grep -c "published:" <<<"$out2")"
      hip_count="$(grep -c "host_ip: 127.0.0.1" <<<"$out2")"
      if [[ "$pub_count" -eq 0 ]] || [[ "$pub_count" -ne "$hip_count" ]]; then
        ok=0
        note "published ports ($pub_count) not all bound to 127.0.0.1 ($hip_count)"
      fi
    fi
  fi

  grep -q "^COMPOSE_FILE=docker-compose.yml:compose.host-dev.yml$" "$LOCAL_ENV_EXAMPLE" || {
    ok=0
    note ".env.example missing COMPOSE_FILE=docker-compose.yml:compose.host-dev.yml"
  }
  grep -q "^COMPOSE_PATH_SEPARATOR=:$" "$LOCAL_ENV_EXAMPLE" || {
    ok=0
    note ".env.example missing COMPOSE_PATH_SEPARATOR=:"
  }

  if [[ $ok -eq 1 ]]; then
    pass "T10 AC-008.6 db publishes no port, and compose.host-dev.yml binds 127.0.0.1 only"
  else
    bad "T10 AC-008.6 db publishes no port, and compose.host-dev.yml binds 127.0.0.1 only"
  fi
}

check_compose_secrets() {
  local label="$1" yaml="$2" line val
  while IFS= read -r line; do
    if [[ "$line" =~ ^[[:space:]]*(-[[:space:]]*)?[A-Za-z0-9_]*(PASSWORD|SECRET|TOKEN|_KEY)[[:space:]]*:[[:space:]]*(.*)$ ]]; then
      val="${BASH_REMATCH[3]}"
      val="${val%% #*}"
      val="${val#"${val%%[![:space:]]*}"}"
      val="${val%"${val##*[![:space:]]}"}"
      if [[ "$val" == '""' || "$val" == "''" || "$val" == null ]]; then
        continue
      fi
      val="${val%\"}"
      val="${val#\"}"
      val="${val%\'}"
      val="${val#\'}"
      if [[ ! "$val" =~ ^\$\{[A-Za-z0-9_]+(:\?[^}]*|:?-)?\}$ ]]; then
        note "$label: credential line not \${VAR}, \${VAR:?...}, \${VAR:-}, \${VAR-}, \"\", '', or unquoted null: $line"
        return 1
      fi
    fi
  done <<<"$yaml"
  return 0
}

check_t11() {
  local ok=1 f line wdir lenv senv lc hc sc out rc
  wdir="$(cygpath -m "$WORK" 2>/dev/null || echo "$WORK")"
  lenv="$wdir/local.env"
  senv="$wdir/staging.env"
  lc="$(cygpath -m "$LOCAL_COMPOSE" 2>/dev/null || echo "$LOCAL_COMPOSE")"
  hc="$(cygpath -m "$HOST_DEV_COMPOSE" 2>/dev/null || echo "$HOST_DEV_COMPOSE")"
  sc="$(cygpath -m "$STAGING_COMPOSE" 2>/dev/null || echo "$STAGING_COMPOSE")"

  for f in "$LOCAL_COMPOSE" "$HOST_DEV_COMPOSE" "$STAGING_COMPOSE"; do
    if [[ ! -f "$f" ]]; then
      ok=0
      note "missing compose file: $f"
    fi
  done

  if [[ -f "$LOCAL_COMPOSE" ]]; then
    out="$(TSOLVE_ENV_FILE="$lenv" docker compose -f "$lc" --env-file "$lenv" config --no-interpolate 2>&1)"
    rc=$?
    if [[ $rc -ne 0 ]]; then
      ok=0
      note "docker-compose.yml config --no-interpolate failed (rc $rc)"
    elif ! check_compose_secrets "docker-compose.yml" "$out"; then
      ok=0
    fi
  fi

  if [[ -f "$LOCAL_COMPOSE" && -f "$HOST_DEV_COMPOSE" ]]; then
    out="$(TSOLVE_ENV_FILE="$lenv" docker compose -f "$lc" -f "$hc" --env-file "$lenv" config --no-interpolate 2>&1)"
    rc=$?
    if [[ $rc -ne 0 ]]; then
      ok=0
      note "compose.host-dev.yml config --no-interpolate failed (rc $rc)"
    elif ! check_compose_secrets "compose.host-dev.yml" "$out"; then
      ok=0
    fi
  fi

  if [[ -f "$STAGING_COMPOSE" ]]; then
    out="$(TSOLVE_ENV_FILE="$senv" docker compose -f "$sc" --env-file "$senv" config --no-interpolate 2>&1)"
    rc=$?
    if [[ $rc -ne 0 ]]; then
      ok=0
      note "compose.staging.yml config --no-interpolate failed (rc $rc)"
    elif ! check_compose_secrets "compose.staging.yml" "$out"; then
      ok=0
    fi
  fi

  for f in "$LOCAL_ENV_EXAMPLE" "$STAGING_ENV_EXAMPLE"; do
    if [[ ! -f "$f" ]]; then
      ok=0
      note "missing env example: $f"
      continue
    fi
    for req in POSTGRES_PASSWORD DB_MIGRATION_USER DB_MIGRATION_PASSWORD JOBS_DB_NAME; do
      grep -q "^${req}=" "$f" || {
        ok=0
        note "$(basename "$f") missing $req="
      }
    done
    while IFS= read -r line; do
      [[ "$line" =~ ^[[:space:]]*# ]] && continue
      if [[ "$line" =~ ^([A-Za-z0-9_]*(PASSWORD|SECRET|TOKEN|_KEY))=(.+)$ ]]; then
        ok=0
        note "$(basename "$f"): credential line has a value: ${BASH_REMATCH[1]}=..."
      fi
    done <"$f"
  done

  for f in "$LOCAL_COMPOSE" "$HOST_DEV_COMPOSE" "$STAGING_COMPOSE" "$LOCAL_ENV_EXAMPLE" "$STAGING_ENV_EXAMPLE"; do
    [[ -f "$f" ]] || continue
    if grep -qE "FILE_STORAGE_ROOT|TSOLVE_DATABASES" "$f"; then
      ok=0
      note "$(basename "$f") still contains FILE_STORAGE_ROOT or TSOLVE_DATABASES"
    fi
  done

  if [[ -f "$STAGING_ENV_EXAMPLE" ]] && grep -q "registry-db-init.sh" "$STAGING_ENV_EXAMPLE"; then
    ok=0
    note "staging.env.example still names registry-db-init.sh"
  fi

  if [[ $ok -eq 1 ]]; then
    pass "T11 AC-008.6 the compose files hold no credential and the env examples no value"
  else
    bad "T11 AC-008.6 the compose files hold no credential and the env examples no value"
  fi
}

check_t11_rule() {
  local ok=1 val
  for val in '${X_PASSWORD}' '${X_PASSWORD:?set it}' '${X_PASSWORD:-}' '${X_PASSWORD-}' '""' null; do
    if ! check_compose_secrets "BUG-513" "X_PASSWORD: $val"; then
      ok=0
      note "unexpectedly refused X_PASSWORD: $val"
    fi
  done
  for val in example '"example"' '"null"' '${X_PASSWORD:-example}' '${X_PASSWORD-example}' '${X_PASSWORD}example' '${X_PASSWORD:-}example'; do
    if check_compose_secrets "BUG-513" "X_PASSWORD: $val" >/dev/null; then
      ok=0
      note "unexpectedly accepted X_PASSWORD: $val"
    fi
  done
  report $ok "T11 BUG-513 AC-008.6 the credential check accepts an empty default and a bare name, and refuses a written value"
}

# ---- PR 2 static checks: files and `docker compose config` only ------------------------------------------------------
check_t14() {
  local name="T14 AC-008.10 AC-008.11 no Redis or Garage port in the main file; host-dev publishes 6379 and 3900 on 127.0.0.1 only"
  local ok=1 main dev s b got pub_count hip_count

  if ! main="$(dcc "$LENV" -f "$LC" config 2>"$WORK/err")"; then
    note "docker-compose.yml config failed: $(tail -n 1 "$WORK/err")"
    report 0 "$name"
    return
  fi
  for s in redis garage garage-init; do
    b="$(service_block "$s" "$main")"
    if [[ -z "$b" ]]; then
      ok=0
      note "docker-compose.yml has no $s service"
      continue
    fi
    if grep -q "^    ports:" <<<"$b"; then ok=0; note "$s publishes ports in docker-compose.yml"; fi
    if [[ "$s" != redis ]] && grep -q "^    container_name:" <<<"$b"; then ok=0; note "$s has a container_name"; fi
  done

  if ! dev="$(dcc "$LENV" -f "$LC" -f "$HC" config 2>"$WORK/err")"; then
    ok=0
    note "config with compose.host-dev.yml failed: $(tail -n 1 "$WORK/err")"
  else
    for s in redis:6379 garage:3900; do
      got="$(ports_of "$(service_block "${s%:*}" "$dev")")"
      [[ "$got" == "127.0.0.1:${s#*:}:${s#*:}" ]] || {
        ok=0
        note "host-dev ${s%:*} publishes [$(tr '\n' ' ' <<<"$got")], want exactly 127.0.0.1:${s#*:}"
      }
    done
    got="$(ports_of "$(service_block garage-init "$dev")")"
    [[ -z "$got" ]] || { ok=0; note "garage-init publishes ports: $got"; }
    if grep -qE "target: (3901|3902|3903)$" <<<"$dev"; then ok=0; note "a Garage RPC, web or admin port is published"; fi
    pub_count="$(grep -c "published:" <<<"$dev")"
    hip_count="$(grep -c "host_ip: 127.0.0.1" <<<"$dev")"
    [[ "$pub_count" -eq "$hip_count" ]] || {
      ok=0
      note "published ports ($pub_count) not all bound to 127.0.0.1 ($hip_count)"
    }
  fi
  report $ok "$name"
}

check_t20() {
  local name="T20 AC-008.6 garage.toml and the compose files hold no Garage secret; the env examples list the names with no value"
  local ok=1 out s b req label

  if [[ ! -f "$GARAGE_TOML" ]]; then
    ok=0
    note "infra/garage/garage.toml does not exist"
  else
    if grep -qE '^[[:space:]]*(rpc_secret|admin_token|metrics_token)(_file)?[[:space:]]*=' "$GARAGE_TOML"; then
      ok=0
      note "garage.toml holds an rpc_secret, admin_token or metrics_token key (they come from the environment)"
    fi
    if awk '/^[[:space:]]*\[/ { s=$0; gsub(/[][[:space:]]/, "", s) } s == "s3_api"' "$GARAGE_TOML" |
      grep -qE '^[[:space:]]*root_domain'; then
      ok=0
      note "garage.toml sets root_domain in [s3_api]"
    fi
  fi

  for label in local host-dev staging; do
    case "$label" in
      local) out="$(dcc "$LENV" -f "$LC" config --no-interpolate 2>&1)" ;;
      host-dev) out="$(dcc "$LENV" -f "$LC" -f "$HC" config --no-interpolate 2>&1)" ;;
      staging) out="$(dcc "$SENV" -f "$SC" config --no-interpolate 2>&1)" ;;
    esac || {
      ok=0
      note "$label config --no-interpolate failed: $(tail -n 1 <<<"$out")"
      continue
    }
    for s in garage garage-init; do
      b="$(service_block "$s" "$out")"
      if [[ -z "$b" ]]; then
        ok=0
        note "$label compose has no $s service"
      elif ! check_compose_secrets "$label $s" "$b"; then
        ok=0
      fi
    done
  done

  for req in GARAGE_RPC_SECRET GARAGE_ADMIN_TOKEN GARAGE_METRICS_TOKEN; do
    grep -q "^$req=$" "$LOCAL_ENV_EXAMPLE" || { ok=0; note ".env.example has no empty $req="; }
    grep -q "^$req=$" "$STAGING_ENV_EXAMPLE" || { ok=0; note "staging.env.example has no empty $req="; }
  done
  grep -q "^GARAGE_CAPACITY=" "$LOCAL_ENV_EXAMPLE" || { ok=0; note ".env.example has no GARAGE_CAPACITY="; }
  grep -q "^GARAGE_CAPACITY=" "$STAGING_ENV_EXAMPLE" || { ok=0; note "staging.env.example has no GARAGE_CAPACITY="; }
  for req in FILE_STORAGE_ENDPOINT FILE_STORAGE_BUCKET FILE_STORAGE_PUBLIC_URL_PATTERN; do
    grep -q "^$req=" "$STAGING_ENV_EXAMPLE" || { ok=0; note "staging.env.example has no $req="; }
  done
  for req in FILE_STORAGE_ACCESS_KEY FILE_STORAGE_SECRET_KEY; do
    grep -q "^$req=$" "$STAGING_ENV_EXAMPLE" || { ok=0; note "staging.env.example has no empty $req="; }
  done
  report $ok "$name"
}

check_t21() {
  local name="T21 AC-008.6 the backend, worker and console never receive a Garage admin, metrics or RPC secret"
  local ok=1 sout lout s b var label

  if ! sout="$(dcc "$SENV" -f "$SC" config 2>"$WORK/err")"; then
    note "staging config failed: $(tail -n 1 "$WORK/err")"
    report 0 "$name"
    return
  fi
  for s in backend worker console; do
    b="$(service_block "$s" "$sout")"
    for var in GARAGE_ADMIN_TOKEN GARAGE_METRICS_TOKEN GARAGE_RPC_SECRET RESTIC_PASSWORD BACKUP_R2_ACCESS_KEY \
      BACKUP_R2_SECRET_KEY; do
      if grep -q "^      $var:" <<<"$b"; then ok=0; note "staging $s gets $var"; fi
    done
    for var in "$ADMIN_TOKEN" "$METRICS_TOKEN" "$RPC_SECRET"; do
      if grep -qF -- "$var" <<<"$b"; then ok=0; note "staging $s receives a Garage secret value (${var:0:4}...)"; fi
    done
  done

  if ! lout="$(dcc "$LENV" -f "$LC" config 2>"$WORK/err")"; then
    ok=0
    note "local config failed: $(tail -n 1 "$WORK/err")"
  fi
  for label in staging local; do
    if [[ "$label" == staging ]]; then b="$sout"; else b="$lout"; fi
    s="$(service_block garage-init "$b")"
    if [[ -z "$s" ]]; then
      ok=0
      note "$label has no garage-init service"
    else
      grep -qF -- "$ADMIN_TOKEN" <<<"$s" || { ok=0; note "$label garage-init does not get the admin token"; }
      if grep -qF -- "$RPC_SECRET" <<<"$s"; then ok=0; note "$label garage-init gets the RPC secret"; fi
      if grep -qF -- "$METRICS_TOKEN" <<<"$s"; then ok=0; note "$label garage-init gets the metrics token"; fi
    fi
    s="$(service_block garage "$b")"
    if [[ -z "$s" ]]; then
      ok=0
      note "$label has no garage service"
    elif grep -qF -- "$S3_SECRET" <<<"$s"; then
      ok=0
      note "$label garage gets FILE_STORAGE_SECRET_KEY"
    fi
  done

  if [[ ! -d "$ROOT/backend/src/main" ]]; then
    ok=0
    note "backend/src/main not found"
  elif grep -rqE "GARAGE_(ADMIN_TOKEN|METRICS_TOKEN|RPC_SECRET)" "$ROOT/backend/src/main"; then
    ok=0
    note "backend/src/main names a Garage admin, metrics or RPC variable"
  fi
  report $ok "$name"
}

check_t22() {
  local name="T22 AC-010.11 AC-008.11 staging garage and garage-init are shaped like the other services and reuse the server volumes"
  local ok=1 out sized sizedenv g gi r mounts m src ro pair target vname s

  if ! out="$(dcc "$SENV" -f "$SC" config 2>"$WORK/err")"; then
    note "staging config failed: $(tail -n 1 "$WORK/err")"
    report 0 "$name"
    return
  fi

  r="$(service_block redis "$out")"
  grep -qE "^    cpus: 1$" <<<"$r" || { ok=0; note "staging redis has no default cpus: 1"; }

  g="$(service_block garage "$out")"
  if [[ -z "$g" ]]; then
    ok=0
    note "staging has no garage service"
  else
    grep -q "^    image: $GARAGE_IMAGE$" <<<"$g" || { ok=0; note "garage image is not $GARAGE_IMAGE"; }
    if grep -q "^    ports:" <<<"$g"; then ok=0; note "staging garage publishes ports"; fi
    grep -q '^    mem_limit: "268435456"$' <<<"$g" || { ok=0; note "garage has no default mem_limit 256m"; }
    grep -qE "^    cpus: 1$" <<<"$g" || { ok=0; note "garage has no default cpus: 1"; }
    grep -q "^    healthcheck:" <<<"$g" || { ok=0; note "garage has no healthcheck"; }
    grep -q "^    restart: unless-stopped$" <<<"$g" || { ok=0; note "garage restart is not unless-stopped"; }
    grep -q "driver: json-file" <<<"$g" && grep -q "max-size: 10m" <<<"$g" || { ok=0; note "garage lacks the json-file logging"; }
    grep -A2 "^    networks:" <<<"$g" | grep -q "^      tsolve:" || { ok=0; note "garage is not on the tsolve network"; }

    mounts="$(mounts_of "$g")"
    m="$(grep -E '^bind\|[^|]*/infra/garage/garage\.toml\|' <<<"$mounts")"
    ro="${m##*|}"
    [[ -n "$m" && "$ro" == true ]] || { ok=0; note "infra/garage/garage.toml is not mounted read-only"; }
    for pair in meta:/var/lib/garage/meta data:/var/lib/garage/data; do
      target="${pair#*:}"
      src="$(awk -F'|' -v t="$target" '$1 == "volume" && $3 == t { print $2 }' <<<"$mounts")"
      if [[ -z "$src" ]]; then
        ok=0
        note "no volume mounted at $target"
        continue
      fi
      vname="$(volume_name "$out" "$src")"
      [[ "$vname" == "tsolve-staging_garage-${pair%%:*}" ]] || {
        ok=0
        note "volume at $target is '$vname', want tsolve-staging_garage-${pair%%:*}"
      }
      service_block "$src" "$(top_block volumes "$out")" | grep -q "^    external: true$" || {
        ok=0
        note "volume at $target is not external"
      }
    done
  fi

  gi="$(service_block garage-init "$out")"
  if [[ -z "$gi" ]]; then
    ok=0
    note "staging has no garage-init service"
  else
    grep -qE "^    image: curlimages/curl(:[0-9][^ ]*|(:[^ @]+)?@sha256:[0-9a-f]{64})$" <<<"$gi" || {
      ok=0
      note "garage-init image is not a pinned curlimages/curl"
    }
    if grep -q "^    ports:" <<<"$gi"; then ok=0; note "staging garage-init publishes ports"; fi
    if grep "^    restart:" <<<"$gi" | grep -qvE '"no"$'; then ok=0; note "staging garage-init has a restart policy"; fi
    grep -A2 "^      garage:$" <<<"$gi" | grep -q "condition: service_healthy" || {
      ok=0
      note "garage-init does not wait for garage healthy"
    }
  fi
  for s in backend worker console; do
    service_block "$s" "$out" | grep -A2 "^      garage-init:$" | grep -q "condition: service_completed_successfully" || {
      ok=0
      note "$s does not depend on garage-init service_completed_successfully"
    }
  done

  # The limits come from the env names, like the *_MEM_LIMITs
  sizedenv="$(winpath "$WORK")/staging-sized.env"
  env_with "$SENV" "$sizedenv" GARAGE_MEM_LIMIT=300m GARAGE_CPUS=0.5 REDIS_CPUS=0.25
  if sized="$(dcc "$sizedenv" -f "$SC" config 2>"$WORK/err")"; then
    g="$(service_block garage "$sized")"
    grep -q '^    mem_limit: "314572800"$' <<<"$g" || { ok=0; note "GARAGE_MEM_LIMIT does not set garage mem_limit"; }
    grep -q "^    cpus: 0.5$" <<<"$g" || { ok=0; note "GARAGE_CPUS does not set garage cpus"; }
    service_block redis "$sized" | grep -q "^    cpus: 0.25$" || { ok=0; note "REDIS_CPUS does not set redis cpus"; }
  else
    ok=0
    note "staging config with limit names failed: $(tail -n 1 "$WORK/err")"
  fi
  for s in GARAGE_MEM_LIMIT=256m GARAGE_CPUS=1 REDIS_CPUS=1; do
    grep -q "^$s$" "$STAGING_ENV_EXAMPLE" || { ok=0; note "staging.env.example has no $s"; }
  done
  report $ok "$name"
}

T23_NAME="T23 AC-008.11 the switch keeps the staging store: layout, bucket, a hand-made key and its files"

toml_get() { # <file> <section, "" = top level> <key>
  awk -v want="$2" -v key="$3" '
    /^[[:space:]]*#/ { next }
    /^[[:space:]]*\[/ { s=$0; gsub(/[][[:space:]]/, "", s); next }
    s == want && index($0, "=") {
      k=substr($0, 1, index($0, "=") - 1); gsub(/[[:space:]]/, "", k)
      if (k == key) { v=substr($0, index($0, "=") + 1); sub(/[[:space:]]+#.*$/, "", v); gsub(/^[[:space:]]+|[[:space:]]+$/, "", v); print v }
    }
  ' "$1"
}

t23_static() {
  local ok=1 pair section key want got
  if [[ ! -f "$GARAGE_TOML" ]]; then
    note "infra/garage/garage.toml does not exist"
    return 1
  fi
  for pair in :metadata_dir :data_dir :db_engine :replication_factor :rpc_bind_addr s3_api:s3_region s3_api:api_bind_addr; do
    section="${pair%%:*}"
    key="${pair#*:}"
    want="$(toml_get "$GARAGE_BEFORE_TOML" "$section" "$key")"
    got="$(toml_get "$GARAGE_TOML" "$section" "$key")"
    [[ -n "$want" && "$got" == "$want" ]] || {
      ok=0
      note "garage.toml $key is [$got], the server has [$want]"
    }
  done
  [[ $ok -eq 1 ]]
}

check_t24() {
  local name="T24 AC-008.6 CD before the switch: the staging compose resolves with the server env plus the Garage names"
  local ok=1 envf req line n v out refs re s path

  envf="$(winpath "$WORK")/server.env"
  : >"$envf"
  while IFS= read -r line; do
    [[ "$line" =~ ^([A-Za-z_][A-Za-z0-9_]*)=(.*)$ ]] || continue
    n="${BASH_REMATCH[1]}"
    v="${BASH_REMATCH[2]%$'\r'}"
    echo "$n=${v:-dummy}" >>"$envf"
  done <"$STAGING_ENV_EXAMPLE"

  for req in GARAGE_RPC_SECRET GARAGE_ADMIN_TOKEN GARAGE_METRICS_TOKEN GARAGE_CAPACITY GARAGE_MEM_LIMIT GARAGE_CPUS \
    REDIS_CPUS; do
    grep -q "^$req=" "$envf" || { ok=0; note "staging.env.example does not list $req"; }
  done

  out="$(dcc "$envf" -f "$SC" config -q 2>&1)" || { ok=0; note "config -q fails with every example name: $(tail -n 1 <<<"$out")"; }
  for req in GARAGE_ADMIN_TOKEN GARAGE_RPC_SECRET; do
    grep -v "^$req=" "$envf" >"$envf.less"
    if out="$(dcc "$envf.less" -f "$SC" config -q 2>&1)"; then
      ok=0
      note "config -q passes without $req"
    elif ! grep -q "$req" <<<"$out"; then
      ok=0
      note "config -q without $req does not name it"
    fi
  done

  out="$(dcc "$envf" -f "$SC" config --services 2>/dev/null | tr -d '\r')"
  for s in garage garage-init; do
    grep -qx "$s" <<<"$out" || { ok=0; note "config --services does not list $s"; }
  done

  if out="$(dcc "$envf" -f "$SC" config --no-interpolate 2>&1)"; then
    for s in backend worker web console; do
      # ${NAME}, ${NAME?..} and ${NAME:?..} need a value; ${NAME:-default} does not
      refs="$(service_block "$s" "$out" | grep -oE '(^|[^$])\$\{[A-Za-z_][A-Za-z0-9_]*(\}|:?\?)' |
        sed -E 's/.*\$\{([A-Za-z0-9_]+).*/\1/' | sort -u)"
      for n in $refs; do
        grep -q "^$n=" "$envf" || { ok=0; note "$s needs $n, which staging.env.example does not list"; }
      done
    done
  else
    ok=0
    note "config --no-interpolate failed: $(tail -n 1 <<<"$out")"
  fi

  re="$(sed -n "s/^MANUAL_RE='\(.*\)'\r\{0,1\}$/\1/p" "$DEPLOY")"
  if [[ -z "$re" ]]; then
    ok=0
    note "deploy.sh has no MANUAL_RE='...' line"
  else
    for path in infra/garage/garage.toml infra/scripts/garage-init.sh; do
      grep -qE "$re" <<<"$path" || { ok=0; note "deploy.sh MANUAL_RE does not match $path"; }
    done
    if grep -qE "$re" <<<"infra/scripts/deploy.sh"; then ok=0; note "deploy.sh MANUAL_RE matches infra/scripts/deploy.sh"; fi
  fi
  report $ok "$name"
}

check_t25() {
  local name="T25 AC-001.61 AC-008.6 the console service"
  local ok=1 out b s var want got

  if ! out="$(dcc "$SENV" -f "$SC" config 2>"$WORK/err")"; then
    note "staging config failed: $(tail -n 1 "$WORK/err")"
    report 0 "$name"
    return
  fi
  b="$(service_block console "$out")"
  if [[ -z "$b" ]]; then
    note "staging has no console service (or it has a profile, so a plain up leaves it out)"
    report 0 "$name"
    return
  fi
  want="$(service_block backend "$out" | grep "^    image: ")"
  got="$(grep "^    image: " <<<"$b")"
  [[ -n "$got" && "$got" == "$want" ]] || { ok=0; note "console image is [$got], backend has [$want]"; }
  grep -q "^      SPRING_PROFILES_ACTIVE: console$" <<<"$b" || { ok=0; note "console does not run the console profile"; }
  if grep -q "^    profiles:" <<<"$b"; then ok=0; note "console has a profiles: key"; fi
  if grep -q "^    ports:" <<<"$b"; then ok=0; note "console publishes ports"; fi
  grep -A2 "^      backend:$" <<<"$b" | grep -q "condition: service_healthy" || {
    ok=0
    note "console does not wait for backend healthy"
  }
  for var in KEYCLOAK_ADMIN_CLIENT_SECRET=kcadmc GOOGLE_CLIENT_ID=g GOOGLE_CLIENT_SECRET=g \
    KEYCLOAK_ADMIN_BASE_URL=http://keycloak:8080; do
    grep -qxF "      ${var%%=*}: ${var#*=}" <<<"$b" || { ok=0; note "console does not get ${var%%=*}"; }
  done
  for var in POSTGRES_PASSWORD KEYCLOAK_DB_PASSWORD GRAFANA_ADMIN_PASSWORD GRAFANA_ALERT_WEBHOOK_URL \
    GRAFANA_OIDC_CLIENT_SECRET GARAGE_RPC_SECRET GARAGE_ADMIN_TOKEN GARAGE_METRICS_TOKEN RESTIC_PASSWORD \
    BACKUP_R2_ACCESS_KEY BACKUP_R2_SECRET_KEY PG_MONITOR_USER PG_MONITOR_PASSWORD; do
    if grep -q "^      $var:" <<<"$b"; then ok=0; note "console gets $var"; fi
  done
  for s in backend worker; do
    for var in KEYCLOAK_ADMIN_CLIENT_SECRET GOOGLE_CLIENT_ID GOOGLE_CLIENT_SECRET; do
      if service_block "$s" "$out" | grep -q "^      $var:"; then ok=0; note "$s gets $var"; fi
    done
  done
  report $ok "$name"
}

# ---- PR 2 runtime helpers: only throwaway projects -------------------------------------------------------------------
dp() { dcc "$LENV" -p "$DP" -f "$LC" -f "$ISO" "$@"; }

# Refuses to start a service that would publish a port, take a fixed name or touch a volume outside the test.
isolated() { # <config output> <service>...
  local yaml="$1" s b type src tgt ro vname
  shift
  for s in "$@"; do
    b="$(service_block "$s" "$yaml")"
    if [[ -z "$b" ]]; then
      note "the compose file has no $s service"
      return 1
    fi
    if grep -qE "^    (ports|container_name):" <<<"$b"; then
      note "$s has ports or a container_name: not started"
      return 1
    fi
    while IFS='|' read -r type src tgt ro; do
      [[ "$type" == volume && -n "$src" ]] || continue
      vname="$(volume_name "$yaml" "$src")"
      [[ "$vname" == "$DP"* || "$vname" == "$DPS"* ]] || {
        note "$s volume $src is '$vname', outside the test project: not started"
        return 1
      }
    done <<<"$(mounts_of "$b")"
  done
}

network_of() { docker inspect -f '{{range $k, $v := .NetworkSettings.Networks}}{{$k}}{{"\n"}}{{end}}' "$1" | head -n 1; }

curlc() { timeout 90 docker run --rm --network "$GNET" "$CURL_IMAGE" -sS --max-time 20 "$@" 2>&1; }

admin() { # <method> <path> [json]
  local a=(-X "$1" -H "Authorization: Bearer $ADMIN_TOKEN")
  [[ $# -ge 3 ]] && a+=(-H "Content-Type: application/json" --data "$3")
  curlc "${a[@]}" "http://garage:3903$2"
}

admin_ready() {
  curlc --retry 30 --retry-delay 1 --retry-all-errors --fail -o /dev/null -H "Authorization: Bearer $ADMIN_TOKEN" \
    http://garage:3903/v2/GetClusterStatus >/dev/null
}

s3() { # <access key> <secret> <curl args>...
  local a="$1" s="$2"
  shift 2
  curlc --aws-sigv4 "aws:amz:garage:s3" --user "$a:$s" "$@"
}
s3_code() { # <access key> <secret> <method> <path> [body]
  local a=(-o /dev/null -w '%{http_code}' -X "$3")
  [[ $# -ge 5 ]] && a+=(--data-binary "$5")
  s3 "$1" "$2" "${a[@]}" "http://garage:3900$4"
}
anon_code() { curlc -o /dev/null -w '%{http_code}' "http://garage:3900$1"; }

# Evaluates a JavaScript expression on the JSON from stdin (`d`).
json() {
  node -e 'let d; try { d = JSON.parse(require("fs").readFileSync(0, "utf8")); const r = eval(process.argv[1]);
    process.stdout.write(typeof r === "string" ? r : String(JSON.stringify(r))); } catch (e) { process.exit(1); }' "$1"
}

# Layout, buckets (aliases, website access) and keys (name, rights), without the values that move on their own.
snapshot() {
  local ids id
  admin GET /v2/GetClusterLayout |
    json '({version: d.version, roles: d.roles.map(r => [r.id, r.zone, r.capacity]).sort(), staged: d.stagedRoleChanges.length})' ||
    return 1
  echo
  ids="$(admin GET /v2/ListBuckets | json 'd.map(b => b.id).sort().join(" ")')" || return 1
  for id in $ids; do
    admin GET "/v2/GetBucketInfo?id=$id" | json '({id: d.id, aliases: d.globalAliases, website: d.websiteAccess})' || return 1
    echo
  done
  ids="$(admin GET /v2/ListKeys | json 'd.map(k => k.id).sort().join(" ")')" || return 1
  for id in $ids; do
    admin GET "/v2/GetKeyInfo?id=$id" | json '({id: d.accessKeyId, name: d.name, createBucket: d.permissions.createBucket,
      buckets: d.buckets.map(b => [b.id, b.permissions.read, b.permissions.write, b.permissions.owner]).sort()})' || return 1
    echo
  done
}

key_rights() { # <key id> -> "createBucket=<bool> <bucket alias or id>:<R W O> ..."
  admin GET "/v2/GetKeyInfo?id=$1" | json '["createBucket=" + d.permissions.createBucket].concat(d.buckets
    .map(b => [b.globalAliases[0] || b.id, (b.permissions.read ? "R" : "") + (b.permissions.write ? "W" : "")
      + (b.permissions.owner ? "O" : "")])
    .filter(x => x[1]).map(x => x[0] + ":" + x[1]).sort()).join(" ")'
}

# One more `garage-init` run that leaves `garage` as it is; sets INIT_OUT and INIT_RC.
run_init() { # <env file> <project and -f flags>...
  local envf="$1"
  shift
  INIT_OUT="$(dcc_t 150 "$envf" "$@" run --rm -T --no-deps garage-init 2>&1)"
  INIT_RC=$?
  INIT_OUT="$(grep -vE '^ *(Container|Network|Volume|Image) ' <<<"$INIT_OUT")"
  ALL_OUTPUTS+=$'\n'"$INIT_OUT"
}

# The first start, as a developer does it: `up -d garage garage-init`; sets INIT_OUT, INIT_RC and GNET.
up_garage() { # <env file> <project> <-f flags>...
  local envf="$1" proj="$2" out cid gcid
  shift 2
  INIT_RC=1
  INIT_OUT=""
  if ! out="$(dcc_t 300 "$envf" -p "$proj" "$@" up -d garage garage-init 2>&1)"; then
    ALL_OUTPUTS+=$'\n'"$out"
    note "up garage garage-init failed: $(tail -n 1 <<<"$out")"
  fi
  gcid="$(dcc "$envf" -p "$proj" "$@" ps -a -q garage 2>/dev/null)"
  cid="$(dcc "$envf" -p "$proj" "$@" ps -a -q garage-init 2>/dev/null)"
  [[ -n "$gcid" ]] && GNET="$(network_of "$gcid")"
  if [[ -z "$cid" ]]; then
    note "no garage-init container"
    return 1
  fi
  INIT_RC="$(timeout 150 docker wait "$cid" | tr -d '\r')"
  INIT_OUT="$(docker logs "$cid" 2>&1)"
  ALL_OUTPUTS+=$'\n'"$INIT_OUT"
  [[ "$INIT_RC" == 0 ]] || {
    note "garage-init exit code [$INIT_RC]: $(tail -n 1 <<<"$INIT_OUT")"
    return 1
  }
}

# ---- PR 2 runtime checks ---------------------------------------------------------------------------------------------
check_t13() {
  local name="T13 AC-008.10 redis needs the password, never evicts and keeps data on its volume"
  local ok=1 main src cfg cid marker got old new out

  main="$(dcc "$LENV" -f "$LC" config 2>/dev/null)"
  src="$(mounts_of "$(service_block redis "$main")" | awk -F'|' '$1 == "volume" && $3 == "/data" { print $2 }')"
  [[ -n "$src" ]] || { ok=0; note "redis mounts no named volume at /data"; }

  cfg="$(dp config 2>"$WORK/err")"
  if ! isolated "$cfg" redis; then
    report 0 "$name"
    return
  fi
  if ! out="$(dcc_t 150 "$LENV" -p "$DP" -f "$LC" -f "$ISO" up -d --wait redis 2>&1)"; then
    note "redis did not start: $(tail -n 1 <<<"$out")"
    report 0 "$name"
    return
  fi
  cid="$(dp ps -q redis)"

  got="$(docker exec "$cid" env -u REDISCLI_AUTH redis-cli ping 2>&1)"
  grep -q "NOAUTH" <<<"$got" || { ok=0; note "PING without the password answered [$got]"; }
  got="$(docker exec -e REDISCLI_AUTH="$REDIS_PW" "$cid" redis-cli --raw config get maxmemory-policy | tail -n 1 | tr -d '\r')"
  [[ "$got" == noeviction ]] || { ok=0; note "maxmemory-policy is [$got]"; }
  got="$(docker exec -e REDISCLI_AUTH="$REDIS_PW" "$cid" redis-cli --raw config get appendonly | tail -n 1 | tr -d '\r')"
  [[ "$got" == yes ]] || { ok=0; note "appendonly is [$got]"; }

  marker="kept-$RANDOM-$RANDOM"
  docker exec -e REDISCLI_AUTH="$REDIS_PW" "$cid" redis-cli set kan249:marker "$marker" >/dev/null
  old="$(docker inspect -f '{{range .Mounts}}{{if eq .Destination "/data"}}{{.Name}}{{end}}{{end}}' "$cid")"
  # -V: an anonymous volume (the image's own) is not carried over, so only a volume of the compose file keeps the key
  if ! out="$(dcc_t 150 "$LENV" -p "$DP" -f "$LC" -f "$ISO" up -d --wait --force-recreate -V redis 2>&1)"; then
    ok=0
    note "redis did not restart: $(tail -n 1 <<<"$out")"
  else
    cid="$(dp ps -q redis)"
    got="$(docker exec -e REDISCLI_AUTH="$REDIS_PW" "$cid" redis-cli --raw get kan249:marker | tr -d '\r')"
    [[ "$got" == "$marker" ]] || { ok=0; note "the key did not survive a new redis container"; }
    new="$(docker inspect -f '{{range .Mounts}}{{if eq .Destination "/data"}}{{.Name}}{{end}}{{end}}' "$cid")"
    [[ "$old" != "$new" && "$old" =~ ^[0-9a-f]{64}$ ]] && docker volume rm "$old" >/dev/null 2>&1
  fi
  report $ok "$name"
}

GARAGE_UP=0
needs_garage() {
  [[ $GARAGE_UP -eq 1 ]] && return 0
  note "needs the garage stack of T15, which did not come up (see T15)"
  bad "$1"
  return 1
}

check_t15() {
  local name="T15 AC-007.15 AC-008.11 garage-init on new volumes lays out the node and makes a private bucket"
  local ok=1 cfg got

  cfg="$(dp config 2>"$WORK/err")"
  if ! isolated "$cfg" garage garage-init || ! up_garage "$LENV" "$DP" -f "$LC" -f "$ISO"; then
    report 0 "$name"
    return
  fi
  if ! admin_ready; then
    note "the Garage admin API does not answer on garage:3903"
    report 0 "$name"
    return
  fi
  GARAGE_UP=1

  got="$(admin GET /v2/GetClusterLayout | json 'd.roles.map(r => r.capacity).join(",")')"
  [[ "$got" == 2000000000 ]] || { ok=0; note "layout capacities [$got], want one role of 2000000000 (GARAGE_CAPACITY=2G)"; }
  got="$(admin GET "/v2/GetBucketInfo?globalAlias=$BUCKET" | json '"website=" + d.websiteAccess')"
  [[ "$got" == "website=false" ]] || { ok=0; note "bucket $BUCKET: [$got], want it with website access off"; }

  got="$(s3_code "$S3_ACCESS" "$S3_SECRET" PUT "/$BUCKET/dp/hello.txt" hello-kan249)"
  [[ "$got" == 200 ]] || { ok=0; note "signed PUT answered [$got]"; }
  got="$(anon_code "/$BUCKET/dp/hello.txt")"
  [[ "$got" == 403 ]] || { ok=0; note "unsigned GET answered [$got]"; }
  got="$(anon_code "/$BUCKET?list-type=2")"
  [[ "$got" == 403 ]] || { ok=0; note "unsigned list answered [$got]"; }
  report $ok "$name"
}

check_t16() {
  local name="T16 AC-007.15 the imported key reads and writes that bucket only"
  local ok=1 got
  needs_garage "$name" || return

  got="$(s3_code "$S3_ACCESS" "$S3_SECRET" PUT "/$BUCKET/dp/t16.txt" t16-body)"
  [[ "$got" == 200 ]] || { ok=0; note "signed PUT answered [$got]"; }
  got="$(s3 "$S3_ACCESS" "$S3_SECRET" -w ' %{http_code}' "http://garage:3900/$BUCKET/dp/t16.txt")"
  [[ "$got" == "t16-body 200" ]] || { ok=0; note "signed GET answered [$got]"; }

  admin POST /v2/CreateBucket "{\"globalAlias\":\"$OTHER_BUCKET\"}" | json 'd.id.length' >/dev/null || {
    ok=0
    note "could not create the second bucket"
  }
  got="$(s3_code "$S3_ACCESS" "$S3_SECRET" GET "/$OTHER_BUCKET/any")"
  [[ "$got" == 403 ]] || { ok=0; note "GET on another bucket answered [$got]"; }
  got="$(s3_code "$S3_ACCESS" "$S3_SECRET" PUT "/$OTHER_BUCKET/any" x)"
  [[ "$got" == 403 ]] || { ok=0; note "PUT on another bucket answered [$got]"; }
  got="$(s3_code "$S3_ACCESS" "$S3_SECRET" PUT "/dp-created-$RANDOM")"
  [[ "$got" == 403 ]] || { ok=0; note "S3 CreateBucket answered [$got]"; }

  got="$(key_rights "$S3_ACCESS")"
  [[ "$got" == "createBucket=false $BUCKET:RW" ]] || { ok=0; note "key rights [$got], want [createBucket=false $BUCKET:RW]"; }
  report $ok "$name"
}

check_t17() {
  local name="T17 AC-008.11 a second garage-init run changes nothing"
  local ok=1 before got envf
  needs_garage "$name" || return

  before="$(snapshot)" || { ok=0; note "could not read the state through the admin API"; }
  run_init "$LENV" -p "$DP" -f "$LC" -f "$ISO"
  [[ $INIT_RC -eq 0 ]] || { ok=0; note "second run exit $INIT_RC: $(tail -n 1 <<<"$INIT_OUT")"; }
  [[ "$(snapshot)" == "$before" ]] || { ok=0; note "the second run changed layout, buckets, keys or rights"; }

  envf="$(winpath "$WORK")/local-capacity.env"
  env_with "$LENV" "$envf" GARAGE_CAPACITY=3G
  run_init "$envf" -p "$DP" -f "$LC" -f "$ISO"
  [[ $INIT_RC -eq 0 ]] || { ok=0; note "run with another GARAGE_CAPACITY exit $INIT_RC: $(tail -n 1 <<<"$INIT_OUT")"; }
  [[ "$(snapshot)" == "$before" ]] || { ok=0; note "a run with another GARAGE_CAPACITY changed the state"; }

  got="$(s3 "$S3_ACCESS" "$S3_SECRET" "http://garage:3900/$BUCKET/dp/t16.txt")"
  [[ "$got" == "t16-body" ]] || { ok=0; note "the object no longer reads: [$got]"; }
  report $ok "$name"
}

# A failed run must exit by itself and say which step failed.
failed_step() { # <label>
  if [[ $INIT_RC -eq 0 || $INIT_RC -eq 124 ]]; then
    note "$1: exit $INIT_RC (0 = no error, 124 = hung)"
    return 1
  fi
  grep -qiE 'layout|cluster|status|node|bucket|key' <<<"$INIT_OUT" || {
    note "$1: the output does not name the failed step: $(tail -n 1 <<<"$INIT_OUT")"
    return 1
  }
}

check_t18() {
  local name="T18 edge 46 a failing step stops garage-init with a non-zero exit"
  local ok=1 before envf
  needs_garage "$name" || return

  before="$(snapshot)" || { ok=0; note "could not read the state through the admin API"; }
  envf="$(winpath "$WORK")/local-token.env"
  env_with "$LENV" "$envf" "GARAGE_ADMIN_TOKEN=$WRONG_ADMIN_TOKEN"
  run_init "$envf" -p "$DP" -f "$LC" -f "$ISO"
  failed_step "wrong admin token" || ok=0
  [[ "$(snapshot)" == "$before" ]] || { ok=0; note "a run with a wrong token changed the state"; }

  dp stop garage >/dev/null 2>&1
  run_init "$LENV" -p "$DP" -f "$LC" -f "$ISO"
  failed_step "garage stopped" || ok=0
  dp start garage >/dev/null 2>&1
  admin_ready || { ok=0; note "garage did not come back"; }
  [[ "$(snapshot)" == "$before" ]] || { ok=0; note "the state changed after garage was unreachable"; }
  report $ok "$name"
}

check_t19() {
  local name="T19 AC-008.11 the metrics endpoint needs GARAGE_METRICS_TOKEN"
  local ok=1 got pair token
  needs_garage "$name" || return

  got="$(curlc -o /dev/null -w '%{http_code}' http://garage:3903/metrics)"
  [[ "$got" == 401 || "$got" == 403 ]] || { ok=0; note "no token answered [$got]"; }
  for pair in "wrong:wrong-token" "admin:$ADMIN_TOKEN"; do
    token="${pair#*:}"
    got="$(curlc -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $token" http://garage:3903/metrics)"
    [[ "$got" == 401 || "$got" == 403 ]] || { ok=0; note "${pair%%:*} token answered [$got]"; }
  done
  got="$(curlc -w '\nstatus=%{http_code}' -H "Authorization: Bearer $METRICS_TOKEN" http://garage:3903/metrics)"
  grep -q "^status=200" <<<"$got" || { ok=0; note "metrics token answered [$(tail -n 1 <<<"$got")]"; }
  grep -q "^garage_" <<<"$got" || { ok=0; note "no garage_ metric lines"; }
  report $ok "$name"
}

# The old shape: the server's own config file on volumes of its own, set up by hand with the /garage CLI.
old_g() { docker exec "$OLD_G" /garage "$@" 2>/dev/null; }

check_t23() {
  local ok=1 node kout hand_id bucket_id got sout g meta_key data_key override senv wrong before gcid

  t23_static || ok=0

  GNET="$OLD_NET"
  docker network create "$OLD_NET" >/dev/null && docker volume create "$OLD_META" >/dev/null &&
    docker volume create "$OLD_DATA" >/dev/null &&
    docker run -d --name "$OLD_G" --network "$OLD_NET" --network-alias garage \
      -v "$(winpath "$GARAGE_BEFORE_TOML"):/etc/garage.toml:ro" \
      -v "$OLD_META:/var/lib/garage/meta" -v "$OLD_DATA:/var/lib/garage/data" \
      "$GARAGE_IMAGE" >/dev/null &&
    curlc --retry 30 --retry-delay 1 --retry-all-errors -o /dev/null http://garage:3900/ >/dev/null || {
    note "setup: the old-shape Garage did not start"
    report 0 "$T23_NAME"
    return
  }
  node="$(old_g node id -q | cut -d@ -f1)"
  old_g layout assign -z dc1 -c 1G "${node:0:16}" >/dev/null &&
    old_g layout apply --version 1 >/dev/null &&
    old_g bucket create "$BUCKET" >/dev/null &&
    old_g bucket create "$OTHER_BUCKET" >/dev/null &&
    kout="$(old_g key create staging-hand-key)" || {
    note "setup: layout, buckets or key failed"
    report 0 "$T23_NAME"
    return
  }
  hand_id="$(awk '/^Key ID:/ { print $3 }' <<<"$kout")"
  HAND_SECRET="$(awk '/^Secret key:/ { print $3 }' <<<"$kout" | tr -d '\r')"
  # More than the key should have: owner, a second bucket, createBucket; and website access on the bucket
  old_g bucket allow --read --write --owner "$BUCKET" --key "$hand_id" >/dev/null &&
    old_g bucket allow --read "$OTHER_BUCKET" --key "$hand_id" >/dev/null &&
    old_g key allow --create-bucket "$hand_id" >/dev/null &&
    old_g bucket website --allow "$BUCKET" >/dev/null || {
    note "setup: granting the extra rights failed"
    report 0 "$T23_NAME"
    return
  }
  bucket_id="$(old_g bucket info "$BUCKET" | awk '/^Bucket:/ { print $2 }' | tr -d '\r')"
  got="$(s3_code "$hand_id" "$HAND_SECRET" PUT "/$BUCKET/old/file.txt" stored-before-the-switch)"
  [[ "$got" == 200 && -n "$node" && -n "$bucket_id" ]] || {
    note "setup: could not store the old object (PUT [$got])"
    report 0 "$T23_NAME"
    return
  }
  got="$(s3_code "$hand_id" "$HAND_SECRET" GET "/$OTHER_BUCKET/any")"
  [[ "$got" == 404 ]] || { ok=0; note "setup: the key should read the second bucket before the switch [$got]"; }
  docker rm -f -v "$OLD_G" >/dev/null

  # The switch: our staging service on the same volumes
  sout="$(dcc "$SENV" -f "$SC" config 2>/dev/null)"
  g="$(mounts_of "$(service_block garage "$sout")")"
  meta_key="$(awk -F'|' '$1 == "volume" && $3 == "/var/lib/garage/meta" { print $2 }' <<<"$g")"
  data_key="$(awk -F'|' '$1 == "volume" && $3 == "/var/lib/garage/data" { print $2 }' <<<"$g")"
  if [[ -z "$meta_key" || -z "$data_key" ]]; then
    note "switch: compose.staging.yml has no garage service with meta and data volumes"
    report 0 "$T23_NAME"
    return
  fi
  override="$(winpath "$WORK")/switch.yml"
  cat >"$override" <<EOF
volumes:
  $meta_key:
    external: true
    name: $OLD_META
  $data_key:
    external: true
    name: $OLD_DATA
EOF
  senv="$(winpath "$WORK")/switch.env"
  env_with "$SENV" "$senv" "GARAGE_RPC_SECRET=$FIXTURE_RPC_SECRET" "FILE_STORAGE_ACCESS_KEY=$hand_id" \
    "FILE_STORAGE_SECRET_KEY=$HAND_SECRET"
  sout="$(dcc "$senv" -p "$DPS" -f "$SC" -f "$override" config 2>"$WORK/err")"
  if ! isolated "$sout" garage garage-init || ! up_garage "$senv" "$DPS" -f "$SC" -f "$override" || ! admin_ready; then
    note "switch: garage / garage-init did not come up on the old volumes"
    report 0 "$T23_NAME"
    return
  fi

  got="$(admin GET /v2/GetClusterLayout | json 'd.version + " " + d.roles.map(r => r.id).join(",")')"
  [[ "$got" == "1 $node" ]] || { ok=0; note "layout [$got], want version 1 on node $node"; }
  got="$(admin GET "/v2/GetBucketInfo?globalAlias=$BUCKET" | json 'd.id + " website=" + d.websiteAccess')"
  [[ "$got" == "$bucket_id website=false" ]] || { ok=0; note "bucket [$got], want the old id with website access off"; }
  got="$(admin GET "/v2/GetKeyInfo?id=$hand_id" | json 'd.accessKeyId + " " + d.name')"
  [[ "$got" == "$hand_id staging-hand-key" ]] || { ok=0; note "key [$got], want the hand-made one unchanged"; }
  got="$(key_rights "$hand_id")"
  [[ "$got" == "createBucket=false $BUCKET:RW" ]] || { ok=0; note "key rights [$got], want [createBucket=false $BUCKET:RW]"; }
  got="$(s3 "$hand_id" "$HAND_SECRET" "http://garage:3900/$BUCKET/old/file.txt")"
  [[ "$got" == "stored-before-the-switch" ]] || { ok=0; note "the file stored before the switch does not read: [$got]"; }
  got="$(anon_code "/$BUCKET/old/file.txt")"
  [[ "$got" == 403 ]] || { ok=0; note "unsigned GET answered [$got]"; }
  got="$(s3_code "$hand_id" "$HAND_SECRET" GET "/$OTHER_BUCKET/any")"
  [[ "$got" == 403 ]] || { ok=0; note "the key still reads the second bucket [$got]"; }
  for got in "$hand_id" "$OTHER_BUCKET" 'owner' 'create.?bucket' 'website'; do
    grep -qiE -- "$got" <<<"$INIT_OUT" || { ok=0; note "garage-init does not log '$got' among the removed rights"; }
  done

  # A wrong secret stops the run before it changes anything: give it something to remove first
  admin POST /v2/AllowBucketKey "{\"bucketId\":\"$bucket_id\",\"accessKeyId\":\"$hand_id\",\"permissions\":{\"owner\":true}}" >/dev/null
  admin POST "/v2/UpdateBucket?id=$bucket_id" '{"websiteAccess":{"enabled":true,"indexDocument":"index.html"}}' >/dev/null
  before="$(snapshot)" || { ok=0; note "could not read the state through the admin API"; }
  wrong="$(winpath "$WORK")/switch-wrong.env"
  env_with "$senv" "$wrong" "FILE_STORAGE_SECRET_KEY=$S3_WRONG_SECRET"
  run_init "$wrong" -p "$DPS" -f "$SC" -f "$override"
  [[ $INIT_RC -ne 0 && $INIT_RC -ne 124 ]] || { ok=0; note "secret mismatch: exit $INIT_RC (0 = no error, 124 = hung)"; }
  grep -q "FILE_STORAGE_SECRET_KEY" <<<"$INIT_OUT" || { ok=0; note "secret mismatch: FILE_STORAGE_SECRET_KEY not named"; }
  grep -qF -- "$hand_id" <<<"$INIT_OUT" || { ok=0; note "secret mismatch: the key id not named"; }
  no_password_in "$INIT_OUT" || { ok=0; note "secret mismatch: a secret is in the output"; }
  [[ "$(snapshot)" == "$before" ]] || { ok=0; note "secret mismatch: the run changed the state"; }

  gcid="$(dcc "$senv" -p "$DPS" -f "$SC" -f "$override" ps -a -q garage 2>/dev/null)"
  [[ -n "$gcid" ]] && ALL_OUTPUTS+=$'\n'"$(docker logs "$gcid" 2>&1)"
  report $ok "$T23_NAME"
}

# ---- run -------------------------------------------------------------------------------------------------------------
compose_version="$(docker compose version --short 2>/dev/null | tr -d 'v\r')"
IFS=. read -r compose_major compose_minor _ <<<"$compose_version"
if ! ((${compose_major:-0} > 2 || (${compose_major:-0} == 2 && ${compose_minor:-0} >= 24))); then
  echo "harness: Docker Compose >= 2.24 is needed (found '$compose_version'): the isolate fixture uses !reset"
  exit 2
fi

write_env_files

result() {
  if [[ "$FAILURES" -ne 0 ]]; then
    echo "KAN-249 data-plane$1: $FAILURES check(s) failed"
    exit 1
  fi
  echo "KAN-249 data-plane$1: all checks passed"
  exit 0
}

if [[ "$MODE" == static ]]; then
  check_t7
  check_t10
  check_t11
  check_t11_rule
  check_t14
  check_t20
  check_t21
  check_t22
  if t23_static; then ok23=1; else ok23=0; fi
  report $ok23 "$T23_NAME (static part: garage.toml reads the server's store)"
  check_t24
  check_t25
  result " (static)"
fi

if ! docker info >/dev/null 2>&1; then
  echo "harness: the docker daemon is not reachable; start Docker and run again"
  exit 2
fi
command -v node >/dev/null || { echo "harness: node is needed"; exit 2; }

check_t7
check_t10
check_t11
check_t11_rule
check_t14
check_t20
check_t21
check_t22
check_t24
check_t25
for image in "$CURL_IMAGE" "$GARAGE_IMAGE"; do
  docker image inspect "$image" >/dev/null 2>&1 || timeout 300 docker pull -q "$image" >/dev/null || exit 2
done
check_t13
check_t15
check_t16
check_t17
check_t18
check_t19
if [[ $GARAGE_UP -eq 1 ]]; then
  ALL_OUTPUTS+=$'\n'"$(dp logs garage garage-init 2>&1)"
fi
cleanup_project "$DP" # free its memory before the switch rehearsal
check_t23

# ---- container setup -------------------------------------------------------------------------------------------------
docker network create "$NET" >/dev/null || exit 2

docker run -d --name "$BARE" --network "$NET" \
  -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD="$SUPER_PW" \
  "$IMAGE" >/dev/null || exit 2

docker run -d --name "$V1" --network "$NET" \
  -v "$(cygpath -m "$SCRIPT" 2>/dev/null || echo "$SCRIPT"):/docker-entrypoint-initdb.d/10-tsolve-dbs.sh:ro" \
  -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD="$SUPER_PW" \
  -e PGUSER=postgres -e PGPASSWORD="$SUPER_PW" \
  -e DB_MIGRATION_USER="$OWNER_USER" -e DB_MIGRATION_PASSWORD="$OWNER_PW" \
  -e DB_NAME="$APP_DB" -e DB_USER="$APP_USER" -e DB_PASSWORD="$APP_PW" \
  -e KEYCLOAK_DB_NAME="$KC_DB" -e KEYCLOAK_DB_USER="$KC_USER" -e KEYCLOAK_DB_PASSWORD="$KC_PW" \
  -e JOBS_DB_NAME="$JOBS_DB" -e JOBS_DB_USER="$JOBS_USER" -e JOBS_DB_PASSWORD="$JOBS_PW" \
  -e REGISTRY_DB_NAME="$REG_DB" -e REGISTRY_DB_USER="$REG_USER" -e REGISTRY_DB_PASSWORD="$REG_PW" \
  "$IMAGE" >/dev/null || exit 2

docker run -d --name "$V2" --network "$NET" \
  -v "$(cygpath -m "$BEFORE_SCRIPT" 2>/dev/null || echo "$BEFORE_SCRIPT"):/docker-entrypoint-initdb.d/10-tsolve-dbs.sh:ro" \
  -e POSTGRES_USER=postgres -e POSTGRES_PASSWORD="$SUPER_PW" \
  -e DB_NAME="$APP_DB" -e DB_USER="$APP_USER" -e DB_PASSWORD="$APP_PW" \
  -e KEYCLOAK_DB_NAME="$KC_DB" -e KEYCLOAK_DB_USER="$KC_USER" -e KEYCLOAK_DB_PASSWORD="$KC_PW" \
  -e JOBS_DB_NAME="$JOBS_DB" -e JOBS_DB_USER="$JOBS_USER" -e JOBS_DB_PASSWORD="$JOBS_PW" \
  -e REGISTRY_DB_NAME="$REG_DB" -e REGISTRY_DB_USER="$REG_USER" -e REGISTRY_DB_PASSWORD="$REG_PW" \
  "$IMAGE" >/dev/null || exit 2

for ctr in "$BARE" "$V1" "$V2"; do
  if ! wait_ready "$ctr"; then
    echo "harness: $ctr did not become ready"
    docker logs "$ctr" 2>&1 | tail -n 5
    exit 2
  fi
done

ALL_OUTPUTS+=$'\n'"$(docker logs "$V1" 2>&1)"
ALL_OUTPUTS+=$'\n'"$(docker logs "$V2" 2>&1)"

# ---- T5 edge 73 ------------------------------------------------------------------------------------------------------
t5_ok=1
BARE_BEFORE="$(snap_all "$BARE")"
REQ_VARS=(
  PGUSER PGPASSWORD DB_MIGRATION_USER DB_MIGRATION_PASSWORD
  DB_NAME DB_USER DB_PASSWORD KEYCLOAK_DB_PASSWORD
  JOBS_DB_USER JOBS_DB_PASSWORD REGISTRY_DB_USER REGISTRY_DB_PASSWORD
)
for var in "${REQ_VARS[@]}"; do
  for mode in unset empty; do
    if [[ "$mode" == "unset" ]]; then
      out="$(run_db_init "$BARE" -u "$var")"
    else
      out="$(run_db_init "$BARE" -e "$var=")"
    fi
    rc=$?
    ALL_OUTPUTS+=$'\n'"$out"
    if [[ $rc -eq 0 ]] || ! grep -q "$var" <<<"$out" || ! no_password_in "$out"; then
      t5_ok=0
      note "[$var $mode]: rc=$rc, last line: $(tail -n 1 <<<"$out")"
    fi
  done
done
if [[ "$(snap_all "$BARE")" != "$BARE_BEFORE" ]]; then
  t5_ok=0
  note "a refused run modified pg_database or pg_authid"
fi
if [[ $t5_ok -eq 1 ]]; then
  pass "T5 edge 73 an empty required variable stops the script, names it and creates nothing"
else
  bad "T5 edge 73 an empty required variable stops the script, names it and creates nothing"
fi

# ---- T6 edge 74 ------------------------------------------------------------------------------------------------------
t6_ok=1
for pair in "$APP_DB:$APP_USER" "$KC_DB:$KC_USER" "$JOBS_DB:$JOBS_USER" "$REG_DB:$REG_USER"; do
  d="${pair%%:*}"
  u="${pair##*:}"
  docker exec "$V2" psql -U "$u" -d "$d" -v ON_ERROR_STOP=1 -q \
    -c "create table marker(v text); insert into marker values ('$d-row')" >/dev/null || {
    t6_ok=0
    note "could not seed marker in $d"
  }
done

out_t6="$(run_db_init "$V2")"
rc_t6=$?
ALL_OUTPUTS+=$'\n'"$out_t6"
if [[ $rc_t6 -ne 0 ]]; then
  t6_ok=0
  note "db-init on V2 failed (rc $rc_t6): $(tail -n 1 <<<"$out_t6")"
fi

V1_NORM="$(norm_state "$V1")"
V2_NORM="$(norm_state "$V2")"
# The one intended difference (KAN-255): a new DB_NAME belongs to the owner role, an existing one keeps DB_USER as its
# owner until the hand-over. Both rows are pinned; everything else must be equal.
V1_APP="$(grep "^$APP_DB|" <<<"$V1_NORM")"
if [[ "$V1_APP" != "$APP_DB|$OWNER_USER|"*"|{=T/$OWNER_USER,$OWNER_USER=CTc/$OWNER_USER,$APP_USER=c/$OWNER_USER}" ]]; then
  t6_ok=0
  note "V1 $APP_DB is not owned by $OWNER_USER with CONNECT for $APP_USER only: $V1_APP"
fi
V2_APP="$(awk -F'|' -v OFS='|' -v u="$APP_USER" '{ $2 = u; $7 = "{=T/" u "," u "=CTc/" u "}"; print }' <<<"$V1_APP")"
WANT_NORM="${V1_NORM/"$V1_APP"/$V2_APP}"
if [[ "$V2_NORM" != "$WANT_NORM" ]]; then
  t6_ok=0
  note "V2 normalised state differs from the expected one:"
  note "$(diff <(echo "$WANT_NORM") <(echo "$V2_NORM") | head -n 12)"
fi

for pair in "$APP_DB:$APP_USER:$APP_PW" "$KC_DB:$KC_USER:$KC_PW" "$JOBS_DB:$JOBS_USER:$JOBS_PW" "$REG_DB:$REG_USER:$REG_PW"; do
  IFS=: read -r d u pw <<<"$pair"
  got="$(psql_as "$V2" "$u" "$pw" "$d" "select v from marker" 2>&1)"
  if [[ "$got" != "$d-row" ]]; then
    t6_ok=0
    note "marker or password check failed on V2 $d as $u: $got"
  fi
done

if [[ "$(sql "$V2" postgres "select pg_has_role('$REG_USER','pg_read_all_stats','MEMBER')")" != "t" ]]; then
  t6_ok=0
  note "V2 $REG_USER is not a member of pg_read_all_stats"
fi

if [[ $t6_ok -eq 1 ]]; then
  pass "T6 edge 74 an existing volume ends like a new one, but keeps the owner of DB_NAME"
else
  bad "T6 edge 74 an existing volume ends like a new one, but keeps the owner of DB_NAME"
fi

# ---- T8 edge 75 ------------------------------------------------------------------------------------------------------
t8_ok=1
SNAP_V1="$(snap_all "$V1")"

out_t8a="$(run_db_init "$V1")"
rc_t8a=$?
ALL_OUTPUTS+=$'\n'"$out_t8a"
[[ $rc_t8a -eq 0 ]] || {
  t8_ok=0
  note "second run (same env) failed (rc $rc_t8a): $(tail -n 1 <<<"$out_t8a")"
}

out_t8b="$(run_db_init "$V1" \
  -e DB_MIGRATION_PASSWORD="$OWNER_PW2" \
  -e DB_PASSWORD="$APP_PW2" \
  -e KEYCLOAK_DB_PASSWORD="$KC_PW2" \
  -e JOBS_DB_PASSWORD="$JOBS_PW2" \
  -e REGISTRY_DB_PASSWORD="$REG_PW2")"
rc_t8b=$?
ALL_OUTPUTS+=$'\n'"$out_t8b"
[[ $rc_t8b -eq 0 ]] || {
  t8_ok=0
  note "second run (changed passwords) failed (rc $rc_t8b): $(tail -n 1 <<<"$out_t8b")"
}

[[ "$(snap_all "$V1")" == "$SNAP_V1" ]] || {
  t8_ok=0
  note "second run changed pg_database or pg_authid"
}

for pair in "postgres:$OWNER_USER:$OWNER_PW:$OWNER_PW2" \
  "$APP_DB:$APP_USER:$APP_PW:$APP_PW2" \
  "$KC_DB:$KC_USER:$KC_PW:$KC_PW2" \
  "$JOBS_DB:$JOBS_USER:$JOBS_PW:$JOBS_PW2" \
  "$REG_DB:$REG_USER:$REG_PW:$REG_PW2"; do
  IFS=: read -r d u pw1 pw2 <<<"$pair"
  [[ "$(psql_as "$V1" "$u" "$pw1" "$d" "select 1")" == "1" ]] || {
    t8_ok=0
    note "original password for $u on $d failed"
  }
  if psql_as "$V1" "$u" "$pw2" "$d" "select 1" >/dev/null 2>&1; then
    t8_ok=0
    note "changed password for $u on $d unexpectedly connected"
  fi
done

REG_ROLE_BEFORE="$(sql "$V1" postgres "select oid, rolpassword from pg_authid where rolname='$REG_USER'")"
sql "$V1" postgres "drop database if exists \"$REG_DB\"" >/dev/null
out_t8c="$(run_db_init "$V1")"
rc_t8c=$?
ALL_OUTPUTS+=$'\n'"$out_t8c"
reg_owner="$(sql "$V1" postgres "select pg_get_userbyid(datdba) from pg_database where datname='$REG_DB'")"
if [[ $rc_t8c -ne 0 ]] || [[ "$reg_owner" != "$REG_USER" ]]; then
  t8_ok=0
  note "partial state: rc=$rc_t8c, registry owner=[$reg_owner], want [$REG_USER]"
fi
if [[ "$(sql "$V1" postgres "select oid, rolpassword from pg_authid where rolname='$REG_USER'")" != "$REG_ROLE_BEFORE" ]]; then
  t8_ok=0
  note "partial state: registry role changed"
fi

if [[ "$(sql "$V1" postgres "select pg_has_role('$REG_USER','pg_read_all_stats','MEMBER')")" != "t" ]]; then
  t8_ok=0
  note "V1 $REG_USER is not a member of pg_read_all_stats"
fi

if [[ $t8_ok -eq 1 ]]; then
  pass "T8 edge 75 a second run, even with other passwords, changes nothing"
else
  bad "T8 edge 75 a second run, even with other passwords, changes nothing"
fi

# ---- T9 edge 14 ------------------------------------------------------------------------------------------------------
if no_password_in "$ALL_OUTPUTS"; then
  pass "T9 edge 14 no password appears in any output"
else
  bad "T9 edge 14 no password appears in any output"
fi

# ---- result ----------------------------------------------------------------------------------------------------------
result ""
