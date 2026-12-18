#!/bin/sh
# Creates the T-Solve databases and users in a NEW Postgres data volume (the official image runs every file in
# /docker-entrypoint-initdb.d only when the data directory is empty; it never re-runs on a volume with data).
# Each user owns its own database. Passwords come from the container environment (infra/compose.staging.yml).
#   app:      DB_NAME / DB_USER / DB_PASSWORD
#   keycloak: KEYCLOAK_DB_NAME / KEYCLOAK_DB_USER / KEYCLOAK_DB_PASSWORD
#   jobs:     JOBS_DB_NAME / JOBS_DB_USER / JOBS_DB_PASSWORD   (JobRunr, a separate database)
#   registry: REGISTRY_DB_NAME / REGISTRY_DB_USER / REGISTRY_DB_PASSWORD   (the Workspace catalog; the user owns it)
set -eu

create_db() { # name user password
    psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
        -v dbname="$1" -v dbuser="$2" -v dbpw="$3" <<'SQL'
CREATE ROLE :"dbuser" LOGIN PASSWORD :'dbpw';
CREATE DATABASE :"dbname" OWNER :"dbuser";
SQL
}

create_db "$DB_NAME" "$DB_USER" "$DB_PASSWORD"
create_db "${KEYCLOAK_DB_NAME:-keycloak}" "${KEYCLOAK_DB_USER:-keycloak}" "$KEYCLOAK_DB_PASSWORD"
create_db "${JOBS_DB_NAME:-tsolve_staging_jobs}" "$JOBS_DB_USER" "$JOBS_DB_PASSWORD"
: "${REGISTRY_DB_USER:?set REGISTRY_DB_USER (the Registry database owner)}"
: "${REGISTRY_DB_PASSWORD:?set REGISTRY_DB_PASSWORD (the Registry database owner's password)}"
: "${REGISTRY_DB_NAME:=tsolve_staging_registry}"
create_db "${REGISTRY_DB_NAME}" "$REGISTRY_DB_USER" "$REGISTRY_DB_PASSWORD"
# The Registry user reads pg_database_size of every Workspace database for the metrics (AC-016.5, D3): a predefined
# role, so it stays neither superuser nor BYPASSRLS. Keep in step with infra/scripts/registry-db-init.sh.
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres -v dbuser="$REGISTRY_DB_USER" <<'SQL'
GRANT pg_read_all_stats TO :"dbuser";
SQL

# pgvector: creating the extension needs the superuser, so it is done here (the Liquibase changelog's
# CREATE EXTENSION IF NOT EXISTS then finds it and does nothing).
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$DB_NAME" \
    -c "CREATE EXTENSION IF NOT EXISTS vector"
