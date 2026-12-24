#!/usr/bin/env bash
# Creates the demo Workspaces of demo-workspaces.json that do not exist yet (infra/README.md, "Demo Workspaces").
# Set TSOLVE_ENVIRONMENT=dev or staging in the stack's env file.
# Locally use TSOLVE_COMPOSE_FILE=docker-compose.yml and TSOLVE_ENV_FILE=.env.
set -euo pipefail

if (( $# )); then
    echo "Usage: run-seed.sh" >&2
    exit 2
fi

root="$(cd "$(dirname "$0")/../.." && pwd)"
compose_file="${TSOLVE_COMPOSE_FILE:-$root/infra/compose.staging.yml}"
export TSOLVE_ENV_FILE="${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}"

if [[ ! -f "$TSOLVE_ENV_FILE" ]]; then
    echo "seed: no env file (set TSOLVE_ENV_FILE)" >&2
    exit 1
fi
environment="$(sed -n 's/^TSOLVE_ENVIRONMENT=//p' "$TSOLVE_ENV_FILE" | tail -n 1 | tr -d "\"'\r")"
if [[ "$environment" != dev && "$environment" != staging ]]; then
    echo "seed: set TSOLVE_ENVIRONMENT to dev or staging in the env file" >&2
    exit 1
fi
if ! grep -Eq "^DB_MIGRATION_PASSWORD=[\"']?[^\"'[:space:]]" "$TSOLVE_ENV_FILE"; then
    echo "seed: DB_MIGRATION_PASSWORD is missing or empty" >&2
    exit 1
fi

seed_file="$root/infra/seed/demo-workspaces.json"
if [[ ! -f "$seed_file" ]]; then
    echo "seed: missing demo-workspaces.json" >&2
    exit 1
fi
if [[ -n "${MSYSTEM:-}" ]]; then
    # Git Bash must convert only the host path, leaving the container path intact.
    seed_file="$(cygpath -m "$seed_file")"
    export MSYS2_ARG_CONV_EXCL="TSOLVE_SEED_FILE=;$seed_file"
fi

# Reuse the ops service's credentials and network without starting any dependencies.
exec docker compose -f "$compose_file" --env-file "$TSOLVE_ENV_FILE" run --rm -T --no-deps \
    -e SPRING_PROFILES_ACTIVE=seed -e TSOLVE_ENVIRONMENT="$environment" -e TSOLVE_SEED_FILE=/app/demo-workspaces.json \
    -v "$seed_file:/app/demo-workspaces.json:ro" ops
