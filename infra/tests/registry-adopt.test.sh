#!/usr/bin/env bash
# KAN-252 Task 4a-2: infra/scripts/registry-adopt-workspace.sh adopts bluefin into the Tenant Registry DB.
# Check names start with the id A1..A20; S1, S2 are infra/scripts/seed-first-admin.sh.
#
#   A1 edge 14               refuses without a required variable (or with an invalid one), names it, writes nothing
#   A2 AC-001.15 AC-001.24   writes the bluefin row with an encrypted password and prints no password
#   A3 edge 77               a second run with the same values changes nothing
#   A4 edge 78               an existing row with other values is refused, the field named, nothing changed
#   A5 edge 79               a tenant row copies both Jira columns, the cloud id lower-case, or neither
#   A6 edge 79               an empty tenant workspace table gives no Jira site and one line saying so
#   A7 AC-001.17 AC-001.19   adopting creates nothing else and copies no business data
#   A8 edge 14               no secret on any docker command line or in any output
#   A9 edge 78               a tenant workspace_id other than TSOLVE_DEMO_WORKSPACE_ID is refused, nothing written
#   A10 BUG-414              schema_version holds the newest non-runAlways changeset, never 053-platform-tenant-guard-policies
# After the KAN-255 hand-over (the owner role owns the tables, the row guard applies to DB_USER):
#   A11 AC-001.30            adopt still copies the Jira site, and a rerun changes nothing
#   A12 AC-001.30            a tenant_identity of another Workspace is refused, nothing written
#   S1  AC-001.30            seed-first-admin creates the ADMIN account, and a rerun changes nothing
#   S2  AC-001.30            seed-first-admin with another Workspace id is refused by the row guard
# A new server (KAN-255): DB_NAME made by the real init script, owned by the owner role, not yet migrated:
#   A13 BUG-434 AC-001.28    adopt bootstraps the fresh database (TenantBootstrapCli) and writes the Registry row
#   A14 edge 77              a rerun says already adopted and changes nothing
#   A15 edge 122             a bootstrap that stopped before the identity row finishes on a rerun
#   A16 edge 123             another tenant_identity is refused, no Registry row
#   A17 BUG-434              DB_USER owns an unmigrated database: refused, pointing to the hand-over
#   A18 edge 14              a fresh database without DB_MIGRATION_USER is refused, the variable named
#   A19 edge 14              no secret on argv or in output; the CLI gets its values as -e NAME only
#   A20 edge 14              an unfinished DB_NAME of a third owner is refused, nothing written
#
# Run by hand (not in CI), Git Bash on Windows, Docker running:
#   MSYS_NO_PATHCONV=1 bash infra/tests/registry-adopt.test.sh
set -u -o pipefail
export MSYS_NO_PATHCONV=1

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
INFRA="$(cd "$HERE/.." && pwd)"
REPO_ROOT="$(cd "$INFRA/.." && pwd)"
SCRIPT="$INFRA/scripts/registry-adopt-workspace.sh"
COMPOSE_FIXTURE="$HERE/fixtures/registry-adopt.compose.yml"
C001_SQL="$REPO_ROOT/backend/src/main/resources/db/changelog/catalog/C001-registry-tenant-workspace.sql"
C002_SQL="$REPO_ROOT/backend/src/main/resources/db/changelog/catalog/C002-registry-workspace-email.sql"
C003_SQL="$REPO_ROOT/backend/src/main/resources/db/changelog/catalog/C003-registry-company-name.sql"
MASTER_XML="$REPO_ROOT/backend/src/main/resources/db/changelog/db.changelog-master.xml"
CHANGES="$REPO_ROOT/backend/src/main/resources/db/changelog/changes"
GUARD_SQL="$CHANGES/053-platform-tenant-guard-policies.sql"
SEED_SCRIPT="$INFRA/scripts/seed-first-admin.sh"

JAR_PATH=""
for candidate in "$REPO_ROOT"/backend/target/t-solve-backend-*.jar; do
  if [[ -f "$candidate" && "$candidate" != *.original ]]; then
    JAR_PATH="$candidate"
    break
  fi
done
if [[ -z "$JAR_PATH" ]]; then
  echo "harness: build the jar first (no jar in backend/target/t-solve-backend-*.jar)"
  exit 2
fi

if ! docker info >/dev/null 2>&1; then
  echo "harness: the docker daemon is not reachable; start Docker and run again"
  exit 2
fi

SUFFIX="$$-$RANDOM"
export COMPOSE_PROJECT_NAME="regadopttest-$SUFFIX"
WORK="$(mktemp -d)"
WORK_M="$(cygpath -m "$WORK" 2>/dev/null || echo "$WORK")"
COMPOSE_M="$(cygpath -m "$COMPOSE_FIXTURE" 2>/dev/null || echo "$COMPOSE_FIXTURE")"
export BACKEND_JAR="$(cygpath -m "$JAR_PATH" 2>/dev/null || echo "$JAR_PATH")"

SHIM_DIR="$WORK/bin"
ARGV_LOG="$WORK/docker-argv.log"
mkdir -p "$SHIM_DIR"
: >"$ARGV_LOG"
REAL_DOCKER="$(command -v docker)"

cat >"$SHIM_DIR/docker" <<EOF
#!/usr/bin/env bash
{
  printf 'CMD:'
  for a in "\$@"; do
    printf ' [%s]' "\$a"
  done
  printf '\n'
} >>"$ARGV_LOG"
exec "$REAL_DOCKER" "\$@"
EOF
chmod +x "$SHIM_DIR/docker"
export PATH="$SHIM_DIR:$PATH"

SUPER_PW="su-$RANDOM-$RANDOM-$RANDOM"
APP_PW="app-$RANDOM-$RANDOM-$RANDOM"
REG_PW="reg-$RANDOM-$RANDOM-$RANDOM"
CATALOG_KEY="$(head -c 32 /dev/urandom | base64 | tr -d '\r\n')"
SHORT_KEY="$(head -c 16 /dev/urandom | base64 | tr -d '\r\n')"

WS_ID="11111111-1111-4111-8111-111111111111"
OTHER_WS_ID="99999999-9999-4999-8999-999999999999"
ORG_ID="22222222-2222-4222-8222-222222222222"
SLUG="bluefin"
GOOGLE_DOMAIN_MIXED="BlueFin.Example.Test"
GOOGLE_DOMAIN_LOWER="bluefin.example.test"
DB_NAME="tsolve_bluefin"
DB_USER="tsolve_bluefin_app"
REG_DB="tsolve_staging_registry"
REG_USER="tsolve_registry"
SVC_TOKEN_MARKER="tok-marker-$RANDOM-$RANDOM"
COMPANY_MARKER="Bluefin Co $RANDOM"
OWNER_ROLE="tsolve_test_owner"
OWNER_PW="own-$RANDOM-$RANDOM-$RANDOM"

ENV_FILE="$WORK/test.env"
ENV_FILE_M="$WORK_M/test.env"
write_env_file() {
  local target="$1"
  cat >"$target" <<EOF
TSOLVE_DEMO_WORKSPACE_ID=$WS_ID
TSOLVE_DEMO_SLUG=$SLUG
TSOLVE_DEMO_GOOGLE_DOMAIN=$GOOGLE_DOMAIN_MIXED
TSOLVE_DEMO_ORG_ID=$ORG_ID
DB_NAME=$DB_NAME
DB_USER=$DB_USER
DB_PASSWORD=$APP_PW
CATALOG_SECRET_KEY=$CATALOG_KEY
REGISTRY_DB_NAME=$REG_DB
REGISTRY_DB_USER=$REG_USER
REGISTRY_DB_PASSWORD=$REG_PW
POSTGRES_PASSWORD=$SUPER_PW
DB_MIGRATION_USER=$OWNER_ROLE
DB_MIGRATION_PASSWORD=$OWNER_PW
EOF
}
write_env_file "$ENV_FILE"

ALL_OUTPUTS=""
STORED_V1_VALUES=()
FAILURES=0
pass() { echo "ok   $1"; }
bad() {
  echo "FAIL $1"
  FAILURES=$((FAILURES + 1))
}
note() { printf '       %s\n' "$@"; }

cleanup() {
  TSOLVE_ENV_FILE="$ENV_FILE_M" "$REAL_DOCKER" compose -f "$COMPOSE_M" --env-file "$ENV_FILE_M" down -v >/dev/null 2>&1 || true
  rm -rf "$WORK"
}
trap cleanup EXIT

# ---- helpers ---------------------------------------------------------------------------------------------------------
dc() {
  TSOLVE_ENV_FILE="$ENV_FILE_M" "$REAL_DOCKER" compose -f "$COMPOSE_M" --env-file "$ENV_FILE_M" "$@"
}

sql_su() {
  dc exec -T db psql -U postgres -d "$1" -v ON_ERROR_STOP=1 -Atq -c "$2" 2>&1
}

sql_reg() {
  dc exec -T db psql -U "$REG_USER" -d "$REG_DB" -v ON_ERROR_STOP=1 -Atq -c "$1" 2>&1
}

sql_tenant() {
  dc exec -T db psql -U "$DB_USER" -d "$DB_NAME" -v ON_ERROR_STOP=1 -Atq -c "$1" 2>&1
}

no_secrets_in() {
  local text="$1" s
  for s in "$APP_PW" "$CATALOG_KEY" "$REG_PW" "$SUPER_PW" "$SVC_TOKEN_MARKER" "$SHORT_KEY" "$OWNER_PW"; do
    if [[ -n "$s" ]] && grep -qF -- "$s" <<<"$text"; then
      return 1
    fi
  done
  for s in "${STORED_V1_VALUES[@]+"${STORED_V1_VALUES[@]}"}"; do
    if [[ -n "$s" ]] && grep -qF -- "$s" <<<"$text"; then
      return 1
    fi
  done
  return 0
}

safe_tail() {
  local last
  last="$(tail -n 1 <<<"$1")"
  if no_secrets_in "$last"; then
    echo "$last"
  else
    echo "<redacted: secret detected in output>"
  fi
}

run_script() {
  local envf="${1:-$ENV_FILE_M}"
  shift || true
  if [[ ! -f "$SCRIPT" ]]; then
    echo "harness: $SCRIPT does not exist"
    return 127
  fi
  local out rc
  out="$(env "$@" TSOLVE_COMPOSE_FILE="$COMPOSE_M" TSOLVE_ENV_FILE="$envf" bash "$SCRIPT" 2>&1)"
  rc=$?
  ALL_OUTPUTS+=$'\n'"$out"
  printf '%s' "$out"
  return $rc
}

reset_state() {
  sql_reg "TRUNCATE TABLE workspace_email, tenant_workspace CASCADE;" >/dev/null
  sql_tenant "DELETE FROM workspace; DELETE FROM databasechangelog;" >/dev/null
  sql_tenant "
    INSERT INTO databasechangelog (id, author, filename, dateexecuted, orderexecuted, exectype) VALUES
      ('001-init-core-schema', 'core', 'db/changelog/changes/001-init-core-schema.sql', now(), 1, 'EXECUTED'),
      ('035-workspace-info', 'workspace', 'db/changelog/changes/035-workspace-info.sql', now(), 2, 'EXECUTED'),
      ('042-workspace-jira-cloud-id', 'workspace', 'db/changelog/changes/042-workspace-jira-cloud-id.sql', now(), 3, 'EXECUTED'),
      ('053-platform-tenant-guard-policies', 'platform', 'db/changelog/db.changelog-master.xml', now(), 4, 'EXECUTED');
  " >/dev/null
}

seed_tenant_workspace() {
  local jira_url="${1:-}" jira_cloud="${2:-}"
  sql_tenant "DELETE FROM workspace;" >/dev/null
  if [[ -z "$jira_url" && -z "$jira_cloud" ]]; then
    sql_tenant "
      INSERT INTO workspace (workspace_id, company_name, sign_in_provider, jira_site_address, service_account_api_token, singleton, jira_cloud_id)
      VALUES ('$WS_ID', '$COMPANY_MARKER', 'GOOGLE', NULL, '$SVC_TOKEN_MARKER', TRUE, NULL);
    " >/dev/null
  elif [[ -n "$jira_url" && -z "$jira_cloud" ]]; then
    sql_tenant "
      INSERT INTO workspace (workspace_id, company_name, sign_in_provider, jira_site_address, service_account_api_token, singleton, jira_cloud_id)
      VALUES ('$WS_ID', '$COMPANY_MARKER', 'GOOGLE', '$jira_url', '$SVC_TOKEN_MARKER', TRUE, NULL);
    " >/dev/null
  elif [[ -z "$jira_url" && -n "$jira_cloud" ]]; then
    sql_tenant "
      INSERT INTO workspace (workspace_id, company_name, sign_in_provider, jira_site_address, service_account_api_token, singleton, jira_cloud_id)
      VALUES ('$WS_ID', '$COMPANY_MARKER', 'GOOGLE', NULL, '$SVC_TOKEN_MARKER', TRUE, '$jira_cloud');
    " >/dev/null
  else
    sql_tenant "
      INSERT INTO workspace (workspace_id, company_name, sign_in_provider, jira_site_address, service_account_api_token, singleton, jira_cloud_id)
      VALUES ('$WS_ID', '$COMPANY_MARKER', 'GOOGLE', '$jira_url', '$SVC_TOKEN_MARKER', TRUE, '$jira_cloud');
    " >/dev/null
  fi
}

snap_registry_row() {
  sql_reg "
    SELECT workspace_id, site_name, status, db_name, db_user, db_password, schema_version,
           coalesce(jira_site_url, '<NULL>'), coalesce(jira_cloud_id, '<NULL>'),
           google_domain, coalesce(keycloak_organization_id, '<NULL>'),
           created_at, updated_at
    FROM tenant_workspace
    WHERE workspace_id = '${1:-$WS_ID}';
  "
}

capture_stored_v1() {
  local v
  v="$(sql_reg "SELECT db_password FROM tenant_workspace WHERE workspace_id = '${1:-$WS_ID}';")"
  if [[ -n "$v" ]]; then
    STORED_V1_VALUES+=("$v")
  fi
  printf '%s' "$v"
}

decrypt_check() {
  local ws="$1" stored="$2"
  dc exec -T \
    -e "DECRYPT_WORKSPACE_ID=$ws" \
    -e "STORED_DB_PASSWORD=$stored" \
    backend java /app/DecryptV1.java >/dev/null 2>&1
}

# ---- setup containers ------------------------------------------------------------------------------------------------
dc up -d >/dev/null 2>&1 || {
  echo "harness: failed to start test containers"
  exit 2
}

ready=0
for _ in $(seq 1 200); do
  if dc exec -T db pg_isready -h 127.0.0.1 -U postgres >/dev/null 2>&1; then
    ready=1
    break
  fi
done
if [[ $ready -ne 1 ]]; then
  echo "harness: db container did not become ready"
  exit 2
fi

sql_su postgres "CREATE ROLE \"$DB_USER\" LOGIN PASSWORD '$APP_PW';" >/dev/null || exit 2
sql_su postgres "CREATE DATABASE \"$DB_NAME\" OWNER \"$DB_USER\";" >/dev/null || exit 2
sql_su postgres "CREATE ROLE \"$REG_USER\" LOGIN PASSWORD '$REG_PW';" >/dev/null || exit 2
sql_su postgres "CREATE DATABASE \"$REG_DB\" OWNER \"$REG_USER\";" >/dev/null || exit 2

dc exec -T db psql -U "$REG_USER" -d "$REG_DB" -v ON_ERROR_STOP=1 -q <"$C001_SQL" >/dev/null || exit 2
dc exec -T db psql -U "$REG_USER" -d "$REG_DB" -v ON_ERROR_STOP=1 -q <"$C002_SQL" >/dev/null || exit 2
dc exec -T db psql -U "$REG_USER" -d "$REG_DB" -v ON_ERROR_STOP=1 -q <"$C003_SQL" >/dev/null || exit 2

sql_tenant "
  CREATE TABLE databasechangelog (
    id VARCHAR(255) NOT NULL,
    author VARCHAR(255) NOT NULL,
    filename VARCHAR(255) NOT NULL,
    dateexecuted TIMESTAMP NOT NULL,
    orderexecuted INT NOT NULL,
    exectype VARCHAR(10) NOT NULL,
    md5sum VARCHAR(35),
    description VARCHAR(255),
    comments VARCHAR(255),
    tag VARCHAR(255),
    liquibase VARCHAR(20),
    contexts VARCHAR(255),
    labels VARCHAR(255),
    deployment_id VARCHAR(10)
  );
  CREATE TABLE workspace (
    workspace_id              UUID         PRIMARY KEY,
    company_name              VARCHAR(150) NOT NULL,
    sign_in_provider          VARCHAR(30)  NOT NULL,
    jira_site_address         VARCHAR(255),
    service_account_email     VARCHAR(254),
    service_account_api_token TEXT,
    token_expiry_date         DATE,
    singleton                 BOOLEAN      NOT NULL DEFAULT TRUE,
    jira_cloud_id             VARCHAR(36),
    CONSTRAINT uq_workspace_singleton UNIQUE (singleton),
    CONSTRAINT ck_workspace_singleton CHECK (singleton)
  );
" >/dev/null || exit 2
dc exec -T db psql -U "$DB_USER" -d "$DB_NAME" -v ON_ERROR_STOP=1 -q <"$CHANGES/051-platform-tenant-identity.sql" >/dev/null || exit 2

reset_state

# ---- A1 edge 14 ------------------------------------------------------------------------------------------------------
a1_ok=1
for var in TSOLVE_DEMO_WORKSPACE_ID TSOLVE_DEMO_SLUG TSOLVE_DEMO_GOOGLE_DOMAIN TSOLVE_DEMO_ORG_ID \
  DB_NAME DB_USER DB_PASSWORD CATALOG_SECRET_KEY REGISTRY_DB_USER; do
  # missing
  grep -v "^$var=" "$ENV_FILE" >"$WORK/a1.env"
  out="$(run_script "$WORK_M/a1.env" -u "$var")"
  rc=$?
  if [[ $rc -eq 0 ]] || ! grep -q "$var" <<<"$out" || ! no_secrets_in "$out"; then
    a1_ok=0
    note "A1 missing $var: rc=$rc, last line: $(safe_tail "$out")"
  fi
  # blank
  sed "s|^$var=.*|$var=|" "$ENV_FILE" >"$WORK/a1.env"
  out="$(run_script "$WORK_M/a1.env" -u "$var")"
  rc=$?
  if [[ $rc -eq 0 ]] || ! grep -q "$var" <<<"$out" || ! no_secrets_in "$out"; then
    a1_ok=0
    note "A1 blank $var: rc=$rc, last line: $(safe_tail "$out")"
  fi
done

# invalid workspace id
sed "s|^TSOLVE_DEMO_WORKSPACE_ID=.*|TSOLVE_DEMO_WORKSPACE_ID=not-a-uuid|" "$ENV_FILE" >"$WORK/a1.env"
out="$(run_script "$WORK_M/a1.env" -u TSOLVE_DEMO_WORKSPACE_ID)"
rc=$?
if [[ $rc -eq 0 ]] || ! grep -q "TSOLVE_DEMO_WORKSPACE_ID" <<<"$out" || ! no_secrets_in "$out"; then
  a1_ok=0
  note "A1 invalid UUID: rc=$rc, last line: $(safe_tail "$out")"
fi

# invalid slug (label rule)
sed "s|^TSOLVE_DEMO_SLUG=.*|TSOLVE_DEMO_SLUG=Blue_Fin|" "$ENV_FILE" >"$WORK/a1.env"
out="$(run_script "$WORK_M/a1.env" -u TSOLVE_DEMO_SLUG)"
rc=$?
if [[ $rc -eq 0 ]] || ! grep -q "TSOLVE_DEMO_SLUG" <<<"$out" || ! no_secrets_in "$out"; then
  a1_ok=0
  note "A1 invalid slug Blue_Fin: rc=$rc, last line: $(safe_tail "$out")"
fi

# invalid 16-byte key (recreate backend container with it)
sed "s|^CATALOG_SECRET_KEY=.*|CATALOG_SECRET_KEY=$SHORT_KEY|" "$ENV_FILE" >"$WORK/a1-badkey.env"
TSOLVE_ENV_FILE="$WORK_M/a1-badkey.env" "$REAL_DOCKER" compose -f "$COMPOSE_M" --env-file "$WORK_M/a1-badkey.env" up -d backend >/dev/null 2>&1
out="$(run_script "$WORK_M/a1-badkey.env" -u CATALOG_SECRET_KEY)"
rc=$?
if [[ $rc -eq 0 ]] || ! grep -q "CATALOG_SECRET_KEY" <<<"$out" || ! no_secrets_in "$out"; then
  a1_ok=0
  note "A1 invalid 16-byte CATALOG_SECRET_KEY: rc=$rc, last line: $(safe_tail "$out")"
fi
dc up -d backend >/dev/null 2>&1

if [[ "$(sql_reg "SELECT count(*) FROM tenant_workspace;")" != "0" ]] ||
   [[ "$(sql_reg "SELECT count(*) FROM workspace_email;")" != "0" ]]; then
  a1_ok=0
  note "A1 refused runs wrote rows"
fi

if [[ $a1_ok -eq 1 ]]; then
  pass "A1 edge 14 refuses without a required variable (or with an invalid one), names it, writes nothing"
else
  bad "A1 edge 14 refuses without a required variable (or with an invalid one), names it, writes nothing"
fi

# ---- A2 AC-001.15 AC-001.24 ------------------------------------------------------------------------------------------
reset_state
seed_tenant_workspace "" ""
A2_LOG_START="$(wc -l <"$ARGV_LOG")"
OUT_A2="$(run_script)"
rc_a2=$?
a2_ok=1
if [[ $rc_a2 -ne 0 ]]; then
  a2_ok=0
  note "A2 rc=$rc_a2, last line: $(safe_tail "$OUT_A2")"
fi

stored_pw="$(capture_stored_v1)"
row_a2="$(sql_reg "SELECT status || '|' || site_name || '|' || db_name || '|' || db_user || '|' || google_domain || '|' || keycloak_organization_id || '|' || schema_version || '|' || (created_at IS NOT NULL) || '|' || (updated_at IS NOT NULL) FROM tenant_workspace WHERE workspace_id = '$WS_ID';")"
expected_a2="ACTIVE|$SLUG|$DB_NAME|$DB_USER|$GOOGLE_DOMAIN_LOWER|$ORG_ID|042-workspace-jira-cloud-id|true|true"
if [[ "$row_a2" != "$expected_a2" ]]; then
  a2_ok=0
  note "A2 row=[$row_a2], want=[$expected_a2]"
fi

if [[ "$(wc -l <<<"$stored_pw")" -ne 1 || "$stored_pw" != v1:* || "$stored_pw" == "$APP_PW" ]] ||
   grep -q "JAVA_TOOL_OPTIONS" <<<"$stored_pw"; then
  a2_ok=0
  note "A2 stored db_password format invalid (must be single v1: line without JAVA_TOOL_OPTIONS)"
fi

if ! decrypt_check "$WS_ID" "$stored_pw"; then
  a2_ok=0
  note "A2 DecryptV1 failed for $WS_ID"
fi
if decrypt_check "$OTHER_WS_ID" "$stored_pw"; then
  a2_ok=0
  note "A2 DecryptV1 unexpectedly succeeded for other workspace id"
fi
if ! no_secrets_in "$OUT_A2"; then
  a2_ok=0
  note "A2 output contains a secret"
fi
# Q6 -> A: Registry write uses REGISTRY_DB_USER, not postgres
a2_argv="$(tail -n +"$((A2_LOG_START + 1))" "$ARGV_LOG")"
if ! grep -q "\[$REG_USER\]" <<<"$a2_argv"; then
  a2_ok=0
  note "A2 docker log did not show REGISTRY_DB_USER ($REG_USER) for Registry write"
fi

if [[ $a2_ok -eq 1 ]]; then
  pass "A2 AC-001.15 AC-001.24 writes the bluefin row with an encrypted password and prints no password"
else
  bad "A2 AC-001.15 AC-001.24 writes the bluefin row with an encrypted password and prints no password"
fi

# ---- A2b AC-001.35 ---------------------------------------------------------------------------------------------------
# Q1 -> A: company_name is the site slug (the same value as the backfill), never the tenant company name.
a2b_ok=1
company_a2b="$(sql_reg "SELECT company_name || '|' || (first_admin_account_id IS NULL) FROM tenant_workspace WHERE workspace_id = '$WS_ID';")"
if [[ "$company_a2b" != "$SLUG|true" ]]; then
  a2b_ok=0
  note "A2b company_name|first_admin_account_id is null=[$company_a2b], want=[$SLUG|true]"
fi
out="$(run_script)"
rc=$?
company_a2b_again="$(sql_reg "SELECT company_name FROM tenant_workspace WHERE workspace_id = '$WS_ID';")"
if [[ $rc -ne 0 ]] || [[ "$company_a2b_again" != "$SLUG" ]] || ! no_secrets_in "$out"; then
  a2b_ok=0
  note "A2b rerun: rc=$rc or company_name=[$company_a2b_again] changed, want=[$SLUG]"
fi

if [[ $a2b_ok -eq 1 ]]; then
  pass "A2b AC-001.35 adopt writes company_name (the site slug) and leaves first_admin_account_id empty"
else
  bad "A2b AC-001.35 adopt writes company_name (the site slug) and leaves first_admin_account_id empty"
fi

# ---- A3 edge 77 ------------------------------------------------------------------------------------------------------
a3_ok=1
SNAP_A3="$(snap_registry_row)"
sed "s|^TSOLVE_DEMO_GOOGLE_DOMAIN=.*|TSOLVE_DEMO_GOOGLE_DOMAIN=BLUEFIN.EXAMPLE.TEST|" "$ENV_FILE" >"$WORK/a3.env"
out="$(run_script "$WORK_M/a3.env")"
rc=$?
if [[ $rc -ne 0 ]] || [[ "$(snap_registry_row)" != "$SNAP_A3" ]] || ! no_secrets_in "$out"; then
  a3_ok=0
  note "A3 rerun (upper-case domain): rc=$rc or row changed or secret printed"
fi

# Q4 -> A: new tenant changeset + different db_user on Registry row -> still exit 0, row byte-identical
sql_tenant "INSERT INTO databasechangelog (id, author, filename, dateexecuted, orderexecuted, exectype) VALUES ('055-new-change', 'core', 'db/changelog/changes/055-new-change.sql', now(), 5, 'EXECUTED');" >/dev/null
sql_reg "UPDATE tenant_workspace SET db_user = 'other_db_user' WHERE workspace_id = '$WS_ID';" >/dev/null
SNAP_A3_Q4="$(snap_registry_row)"
out="$(run_script)"
rc=$?
if [[ $rc -ne 0 ]] || [[ "$(snap_registry_row)" != "$SNAP_A3_Q4" ]] || ! no_secrets_in "$out"; then
  a3_ok=0
  note "A3 rerun (new changeset + changed db_user): rc=$rc or row changed or secret printed"
fi
if [[ "$(sql_reg "SELECT count(*) FROM tenant_workspace;")" != "1" ]] ||
   [[ "$(sql_reg "SELECT count(*) FROM workspace_email;")" != "0" ]]; then
  a3_ok=0
  note "A3 row counts wrong"
fi

if [[ $a3_ok -eq 1 ]]; then
  pass "A3 edge 77 a second run with the same values changes nothing"
else
  bad "A3 edge 77 a second run with the same values changes nothing"
fi

# ---- A4 edge 78 ------------------------------------------------------------------------------------------------------
a4_ok=1
reset_state
seed_tenant_workspace "https://bluefin.atlassian.net" "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
run_script >/dev/null
capture_stored_v1 >/dev/null

for case in \
  "site_name|TSOLVE_DEMO_SLUG|other-slug" \
  "google_domain|TSOLVE_DEMO_GOOGLE_DOMAIN|other.example.test" \
  "keycloak_organization_id|TSOLVE_DEMO_ORG_ID|33333333-3333-4333-8333-333333333333" \
  "db_name|DB_NAME|other_db"; do
  col="${case%%|*}"
  rest="${case#*|}"
  var="${rest%%|*}"
  val="${rest#*|}"
  snap="$(snap_registry_row)"
  sed "s|^$var=.*|$var=$val|" "$ENV_FILE" >"$WORK/a4.env"
  out="$(run_script "$WORK_M/a4.env")"
  rc=$?
  if [[ $rc -eq 0 ]] || { ! grep -q "$col" <<<"$out" && ! grep -q "$var" <<<"$out"; } ||
     [[ "$(snap_registry_row)" != "$snap" ]] || ! no_secrets_in "$out"; then
    a4_ok=0
    note "A4 mismatch $col: rc=$rc, last line: $(safe_tail "$out")"
  fi
done

# Jira mismatch: Registry row has no Jira site, tenant row has one (Q4 -> A)
sql_reg "UPDATE tenant_workspace SET jira_site_url = NULL, jira_cloud_id = NULL WHERE workspace_id = '$WS_ID';" >/dev/null
snap="$(snap_registry_row)"
out="$(run_script)"
rc=$?
if [[ $rc -eq 0 ]] || { ! grep -q "jira_site_url" <<<"$out" && ! grep -q "jira_cloud_id" <<<"$out"; } ||
   [[ "$(snap_registry_row)" != "$snap" ]] || ! no_secrets_in "$out"; then
  a4_ok=0
  note "A4 mismatch jira_site_url (Registry NULL, tenant set): rc=$rc, last line: $(safe_tail "$out")"
fi

if [[ $a4_ok -eq 1 ]]; then
  pass "A4 edge 78 an existing row with other values is refused, the field named, nothing changed"
else
  bad "A4 edge 78 an existing row with other values is refused, the field named, nothing changed"
fi

# ---- A5 edge 79 ------------------------------------------------------------------------------------------------------
a5_ok=1
# (a) both set, upper-case cloud id -> lower-cased
reset_state
seed_tenant_workspace "https://bluefin.atlassian.net" "ABCDEF12-3456-7890-ABCD-EF1234567890"
out="$(run_script)"
rc=$?
capture_stored_v1 >/dev/null
jira_a="$(sql_reg "SELECT coalesce(jira_site_url,'<NULL>') || '|' || coalesce(jira_cloud_id,'<NULL>') FROM tenant_workspace WHERE workspace_id = '$WS_ID';")"
if [[ $rc -ne 0 || "$jira_a" != "https://bluefin.atlassian.net|abcdef12-3456-7890-abcd-ef1234567890" ]]; then
  a5_ok=0
  note "A5(a): rc=$rc, jira=[$jira_a]"
fi

# (b) address only -> both NULL
reset_state
seed_tenant_workspace "https://bluefin.atlassian.net" ""
out="$(run_script)"
rc=$?
capture_stored_v1 >/dev/null
jira_b="$(sql_reg "SELECT coalesce(jira_site_url,'<NULL>') || '|' || coalesce(jira_cloud_id,'<NULL>') FROM tenant_workspace WHERE workspace_id = '$WS_ID';")"
if [[ $rc -ne 0 || "$jira_b" != "<NULL>|<NULL>" ]]; then
  a5_ok=0
  note "A5(b): rc=$rc, jira=[$jira_b]"
fi

# (c) cloud id only -> both NULL
reset_state
seed_tenant_workspace "" "ABCDEF12-3456-7890-ABCD-EF1234567890"
out="$(run_script)"
rc=$?
capture_stored_v1 >/dev/null
jira_c="$(sql_reg "SELECT coalesce(jira_site_url,'<NULL>') || '|' || coalesce(jira_cloud_id,'<NULL>') FROM tenant_workspace WHERE workspace_id = '$WS_ID';")"
if [[ $rc -ne 0 || "$jira_c" != "<NULL>|<NULL>" ]]; then
  a5_ok=0
  note "A5(c): rc=$rc, jira=[$jira_c]"
fi

if [[ $a5_ok -eq 1 ]]; then
  pass "A5 edge 79 a tenant row copies both Jira columns, the cloud id lower-case, or neither"
else
  bad "A5 edge 79 a tenant row copies both Jira columns, the cloud id lower-case, or neither"
fi

# ---- A6 edge 79 ------------------------------------------------------------------------------------------------------
a6_ok=1
reset_state
out="$(run_script)"
rc=$?
capture_stored_v1 >/dev/null
jira_empty="$(sql_reg "SELECT coalesce(jira_site_url,'<NULL>') || '|' || coalesce(jira_cloud_id,'<NULL>') FROM tenant_workspace WHERE workspace_id = '$WS_ID';")"
jira_lines="$(grep -ci "jira" <<<"$out" || true)"
if [[ $rc -ne 0 || "$jira_empty" != "<NULL>|<NULL>" || "$jira_lines" -ne 1 ]]; then
  a6_ok=0
  note "A6: rc=$rc, jira=[$jira_empty], jira_lines=$jira_lines"
fi

if [[ $a6_ok -eq 1 ]]; then
  pass "A6 edge 79 an empty tenant workspace table gives no Jira site and one line saying so"
else
  bad "A6 edge 79 an empty tenant workspace table gives no Jira site and one line saying so"
fi

# ---- A7 AC-001.17 AC-001.19 ------------------------------------------------------------------------------------------
a7_ok=1
reset_state
seed_tenant_workspace "https://bluefin.atlassian.net" "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
SNAP_DB_BEFORE="$(sql_su postgres "SELECT datname, pg_get_userbyid(datdba) FROM pg_database ORDER BY datname;")"
SNAP_ROLE_BEFORE="$(sql_su postgres "SELECT rolname, rolsuper, rolcanlogin FROM pg_authid ORDER BY rolname;")"
SNAP_CHLOG_BEFORE="$(sql_tenant "SELECT id, orderexecuted FROM databasechangelog ORDER BY orderexecuted;")"
SNAP_WS_BEFORE="$(sql_tenant "SELECT workspace_id, company_name, service_account_api_token FROM workspace;")"

out="$(run_script)"
rc=$?
capture_stored_v1 >/dev/null

if [[ $rc -ne 0 ]] ||
   [[ "$(sql_reg "SELECT count(*) FROM tenant_workspace;")" != "1" ]] ||
   [[ "$(sql_reg "SELECT count(*) FROM workspace_email;")" != "0" ]] ||
   [[ "$(sql_su postgres "SELECT datname, pg_get_userbyid(datdba) FROM pg_database ORDER BY datname;")" != "$SNAP_DB_BEFORE" ]] ||
   [[ "$(sql_su postgres "SELECT rolname, rolsuper, rolcanlogin FROM pg_authid ORDER BY rolname;")" != "$SNAP_ROLE_BEFORE" ]] ||
   [[ "$(sql_tenant "SELECT id, orderexecuted FROM databasechangelog ORDER BY orderexecuted;")" != "$SNAP_CHLOG_BEFORE" ]] ||
   [[ "$(sql_tenant "SELECT workspace_id, company_name, service_account_api_token FROM workspace;")" != "$SNAP_WS_BEFORE" ]]; then
  a7_ok=0
  note "A7 state changed outside tenant_workspace (rc=$rc)"
fi

row_text="$(snap_registry_row)"
if grep -qF -- "$COMPANY_MARKER" <<<"$row_text" || grep -qF -- "$SVC_TOKEN_MARKER" <<<"$row_text"; then
  a7_ok=0
  note "A7 business data or token marker copied into Registry row"
fi

if [[ $a7_ok -eq 1 ]]; then
  pass "A7 AC-001.17 AC-001.19 adopting creates nothing else and copies no business data"
else
  bad "A7 AC-001.17 AC-001.19 adopting creates nothing else and copies no business data"
fi

# ---- A8 edge 14 ------------------------------------------------------------------------------------------------------
a8_ok=1
if ! no_secrets_in "$(cat "$ARGV_LOG")"; then
  a8_ok=0
  note "A8 secret appeared in docker command line arguments"
fi
if ! no_secrets_in "$ALL_OUTPUTS"; then
  a8_ok=0
  note "A8 secret appeared in script output"
fi

if [[ $a8_ok -eq 1 ]]; then
  pass "A8 edge 14 no secret on any docker command line or in any output"
else
  bad "A8 edge 14 no secret on any docker command line or in any output"
fi

# ---- A9 edge 78 ------------------------------------------------------------------------------------------------------
a9_ok=1
reset_state
seed_tenant_workspace "https://bluefin.atlassian.net" "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
sql_tenant "UPDATE workspace SET workspace_id = '$OTHER_WS_ID';" >/dev/null
out="$(run_script)"
rc=$?
if [[ $rc -eq 0 ]] || ! grep -q "workspace_id" <<<"$out" ||
   [[ "$(sql_reg "SELECT count(*) FROM tenant_workspace;")" != "0" ]] || ! no_secrets_in "$out"; then
  a9_ok=0
  note "A9 tenant workspace_id mismatch: rc=$rc, last line: $(safe_tail "$out")"
fi

if [[ $a9_ok -eq 1 ]]; then
  pass "A9 edge 78 a tenant workspace_id other than TSOLVE_DEMO_WORKSPACE_ID is refused, nothing written"
else
  bad "A9 edge 78 a tenant workspace_id other than TSOLVE_DEMO_WORKSPACE_ID is refused, nothing written"
fi

# ---- A10 BUG-414 -----------------------------------------------------------------------------------------------------
a10_ok=1
reset_state
seed_tenant_workspace "" ""
out="$(run_script)"
rc=$?
capture_stored_v1 >/dev/null
run_always_ids="$(grep -o 'id="[^"]*"[^>]*runAlways="true"' "$MASTER_XML" | sed "s/id=\"\([^\"]*\)\".*/'\1'/" | paste -sd, -)"
if [[ -z "$run_always_ids" ]]; then
  a10_ok=0
  note "A10 could not find runAlways changesets in $MASTER_XML"
else
  expected_non_run_always="$(sql_tenant "SELECT id FROM databasechangelog WHERE id NOT IN ($run_always_ids) ORDER BY orderexecuted DESC LIMIT 1;")"
  actual_version="$(sql_reg "SELECT schema_version FROM tenant_workspace WHERE workspace_id = '$WS_ID';")"
  if [[ $rc -ne 0 || -z "$expected_non_run_always" || "$actual_version" == "053-platform-tenant-guard-policies" || "$actual_version" != "$expected_non_run_always" ]]; then
    a10_ok=0
    note "A10 rc=$rc, actual=[$actual_version], want=[$expected_non_run_always] (!= 053-platform-tenant-guard-policies)"
  fi
fi

if [[ $a10_ok -eq 1 ]]; then
  pass "A10 BUG-414 schema_version holds the newest non-runAlways changeset, never 053-platform-tenant-guard-policies"
else
  bad "A10 BUG-414 schema_version holds the newest non-runAlways changeset, never 053-platform-tenant-guard-policies"
fi

# ---- hand-over (KAN-255): the owner role owns the tables, DB_USER reads and writes under the real row guard ----------
reset_state
seed_tenant_workspace "https://bluefin.atlassian.net" "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
sql_su postgres "CREATE ROLE tsolve_owner;" >/dev/null || exit 2
# Only the columns seed-first-admin.sh writes (006-identity-app-user, 019-identity-user-role-department)
sql_su "$DB_NAME" "
  CREATE TABLE app_user (id UUID PRIMARY KEY DEFAULT gen_random_uuid(), email VARCHAR(254) NOT NULL UNIQUE,
                         full_name VARCHAR(100), status VARCHAR(20) NOT NULL, created_at TIMESTAMPTZ NOT NULL);
  CREATE TABLE user_role (user_id UUID NOT NULL REFERENCES app_user (id), role VARCHAR(30) NOT NULL,
                          assigned_at TIMESTAMPTZ NOT NULL);
" >/dev/null || exit 2
dc exec -T db psql -U postgres -d "$DB_NAME" -v ON_ERROR_STOP=1 -q <"$CHANGES/052-platform-tenant-guard-function.sql" >/dev/null || exit 2
dc exec -T db psql -U postgres -d "$DB_NAME" -v ON_ERROR_STOP=1 -q <"$GUARD_SQL" >/dev/null || exit 2
sql_su "$DB_NAME" "
  ALTER TABLE workspace OWNER TO tsolve_owner;
  ALTER TABLE app_user OWNER TO tsolve_owner;
  ALTER TABLE user_role OWNER TO tsolve_owner;
  ALTER TABLE tenant_identity OWNER TO tsolve_owner;
  ALTER TABLE databasechangelog OWNER TO tsolve_owner;
  GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO \"$DB_USER\";
  REVOKE INSERT, UPDATE, DELETE ON tenant_identity FROM \"$DB_USER\";
  INSERT INTO tenant_identity (tenant_id) VALUES ('$WS_ID');
" >/dev/null || exit 2
if [[ "$(sql_tenant "SELECT count(*) FROM workspace;")" != "0" ]]; then
  echo "harness: the row guard does not apply to DB_USER"
  exit 2
fi

# ---- A11 AC-001.30 ---------------------------------------------------------------------------------------------------
a11_ok=1
out="$(run_script)"
rc=$?
capture_stored_v1 >/dev/null
jira_h="$(sql_reg "SELECT coalesce(jira_site_url,'<NULL>') || '|' || coalesce(jira_cloud_id,'<NULL>') FROM tenant_workspace WHERE workspace_id = '$WS_ID';")"
if [[ $rc -ne 0 || "$jira_h" != "https://bluefin.atlassian.net|aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa" ]]; then
  a11_ok=0
  note "A11 first run: rc=$rc, jira=[$jira_h], last line: $(safe_tail "$out")"
fi
snap="$(snap_registry_row)"
out="$(run_script)"
rc=$?
if [[ $rc -ne 0 ]] || [[ "$(snap_registry_row)" != "$snap" ]] || ! no_secrets_in "$out"; then
  a11_ok=0
  note "A11 rerun: rc=$rc, last line: $(safe_tail "$out")"
fi

if [[ $a11_ok -eq 1 ]]; then
  pass "A11 AC-001.30 after the hand-over adopt copies the Jira site, and a rerun changes nothing"
else
  bad "A11 AC-001.30 after the hand-over adopt copies the Jira site, and a rerun changes nothing"
fi

# ---- A12 AC-001.30 ---------------------------------------------------------------------------------------------------
sql_reg "TRUNCATE TABLE workspace_email, tenant_workspace CASCADE;" >/dev/null
sql_su "$DB_NAME" "UPDATE tenant_identity SET tenant_id = '$OTHER_WS_ID';" >/dev/null
out="$(run_script)"
rc=$?
if [[ $rc -ne 0 ]] && grep -q "tenant_identity" <<<"$out" &&
   [[ "$(sql_reg "SELECT count(*) FROM tenant_workspace;")" == "0" ]] && no_secrets_in "$out"; then
  pass "A12 AC-001.30 a tenant_identity of another Workspace is refused, nothing written"
else
  bad "A12 AC-001.30 a tenant_identity of another Workspace is refused, nothing written"
  note "A12 rc=$rc, last line: $(safe_tail "$out")"
fi
sql_su "$DB_NAME" "UPDATE tenant_identity SET tenant_id = '$WS_ID';" >/dev/null

# ---- S1, S2 AC-001.30 ------------------------------------------------------------------------------------------------
run_seed() {
  local out rc
  out="$(env FIRST_ADMIN_EMAIL="Admin@$GOOGLE_DOMAIN_LOWER" FIRST_ADMIN_NAME="First Admin" "$@" \
    TSOLVE_COMPOSE_FILE="$COMPOSE_M" TSOLVE_ENV_FILE="$ENV_FILE_M" bash "$SEED_SCRIPT" 2>&1)"
  rc=$?
  printf '%s' "$out"
  return $rc
}
accounts() {
  sql_su "$DB_NAME" "SELECT count(*) || '|' || (SELECT count(*) FROM user_role WHERE role = 'ADMIN') FROM app_user;"
}

out="$(run_seed TSOLVE_DEMO_WORKSPACE_ID="$OTHER_WS_ID")"
rc=$?
if [[ $rc -ne 0 ]] && grep -q "row-level security" <<<"$out" && [[ "$(accounts)" == "0|0" ]] && no_secrets_in "$out"; then
  pass "S2 AC-001.30 seed-first-admin with another Workspace id is refused by the row guard"
else
  bad "S2 AC-001.30 seed-first-admin with another Workspace id is refused by the row guard"
  note "S2 rc=$rc, accounts=[$(accounts)], last line: $(safe_tail "$out")"
fi

out="$(run_seed)"
rc=$?
out2="$(run_seed)"
rc2=$?
if [[ $rc -eq 0 && $rc2 -eq 0 ]] && grep -q "created first admin" <<<"$out" && grep -q "already exists" <<<"$out2" &&
   [[ "$(accounts)" == "1|1" ]] && no_secrets_in "$out$out2"; then
  pass "S1 AC-001.30 after the hand-over seed-first-admin creates the ADMIN account, and a rerun changes nothing"
else
  bad "S1 AC-001.30 after the hand-over seed-first-admin creates the ADMIN account, and a rerun changes nothing"
  note "S1 rc=$rc/$rc2, accounts=[$(accounts)], last line: $(safe_tail "$out")"
fi

# ---- new server (KAN-255): DB_NAME made by the real init script, owned by the owner role, no changelog ----------------
FRESH_WS_ID="44444444-4444-4444-8444-444444444444"
FRESH_DB="tsolve_fresh"
FRESH_USER="tsolve_fresh_app"
CLI_CLASS="vn.tsolve.platform.tenantdb.TenantBootstrapCli"

# A harness call (real docker), so these passwords are not part of the argv log the checks read.
init_fresh() { # db_name runtime_user
  dc exec -T -e PGUSER=postgres -e "PGPASSWORD=$SUPER_PW" \
    -e "DB_MIGRATION_USER=$OWNER_ROLE" -e "DB_MIGRATION_PASSWORD=$OWNER_PW" \
    -e "DB_NAME=$1" -e "DB_USER=$2" -e "DB_PASSWORD=$APP_PW" \
    -e KEYCLOAK_DB_PASSWORD=fixture-keycloak -e JOBS_DB_USER=tsolve_jobs -e JOBS_DB_PASSWORD=fixture-jobs \
    -e "REGISTRY_DB_PASSWORD=$REG_PW" db sh /opt/10-tsolve-dbs.sh >/dev/null
}

workspace_env() { # file_name workspace_id slug org_id db_name db_user
  sed -e "s|^TSOLVE_DEMO_WORKSPACE_ID=.*|TSOLVE_DEMO_WORKSPACE_ID=$2|" \
    -e "s|^TSOLVE_DEMO_SLUG=.*|TSOLVE_DEMO_SLUG=$3|" \
    -e "s|^TSOLVE_DEMO_GOOGLE_DOMAIN=.*|TSOLVE_DEMO_GOOGLE_DOMAIN=$3.example.test|" \
    -e "s|^TSOLVE_DEMO_ORG_ID=.*|TSOLVE_DEMO_ORG_ID=$4|" \
    -e "s|^DB_NAME=.*|DB_NAME=$5|" \
    -e "s|^DB_USER=.*|DB_USER=$6|" "$ENV_FILE" >"$WORK/$1"
}

# The SQLSTATE of a refused statement is in the output (ERROR:  42501).
sql_user() { # user db sql
  dc exec -T db psql -U "$1" -d "$2" -v ON_ERROR_STOP=1 -v VERBOSITY=sqlstate -Atq -c "$3" 2>&1
}

fresh_identity() {
  sql_su "$FRESH_DB" "SELECT tenant_id FROM tenant_identity;"
}

fresh_changesets() {
  sql_su "$FRESH_DB" "SELECT id FROM databasechangelog ORDER BY id;"
}

fresh_insert_refused() {
  grep -q "42501" <<<"$(sql_user "$FRESH_USER" "$FRESH_DB" "INSERT INTO tenant_identity (tenant_id) VALUES ('$OTHER_WS_ID');")"
}

fresh_rows() {
  sql_reg "SELECT count(*) FROM tenant_workspace WHERE workspace_id = '$FRESH_WS_ID';"
}

cli_calls() {
  grep -cF "$CLI_CLASS" "$ARGV_LOG" || true
}

has_changelog() { # db
  sql_su "$1" "SELECT to_regclass('public.databasechangelog') IS NOT NULL;"
}

init_fresh "$FRESH_DB" "$FRESH_USER" || { echo "harness: the init script failed for $FRESH_DB"; exit 2; }
init_fresh tsolve_fresh2 tsolve_fresh2_app || { echo "harness: the init script failed for tsolve_fresh2"; exit 2; }
sql_su postgres "CREATE ROLE tsolve_legacy_app LOGIN PASSWORD '$APP_PW';" >/dev/null || exit 2
sql_su postgres "CREATE DATABASE tsolve_legacy OWNER tsolve_legacy_app;" >/dev/null || exit 2
workspace_env fresh.env "$FRESH_WS_ID" freshfin 55555555-5555-4555-8555-555555555555 "$FRESH_DB" "$FRESH_USER"
workspace_env fresh2.env 66666666-6666-4666-8666-666666666666 freshtwo 77777777-7777-4777-8777-777777777777 \
  tsolve_fresh2 tsolve_fresh2_app
workspace_env legacy.env 88888888-8888-4888-8888-888888888888 legacyfin aaaaaaaa-1111-4111-8111-111111111111 \
  tsolve_legacy tsolve_legacy_app
FRESH_ENV="$WORK_M/fresh.env"

# ---- A13 BUG-434 AC-001.28 -------------------------------------------------------------------------------------------
a13_ok=1
calls_before="$(cli_calls)"
out="$(run_script "$FRESH_ENV")"
rc=$?
if [[ $rc -ne 0 ]]; then
  a13_ok=0
  note "A13 rc=$rc, last line: $(safe_tail "$out")"
fi
capture_stored_v1 "$FRESH_WS_ID" >/dev/null
stored_fresh="$(capture_stored_v1 "$FRESH_WS_ID")"
run_always_ids="$(grep -o 'id="[^"]*"[^>]*runAlways="true"' "$MASTER_XML" | sed "s/id=\"\([^\"]*\)\".*/'\1'/" | paste -sd, -)"
fresh_version="$(sql_su "$FRESH_DB" "SELECT id FROM databasechangelog WHERE id NOT IN ($run_always_ids) ORDER BY orderexecuted DESC LIMIT 1;")"
row_a13="$(sql_reg "SELECT db_name || '|' || db_user || '|' || schema_version || '|' || coalesce(jira_site_url,'<NULL>') || '|' || coalesce(jira_cloud_id,'<NULL>') FROM tenant_workspace WHERE workspace_id = '$FRESH_WS_ID';")"
if ! grep -qx "051-platform-tenant-identity" <<<"$(fresh_changesets)"; then
  a13_ok=0
  note "A13 $FRESH_DB has no tenant changelog"
fi
if [[ "$(fresh_identity)" != "$FRESH_WS_ID" ]] || ! fresh_insert_refused; then
  a13_ok=0
  note "A13 tenant_identity is not the Workspace id, or $FRESH_USER may write it"
fi
if [[ "$fresh_version" == "053-platform-tenant-guard-policies" ]] ||
   [[ "$row_a13" != "$FRESH_DB|$FRESH_USER|$fresh_version|<NULL>|<NULL>" ]]; then
  a13_ok=0
  note "A13 Registry row=[$row_a13]"
fi
if [[ "$stored_fresh" != v1:* ]] || ! decrypt_check "$FRESH_WS_ID" "$stored_fresh"; then
  a13_ok=0
  note "A13 stored db_password is not a v1: value that decrypts"
fi
if ! grep -q "tenant workspace table is empty, so no Jira site was set" <<<"$(tail -n 1 <<<"$out")" ||
   [[ $(($(cli_calls) - calls_before)) -ne 1 ]] || ! no_secrets_in "$out"; then
  a13_ok=0
  note "A13 last line or TenantBootstrapCli calls ($(($(cli_calls) - calls_before))) wrong"
fi
if [[ $a13_ok -eq 1 ]]; then
  pass "A13 BUG-434 AC-001.28 adopt bootstraps the fresh database and writes the Registry row"
else
  bad "A13 BUG-434 AC-001.28 adopt bootstraps the fresh database and writes the Registry row"
fi

# ---- A14 edge 77 -----------------------------------------------------------------------------------------------------
snap="$(snap_registry_row "$FRESH_WS_ID")"
changesets_a14="$(fresh_changesets)"
calls_before="$(cli_calls)"
out="$(run_script "$FRESH_ENV")"
rc=$?
if [[ $rc -eq 0 && -n "$snap" ]] && grep -q "already adopted; nothing changed" <<<"$out" &&
   [[ "$(snap_registry_row "$FRESH_WS_ID")" == "$snap" && "$(fresh_changesets)" == "$changesets_a14" ]] &&
   [[ "$(cli_calls)" == "$calls_before" ]] && no_secrets_in "$out"; then
  pass "A14 edge 77 a rerun on the new server says already adopted and changes nothing"
else
  bad "A14 edge 77 a rerun on the new server says already adopted and changes nothing"
  note "A14 rc=$rc, row before=[${snap:+present}], last line: $(safe_tail "$out")"
fi

# ---- A15 edge 122 ----------------------------------------------------------------------------------------------------
sql_reg "DELETE FROM tenant_workspace WHERE workspace_id = '$FRESH_WS_ID';" >/dev/null
sql_su "$FRESH_DB" "DELETE FROM tenant_identity;" >/dev/null
out="$(run_script "$FRESH_ENV")"
rc=$?
capture_stored_v1 "$FRESH_WS_ID" >/dev/null
version_a15="$(sql_reg "SELECT schema_version FROM tenant_workspace WHERE workspace_id = '$FRESH_WS_ID';")"
if [[ $rc -eq 0 && "$(fresh_identity)" == "$FRESH_WS_ID" && "$version_a15" == "$fresh_version" ]] &&
   fresh_insert_refused && no_secrets_in "$out"; then
  pass "A15 edge 122 a bootstrap that stopped before the identity row finishes on a rerun"
else
  bad "A15 edge 122 a bootstrap that stopped before the identity row finishes on a rerun"
  note "A15 rc=$rc, schema_version=[$version_a15], last line: $(safe_tail "$out")"
fi

# ---- A16 edge 123 ----------------------------------------------------------------------------------------------------
sql_reg "DELETE FROM tenant_workspace WHERE workspace_id = '$FRESH_WS_ID';" >/dev/null
sql_su "$FRESH_DB" "DELETE FROM tenant_identity; INSERT INTO tenant_identity (tenant_id) VALUES ('$OTHER_WS_ID');" >/dev/null
out="$(run_script "$FRESH_ENV")"
rc=$?
if [[ $rc -ne 0 ]] && grep -q "tenant_identity" <<<"$out" && [[ "$(fresh_rows)" == "0" ]] &&
   [[ "$(fresh_identity)" == "$OTHER_WS_ID" ]] && no_secrets_in "$out"; then
  pass "A16 edge 123 another tenant_identity on the new database is refused, no Registry row"
else
  bad "A16 edge 123 another tenant_identity on the new database is refused, no Registry row"
  note "A16 rc=$rc, rows=[$(fresh_rows)], last line: $(safe_tail "$out")"
fi
sql_su "$FRESH_DB" "UPDATE tenant_identity SET tenant_id = '$FRESH_WS_ID';" >/dev/null

# ---- A17 BUG-434 -----------------------------------------------------------------------------------------------------
calls_before="$(cli_calls)"
out="$(run_script "$WORK_M/legacy.env")"
rc=$?
if [[ $rc -eq 1 ]] && grep -q "hand-over" <<<"$out" && grep -q "infra/README.md" <<<"$out" &&
   [[ "$(cli_calls)" == "$calls_before" && "$(has_changelog tsolve_legacy)" == "f" ]] &&
   [[ "$(sql_reg "SELECT count(*) FROM tenant_workspace WHERE db_name = 'tsolve_legacy';")" == "0" ]] &&
   no_secrets_in "$out"; then
  pass "A17 BUG-434 an unmigrated database that DB_USER owns is refused, pointing to the hand-over"
else
  bad "A17 BUG-434 an unmigrated database that DB_USER owns is refused, pointing to the hand-over"
  note "A17 rc=$rc, last line: $(safe_tail "$out")"
fi

# ---- A18 edge 14 -----------------------------------------------------------------------------------------------------
grep -v "^DB_MIGRATION_USER=" "$WORK/fresh2.env" >"$WORK/a18.env"
out="$(run_script "$WORK_M/a18.env" -u DB_MIGRATION_USER)"
rc=$?
if [[ $rc -eq 1 ]] && grep -q "DB_MIGRATION_USER" <<<"$out" && [[ "$(has_changelog tsolve_fresh2)" == "f" ]] &&
   [[ "$(sql_reg "SELECT count(*) FROM tenant_workspace WHERE db_name = 'tsolve_fresh2';")" == "0" ]] &&
   no_secrets_in "$out"; then
  pass "A18 edge 14 a fresh database without DB_MIGRATION_USER is refused, the variable named"
else
  bad "A18 edge 14 a fresh database without DB_MIGRATION_USER is refused, the variable named"
  note "A18 rc=$rc, last line: $(safe_tail "$out")"
fi

# ---- A20 edge 14 -----------------------------------------------------------------------------------------------------
sql_su postgres "CREATE ROLE tsolve_third_app LOGIN PASSWORD '$APP_PW';" >/dev/null || exit 2
sql_su postgres "CREATE DATABASE tsolve_third OWNER postgres;" >/dev/null || exit 2
workspace_env third.env bbbbbbbb-2222-4222-8222-222222222222 thirdfin cccccccc-3333-4333-8333-333333333333 \
  tsolve_third tsolve_third_app
rows_before="$(sql_reg "SELECT count(*) FROM tenant_workspace;")"
calls_before="$(cli_calls)"
out="$(run_script "$WORK_M/third.env")"
rc=$?
if [[ $rc -eq 1 ]] && grep -q "tsolve_third is not owned by DB_MIGRATION_USER; nothing written" <<<"$out" &&
   [[ "$(cli_calls)" == "$calls_before" && "$(has_changelog tsolve_third)" == "f" ]] &&
   [[ "$(sql_reg "SELECT count(*) FROM tenant_workspace;")" == "$rows_before" ]] && no_secrets_in "$out"; then
  pass "A20 edge 14 an unfinished database owned by neither DB_USER nor DB_MIGRATION_USER is refused"
else
  bad "A20 edge 14 an unfinished database owned by neither DB_USER nor DB_MIGRATION_USER is refused"
  note "A20 rc=$rc, last line: $(safe_tail "$out")"
fi

# ---- A19 edge 14 (last: it reads every command line and output above) -------------------------------------------------
cli_lines="$(grep -F "$CLI_CLASS" "$ARGV_LOG" || true)"
if [[ -n "$cli_lines" ]] && grep -qF "[-e] [DB_MIGRATION_PASSWORD]" <<<"$cli_lines" &&
   ! grep -Eq '\[-e\] \[[A-Z_]+=' <<<"$cli_lines" &&
   no_secrets_in "$(cat "$ARGV_LOG")" && no_secrets_in "$ALL_OUTPUTS"; then
  pass "A19 edge 14 no secret on argv or in output; the bootstrap CLI gets its values as -e NAME"
else
  bad "A19 edge 14 no secret on argv or in output; the bootstrap CLI gets its values as -e NAME"
  note "A19 TenantBootstrapCli calls: $(cli_calls)"
fi

# ---- result ----------------------------------------------------------------------------------------------------------
if [[ "$FAILURES" -ne 0 ]]; then
  echo "KAN-252 registry-adopt: $FAILURES check(s) failed"
  exit 1
fi
echo "KAN-252 registry-adopt: all checks passed"
