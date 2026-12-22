#!/usr/bin/env bash
# Replaces one Workspace database with a dump read from standard input (STORY-017). restore-workspace.sh runs it inside
# the `db` container; do not run it by hand (docs/runbooks/restore-workspace.md).
#
#   bash restore-database.sh <database> <owner role> <runtime role> <Workspace id> <file.dump
#
# The dump goes into a new database first, and replaces the live one only once it is complete and names this Workspace.
# pg_restore --clean into the live database would keep the tables that are newer than the dump, and the tenant
# changelog would then fail on them.
set -euo pipefail

db=$1 owner=$2 runtime=$3 id=$4
new="${db}_restore"
admin="${POSTGRES_USER:-postgres}"

sql() { # sql <database>, statements on standard input
    psql -XAtq -v ON_ERROR_STOP=1 -U "$admin" -d "$1" \
        -v db="$db" -v new="$new" -v owner="$owner" -v runtime="$runtime"
}
swapped=0
cleanup() {
    local status=$?
    # After the live database is dropped the copy is the only one on the server: keep it.
    if [[ $swapped == 0 ]]; then
        sql postgres <<<'DROP DATABASE IF EXISTS :"new" WITH (FORCE);' || true
    fi
    exit "$status"
}
trap cleanup EXIT

# The template has pgvector, which the owner role cannot install.
sql postgres <<'SQL'
DROP DATABASE IF EXISTS :"new" WITH (FORCE);
CREATE DATABASE :"new" OWNER :"owner" TEMPLATE tsolve_template;
REVOKE ALL ON DATABASE :"new" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"new" TO :"runtime";
SQL
pg_restore --exit-on-error --single-transaction --no-owner --no-comments -U "$owner" -d "$new"

found="$(sql "$new" <<<'SELECT tenant_id FROM tenant_identity;')"
if [[ $found != "$id" ]]; then
    echo "restore: tenant_identity in the dump does not name this Workspace" >&2
    exit 1
fi

swapped=1
sql postgres <<'SQL'
DROP DATABASE IF EXISTS :"db" WITH (FORCE);
ALTER DATABASE :"new" RENAME TO :"db";
SQL
