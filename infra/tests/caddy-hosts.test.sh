#!/usr/bin/env bash
# KAN-519 Task 30 (platform AC-009): how the edge proxy (infra/caddy/Caddyfile) treats the bare base domain and www.
# Test names below start with their AC id. Task 31 appends its checks to this script.
#
# Runs the real Caddyfile in a throwaway caddy:2.11.7-alpine container (the image compose.staging.yml uses; needs docker
# and the package mirror, for `apk add bash curl`). Under the .localhost suffix Caddy uses its internal CA, so no
# certificate request and no public DNS are needed. Two small stub servers stand in for `backend` and `web`; each
# answers with who it is and what it received, and logs every request, so "nothing proxied" means the log did not grow.
# Proves:
#   AC-009.1   the config is valid, and the bare and www hosts answer over HTTPS with Strict-Transport-Security;
#   AC-009.7   www redirects (308) to the same path and query on the bare domain, and proxies nothing;
#   AC-009.12  on the bare domain only /api/* reaches the backend (client Forwarded headers dropped, X-Forwarded-Host
#              set by Caddy); every other path, /actuator/health included, reaches the web app.
# Basic authentication on the bare staging domain is out of Task 30: staging has none on any host.
# Usage: bash infra/tests/caddy-hosts.test.sh   (Docker Desktop must be running)
set -Eeuo pipefail

if [[ -z "${INSIDE_CONTAINER:-}" ]]; then
  HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
  # MSYS_NO_PATHCONV: Git Bash on Windows must not rewrite the container paths.
  MSYS_NO_PATHCONV=1 docker run --rm -e INSIDE_CONTAINER=1 \
    --add-host backend:127.0.0.2 --add-host web:127.0.0.3 --add-host grafana:127.0.0.4 \
    -v "$HERE/../caddy/Caddyfile:/etc/caddy/Caddyfile:ro" -v "$HERE/caddy-hosts.test.sh:/test.sh:ro" \
    -v "$HERE/../compose.staging.yml:/compose.staging.yml:ro" \
    caddy:2.11.7-alpine sh -c 'apk add --no-cache bash curl >/dev/null && bash /test.sh'
  exit $?
fi

# ---- inside the container, as root ---------------------------------------------------------------------------------
FAILURES=0
pass() { echo "ok   $1"; }
bad() {
  echo "FAIL $1"
  FAILURES=$((FAILURES + 1))
}

export TSOLVE_DOMAIN=tsolve.localhost
export TSOLVE_SITE_HOSTS=acme.tsolve.localhost
export ACME_EMAIL=
BARE="$TSOLVE_DOMAIN"
WWW="www.$TSOLVE_DOMAIN"

# A stub upstream: a catch-all site (the upstream receives the original Host header) that logs each request.
start_stub() {
  # optional 3rd argument: the port (default 8080); 4th: text added to the answer (the grafana stub shows Authorization)
  local name="$1" address="$2" port="${3:-8080}" extra="${4:-}"
  : >"/tmp/$name.log"
  cat >"/tmp/$name.caddyfile" <<STUB
{
	admin off
	auto_https off
}
http://:$port {
	bind $address
	log {
		output file /tmp/$name.log
		format json
	}
	respond "who=$name host={host} uri={uri} fwd={header.Forwarded} xfh={header.X-Forwarded-Host}$extra" 200
}
STUB
  caddy run --config "/tmp/$name.caddyfile" --adapter caddyfile >"/tmp/$name.out" 2>&1 &
  curl -s -o /dev/null --retry 30 --retry-delay 1 --retry-connrefused "http://$address:$port/ready"
  : >"/tmp/$name.log"
}

# PR C: the test hash is made here from a throwaway password, so no hash is committed. Caddy reads it from the environment.
GRAFANA_TEST_PASSWORD=grafana-test-only
GRAFANA_BASIC_AUTH_HASH="$(caddy hash-password --plaintext "$GRAFANA_TEST_PASSWORD")"
export GRAFANA_BASIC_AUTH_HASH

# The Caddyfile under test must at least be valid for the test environment (AC-009.1).
if caddy adapt --validate --config /etc/caddy/Caddyfile --adapter caddyfile >/tmp/validate.out 2>&1; then
  VALID=1
else
  VALID=0
fi

start_stub backend 127.0.0.2
start_stub web 127.0.0.3
# PR C: the grafana stub (Grafana listens on 3000) shows the Authorization header it received.
start_stub grafana 127.0.0.4 3000 ' auth={header.Authorization}'
caddy run --config /etc/caddy/Caddyfile --adapter caddyfile >/tmp/main.out 2>&1 &
MAIN_PID=$!

# https METHOD URL [curl args...]: sets STATUS, HEADERS (CR removed, lower-cased names kept as sent) and BODY.
https() {
  local method="$1" url="$2"
  shift 2
  STATUS="$(curl -sk --retry "${HTTPS_RETRY:-30}" --retry-delay 1 --retry-all-errors -X "$method" \
    --resolve "$BARE:443:127.0.0.1" --resolve "$WWW:443:127.0.0.1" \
    --resolve "acme.$TSOLVE_DOMAIN:443:127.0.0.1" --resolve "admin.$TSOLVE_DOMAIN:443:127.0.0.1" \
    --resolve "api.$TSOLVE_DOMAIN:443:127.0.0.1" --resolve "login.$TSOLVE_DOMAIN:443:127.0.0.1" \
    --resolve "grafana.$TSOLVE_DOMAIN:443:127.0.0.1" \
    -D /tmp/headers -o /tmp/body -w '%{http_code}' "$@" "$url" || true)"
  HEADERS="$(tr -d '\r' </tmp/headers)"
  BODY="$(cat /tmp/body)"
}
header_of() { grep -i "^$1:" <<<"$HEADERS" | head -n1 | cut -d: -f2- | sed 's/^ *//' || true; }
lines() { wc -l <"/tmp/$1.log" | tr -d ' '; }

# Wait until the proxy under test answers at all (internal certificates are issued on the first handshake).
https GET "https://$BARE/"
if [[ "$STATUS" == 000 ]]; then
  echo "FAIL setup: the proxy under test did not answer over HTTPS; its log was:"
  cat /tmp/main.out
  exit 1
fi

# AC-009.1: the config is valid, and both hosts complete a handshake and carry HSTS.
OK=1
[[ "$VALID" == 1 ]] || OK=0
for host in "$BARE" "$WWW"; do
  https GET "https://$host/"
  if [[ "$STATUS" == 000 ]] || ! grep -qi '^strict-transport-security:' <<<"$HEADERS"; then OK=0; fi
done
if [[ "$OK" == 1 ]]; then
  pass "AC-009.1 edge 100 the config is valid; the bare and www hosts answer over HTTPS with Strict-Transport-Security"
else
  bad "AC-009.1 edge 100 expected a valid config and HSTS on both hosts (valid=$VALID); validate output was:"
  cat /tmp/validate.out
fi

# AC-009.7: www redirects to the same path and query on the bare domain, and proxies nothing.
BACKEND_BEFORE="$(lines backend)"
WEB_BEFORE="$(lines web)"
OK=1
DETAIL=""
for call in "GET /x?y=1 /x?y=1" "GET /api/v1/me?a=b /api/v1/me?a=b" "POST /api/v1/me /api/v1/me"; do
  read -r method path expected <<<"$call"
  https "$method" "https://$WWW$path"
  LOCATION="$(header_of location)"
  if [[ "$STATUS" != 308 || "$LOCATION" != "https://$BARE$expected" ]]; then
    OK=0
    DETAIL+=" [$method $path -> $STATUS ${LOCATION:-no location}]"
  fi
done
if [[ "$(lines backend)" != "$BACKEND_BEFORE" || "$(lines web)" != "$WEB_BEFORE" ]]; then
  OK=0
  DETAIL+=" [a stub was reached]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-009.7 edge 100 www answers 308 to the same path and query on the bare domain and proxies nothing"
else
  bad "AC-009.7 edge 100 expected 308 to https://$BARE<path>, no stub reached; got:$DETAIL"
fi

# AC-009.12 AC-009.6: /api/* on the bare domain reaches the backend; client Forwarded headers do not.
BACKEND_BEFORE="$(lines backend)"
WEB_BEFORE="$(lines web)"
https GET "https://$BARE/api/v1/me" -H 'Forwarded: host=evil' -H 'X-Forwarded-Host: evil'
if [[ "$STATUS" == 200 && "$BODY" == "who=backend host=$BARE uri=/api/v1/me fwd= xfh=$BARE" &&
  "$(lines backend)" == "$((BACKEND_BEFORE + 1))" && "$(lines web)" == "$WEB_BEFORE" ]]; then
  pass "AC-009.12 AC-009.6 /api/* on the bare domain reaches the backend, with no client Forwarded and the real X-Forwarded-Host"
else
  bad "AC-009.12 AC-009.6 expected the backend stub to answer 'who=backend host=$BARE uri=/api/v1/me fwd= xfh=$BARE'; got $STATUS '$BODY'"
fi

# AC-009.12: every other path on the bare domain reaches the web app, /actuator/health included.
BACKEND_BEFORE="$(lines backend)"
WEB_BEFORE="$(lines web)"
OK=1
DETAIL=""
for path in / /signup /actuator/health; do
  https GET "https://$BARE$path"
  if [[ "$STATUS" != 200 || "$BODY" != who=web\ * ]]; then
    OK=0
    DETAIL+=" [$path -> $STATUS '$BODY']"
  fi
done
if [[ "$(lines backend)" != "$BACKEND_BEFORE" || "$(lines web)" != "$((WEB_BEFORE + 3))" ]]; then
  OK=0
  DETAIL+=" [log counts: backend $BACKEND_BEFORE -> $(lines backend), web $WEB_BEFORE -> $(lines web)]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-009.12 /, /signup and /actuator/health on the bare domain reach the web app, never the backend"
else
  bad "AC-009.12 expected the web stub for /, /signup and /actuator/health; got:$DETAIL"
fi

# AC-016.8: /actuator/prometheus answers 404 on every public host and reaches no stub.
BACKEND_BEFORE="$(lines backend)"
WEB_BEFORE="$(lines web)"
OK=1
DETAIL=""
for host in "acme.$TSOLVE_DOMAIN" "admin.$TSOLVE_DOMAIN" "api.$TSOLVE_DOMAIN" "login.$TSOLVE_DOMAIN" "$BARE" "$WWW"; do
  https GET "https://$host/actuator/prometheus"
  if [[ "$STATUS" != 404 ]]; then
    OK=0
    DETAIL+=" [$host -> $STATUS]"
  fi
done
if [[ "$(lines backend)" != "$BACKEND_BEFORE" || "$(lines web)" != "$WEB_BEFORE" ]]; then
  OK=0
  DETAIL+=" [log counts: backend $BACKEND_BEFORE -> $(lines backend), web $WEB_BEFORE -> $(lines web)]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-016.8 /actuator/prometheus answers 404 on every public host and reaches no stub"
else
  bad "AC-016.8 expected 404 on every public host and no stub reached; got:$DETAIL"
fi

# AC-016.8 edge 121: no variant of /actuator/prometheus reaches the backend.
BACKEND_BEFORE="$(lines backend)"
OK=1
DETAIL=""
for host in "acme.$TSOLVE_DOMAIN" "$BARE"; do
  for path in "/actuator/prometheus?x=1" "/ACTUATOR/Prometheus" "/actuator/%70rometheus"; do
    https GET "https://$host$path"
    if [[ "$STATUS" != 404 ]]; then
      OK=0
      DETAIL+=" [$host$path -> $STATUS]"
    fi
  done
  for path in "/api/../actuator/prometheus" "//actuator/prometheus"; do
    https GET "https://$host$path" --path-as-is
  done
done
if [[ "$(lines backend)" != "$BACKEND_BEFORE" ]]; then
  OK=0
  DETAIL+=" [backend log grew: $BACKEND_BEFORE -> $(lines backend)]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-016.8 edge 121 no variant of /actuator/prometheus reaches the backend"
else
  bad "AC-016.8 edge 121 expected 404 for variants and no backend reach; got:$DETAIL"
fi

# ====================================================================================================================
# PR C: grafana.<base> (KAN-273 Task 25; basic authentication stays until Task 33 replaces it with the tsolve-ops sign-in)
# ====================================================================================================================
GRAFANA_HOST="grafana.$TSOLVE_DOMAIN"
# The Caddy user name is the first word of the Caddyfile line that carries the hash placeholder (a comment line does not count).
GRAFANA_USER="$(grep -v '^[[:space:]]*#' /etc/caddy/Caddyfile | grep 'GRAFANA_BASIC_AUTH_HASH' | head -n1 | awk '{print $1}' || true)"
export HTTPS_RETRY=5

# edge 136: the grafana host asks for basic authentication and does not forward it to Grafana (which would refuse it).
GRAFANA_BEFORE="$(lines grafana)"
OK=1
DETAIL=""
[[ -n "$GRAFANA_USER" && "$GRAFANA_USER" != '{'* ]] || {
  OK=0
  DETAIL+=" [no literal user name next to GRAFANA_BASIC_AUTH_HASH in the Caddyfile: '$GRAFANA_USER']"
}
https GET "https://$GRAFANA_HOST/"
if [[ "$STATUS" != 401 ]] || ! grep -qi '^www-authenticate: *basic' <<<"$HEADERS"; then
  OK=0
  DETAIL+=" [no credentials -> $STATUS, www-authenticate: '$(header_of www-authenticate)']"
fi
https GET "https://$GRAFANA_HOST/" -u "$GRAFANA_USER:not-the-password"
[[ "$STATUS" == 401 ]] || {
  OK=0
  DETAIL+=" [wrong password -> $STATUS]"
}
if [[ "$(lines grafana)" != "$GRAFANA_BEFORE" ]]; then
  OK=0
  DETAIL+=" [the grafana stub was reached without valid credentials]"
fi
https GET "https://$GRAFANA_HOST/d/x?y=1" -u "$GRAFANA_USER:$GRAFANA_TEST_PASSWORD"
if [[ "$STATUS" != 200 || "$BODY" != who=grafana\ * || "$BODY" != *" auth=" ]]; then
  OK=0
  DETAIL+=" [valid credentials -> $STATUS '$BODY' (expected the grafana stub, with an empty Authorization header)]"
fi
if [[ "$(lines grafana)" != "$((GRAFANA_BEFORE + 1))" ]]; then
  OK=0
  DETAIL+=" [grafana stub log: $GRAFANA_BEFORE -> $(lines grafana), expected one request]"
fi
if [[ "$OK" == 1 ]]; then
  pass "edge 136 the grafana host asks for basic authentication and does not forward the Authorization header"
else
  bad "edge 136 expected 401 without credentials and an Authorization-free request to Grafana with them; got:$DETAIL"
fi

# AC-016.8: the grafana host answers 404 to /actuator/prometheus, with or without credentials, and reaches no stub.
GRAFANA_BEFORE="$(lines grafana)"
OK=1
DETAIL=""
https GET "https://$GRAFANA_HOST/actuator/prometheus"
[[ "$STATUS" == 404 ]] || {
  OK=0
  DETAIL+=" [no credentials -> $STATUS]"
}
https GET "https://$GRAFANA_HOST/actuator/prometheus" -u "$GRAFANA_USER:$GRAFANA_TEST_PASSWORD"
[[ "$STATUS" == 404 ]] || {
  OK=0
  DETAIL+=" [valid credentials -> $STATUS]"
}
if [[ "$(lines grafana)" != "$GRAFANA_BEFORE" ]]; then
  OK=0
  DETAIL+=" [grafana stub log: $GRAFANA_BEFORE -> $(lines grafana)]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-016.8 the grafana host answers 404 to /actuator/prometheus and reaches no stub"
else
  bad "AC-016.8 expected 404 on the grafana host and no stub reached; got:$DETAIL"
fi

# edge 135: with GRAFANA_BASIC_AUTH_HASH unset on the server, the config stays valid and the grafana host stays closed.
# Caddy never sees an empty value: compose.staging.yml hands it `${GRAFANA_BASIC_AUTH_HASH:-<unusable default>}` (an empty
# value makes `basic_auth` invalid and stops Caddy on CD). The default is read from that file, so this runs Caddy exactly
# as compose would. It restarts the proxy under test, so it runs after the checks above, which need the real test hash.
DEFAULT_HASH="$(grep -E '^[[:space:]]*GRAFANA_BASIC_AUTH_HASH:[[:space:]]*"?\$\{GRAFANA_BASIC_AUTH_HASH:-[^}]+\}' /compose.staging.yml |
  head -n1 | sed -E 's/.*GRAFANA_BASIC_AUTH_HASH:-([^}]+)\}.*/\1/' || true)"
VALID=1
env GRAFANA_BASIC_AUTH_HASH="$DEFAULT_HASH" caddy adapt --validate --config /etc/caddy/Caddyfile --adapter caddyfile >/tmp/validate-unset.out 2>&1 || VALID=0
kill "$MAIN_PID" 2>/dev/null || true
wait "$MAIN_PID" 2>/dev/null || true
env GRAFANA_BASIC_AUTH_HASH="$DEFAULT_HASH" caddy run --config /etc/caddy/Caddyfile --adapter caddyfile >/tmp/main-unset.out 2>&1 &
export HTTPS_RETRY=15
GRAFANA_BEFORE="$(lines grafana)"
OK=1
DETAIL=""
[[ -n "$DEFAULT_HASH" ]] || {
  OK=0
  DETAIL+=" [compose.staging.yml gives caddy no non-empty default: expected 'GRAFANA_BASIC_AUTH_HASH: \${GRAFANA_BASIC_AUTH_HASH:-<unusable value>}']"
}
[[ "$VALID" == 1 ]] || {
  OK=0
  DETAIL+=" [config invalid with the default hash '${DEFAULT_HASH:0:12}...': $(tail -n 3 /tmp/validate-unset.out)]"
}
https GET "https://$GRAFANA_HOST/"
[[ "$STATUS" == 401 ]] || {
  OK=0
  DETAIL+=" [no credentials -> $STATUS]"
}
for password in "$GRAFANA_TEST_PASSWORD" "" "x"; do
  https GET "https://$GRAFANA_HOST/" -u "$GRAFANA_USER:$password"
  [[ "$STATUS" == 401 ]] || {
    OK=0
    DETAIL+=" [user '$GRAFANA_USER' with password '${password:+set}' -> $STATUS]"
  }
done
if [[ "$(lines grafana)" != "$GRAFANA_BEFORE" ]]; then
  OK=0
  DETAIL+=" [the grafana stub was reached with no hash set]"
fi
if [[ "$OK" == 1 ]]; then
  pass "edge 135 an unset GRAFANA_BASIC_AUTH_HASH keeps the Caddy config valid and the grafana host closed (401)"
else
  bad "edge 135 expected a valid config and 401 for every request with no hash set; got:$DETAIL"
fi

if [[ "$FAILURES" -ne 0 ]]; then
  echo "caddy-hosts: $FAILURES check(s) failed"
  exit 1
fi
echo "caddy-hosts: all checks passed"
