#!/usr/bin/env bash
# KAN-259, platform Task 11. Run by hand with Docker Compose >= 2.24.4, curl and openssl:
#   bash infra/tests/local-stack.test.sh <chat-model>
# Builds the local images and downloads both models into a disposable project. Never reads the developer's env file.
set -euo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
pass() { echo "ok   $1"; }
bad() { echo "FAIL $1" >&2; exit 1; }
winpath() { cygpath -m "$1" 2>/dev/null || echo "$1"; }

[[ $# == 1 && $1 =~ ^[a-zA-Z0-9][a-zA-Z0-9._:/-]*$ ]] || bad "usage: $0 <chat-model>"
for name in WORKSPACE_SECRET_KEY CATALOG_SECRET_KEY SIGNUP_TOKEN_SECRET OLLAMA_CHAT_MODEL \
  PLATFORM_OPERATOR_EMAILS TSOLVE_LOGIN_ORIGIN TSOLVE_ADMIN_ORIGIN TSOLVE_SITE_ORIGIN_TEMPLATE \
  TSOLVE_JIRA_APP_ID FORGE_JWKS_URI FILE_STORAGE_PUBLIC_URL_PATTERN; do
  grep -qx "$name=" .env.example || bad "AC-008.6 missing or nonempty $name"
done
if grep -Eq '^[A-Z0-9_]*(PASSWORD|SECRET|TOKEN|_KEY)=.+' .env.example; then
  bad "AC-008.6 credential in template"
fi
pass "AC-008.6 template lists empty credentials and whole-stack inputs"
section="$(sed -n '/^## Local development (whole stack)$/,/^## Local development (data plane)$/p' infra/README.md)"
grep -Fq '`docker compose up`' <<<"$section" && grep -Fq 'OLLAMA_CHAT_MODEL' <<<"$section" ||
  bad "AC-008.7 local start instructions"
pass "AC-008.7 local start instructions"

# Shell exports win over --env-file. Keep the test independent of host and staging settings.
while IFS= read -r name; do unset "$name"; done < <(sed -n 's/^\([A-Z0-9_]*\)=.*/\1/p' .env.example)
unset COMPOSE_PROFILES MANAGEMENT_HEALTH_MAIL_ENABLED
export COMPOSE_PROJECT_NAME="kan259-$$-$RANDOM"
export TSOLVE_COMPOSE_FILE=docker-compose.yml
umask 077
WORK="$(mktemp -d)"
export TSOLVE_ENV_FILE="$(winpath "$WORK/local.env")"
OVERRIDE="$(winpath "$WORK/isolate.yml")"
dc() {
  docker compose -p "$COMPOSE_PROJECT_NAME" --env-file "$TSOLVE_ENV_FILE" \
    -f docker-compose.yml -f "$OVERRIDE" "$@"
}
cleanup() {
  dc down -v >/dev/null 2>&1 || echo "Could not remove $COMPOSE_PROJECT_NAME" >&2
  rm -rf "$WORK"
}
trap cleanup EXIT

# No fixed container names or ports. Only the test Caddy gets a random loopback port.
cat >"$WORK/isolate.yml" <<'YAML'
services:
  db:
    container_name: !reset null
  redis:
    container_name: !reset null
  docling:
    ports: !reset []
  keycloak:
    container_name: !reset null
    ports: !reset []
  fake-google:
    container_name: !reset null
    ports: !reset []
  caddy:
    ports: !override ["127.0.0.1::80"]
YAML
cat >"$WORK/local.env" <<EOF
DB_NAME=stack_test
DB_USER=stack_app
DB_MIGRATION_USER=stack_owner
JOBS_DB_USER=stack_jobs
REGISTRY_DB_USER=stack_registry
TSOLVE_LOGIN_ORIGIN=http://login.localhost
TSOLVE_ADMIN_ORIGIN=http://admin.localhost
TSOLVE_SITE_ORIGIN_TEMPLATE=http://{slug}.localhost
PLATFORM_OPERATOR_EMAILS=operator@example.test
CORS_ALLOWED_ORIGINS=http://admin.localhost
FILE_STORAGE_ACCESS_KEY=GK$(openssl rand -hex 12)
FILE_STORAGE_BUCKET=stack-files
FILE_STORAGE_PUBLIC_URL_PATTERN=http://{site}.localhost
EOF
for name in POSTGRES_PASSWORD DB_PASSWORD DB_MIGRATION_PASSWORD JOBS_DB_PASSWORD REGISTRY_DB_PASSWORD \
  KEYCLOAK_DB_PASSWORD KEYCLOAK_WEB_CLIENT_SECRET KEYCLOAK_CONSOLE_CLIENT_SECRET KEYCLOAK_ADMIN_CLIENT_SECRET \
  GRAFANA_OIDC_CLIENT_SECRET REDIS_PASSWORD GARAGE_RPC_SECRET GARAGE_ADMIN_TOKEN GARAGE_METRICS_TOKEN FILE_STORAGE_SECRET_KEY; do
  echo "$name=$(openssl rand -hex 32)" >>"$WORK/local.env"
done
docker compose --env-file "$TSOLVE_ENV_FILE" -f docker-compose.yml -f compose.host-dev.yml \
  config -q db db-init redis keycloak fake-google || bad "host development requires whole-stack settings"
pass "AC-008.1 host development still renders without application keys or a chat model"
if REDIS_PASSWORD= dc config -q 2>"$WORK/required"; then
  bad "AC-008.5 Compose accepted an empty Redis password"
fi
grep -q REDIS_PASSWORD "$WORK/required" || bad "AC-008.5 Compose did not name REDIS_PASSWORD"
pass "AC-008.5 Edge #43 missing data plane credential stops Compose by name"
cat >>"$WORK/local.env" <<EOF
WORKSPACE_SECRET_KEY=$(openssl rand -base64 32)
CATALOG_SECRET_KEY=$(openssl rand -base64 32)
SIGNUP_TOKEN_SECRET=$(openssl rand -hex 32)
OLLAMA_CHAT_MODEL=$1
TSOLVE_JIRA_APP_ID=test-jira-app
FORGE_JWKS_URI=https://example.test/jwks
EOF

state() { docker inspect -f "$2" "$(dc ps -aq "$1")"; }
dc up -d --build --wait --wait-timeout 1800 || bad "AC-008.1 whole stack startup"
for svc in db redis garage keycloak backend worker web ollama caddy; do
  [[ "$(state "$svc" '{{.State.Health.Status}}')" == healthy ]] || bad "AC-008.1 $svc unhealthy"
done
for svc in db-init garage-init ollama-pull; do
  [[ "$(state "$svc" '{{.State.Status}}:{{.State.ExitCode}}')" == exited:0 ]] || bad "AC-008.1 $svc failed"
done
pass "AC-008.1 all services ready and all three initializers exited successfully"

for svc in backend worker; do
  dc exec -T "$svc" sh -ec 'wget -qO- "$OLLAMA_BASE_URL/api/tags" >/dev/null' || bad "AC-008.3 $svc cannot reach Ollama"
done
for model in bge-m3 "$1"; do
  dc exec -T ollama ollama show "$model" >/dev/null || bad "AC-008.3 model missing: $model"
done
pass "AC-008.3 backend and worker reach Ollama with both models installed"

address="$(dc port caddy 80)"
expect() {
  local status
  status="$(curl --noproxy '*' -sS --max-time 75 -H "Host: $1" -o "$(winpath "$WORK/body")" -w '%{http_code}' "http://$address$2")" ||
    bad "$1$2 unreachable"
  [[ "$status" == "$3" ]] || bad "$1$2 returned $status, expected $3"
  [[ -z "${4:-}" ]] || grep -Fq "$4" "$WORK/body" || bad "$1$2 missing $4"
}
ops() { bash infra/ops/workspace.sh "$@" >/dev/null || bad "workspace.sh $1"; }
expect acme.localhost /api/v1/me 404 MSG151
ops create --site acme --admin-email admin@acme.test --google-domain acme.test --company-name "Acme Test"
expect acme.localhost /api/v1/me 401 MSG07
expect acme.localhost /login 200 '<title>T-Solve</title>'
expect unknown.localhost /api/v1/me 404 MSG151
pass "AC-008.2 AC-009.2 AC-009.6 AC-013.11 new Workspace resolves immediately by Host"
ops suspend --site acme
expect acme.localhost /api/v1/me 403 MSG150
ops reactivate --site acme
expect acme.localhost /api/v1/me 401 MSG07
pass "AC-013.7 suspend refuses the next request and reactivate restores access"
expect admin.localhost / 200 '<title>T-Solve</title>'
expect admin.localhost /api/v1/me 401 MSG07
pass "AC-009.11 admin serves the web app and proxies the API"
expect login.localhost /realms/tsolve/.well-known/openid-configuration 200 'http://login.localhost/realms/tsolve'
dc exec -T backend sh -ec 'wget -qO- "$TSOLVE_LOGIN_ORIGIN/realms/tsolve/.well-known/openid-configuration" >/dev/null' ||
  bad "AC-009.4 backend cannot reach the public issuer"
expect login.localhost /admin/ 404
expect login.localhost /realms/master/ 404
expect login.localhost /api/v1/me 404
pass "AC-009.4 login serves Keycloak discovery and blocks unrelated paths"
expect api.localhost /actuator/health 200 '"UP"'
expect api.localhost /api/v1/jira-app/probe 401 MSG08
expect api.localhost /api/v1/me 404
expect api.localhost /actuator/prometheus 404
expect api.localhost / 404
pass "AC-009.5 only Jira and health reach the backend on api"

dc stop redis
expect api.localhost /actuator/health 503 '"DOWN"'
dc up -d --wait redis
pass "AC-008.1 Edge #45 the web process reports DOWN without Redis"

# Recreate just the backend with a required application setting missing. A timeout is not a refusal.
grep -v '^CATALOG_SECRET_KEY=' "$WORK/local.env" >"$WORK/missing.env"
if TSOLVE_ENV_FILE="$(winpath "$WORK/missing.env")" dc up -d --no-deps --force-recreate --wait --wait-timeout 180 backend; then
  bad "AC-008.5 backend started without CATALOG_SECRET_KEY"
fi
[[ "$(state backend '{{.State.Status}}:{{.State.ExitCode}}')" =~ ^exited:[1-9] ]] &&
  dc logs --no-color backend >"$WORK/backend.log" && grep -q CATALOG_SECRET_KEY "$WORK/backend.log" ||
  bad "AC-008.5 missing key was not named on exit"
pass "AC-008.5 Edge #43 backend refuses startup and names CATALOG_SECRET_KEY"

# Reuse the initialized Garage volume with the wrong secret. A stopped application is not proof it never started.
dc rm -sf worker backend
if FILE_STORAGE_SECRET_KEY="$(openssl rand -hex 32)" dc up -d backend worker; then
  bad "Edge #46 startup succeeded despite the wrong Garage key"
fi
[[ "$(state garage-init '{{.State.Status}}:{{.State.ExitCode}}')" =~ ^exited:[1-9] ]] &&
  dc logs --no-color garage-init >"$WORK/init.log" && grep -q 'FILE_STORAGE_SECRET_KEY is not' "$WORK/init.log" ||
  bad "Edge #46 garage-init did not reject the key mismatch"
for svc in backend worker; do
  [[ "$(state "$svc" '{{.State.Status}}')" == created ]] || bad "Edge #46 $svc did not stay unstarted"
done
pass "AC-008.1 Edge #46 failed garage-init blocks backend and worker"
