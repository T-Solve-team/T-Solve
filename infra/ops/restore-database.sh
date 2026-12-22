#!/usr/bin/env bash
# Replaces one Workspace database with a dump read from standard input (STORY-017). restore-workspace.sh runs it inside
# the `db` container; do not run it by hand (docs/runbooks/restore-workspace.md).
#
#   bash restore-database.sh <database> <owner role> <runtime role> <Workspace id> <file.dump
#   bash restore-database.sh --check <database>      only says whether a restore may start
#
# The dump goes into a new database first, and replaces the live one only once it is complete and names this Workspace.
# pg_restore --clean into the live database would keep the tables that are newer than the dump, and the tenant
# changelog would then fail on them. The replaced database is renamed to <database>_old and kept, closed to
# connections: an operator deletes it by hand. This script never drops it.
set -euo pipefail

check=0
if [[ ${1:-} == --check ]]; then check=1; shift; fi
db=$1 owner=${2:-} runtime=${3:-} id=${4:-}
new="${db}_new"
old="${db}_old"
admin="${POSTGRES_USER:-postgres}"

sql() { # sql <database>, statements on standard input
    psql -XAtq -v ON_ERROR_STOP=1 -U "$admin" -d "$1" \
        -v db="$db" -v new="$new" -v old="$old" -v owner="$owner" -v runtime="$runtime" -v id="$id"
}

# PostgreSQL cuts a name at 63 characters, and a cut suffix can name the live database.
if (( ${#old} > 63 )); then
    echo "restore: Refused: $old is longer than 63 characters." >&2
    exit 1
fi
# It can hold the real data after a failed run, so it is never dropped here.
found="$(sql postgres <<<"SELECT 1 FROM pg_database WHERE datname = :'old';")"
if [[ -n $found ]]; then
    echo "restore: Refused: the database $old exists, from an earlier restore. See 'The old database' in the runbook." >&2
    exit 1
fi
if (( check )); then exit 0; fi

closed=0
cleanup() {
    local state=$?
    if (( state != 0 )); then
        # After the renames the name $db belongs to the new copy; opening it is right in both cases.
        if (( closed )); then
            sql postgres <<<'ALTER DATABASE :"db" WITH ALLOW_CONNECTIONS true;' ||
                echo "restore: $db still refuses connections; see the runbook." >&2
        fi
        sql postgres <<<'DROP DATABASE IF EXISTS :"new" WITH (FORCE);' || true
    fi
    exit "$state"
}
trap cleanup EXIT

suspended_only() { # suspended_only <status read from the Registry>
    [[ $1 == SUSPENDED ]] && return 0
    echo "restore: Refused at the swap: the Workspace is ${1:-not in the Registry}, not Suspended." \
        "The live database was not replaced." >&2
    exit 1
}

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

# Read before closing anything, so that a Workspace already Active again keeps its connections.
registry="${REGISTRY_DB_NAME:?}"
state="$(sql "$registry" <<<"SELECT status FROM tenant_workspace WHERE workspace_id = :'id';")"
suspended_only "$state"
closed=1
sql postgres >/dev/null <<'SQL'
ALTER DATABASE :"db" WITH ALLOW_CONNECTIONS false;
SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = :'db';
SQL
# The row lock holds a reactivation back until both renames are committed; a failed rename rolls both back.
state="$(sql "$registry" <<'SQL'
BEGIN;
SELECT status FROM tenant_workspace WHERE workspace_id = :'id' FOR UPDATE \gset
\echo :status
SELECT :'status' = 'SUSPENDED' AS suspended \gset
\if :suspended
ALTER DATABASE :"db" RENAME TO :"old";
ALTER DATABASE :"new" RENAME TO :"db";
\endif
COMMIT;
SQL
)"
suspended_only "$state"
echo "restore: the earlier database is kept as $old"
