#!/bin/sh
# Idempotent PostgreSQL bootstrap for T-Solve (KAN-249).
# Runs both as a Docker initdb script on an empty volume (PGHOST unset -> Unix socket) and as the one-shot
# `db-init` compose service on every `compose up` (PGHOST=db -> TCP).
#
# Creates only missing roles, databases, extensions and grants; never changes an existing role's password.
# Stops without changing anything if a required variable is unset/empty, or if an existing T-Solve role has
# SUPERUSER or BYPASSRLS. Prints no password (psql reads passwords from the environment via \getenv).
set -eu

for v in PGUSER PGPASSWORD DB_MIGRATION_USER DB_MIGRATION_PASSWORD \
         DB_NAME DB_USER DB_PASSWORD KEYCLOAK_DB_PASSWORD \
         JOBS_DB_USER JOBS_DB_PASSWORD REGISTRY_DB_USER REGISTRY_DB_PASSWORD; do
    eval "val=\${$v:-}"
    if [ -z "$val" ]; then
        echo "10-tsolve-dbs.sh: required variable $v is unset or empty; nothing was created" >&2
        exit 1
    fi
done

# The monitoring role is both-or-neither (step 4b): a user without a password, or a password without a user, is refused
# before anything is created.
if [ -n "${PG_MONITOR_USER:-}" ] && [ -z "${PG_MONITOR_PASSWORD:-}" ]; then
    echo "10-tsolve-dbs.sh: PG_MONITOR_USER is set but PG_MONITOR_PASSWORD is empty (set both or neither); nothing was created" >&2
    exit 1
fi
if [ -z "${PG_MONITOR_USER:-}" ] && [ -n "${PG_MONITOR_PASSWORD:-}" ]; then
    echo "10-tsolve-dbs.sh: PG_MONITOR_PASSWORD is set but PG_MONITOR_USER is empty (set both or neither); nothing was created" >&2
    exit 1
fi

: "${KEYCLOAK_DB_NAME:=keycloak}"
: "${KEYCLOAK_DB_USER:=keycloak}"
: "${JOBS_DB_NAME:=tsolve_staging_jobs}"
: "${REGISTRY_DB_NAME:=tsolve_staging_registry}"
TEMPLATE_DB="tsolve_template"

# Verify no existing T-Solve role has SUPERUSER or BYPASSRLS before making any changes.
check_role_not_privileged() {
    role_name="$1"
    bad_attr="$(psql -X -v ON_ERROR_STOP=1 --dbname postgres -Atq -v r="$role_name" <<'SQL'
SELECT CASE
    WHEN rolsuper THEN 'SUPERUSER'
    WHEN rolbypassrls THEN 'BYPASSRLS'
    ELSE ''
END
FROM pg_roles
WHERE rolname = :'r'
SQL
    )"
    if [ -n "$bad_attr" ]; then
        echo "10-tsolve-dbs.sh: existing role $role_name has $bad_attr; refusing to continue" >&2
        exit 1
    fi
}

for r in "$DB_MIGRATION_USER" "$DB_USER" "$KEYCLOAK_DB_USER" "$JOBS_DB_USER" "$REGISTRY_DB_USER"; do
    check_role_not_privileged "$r"
done

exists_role() {
    [ "$(psql -X -v ON_ERROR_STOP=1 --dbname postgres -Atq -v n="$1" <<'SQL'
SELECT 1 FROM pg_roles WHERE rolname = :'n'
SQL
    )" = 1 ]
}

exists_db() {
    [ "$(psql -X -v ON_ERROR_STOP=1 --dbname postgres -Atq -v n="$1" <<'SQL'
SELECT 1 FROM pg_database WHERE datname = :'n'
SQL
    )" = 1 ]
}

ensure_owner_role() { # role_name pw_env_var
    role_name="$1"
    eval "TSOLVE_ROLE_PW=\${$2}"
    export TSOLVE_ROLE_PW
    if ! exists_role "$role_name"; then
        psql -X -v ON_ERROR_STOP=1 --dbname postgres -v rname="$role_name" <<'SQL' >/dev/null
\getenv rpw TSOLVE_ROLE_PW
CREATE ROLE :"rname" LOGIN CREATEDB CREATEROLE NOSUPERUSER NOBYPASSRLS NOREPLICATION PASSWORD :'rpw';
SQL
    fi
    unset TSOLVE_ROLE_PW
}

ensure_service_role() { # role_name pw_env_var
    role_name="$1"
    eval "TSOLVE_ROLE_PW=\${$2}"
    export TSOLVE_ROLE_PW
    if ! exists_role "$role_name"; then
        psql -X -v ON_ERROR_STOP=1 --dbname postgres -v rname="$role_name" <<'SQL' >/dev/null
\getenv rpw TSOLVE_ROLE_PW
CREATE ROLE :"rname" LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE NOREPLICATION PASSWORD :'rpw';
SQL
    fi
    unset TSOLVE_ROLE_PW
}

ensure_db() { # db_name owner_role connect_user; an existing database keeps its owner
    db_name="$1"
    owner_role="$2"
    connect_user="$3"
    if ! exists_db "$db_name"; then
        psql -X -v ON_ERROR_STOP=1 --dbname postgres -v dbname="$db_name" -v dbowner="$owner_role" <<'SQL' >/dev/null
CREATE DATABASE :"dbname" OWNER :"dbowner";
SQL
    fi
    psql -X -v ON_ERROR_STOP=1 --dbname postgres -v dbname="$db_name" -v dbuser="$connect_user" <<'SQL' >/dev/null
REVOKE CONNECT ON DATABASE :"dbname" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"dbname" TO :"dbuser";
SQL
}

# 1. Roles
ensure_owner_role "$DB_MIGRATION_USER" DB_MIGRATION_PASSWORD
ensure_service_role "$DB_USER" DB_PASSWORD
ensure_service_role "$KEYCLOAK_DB_USER" KEYCLOAK_DB_PASSWORD
ensure_service_role "$JOBS_DB_USER" JOBS_DB_PASSWORD
ensure_service_role "$REGISTRY_DB_USER" REGISTRY_DB_PASSWORD
# The Registry user reads pg_database_size of every Workspace database for the metrics (AC-016.5, D3): a predefined
# role, so it stays neither superuser nor BYPASSRLS. Run every time, so an existing role gets it too.
psql -X -v ON_ERROR_STOP=1 --dbname postgres -v dbuser="$REGISTRY_DB_USER" <<'SQL' >/dev/null
GRANT pg_read_all_stats TO :"dbuser";
SQL

# 2. Service databases (CONNECT isolated from PUBLIC). The app database is owned by the owner role, so the row
# policies apply to its runtime user DB_USER; the others are owned by their own users.
ensure_db "$DB_NAME" "$DB_MIGRATION_USER" "$DB_USER"
ensure_db "$KEYCLOAK_DB_NAME" "$KEYCLOAK_DB_USER" "$KEYCLOAK_DB_USER"
ensure_db "$JOBS_DB_NAME" "$JOBS_DB_USER" "$JOBS_DB_USER"
ensure_db "$REGISTRY_DB_NAME" "$REGISTRY_DB_USER" "$REGISTRY_DB_USER"

# 3. Template database for Workspace provisioning (with pgvector installed by superuser)
if ! exists_db "$TEMPLATE_DB"; then
    psql -X -v ON_ERROR_STOP=1 --dbname postgres -v dbname="$TEMPLATE_DB" <<'SQL' >/dev/null
CREATE DATABASE :"dbname" IS_TEMPLATE true;
SQL
fi
psql -X -v ON_ERROR_STOP=1 --dbname postgres -v dbname="$TEMPLATE_DB" <<'SQL' >/dev/null
ALTER DATABASE :"dbname" WITH IS_TEMPLATE true;
REVOKE CONNECT ON DATABASE :"dbname" FROM PUBLIC;
SQL

# 4. System databases: revoke PUBLIC CONNECT on postgres and template1; allow owner on postgres
psql -X -v ON_ERROR_STOP=1 --dbname postgres -v owner="$DB_MIGRATION_USER" <<'SQL' >/dev/null
REVOKE CONNECT ON DATABASE postgres FROM PUBLIC;
GRANT CONNECT ON DATABASE postgres TO :"owner";
REVOKE CONNECT ON DATABASE template1 FROM PUBLIC;
SQL

# 4b. Monitoring role for Alloy's PostgreSQL server check (KAN-273): login, no write rights, the predefined pg_monitor
# role, and CONNECT on `postgres` (the check connects there, so a jobs database that refuses connections does not look
# like a server outage). Created only when PG_MONITOR_USER and PG_MONITOR_PASSWORD are both set (both empty: no role, and
# Alloy uses the superuser; one without the other makes this script exit 1; compose.monitoring.yml does not refuse it,
# Alloy then falls back to the superuser pair).
# db-init reruns on every plain `dc up`, so the role appears then once both values are in .env; infra/README.md
# section 13 has the same statements to run by hand sooner.
if [ -n "${PG_MONITOR_USER:-}" ] || [ -n "${PG_MONITOR_PASSWORD:-}" ]; then
    check_role_not_privileged "$PG_MONITOR_USER"
    ensure_service_role "$PG_MONITOR_USER" PG_MONITOR_PASSWORD
    psql -X -v ON_ERROR_STOP=1 --dbname postgres -v dbuser="$PG_MONITOR_USER" <<'SQL' >/dev/null
GRANT pg_monitor TO :"dbuser";
GRANT CONNECT ON DATABASE postgres TO :"dbuser";
SQL
fi

# 5. pgvector extension (requires superuser): in the app database and in tsolve_template
psql -X -v ON_ERROR_STOP=1 --dbname "$DB_NAME" <<'SQL' >/dev/null
CREATE EXTENSION IF NOT EXISTS vector;
SQL
psql -X -v ON_ERROR_STOP=1 --dbname "$TEMPLATE_DB" <<'SQL' >/dev/null
CREATE EXTENSION IF NOT EXISTS vector;
SQL

# 6. DB_USER's rights in the app database: what the owner creates is readable and writable, never TRUNCATE (it ignores
# row policies). tenant_identity is read only for it (AC-001.28), unless it still owns the table (before the hand-over).
psql -X -v ON_ERROR_STOP=1 --dbname "$DB_NAME" -v own="$DB_MIGRATION_USER" -v run="$DB_USER" <<'SQL' >/dev/null
GRANT USAGE ON SCHEMA public TO :"run";
ALTER DEFAULT PRIVILEGES FOR ROLE :"own" IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO :"run";
ALTER DEFAULT PRIVILEGES FOR ROLE :"own" IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO :"run";
SELECT format('REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON public.tenant_identity FROM %I', :'run')
FROM pg_tables WHERE schemaname = 'public' AND tablename = 'tenant_identity' AND tableowner <> :'run' \gexec
SQL
