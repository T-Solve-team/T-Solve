#!/usr/bin/env bash
# KAN-519 Task 30 (platform AC-009): how the edge proxy (infra/caddy/Caddyfile) treats the bare base domain and www.
# Test names below start with their AC id. Task 31 appends its checks to this script.
#
# Runs the real Caddyfile in a throwaway container of infra/caddy/Dockerfile (the image compose.staging.yml uses; needs
# docker, the Go module proxy and the package mirror, for `apk add bash curl jq openssl`). Under the .localhost suffix
# Caddy uses its internal CA, so no certificate request and no public DNS are needed. The one exception is the wildcard
# certificate (ACME with DNS-01 in production): the proxy runs from the adapted JSON with only that issuer replaced by the
# internal CA, and the Cloudflare token is a dummy. Small stub servers stand in for `backend`, `web`, `console`,
# `grafana` and (at the end) `keycloak`; each answers with who it is and what it received, and logs every request, so
# "nothing proxied" means the log did not grow.
# Proves (KAN-262, BUG-825: a Workspace site that is in no list is served; see the last section):
#   AC-009.2, .4, .5, .6, .8, .9  the routes of a Workspace site, login. and api.;
# and:
#   AC-009.1   the config is valid, and the bare and www hosts answer over HTTPS with Strict-Transport-Security;
#   AC-009.7   www redirects (308) to the same path and query on the bare domain, and proxies nothing;
#   AC-009.12  on the bare domain only /api/* reaches the backend (client Forwarded headers dropped, X-Forwarded-Host
#              set by Caddy); every other path, /actuator/health included, reaches the web app.
# Basic authentication on the bare staging domain is out of Task 30: staging has none on any host.
# Usage: bash infra/tests/caddy-hosts.test.sh   (Docker Desktop must be running)
set -Eeuo pipefail

if [[ -z "${INSIDE_CONTAINER:-}" ]]; then
  HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
  IMAGE="$(docker build -q "$HERE/../caddy")"
  # MSYS_NO_PATHCONV: Git Bash on Windows must not rewrite the container paths.
  MSYS_NO_PATHCONV=1 docker run --rm -e INSIDE_CONTAINER=1 \
    --add-host backend:127.0.0.2 --add-host web:127.0.0.3 --add-host grafana:127.0.0.4 --add-host console:127.0.0.5 \
    --add-host keycloak:127.0.0.6 \
    -v "$HERE/../caddy/Caddyfile:/etc/caddy/Caddyfile:ro" -v "$HERE/caddy-hosts.test.sh:/test.sh:ro" \
    "$IMAGE" sh -c 'apk add --no-cache bash curl jq openssl >/dev/null && bash /test.sh'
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
# Not a real token: the DNS module only checks its form.
export CLOUDFLARE_API_TOKEN=dummy-token-for-tests-0123456789abcdefghij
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
	header /api/v1/signups/links/* Location "/signup/company#token={http.request.uri.path.4}"
	respond "who=$name host={host} uri={uri} fwd={header.Forwarded} xfh={header.X-Forwarded-Host}$extra" 200
}
STUB
  caddy run --config "/tmp/$name.caddyfile" --adapter caddyfile >"/tmp/$name.out" 2>&1 &
  STUB_PID=$!
  curl -s -o /dev/null --retry 30 --retry-delay 1 --retry-connrefused "http://$address:$port/ready"
  : >"/tmp/$name.log"
}

# The Caddyfile under test must at least be valid for the test environment (AC-009.1).
if caddy adapt --validate --config /etc/caddy/Caddyfile --adapter caddyfile >/tmp/validate.out 2>&1; then
  VALID=1
else
  VALID=0
fi

# BUG-533, BUG-534: the backend stub ends its answer with the sign-up or Forge system token it received (nothing when
# neither header is there; each request sends at most one of the two).
start_stub backend 127.0.0.2 8080 '{header.X-Signup-Token}{header.X-Forge-Oauth-System}'
BACKEND_PID=$STUB_PID
start_stub web 127.0.0.3
# KAN-600: the Console process (the backend image with the console profile).
start_stub console 127.0.0.5
# PR C: the grafana stub (Grafana listens on 3000) shows the Authorization header it received.
start_stub grafana 127.0.0.4 3000 ' auth={header.Authorization}'
# The proxy under test: the real Caddyfile as adapted JSON, with only the wildcard certificate's issuer replaced by the
# internal CA. With any ACME issuer left it is not run, so no test can call Let's Encrypt or Cloudflare.
if ! caddy adapt --config /etc/caddy/Caddyfile --adapter caddyfile >/tmp/real.json 2>/tmp/adapt.err; then
  echo "FAIL setup: the Caddyfile under test does not adapt:"
  cat /tmp/adapt.err
  exit 1
fi
jq '(.apps.tls.automation.policies[]? | select(.subjects // [] | index("*.tsolve.localhost")) | .issuers) = [{"module":"internal"}]' \
  /tmp/real.json >/tmp/test.json
if [[ "$(jq '[.. | objects | select(.module? == "acme" or .module? == "zerossl")] | length' /tmp/test.json)" != 0 ]]; then
  echo "FAIL setup: the config under test still has an ACME issuer; it was not run"
  exit 1
fi
caddy run --config /tmp/test.json >/tmp/main.out 2>&1 &

# https METHOD URL [curl args...]: sets STATUS, HEADERS (CR removed, lower-cased names kept as sent) and BODY.
https() {
  local method="$1" url="$2"
  shift 2
  # emptied first: a failed handshake writes neither, and the last answer must not stay
  : >/tmp/headers
  : >/tmp/body
  STATUS="$(curl -sk --retry "${HTTPS_RETRY:-30}" --retry-delay 1 --retry-all-errors -X "$method" \
    --resolve "$BARE:443:127.0.0.1" --resolve "$WWW:443:127.0.0.1" \
    --resolve "newco.$TSOLVE_DOMAIN:443:127.0.0.1" --resolve "newco.$TSOLVE_DOMAIN:80:127.0.0.1" \
    --resolve "a.b.$TSOLVE_DOMAIN:443:127.0.0.1" \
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

# AC-009.11: /api/* on admin. reaches the console, every other path the web app.
ADMIN="admin.$TSOLVE_DOMAIN"
BACKEND_BEFORE="$(lines backend)"
WEB_BEFORE="$(lines web)"
CONSOLE_BEFORE="$(lines console)"
OK=1
DETAIL=""
for call in "GET /api/v1/me" "POST /api/v1/console/signups/1/approve" "GET /api/v1/review-queue/events"; do
  read -r method path <<<"$call"
  https "$method" "https://$ADMIN$path" -H 'Forwarded: host=evil' -H 'X-Forwarded-Host: evil'
  if [[ "$STATUS" != 200 || "$BODY" != "who=console host=$ADMIN uri=$path fwd= xfh=$ADMIN" ]]; then
    OK=0
    DETAIL+=" [$method $path -> $STATUS '$BODY']"
  fi
done
for path in / /workspaces; do
  https GET "https://$ADMIN$path"
  if [[ "$STATUS" != 200 || "$BODY" != who=web\ * ]]; then
    OK=0
    DETAIL+=" [$path -> $STATUS '$BODY']"
  fi
done
if [[ "$(lines backend)" != "$BACKEND_BEFORE" || "$(lines console)" != "$((CONSOLE_BEFORE + 3))" ||
  "$(lines web)" != "$((WEB_BEFORE + 2))" ]]; then
  OK=0
  DETAIL+=" [log counts: backend $BACKEND_BEFORE -> $(lines backend), console $CONSOLE_BEFORE -> $(lines console), web $WEB_BEFORE -> $(lines web)]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-009.11 /api/* on admin. reaches the console, every other path the web app"
else
  bad "AC-009.11 /api/* on admin. reaches the console, every other path the web app; got:$DETAIL"
fi

# AC-009.2 AC-009.5 AC-009.12 AC-001.61: no other host reaches the console.
BACKEND_BEFORE="$(lines backend)"
CONSOLE_BEFORE="$(lines console)"
OK=1
DETAIL=""
for url in "acme.$TSOLVE_DOMAIN/api/v1/me" "acme.$TSOLVE_DOMAIN/api/v1/review-queue/events" \
  "$BARE/api/v1/me" "api.$TSOLVE_DOMAIN/api/v1/jira-app/ping"; do
  https GET "https://$url"
  if [[ "$STATUS" != 200 || "$BODY" != who=backend\ * ]]; then
    OK=0
    DETAIL+=" [$url -> $STATUS '$BODY']"
  fi
done
if [[ "$(lines console)" != "$CONSOLE_BEFORE" || "$(lines backend)" != "$((BACKEND_BEFORE + 4))" ]]; then
  OK=0
  DETAIL+=" [log counts: backend $BACKEND_BEFORE -> $(lines backend), console $CONSOLE_BEFORE -> $(lines console)]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-009.2 AC-009.5 AC-009.12 AC-001.61 edge 5 no other host reaches the console"
else
  bad "AC-009.2 AC-009.5 AC-009.12 AC-001.61 edge 5 no other host reaches the console; got:$DETAIL"
fi

# AC-016.8: /actuator/prometheus answers 404 on every public host and reaches no stub.
BACKEND_BEFORE="$(lines backend)"
WEB_BEFORE="$(lines web)"
CONSOLE_BEFORE="$(lines console)"
OK=1
DETAIL=""
for host in "acme.$TSOLVE_DOMAIN" "admin.$TSOLVE_DOMAIN" "api.$TSOLVE_DOMAIN" "login.$TSOLVE_DOMAIN" "$BARE" "$WWW"; do
  https GET "https://$host/actuator/prometheus"
  if [[ "$STATUS" != 404 ]]; then
    OK=0
    DETAIL+=" [$host -> $STATUS]"
  fi
done
if [[ "$(lines backend)" != "$BACKEND_BEFORE" || "$(lines web)" != "$WEB_BEFORE" ||
  "$(lines console)" != "$CONSOLE_BEFORE" ]]; then
  OK=0
  DETAIL+=" [log counts: backend $BACKEND_BEFORE -> $(lines backend), web $WEB_BEFORE -> $(lines web), console $CONSOLE_BEFORE -> $(lines console)]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-016.8 /actuator/prometheus answers 404 on every public host and reaches no stub"
else
  bad "AC-016.8 expected 404 on every public host and no stub reached; got:$DETAIL"
fi

# AC-016.8 edge 121: no variant of /actuator/prometheus reaches the backend or the console.
BACKEND_BEFORE="$(lines backend)"
CONSOLE_BEFORE="$(lines console)"
OK=1
DETAIL=""
for host in "acme.$TSOLVE_DOMAIN" "admin.$TSOLVE_DOMAIN" "$BARE"; do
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
if [[ "$(lines console)" != "$CONSOLE_BEFORE" ]]; then
  OK=0
  DETAIL+=" [console log grew: $CONSOLE_BEFORE -> $(lines console)]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-016.8 edge 121 no variant of /actuator/prometheus reaches the backend"
else
  bad "AC-016.8 edge 121 expected 404 for variants and no backend reach; got:$DETAIL"
fi

# ====================================================================================================================
# PR C: grafana.<base> (KAN-273 Task 25; Grafana signs people in itself, through the realm tsolve-ops)
# ====================================================================================================================
GRAFANA_HOST="grafana.$TSOLVE_DOMAIN"
export HTTPS_RETRY=5

# BUG-482 AC-016.10: the grafana host has no basic authentication of its own and never forwards a client's Authorization.
GRAFANA_BEFORE="$(lines grafana)"
OK=1
DETAIL=""
https GET "https://$GRAFANA_HOST/d/x?y=1"
if [[ "$STATUS" != 200 || "$BODY" != who=grafana\ * ]]; then
  OK=0
  DETAIL+=" [no credentials -> $STATUS '$BODY' (expected the grafana stub)]"
fi
https GET "https://$GRAFANA_HOST/d/x?y=1" -u "admin:some-password"
if [[ "$STATUS" != 200 || "$BODY" != who=grafana\ * || "$BODY" != *" auth=" ]]; then
  OK=0
  DETAIL+=" [with Authorization -> $STATUS '$BODY' (expected the grafana stub, with an empty Authorization header)]"
fi
if [[ "$(lines grafana)" != "$((GRAFANA_BEFORE + 2))" ]]; then
  OK=0
  DETAIL+=" [grafana stub log: $GRAFANA_BEFORE -> $(lines grafana), expected two requests]"
fi
if [[ "$OK" == 1 ]]; then
  pass "BUG-482 AC-016.10 the grafana host asks for no basic authentication and does not forward the Authorization header"
else
  bad "BUG-482 AC-016.10 expected the grafana stub with and without credentials, Authorization stripped; got:$DETAIL"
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
https GET "https://$GRAFANA_HOST/actuator/prometheus" -u "admin:some-password"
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

# ====================================================================================================================
# BUG-533 (KAN-573, platform NFR 7): the access log must hold no token; the backend must still receive it.
# ====================================================================================================================
# Made-up tokens, built at run time so no token-shaped literal is in the repo.
b64url() { printf '%s' "$1" | base64 | tr -d '=\n' | tr '+/' '-_'; }
fake_jwt() { echo "$(b64url '{"alg":"RS256"}').$(b64url "{\"sub\":\"$1\"}").$(b64url "signature-$1")"; }
FORGE_JWT="$(fake_jwt forge-system)"
AUTH_JWT="$(fake_jwt forge-invocation)"
APP_TOKEN_PATH=/api/v1/jira-app/app-token
RECEIVED=1
DETAIL=""
for call in "api.$TSOLVE_DOMAIN x-forge-oauth-system" "acme.$TSOLVE_DOMAIN X-FORGE-OAUTH-SYSTEM" "$BARE X-FORGE-OAUTH-SYSTEM"; do
  read -r host header <<<"$call"
  https POST "https://$host$APP_TOKEN_PATH" -H "$header: $FORGE_JWT" -H "Authorization: Bearer $AUTH_JWT"
  if [[ "$STATUS" != 200 || "$BODY" != who=backend\ *"$FORGE_JWT" ]]; then
    RECEIVED=0
    DETAIL+=" [$host -> $STATUS '$BODY']"
  fi
done

# The three access lines must be there, so that "no token" does not pass on an empty log.
LOGGED="$(grep -cF "\"uri\":\"$APP_TOKEN_PATH\"" /tmp/main.out || true)"
FORGE_LINES="$(grep -cF "$FORGE_JWT" /tmp/main.out || true)"
AUTH_LINES="$(grep -cF "$AUTH_JWT" /tmp/main.out || true)"
JWT_LINES="$(grep -cE 'eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.' /tmp/main.out || true)"
if [[ "$LOGGED" == 3 && "$FORGE_LINES" == 0 && "$AUTH_LINES" == 0 && "$JWT_LINES" == 0 ]]; then
  pass "BUG-533 NFR 7 edge 153 an app-token call logs no X-Forge-Oauth-System or Authorization token, on every host, whatever the header's case"
else
  bad "BUG-533 NFR 7 edge 153 expected 3 app-token access lines and no token; got $LOGGED access lines; lines holding the system token: $FORGE_LINES, the Authorization token: $AUTH_LINES, any JWT: $JWT_LINES"
fi
if [[ "$RECEIVED" == 1 ]]; then
  pass "BUG-533 edge 154 the backend still receives the X-Forge-Oauth-System header"
else
  bad "BUG-533 edge 154 expected the backend stub to answer with the system token on every host; got:$DETAIL"
fi

# A 502 is logged by the default logger, not the site's access log. No keycloak stub runs yet, so login.<base>
# fails at once; no retry, so curl does not repeat the 502.
ERR_JWT="$(fake_jwt forge-error)"
ERR_PATH=/realms/tsolve/bug-533-502
HTTPS_RETRY=0 https GET "https://login.$TSOLVE_DOMAIN$ERR_PATH" -H "X-Forge-Oauth-System: $ERR_JWT"
ERROR_LINES="$(grep -F '"logger":"http.log.error' /tmp/main.out | grep -cF "\"uri\":\"$ERR_PATH\"" || true)"
ERR_JWT_LINES="$(grep -cF "$ERR_JWT" /tmp/main.out || true)"
if [[ "$STATUS" == 502 && "$ERROR_LINES" -ge 1 && "$ERR_JWT_LINES" == 0 ]]; then
  pass "BUG-533 NFR 7 edge 155 a 502 writes an error line that holds no X-Forge-Oauth-System token"
else
  bad "BUG-533 NFR 7 edge 155 expected a 502, an error line and no token; got status $STATUS, error lines: $ERROR_LINES, lines holding the system token: $ERR_JWT_LINES"
fi

# ====================================================================================================================
# BUG-534..536 (KAN-573, platform NFR 7): the other secrets the logs must not hold; upstream and client keep them.
# ====================================================================================================================
fake() { echo "fake-$1-$RANDOM$RANDOM"; }
access() { grep -F '"logger":"http.log.access' /tmp/main.out || true; }
# hits VALUE: log lines that hold VALUE. field_hits FIELD VALUE: occurrences of that JSON field that hold VALUE.
hits() { grep -cF -- "$1" /tmp/main.out || true; }
field_hits() { grep -oE "\"$1\":(\"[^\"]*\"|\\[\"[^\"]*\"\\])" /tmp/main.out | grep -cF -- "$2" || true; }
ACME="acme.$TSOLVE_DOMAIN"
LOGIN="login.$TSOLVE_DOMAIN"

# BUG-534: the sign-up verification token in the X-Signup-Token request header.
SIGNUP="$(fake signup)"
SITE_PATH=/api/v1/signups/site-names/acme
RECEIVED=1
for header in x-signup-token X-SIGNUP-TOKEN; do
  https GET "https://$BARE$SITE_PATH" -H "$header: $SIGNUP"
  [[ "$STATUS" == 200 && "$BODY" == who=backend\ *"$SIGNUP" ]] || RECEIVED=0
done
LOGGED="$(access | grep -cF "\"uri\":\"$SITE_PATH\"" || true)"
LEAKS="$(hits "$SIGNUP")"
if [[ "$LOGGED" == 2 && "$LEAKS" == 0 && "$RECEIVED" == 1 ]]; then
  pass "BUG-534 NFR 7 edge 156 a site-name check logs no X-Signup-Token, whatever the header's case"
else
  bad "BUG-534 NFR 7 edge 156 expected 2 access lines, no token in the log and the token at the backend; got $LOGGED access lines, lines holding the token: $LEAKS (X-Signup-Token fields: $(field_hits X-Signup-Token "$SIGNUP")), backend received: $RECEIVED"
fi

# BUG-534: the same token in the Location fragment of the Verify-link redirect.
LINK="$(fake link)"
https GET "https://$BARE/api/v1/signups/links/$LINK"
LOCATION="$(header_of location)"
LOGGED="$(access | grep -F "\"uri\":\"/api/v1/signups/links/" | grep -cF '"Location":[' || true)"
LEAKS="$(field_hits Location "$LINK")"
if [[ "$LOCATION" == "/signup/company#token=$LINK" && "$LOGGED" == 1 && "$LEAKS" == 0 ]]; then
  pass "BUG-534 NFR 7 edge 157 a Verify-link redirect logs no sign-up token in Location; the client still gets it"
else
  bad "BUG-534 NFR 7 edge 157 expected the client's Location unchanged, 1 access line with a Location and no token in it; got client Location '$LOCATION', access lines: $LOGGED, Location fields holding the token: $LEAKS"
fi

# BUG-535: tokens in a path segment.
A1="$(fake a1)"
A2="$(fake a2)"
A3="$(fake a3)"
L2="$(fake l2)"
TOKEN_URIS='"uri":"(/[Aa]nswer/|/api/v1/issue-answers/|/api/v1/signups/links/)'
BEFORE="$(access | grep -cE "$TOKEN_URIS" || true)"
REACHED=1
https GET "https://$ACME/answer/$A1"
[[ "$BODY" == who=web\ *"uri=/answer/$A1 "* ]] || REACHED=0
https GET "https://$ACME/Answer/$A2"
[[ "$BODY" == who=web\ *"uri=/Answer/$A2 "* ]] || REACHED=0
https POST "https://$ACME/api/v1/issue-answers/$A3"
[[ "$BODY" == who=backend\ *"$A3"* ]] || REACHED=0
https POST "https://$ACME/api/v1/issue-answers/$A3/reason"
[[ "$BODY" == who=backend\ *"$A3/reason"* ]] || REACHED=0
https GET "https://$BARE/api/v1/signups/links/$L2"
[[ "$BODY" == who=backend\ *"$L2"* ]] || REACHED=0
LOGGED="$(($(access | grep -cE "$TOKEN_URIS" || true) - BEFORE))"
REASON="$(access | grep -cE '"uri":"/api/v1/issue-answers/[^"]*/reason"' || true)"
LEAKS=""
for value in "$A1" "$A2" "$A3" "$L2"; do LEAKS+="$(field_hits uri "$value") "; done
if [[ "$LOGGED" == 5 && "$LEAKS" == "0 0 0 0 " && "$REASON" -ge 1 && "$REACHED" == 1 ]]; then
  pass "BUG-535 NFR 7 edge 158 tokens in the answer and link paths are not logged; the requests still reach their upstream"
else
  bad "BUG-535 NFR 7 edge 158 expected 5 access lines, no token in any uri, /reason kept and every upstream reached; got $LOGGED access lines, uri fields holding A1 A2 A3 L2: $LEAKS, uris ending /reason: $REASON, upstreams reached: $REACHED"
fi

# BUG-535: the answer page's URL, token included, as the Referer of its asset and API calls.
R1="$(fake r1)"
C1="$(fake c1)"
https GET "https://$ACME/assets/x.js" -H "Referer: https://$ACME/answer/$R1" -H "Cookie: SESSION=$C1"
https POST "https://$ACME/api/v1/issue-answers/x" -H "Referer: https://$ACME/answer/$R1"
LOGGED="$(access | grep -cF "\"Referer\":[\"https://$ACME/answer/" || true)"
LEAKS="$(hits "$R1")"
COOKIE_LEAKS="$(hits "$C1")"
if [[ "$LOGGED" == 2 && "$LEAKS" == 0 && "$COOKIE_LEAKS" == 0 ]]; then
  pass "BUG-535 NFR 7 edge 159 a Referer from the answer page holds no token; Cookie stays redacted"
else
  bad "BUG-535 NFR 7 edge 159 expected 2 access lines with the Referer host kept, no token and no cookie; got $LOGGED access lines, lines holding the Referer token: $LEAKS (Referer fields: $(field_hits Referer "$R1")), the cookie: $COOKIE_LEAKS"
fi

# BUG-536: OIDC and Keycloak credentials in the query. No keycloak stub runs yet, so the login host answers 502.
S="$(fake state)"
SS="$(fake sessionstate)"
C="$(fake code)"
KJWT="$(fake_jwt keycloak-action)"
IJWT="$(fake_jwt id-token-hint)"
SC="$(fake sessioncode)"
https GET "https://$ACME/api/v1/auth/callback?state=$S&session_state=$SS&iss=x&code=$C&codex=keep&xstate=keep"
RECEIVED=0
[[ "$BODY" != who=backend\ *"code=$C"* ]] || RECEIVED=1
for path in "login-actions/action-token?key=$KJWT&client_id=web&tab_id=t1" \
  "protocol/openid-connect/logout?id_token_hint=$IJWT&post_logout_redirect_uri=x" \
  "login-actions/authenticate?session_code=$SC&execution=e&client_id=web"; do
  HTTPS_RETRY=0 https GET "https://$LOGIN/realms/tsolve/$path"
done
CALLBACK="$(access | grep -F '"uri":"/api/v1/auth/callback?' | grep -F 'iss=x' | grep -F 'codex=keep' | grep -cF 'xstate=keep' || true)"
LOGGED="$(access | grep -cE '"uri":"/realms/tsolve/(login-actions|protocol)/' || true)"
KEPT="$(access | grep -F '"uri":"/realms/tsolve/login-actions/' | grep -cF 'client_id=web' || true)"
LEAKS=""
for value in "$S" "$SS" "$C" "$KJWT" "$IJWT" "$SC"; do LEAKS+="$(hits "$value") "; done
if [[ "$CALLBACK" == 1 && "$LOGGED" == 3 && "$KEPT" -ge 1 && "$LEAKS" == "0 0 0 0 0 0 " && "$RECEIVED" == 1 ]]; then
  pass "BUG-536 NFR 7 edge 160 OIDC and Keycloak query credentials are not logged; other query values are kept"
else
  bad "BUG-536 NFR 7 edge 160 expected the callback and 3 login lines with the other values kept and no credential; got callback lines: $CALLBACK, login lines: $LOGGED (client_id kept: $KEPT), lines holding state, session_state, code, key, id_token_hint, session_code: $LEAKS, backend received the code: $RECEIVED"
fi

# BUG-536: the same credentials in a redirect's Location (www -> bare).
C2="$(fake c2)"
S2="$(fake s2)"
https GET "https://$WWW/api/v1/auth/callback?code=$C2&state=$S2"
LOCATION="$(header_of location)"
LOGGED="$(access | grep -F "\"host\":\"$WWW\"" | grep -F '"uri":"/api/v1/auth/callback?' | grep -cF '"Location":[' || true)"
LEAKS="$(field_hits Location "$C2") $(field_hits Location "$S2")"
if [[ "$STATUS" == 308 && "$LOCATION" == "https://$BARE/api/v1/auth/callback?code=$C2&state=$S2" &&
  "$LOGGED" == 1 && "$LEAKS" == "0 0" ]]; then
  pass "BUG-536 NFR 7 edge 161 a redirect Location logs no query credential; the client still gets it"
else
  bad "BUG-536 NFR 7 edge 161 expected a 308 with the client's Location unchanged and no credential in the logged one; got $STATUS '$LOCATION', access lines with a Location: $LOGGED, Location fields holding code, state: $LEAKS"
fi

# BUG-534..536: the 502 error line comes from the default logger. One request carries all of them.
P9="$(fake p9)"
K9="$(fake k9)"
S9="$(fake s9)"
R9="$(fake r9)"
HTTPS_RETRY=0 https GET "https://$LOGIN/realms/tsolve/answer/$P9?key=$K9" \
  -H "X-Signup-Token: $S9" -H "Referer: https://$ACME/answer/$R9"
grep -F '"logger":"http.log.error' /tmp/main.out | grep -F '"uri":"/realms/tsolve/answer/' >/tmp/error.lines || true
ERROR_LINES="$(wc -l </tmp/error.lines | tr -d ' ')"
error_hits() { grep -cF -- "$1" /tmp/error.lines || true; }
# error_check VALUES_HOLDING_LINES TEXT
error_check() {
  if [[ "$STATUS" == 502 && "$ERROR_LINES" -ge 1 && "${1//[0 ]/}" == "" ]]; then
    pass "$2"
  else
    bad "$2; got status $STATUS, error lines: $ERROR_LINES, lines holding the value(s): $1"
  fi
}
error_check "$(error_hits "$S9")" "BUG-534 NFR 7 edge 162 a 502 error line holds no X-Signup-Token"
error_check "$(error_hits "$P9") $(error_hits "$R9")" "BUG-535 NFR 7 edge 163 a 502 error line holds no path or Referer token"
error_check "$(error_hits "$K9")" "BUG-536 NFR 7 edge 164 a 502 error line holds no query credential"

# ====================================================================================================================
# KAN-262, BUG-825: a Workspace site created after the proxy started is in no list; it must be served all the same.
# ====================================================================================================================
NEWCO="newco.$TSOLVE_DOMAIN"
LOCAL_CA=/data/caddy/pki/authorities/local/root.crt
export HTTPS_RETRY=2
# The names in the certificate the proxy serves for HOST; nothing when the handshake fails.
san_of() {
  openssl s_client -connect 127.0.0.1:443 -servername "$1" </dev/null 2>/dev/null |
    openssl x509 -noout -ext subjectAltName 2>/dev/null | tail -n +2 | tr -d ' ' || true
}
all_lines() { echo "backend=$(lines backend) web=$(lines web) console=$(lines console) grafana=$(lines grafana)"; }

# AC-009.1: curl verifies the certificate against the internal CA (no -k).
: >/tmp/headers
STATUS="$(curl -sS --retry 2 --retry-delay 1 --retry-all-errors --cacert "$LOCAL_CA" --resolve "$NEWCO:443:127.0.0.1" \
  -D /tmp/headers -o /dev/null -w '%{http_code}' "https://$NEWCO/" 2>/tmp/curl.err || true)"
if [[ "$STATUS" == 200 ]] && grep -qi '^strict-transport-security:' /tmp/headers; then
  pass "AC-009.1 BUG-825 a Workspace site that is in no list answers over HTTPS with a valid certificate"
else
  bad "AC-009.1 BUG-825 a Workspace site that is in no list answers over HTTPS with a valid certificate: expected 200 with Strict-Transport-Security; got $STATUS ($(tail -n 1 /tmp/curl.err))"
fi

# AC-009.2 AC-009.6: the routes of that site.
BACKEND_BEFORE="$(lines backend)"
WEB_BEFORE="$(lines web)"
CONSOLE_BEFORE="$(lines console)"
OK=1
DETAIL=""
for path in /api/v1/me /api/v1/review-queue/events; do
  https GET "https://$NEWCO$path" -H 'Forwarded: host=evil' -H 'X-Forwarded-Host: evil'
  if [[ "$STATUS" != 200 || "$BODY" != "who=backend host=$NEWCO uri=$path fwd= xfh=$NEWCO" ]]; then
    OK=0
    DETAIL+=" [$path -> $STATUS '$BODY']"
  fi
done
for path in / /tickets; do
  https GET "https://$NEWCO$path"
  if [[ "$STATUS" != 200 || "$BODY" != who=web\ * ]]; then
    OK=0
    DETAIL+=" [$path -> $STATUS '$BODY']"
  fi
done
if [[ "$(lines backend)" != "$((BACKEND_BEFORE + 2))" || "$(lines web)" != "$((WEB_BEFORE + 2))" ||
  "$(lines console)" != "$CONSOLE_BEFORE" ]]; then
  OK=0
  DETAIL+=" [log counts: backend $BACKEND_BEFORE -> $(lines backend), web $WEB_BEFORE -> $(lines web), console $CONSOLE_BEFORE -> $(lines console)]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-009.2 AC-009.6 BUG-825 on that site /api/* reaches the backend with the original Host, every other path the web app"
else
  bad "AC-009.2 AC-009.6 BUG-825 on that site /api/* reaches the backend with the original Host, every other path the web app; got:$DETAIL"
fi

# AC-009.1 edge 47: what production asks Let's Encrypt for. Adapt only, no network call.
OK=0
if TSOLVE_DOMAIN=tsolve.io.vn TSOLVE_SITE_HOSTS=acme.tsolve.io.vn \
  caddy adapt --validate --config /etc/caddy/Caddyfile --adapter caddyfile >/tmp/io.json 2>/tmp/io.err; then
  jq -e '.apps.tls.automation.policies // [] |
    [.[] | select((.subjects // []) | index("*.tsolve.io.vn"))] as $wildcard |
    ($wildcard | length) == 1 and (($wildcard[0].issuers // []) | length) >= 1 and
    ($wildcard[0].issuers | all(.module == "acme" and .challenges.dns.provider.name == "cloudflare" and
      .challenges.dns.provider.api_token == "{env.CLOUDFLARE_API_TOKEN}")) and
    any(.[]; (.subjects // []) | index("tsolve.io.vn"))' /tmp/io.json >/dev/null && OK=1
  if grep -qF "$CLOUDFLARE_API_TOKEN" /tmp/io.json; then OK=0; fi
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-009.1 edge 47 the wildcard certificate comes from Cloudflare DNS-01, with the token read from the environment"
else
  bad "AC-009.1 edge 47 the wildcard certificate comes from Cloudflare DNS-01, with the token read from the environment; the automation policies were: $(jq -c '.apps.tls.automation.policies // []' /tmp/io.json 2>/dev/null || tail -n 1 /tmp/io.err)"
fi

# AC-009.1 edge 47: a token Cloudflare refuses must not take down the hosts that are not Workspace sites.
OK=1
DETAIL=""
for host in "admin.$TSOLVE_DOMAIN" "login.$TSOLVE_DOMAIN" "api.$TSOLVE_DOMAIN" "$WWW" "grafana.$TSOLVE_DOMAIN"; do
  SAN="$(san_of "$host")"
  if [[ "$SAN" != "DNS:$host" ]]; then
    OK=0
    DETAIL+=" [$host -> '$SAN']"
  fi
done
if [[ "$OK" == 1 ]]; then
  pass "AC-009.1 edge 47 admin, login, api, www and grafana keep a certificate of their own"
else
  bad "AC-009.1 edge 47 admin, login, api, www and grafana keep a certificate of their own; got:$DETAIL"
fi

# AC-009.1 edge 48: the wildcard covers one level only.
BEFORE="$(all_lines)"
HTTPS_RETRY=1 https GET "https://a.b.$TSOLVE_DOMAIN/api/v1/me"
SAN="$(san_of "a.b.$TSOLVE_DOMAIN")"
if [[ "$STATUS" == 000 && -z "$SAN" && "$(all_lines)" == "$BEFORE" ]]; then
  pass "AC-009.1 edge 48 a host two levels deep gets no certificate and reaches no stub"
else
  bad "AC-009.1 edge 48 a host two levels deep gets no certificate and reaches no stub; got status $STATUS, certificate '$SAN', stub logs $BEFORE -> $(all_lines)"
fi

# AC-009.8: plain HTTP.
BEFORE="$(all_lines)"
https GET "http://$NEWCO/x?y=1"
LOCATION="$(header_of location)"
if [[ "$STATUS" == 308 && "$LOCATION" == "https://$NEWCO/x?y=1" && "$(all_lines)" == "$BEFORE" ]]; then
  pass "AC-009.8 plain HTTP on a Workspace site redirects to HTTPS"
else
  bad "AC-009.8 plain HTTP on a Workspace site redirects to HTTPS; got $STATUS '$LOCATION', stub logs $BEFORE -> $(all_lines)"
fi

# AC-009.5: api. serves the Jira app calls and the health check only.
BEFORE="$(all_lines)"
BACKEND_BEFORE="$(lines backend)"
WEB_BEFORE="$(lines web)"
CONSOLE_BEFORE="$(lines console)"
OK=1
DETAIL=""
for path in /api/v1/jira-app/ping /actuator/health; do
  https GET "https://api.$TSOLVE_DOMAIN$path"
  if [[ "$STATUS" != 200 || "$BODY" != who=backend\ * ]]; then
    OK=0
    DETAIL+=" [$path -> $STATUS '$BODY']"
  fi
done
for path in / /api/v1/me /api/v1/jira-appx; do
  https GET "https://api.$TSOLVE_DOMAIN$path"
  if [[ "$STATUS" != 404 ]]; then
    OK=0
    DETAIL+=" [$path -> $STATUS '$BODY']"
  fi
done
if [[ "$(lines backend)" != "$((BACKEND_BEFORE + 2))" || "$(lines web)" != "$WEB_BEFORE" ||
  "$(lines console)" != "$CONSOLE_BEFORE" ]]; then
  OK=0
  DETAIL+=" [stub logs $BEFORE -> $(all_lines)]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-009.5 api. serves only the Jira app calls and the health check"
else
  bad "AC-009.5 api. serves only the Jira app calls and the health check; got:$DETAIL"
fi

# AC-009.4: login. goes to Keycloak. The stub starts only now: the 502 checks above need it to be down.
start_stub keycloak 127.0.0.6
BACKEND_BEFORE="$(lines backend)"
WEB_BEFORE="$(lines web)"
CONSOLE_BEFORE="$(lines console)"
OK=1
DETAIL=""
https GET "https://login.$TSOLVE_DOMAIN/realms/tsolve/x"
if [[ "$STATUS" != 200 || "$BODY" != who=keycloak\ * ]]; then
  OK=0
  DETAIL+=" [/realms/tsolve/x -> $STATUS '$BODY']"
fi
for path in /admin /realms/master /api/v1/me; do
  https GET "https://login.$TSOLVE_DOMAIN$path"
  if [[ "$STATUS" != 404 ]]; then
    OK=0
    DETAIL+=" [$path -> $STATUS '$BODY']"
  fi
done
if [[ "$(lines keycloak)" != 1 || "$(lines backend)" != "$BACKEND_BEFORE" || "$(lines web)" != "$WEB_BEFORE" ||
  "$(lines console)" != "$CONSOLE_BEFORE" ]]; then
  OK=0
  DETAIL+=" [log counts: keycloak $(lines keycloak), backend $BACKEND_BEFORE -> $(lines backend), web $WEB_BEFORE -> $(lines web), console $CONSOLE_BEFORE -> $(lines console)]"
fi
if [[ "$OK" == 1 ]]; then
  pass "AC-009.4 login. reaches Keycloak and no backend process"
else
  bad "AC-009.4 login. reaches Keycloak and no backend process; got:$DETAIL"
fi

# AC-009.9: the backend is stopped and comes back 3 s later; the proxy holds the request (curl does not retry).
# Keep this check last: it restarts the backend stub.
kill "$BACKEND_PID"
wait "$BACKEND_PID" || true
(
  sleep 3
  exec caddy run --config /tmp/backend.caddyfile --adapter caddyfile >/tmp/backend.out 2>&1
) &
: >/tmp/body
read -r STATUS TAKEN <<<"$(curl -sk --max-time 40 --resolve "$NEWCO:443:127.0.0.1" -o /tmp/body \
  -w '%{http_code} %{time_total}' "https://$NEWCO/api/v1/me" || true)"
BODY="$(cat /tmp/body)"
if [[ "$STATUS" == 200 && "${TAKEN%%.*}" -ge 2 && "$BODY" == who=backend\ host="$NEWCO"\ * ]]; then
  pass "AC-009.9 a request to that site waits for a restarting backend instead of answering 502"
else
  bad "AC-009.9 a request to that site waits for a restarting backend instead of answering 502: expected 200 from the backend after at least 2 s; got $STATUS after $TAKEN s '$BODY'"
fi

if [[ "$FAILURES" -ne 0 ]]; then
  echo "caddy-hosts: $FAILURES check(s) failed"
  exit 1
fi
echo "caddy-hosts: all checks passed"
