#!/usr/bin/env bash
# KAN-249 Task 1 PR 1: PostgreSQL data plane, db-init, and compose security checks (T5..T11).
# T1..T4 and T12 live in backend/src/test/java/vn/tsolve/platform/DataPlaneRolesIT.java.
#
# Run by hand (not in CI), Git Bash on Windows, Docker running:
#   MSYS_NO_PATHCONV=1 bash infra/tests/data-plane.test.sh
set -u -o pipefail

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

ALL_OUTPUTS=""
FAILURES=0
pass() { echo "ok   $1"; }
bad() {
  echo "FAIL $1"
  FAILURES=$((FAILURES + 1))
}
note() { printf '       %s\n' "$@"; }

cleanup() {
  docker rm -fv "$BARE" "$V1" "$V2" >/dev/null 2>&1
  docker network rm "$NET" >/dev/null 2>&1
  rm -rf "$WORK"
}
trap cleanup EXIT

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
    "$OWNER_PW2" "$APP_PW2" "$KC_PW2" "$JOBS_PW2" "$REG_PW2"; do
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
    f { print }
  ' <<<"$yaml"
}

# ---- T7, T10, T11: compose & env checks (no running Postgres needed) --------------------------------------------------
check_t7() {
  local wdir lenv senv lout lrc sout src svc ok=1
  wdir="$(cygpath -m "$WORK" 2>/dev/null || echo "$WORK")"
  lenv="$wdir/local.env"
  senv="$wdir/staging.env"
  local lc sc
  lc="$(cygpath -m "$LOCAL_COMPOSE" 2>/dev/null || echo "$LOCAL_COMPOSE")"
  sc="$(cygpath -m "$STAGING_COMPOSE" 2>/dev/null || echo "$STAGING_COMPOSE")"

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
JOBS_DB_NAME=$JOBS_DB
JOBS_DB_USER=$JOBS_USER
JOBS_DB_PASSWORD=$JOBS_PW
REGISTRY_DB_NAME=$REG_DB
REGISTRY_DB_USER=$REG_USER
REGISTRY_DB_PASSWORD=$REG_PW
REGISTRY_DB_URL=jdbc:postgresql://db:5432/$REG_DB
CATALOG_SECRET_KEY=test-catalog-key
REDIS_PASSWORD=r
GOOGLE_CLIENT_ID=g
GOOGLE_CLIENT_SECRET=g
OLLAMA_CHAT_MODEL=m
EOF
  cat >"$WORK/staging.env" <<EOF
TSOLVE_DOMAIN=example.test
TSOLVE_SITE_HOSTS=demo.example.test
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
JOBS_DB_NAME=$JOBS_DB
JOBS_DB_USER=$JOBS_USER
JOBS_DB_PASSWORD=$JOBS_PW
REGISTRY_DB_NAME=$REG_DB
REGISTRY_DB_USER=$REG_USER
REGISTRY_DB_PASSWORD=$REG_PW
REGISTRY_DB_URL=jdbc:postgresql://db:5432/$REG_DB
CATALOG_SECRET_KEY=test-catalog-key
REDIS_PASSWORD=r
GOOGLE_CLIENT_ID=g
GOOGLE_CLIENT_SECRET=g
OLLAMA_CHAT_MODEL=m
EOF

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
    for dep_svc in keycloak backend worker; do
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
      if [[ "$val" == '""' || "$val" == "''" ]]; then
        continue
      fi
      val="${val%\"}"
      val="${val#\"}"
      val="${val%\'}"
      val="${val#\'}"
      if [[ ! "$val" =~ ^\$\{[A-Za-z0-9_]+(:\?[^}]*)?\}$ ]]; then
        note "$label: credential line not \${VAR}, \${VAR:?...}, or \"\": $line"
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

if ! docker info >/dev/null 2>&1; then
  echo "harness: the docker daemon is not reachable; start Docker and run again"
  exit 2
fi

check_t7
check_t10
check_t11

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
if [[ "$FAILURES" -ne 0 ]]; then
  echo "KAN-249 data-plane: $FAILURES check(s) failed"
  exit 1
fi
echo "KAN-249 data-plane: all checks passed"
