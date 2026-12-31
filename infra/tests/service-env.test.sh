#!/usr/bin/env bash
# Which names of the staging env file reach which backend container (KAN-563). It renders infra/compose.staging.yml with
# a throwaway env file; it starts nothing and needs no Docker daemon.
#
#   bash infra/tests/service-env.test.sh
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
COMPOSE="$ROOT/infra/compose.staging.yml"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
FAILED=0
check() { # NAME PROBLEM
  if [[ -z "$2" ]]; then echo "ok   $1"; else echo "FAIL $1: $2"; FAILED=1; fi
}

want="$(sed -n 's/^JIRA_APP_ASK_TIMEOUT=//p' "$ROOT/.env.example")"
got="$(sed -n 's/^JIRA_APP_ASK_TIMEOUT=//p' "$ROOT/infra/staging.env.example")"
problem=""
[[ -n "$want" && "$got" == "$want" ]] || problem="expected '$want' from .env.example, got '$got' in staging"
check "BUG-335 staging sets JIRA_APP_ASK_TIMEOUT to the same value as .env.example" "$problem"

# Every name of the template has a value, the commented-out ones included, and one name nobody has listed.
sed -nE 's/^(# ?)?([A-Z][A-Z0-9_]+)=.*/\2/p' "$ROOT/infra/staging.env.example" | sort -u |
  sed -E '/_MEM_LIMIT$/s/$/=1g/; /_CPUS$/s/$/=1/; /=/!s/$/=set/' >"$WORK/env"
echo "A_NEW_SECRET=leaked" >>"$WORK/env"

if ! docker compose -f "$COMPOSE" --env-file "$WORK/env" --profile ops config >"$WORK/config" 2>"$WORK/err"; then
  echo "FAIL compose.staging.yml does not render: $(tail -n 1 "$WORK/err")"
  exit 1
fi
names_of() { # SERVICE [all]: the names with a value in the container; `all` adds the unset ones
  awk -v s="  $1:" -v all="${2:-}" '
    /^[^ ]/ { services = ($0 == "services:") }
    services && /^  [^ ]/ { mine = ($0 == s) }
    mine && /^    [^ ]/ { env = ($0 == "    environment:"); next }
    mine && env && (all != "" || $2 != "null") { sub(/:$/, "", $1); print $1 }' "$WORK/config" | sort -u
}

problem=""
grep -q 'env_file' <(grep -v '^ *#' "$COMPOSE") && problem+=" [a service loads the whole env file]"
grep -q 'A_NEW_SECRET\|leaked' "$WORK/config" && problem+=" [a name nobody listed reaches a container]"
check "KAN-563 a new name in the env file reaches no container until it is listed" "$problem"

# The exact secrets of each process. A change here is a decision: say why in the pull request.
common="CATALOG_SECRET_KEY DB_PASSWORD FILE_STORAGE_ACCESS_KEY FILE_STORAGE_SECRET_KEY JOBS_DB_PASSWORD
  KEYCLOAK_CONSOLE_CLIENT_SECRET KEYCLOAK_WEB_CLIENT_SECRET REDIS_PASSWORD REGISTRY_DB_PASSWORD WORKSPACE_SECRET_KEY"
expect_secrets() { # SERVICE NAME...
  local service="$1" want got
  shift
  want="$(printf '%s\n' $common "$@" | sort -u)"
  got="$(names_of "$service" | grep -E 'PASSWORD|SECRET|TOKEN|_KEY$|WEBHOOK')"
  check "KAN-563 $service gets exactly its own secrets" "$(diff <(echo "$want") <(echo "$got") | grep '^[<>]' | tr '\n' ' ')"
}
expect_secrets backend DB_MIGRATION_PASSWORD SIGNUP_TOKEN_SECRET
expect_secrets worker SIGNUP_TOKEN_SECRET SPRING_MAIL_PASSWORD
expect_secrets console DB_MIGRATION_PASSWORD GOOGLE_CLIENT_SECRET KEYCLOAK_ADMIN_CLIENT_SECRET SIGNUP_TOKEN_SECRET
expect_secrets ops DB_MIGRATION_PASSWORD GOOGLE_CLIENT_SECRET KEYCLOAK_ADMIN_CLIENT_SECRET

# A setting the backend reads but no list has would silently keep its default on staging. Not settings of a deployment:
# the identity mock, the AI stub, and VAR / NAME (examples in comments).
read_names="$(grep -rhoE '\$\{[A-Z][A-Z0-9_]+' "$ROOT/backend/src/main" | tr -d '${' | sort -u |
  grep -vE '^(TSOLVE_IDENTITY_MOCK_.*|TSOLVE_STUB_AI|VAR|NAME)$')"
listed="$(for service in backend worker console ops; do names_of "$service" all; done | sort -u)"
[[ -n "$read_names" && -n "$listed" ]] || check "KAN-563 the names can be read" "no name found"
check "KAN-563 every setting the backend reads is listed for a container" \
  "$(comm -23 <(echo "$read_names") <(echo "$listed") | tr '\n' ' ')"

# BUG-594: without the name in the server's env file the Console showed no load figures. Compose has the address of the
# monitoring stack's Prometheus, so CD applies it with no edit on the server; a value in the env file wins.
console_prometheus() { # ENV_FILE
  env -u CONSOLE_PROMETHEUS_URL docker compose -f "$COMPOSE" --env-file "$1" config 2>/dev/null |
    awk '/^  [^ ]/ { mine = ($0 == "  console:") } mine && $1 == "CONSOLE_PROMETHEUS_URL:" { print $2 }' | tr -d '\r"'
}
grep -v '^CONSOLE_PROMETHEUS_URL=' "$WORK/env" >"$WORK/env-unset"
{ cat "$WORK/env-unset"; echo "CONSOLE_PROMETHEUS_URL=http://own.example:9090"; } >"$WORK/env-own"
problem=""
got="$(console_prometheus "$WORK/env-unset")"
[[ "$got" == "http://prometheus:9090" ]] || problem+=" [name unset: got '$got']"
got="$(console_prometheus "$WORK/env-own")"
[[ "$got" == "http://own.example:9090" ]] || problem+=" [a value in the env file does not win: got '$got']"
check "BUG-594 the console reads the stack's Prometheus unless the env file names another" "$problem"

# KAN-262, BUG-825: the proxy gets its wildcard certificate with a Cloudflare token; no list of site hosts is left.
render_all() { # ENV_FILE: every service, whatever its profile
  env -u CLOUDFLARE_API_TOKEN docker compose -f "$COMPOSE" --env-file "$1" --profile '*' config
}
grep -v '^CLOUDFLARE_API_TOKEN=' "$WORK/env" >"$WORK/env-no-token"
{ cat "$WORK/env-no-token"; echo "CLOUDFLARE_API_TOKEN=cf-token-marker"; } >"$WORK/env-token"
problem=""
if render_all "$WORK/env-token" >"$WORK/config-token" 2>"$WORK/err-token"; then
  holders="$(awk '/^[^ ]/ { services = ($0 == "services:"); service = "" }
    services && /^  [^ ]/ { service = $1 }
    /CLOUDFLARE_API_TOKEN|cf-token-marker/ { print (service == "" ? "(outside services)" : service) }' \
    "$WORK/config-token" | sort -u | tr '\n' ' ')"
  [[ "$holders" == "caddy: " ]] || problem+=" [the token is in: ${holders:-no service}]"
  grep -qE '^ +CLOUDFLARE_API_TOKEN: cf-token-marker' "$WORK/config-token" ||
    problem+=" [no container gets CLOUDFLARE_API_TOKEN from the env file]"
  if grep -q 'TSOLVE_SITE_HOSTS' "$WORK/config-token"; then problem+=" [TSOLVE_SITE_HOSTS is still set]"; fi
else
  problem+=" [does not render: $(tail -n 1 "$WORK/err-token")]"
fi
if render_all "$WORK/env-no-token" >/dev/null 2>"$WORK/err-no-token"; then
  problem+=" [compose renders without the token]"
elif ! grep -q 'CLOUDFLARE_API_TOKEN' "$WORK/err-no-token"; then
  problem+=" [the refusal does not name the token: $(tail -n 1 "$WORK/err-no-token")]"
fi
check "AC-009.1 only caddy gets CLOUDFLARE_API_TOKEN, no site list is left, and compose refuses to start without the token" "$problem"

# Empty and uncommented in the template, so the deploy stops while the server's env file has no value.
example="$(tr -d '\r' <"$ROOT/infra/staging.env.example")"
problem=""
grep -qx 'CLOUDFLARE_API_TOKEN=' <<<"$example" || problem+=" [no empty CLOUDFLARE_API_TOKEN= line]"
if grep -qE '^(# ?)?TSOLVE_SITE_HOSTS=' <<<"$example"; then problem+=" [a TSOLVE_SITE_HOSTS= line is still there]"; fi
check "AC-009.1 staging.env.example asks for CLOUDFLARE_API_TOKEN and no longer for the site list" "$problem"

# The server builds the image only when it has none with this tag.
dockerfile="$ROOT/infra/caddy/Dockerfile"
caddy_version="$(sed -n 's/^FROM caddy:\([0-9][0-9.]*\)-alpine.*/\1/p' "$dockerfile" | head -n 1)"
ratelimit="$(sed -n 's/.*caddy-ratelimit@[^ ]*-\([0-9a-f]\{12\}\).*/\1/p' "$dockerfile")"
cloudflare="$(sed -n 's/.*caddy-dns\/cloudflare@v\([0-9][0-9.]*\).*/\1/p' "$dockerfile")"
tag="$(sed -n 's/^ *image: tsolve-caddy:\([^[:space:]]*\).*/\1/p' "$COMPOSE")"
problem=""
[[ -n "$caddy_version" && "$tag" == *"$caddy_version"* ]] ||
  problem+=" [tag '$tag' lacks the Caddy version '$caddy_version']"
[[ -n "$ratelimit" && "$tag" == *"${ratelimit:0:7}"* ]] ||
  problem+=" [tag '$tag' lacks the rate-limit commit '${ratelimit:0:7}']"
if [[ -z "$cloudflare" ]]; then
  problem+=" [caddy/Dockerfile pins no caddy-dns/cloudflare@v<x>]"
elif [[ "$tag" != *"cloudflare-$cloudflare"* ]]; then
  problem+=" [tag '$tag' lacks 'cloudflare-$cloudflare']"
fi
check "AC-009.1 the caddy image tag names every version that caddy/Dockerfile pins" "$problem"

exit "$FAILED"
