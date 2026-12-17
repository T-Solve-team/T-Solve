#!/usr/bin/env bash
# Workspace operations on the VPS or a developer machine: starts the backend's `ops` profile with the arguments as
# given. It holds no logic and checks no argument: the service does (AC-013.13).
#
#   infra/ops/workspace.sh create --site <name> --admin-email <email> --google-domain <domain> --company-name <name>
#   infra/ops/workspace.sh suspend --site <name>
#   infra/ops/workspace.sh reactivate --site <name>
#   infra/ops/workspace.sh resend-invitation --site <name>
#
# Staging by default; locally set TSOLVE_COMPOSE_FILE and TSOLVE_ENV_FILE (infra/README.md). The image's HEALTHCHECK
# is switched off for `ops` in both compose files.
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
compose_file="${TSOLVE_COMPOSE_FILE:-$root/infra/compose.staging.yml}"
export TSOLVE_ENV_FILE="${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}" # the compose file's env_file reads it too

if [[ ! -f "$TSOLVE_ENV_FILE" ]]; then
    echo "workspace: no env file at $TSOLVE_ENV_FILE (set TSOLVE_ENV_FILE)" >&2
    exit 1
fi
if ! grep -Eq "^DB_MIGRATION_PASSWORD=[\"']?[^\"'[:space:]]" "$TSOLVE_ENV_FILE"; then
    echo "workspace: DB_MIGRATION_PASSWORD is not set (or empty) in $TSOLVE_ENV_FILE" >&2
    exit 1
fi

# --no-deps: never create or recreate the running db (locally it would drop the ports of compose.host-dev.yml)
exec docker compose -f "$compose_file" --env-file "$TSOLVE_ENV_FILE" run --rm -T --no-deps \
    -e TSOLVE_OPS_ACTOR="$(id -un)" ops "$@" # who ran it, for the Operator Audit
