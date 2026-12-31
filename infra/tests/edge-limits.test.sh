#!/usr/bin/env bash
# KAN-452 BUG-369 (platform AC-014.9 to AC-014.11): the edge refuses a large body, a stalled client and a burst.
# Runs the real Caddyfile in a throwaway container of infra/caddy/Dockerfile with small limits; a stub stands in for the
# backend and reads the whole body. Each check uses its own client address in 127.0.0.0/8, so it has its own budget.
# Usage: bash infra/tests/edge-limits.test.sh   (needs docker, the Go module proxy and the package mirror)
set -Eeuo pipefail

FAILURES=0
pass() { echo "ok   $1"; }
bad() {
  echo "FAIL $1"
  FAILURES=$((FAILURES + 1))
}

if [[ -z "${INSIDE_CONTAINER:-}" ]]; then
  HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

  # AC-014.9: the shipped limit lets ten files of FILE_STORAGE_MAX_BYTES pass in one Wiki upload, and is the same in
  # both files that hold a default.
  EDGE="$(sed -n 's/^ *EDGE_MAX_BODY_BYTES: \${EDGE_MAX_BODY_BYTES:-\([0-9]*\)}$/\1/p' "$HERE/../compose.staging.yml")"
  FILE="$(sed -n 's/^FILE_STORAGE_MAX_BYTES=\([0-9]*\)$/\1/p' "$HERE/../staging.env.example")"
  if [[ -n "$EDGE" && -n "$FILE" && "$EDGE" -gt $((FILE * 10)) ]] &&
    [[ "$(grep -c "EDGE_MAX_BODY_BYTES:$EDGE}" "$HERE/../caddy/Caddyfile")" == 2 ]]; then
    pass "AC-014.9 edge 69 the shipped body limit is larger than ten files of FILE_STORAGE_MAX_BYTES"
  else
    bad "AC-014.9 edge 69 expected one EDGE_MAX_BODY_BYTES default above ten times FILE_STORAGE_MAX_BYTES; got '$EDGE' and '$FILE'"
  fi

  IMAGE="$(docker build -q "$HERE/../caddy")"
  # MSYS_NO_PATHCONV: Git Bash on Windows must not rewrite the container paths.
  MSYS_NO_PATHCONV=1 docker run --rm -e INSIDE_CONTAINER=1 --add-host backend:127.0.0.2 --add-host web:127.0.0.2 \
    -e TSOLVE_DOMAIN=tsolve.localhost -e TSOLVE_SITE_HOSTS=acme.tsolve.localhost -e ACME_EMAIL= \
    -e EDGE_MAX_BODY_BYTES=2000 -e EDGE_TIMEOUT_SECONDS=2 -e EDGE_RATE_WINDOW_SECONDS=5 -e EDGE_RATE_PER_IP=20 \
    -e EDGE_RATE_PER_SITE=30 \
    -v "$HERE/../caddy/Caddyfile:/etc/caddy/Caddyfile:ro" -v "$HERE/edge-limits.test.sh:/test.sh:ro" \
    "$IMAGE" sh -c 'apk add --no-cache bash curl jq openssl >/dev/null && bash /test.sh' || FAILURES=$((FAILURES + 1))
  [[ "$FAILURES" == 0 ]]
  exit $?
fi

# ---- inside the container ------------------------------------------------------------------------------------------
SITE=acme.tsolve.localhost
BARE=tsolve.localhost
cat >/tmp/stub.caddyfile <<'STUB'
{
	admin off
	auto_https off
}
http://:8080 {
	bind 127.0.0.2
	log {
		output file /tmp/backend.log
		format json
	}
	# {http.request.body} makes the stub read the body to its end
	respond "read={http.request.body}" 200
}
STUB
caddy run --config /tmp/stub.caddyfile --adapter caddyfile >/tmp/stub.out 2>&1 &
# The proxy under test: the real Caddyfile as adapted JSON, with only the wildcard certificate's issuer (ACME with
# DNS-01 in production) replaced by the internal CA. With any ACME issuer left it is not run. The token is not a real one.
export CLOUDFLARE_API_TOKEN=dummy-token-for-tests-0123456789abcdefghij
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

# call ADDRESS HOST PATH [curl args...]: prints the status of each request; the headers go to /tmp/headers.
call() {
  local address="$1" host="$2" path="$3"
  shift 3
  curl -sk --max-time 15 --interface "$address" --resolve "$host:443:127.0.0.1" -D /tmp/headers -o /dev/null \
    -w '%{http_code}\n' "$@" "https://$host$path" || true
}
reached() { wc -l </tmp/backend.log | tr -d ' '; }

for _ in $(seq 1 30); do
  [[ "$(call 127.0.9.1 "$BARE" /api/ready)" == 200 ]] && break
  sleep 1
done
if [[ "$(call 127.0.9.2 "$SITE" /api/ready)" != 200 ]]; then
  echo "FAIL setup: the proxy under test did not answer; its log was:"
  cat /tmp/main.out
  exit 1
fi

# AC-014.9: at the limit the body passes; one byte more gets 413 and the backend sees nothing.
head -c 2000 /dev/zero | tr '\0' a >/tmp/fits
head -c 2001 /dev/zero | tr '\0' a >/tmp/large
FITS="$(call 127.0.1.1 "$SITE" /api/v1/files -H 'Expect:' --data-binary @/tmp/fits)"
BEFORE="$(reached)"
LARGE=""
for host in "$SITE" "$BARE" "api.$BARE" "admin.$BARE"; do
  LARGE+="$(call 127.0.1.1 "$host" /api/v1/jira-app/files -H 'Expect:' --data-binary @/tmp/large) "
done
AFTER="$(reached)"
CHUNKED="$(call 127.0.1.1 "$SITE" /api/v1/files -H 'Expect:' -H 'Transfer-Encoding: chunked' --http1.1 --data-binary @/tmp/large)"
if [[ "$FITS" == 200 && "$LARGE" == "413 413 413 413 " && "$BEFORE" == "$AFTER" && "$CHUNKED" == 413 ]]; then
  pass "BUG-369 AC-014.9 edge 69 a body over EDGE_MAX_BODY_BYTES gets 413 on every host, with or without a length; one at the limit passes"
else
  bad "BUG-369 AC-014.9 edge 69 expected 200, 413 413 413 413 (nothing at the backend) and 413; got $FITS, $LARGE(backend $BEFORE -> $AFTER) and $CHUNKED"
fi

# AC-014.10: an unfinished header, a stalled body and an idle connection are closed after EDGE_TIMEOUT_SECONDS (2).
# stalled BYTES: seconds until the edge closes a connection that sent BYTES and then nothing (12 = never).
stalled() {
  local start=$SECONDS
  timeout 12 openssl s_client -quiet -connect 127.0.0.1:443 -servername "$SITE" >/dev/null 2>&1 \
    < <(printf "$1"; sleep 13) || true
  echo $((SECONDS - start))
}
HEADER="$(stalled "GET /api/v1/me HTTP/1.1\r\nHost: $SITE\r\n")"
BODY="$(stalled "POST /api/v1/me HTTP/1.1\r\nHost: $SITE\r\nContent-Length: 100\r\n\r\nabc")"
IDLE="$(stalled "GET /api/v1/me HTTP/1.1\r\nHost: $SITE\r\n\r\n")"
OK=1
for seconds in "$HEADER" "$BODY" "$IDLE"; do ((seconds >= 1 && seconds <= 8)) || OK=0; done
if [[ "$OK" == 1 ]]; then
  pass "BUG-369 AC-014.10 an unfinished header, a stalled body and an idle connection are closed after EDGE_TIMEOUT_SECONDS"
else
  bad "BUG-369 AC-014.10 expected every connection closed after about 2 s; got header $HEADER s, body $BODY s, idle $IDLE s"
fi

# AC-014.11: request 21 of one address gets 429 with Retry-After, on another host too, and never reaches the backend.
sleep 6
BEFORE="$(reached)"
CODES="$(call 127.0.2.1 "$SITE" '/api/v1/me?[1-25]')"
RETRY="$(tr -d '\r' </tmp/headers | grep -ic '^retry-after: [0-9]' || true)"
AFTER="$(reached)"
OTHER_HOST="$(call 127.0.2.1 "$BARE" /api/v1/me)"
OTHER_IP="$(call 127.0.2.2 "$SITE" /api/v1/me)"
PASSED="$(grep -c 200 <<<"$CODES" || true)"
REFUSED="$(grep -c 429 <<<"$CODES" || true)"
if [[ "$PASSED" == 20 && "$REFUSED" == 5 && "$RETRY" == 5 && $((AFTER - BEFORE)) == 20 && "$OTHER_HOST" == 429 && "$OTHER_IP" == 200 ]]; then
  pass "BUG-369 AC-014.11 edge 68 one address over EDGE_RATE_PER_IP gets 429 with Retry-After; the backend and other addresses do not notice"
else
  bad "BUG-369 AC-014.11 edge 68 expected 20 x 200, 5 x 429 with Retry-After, 20 at the backend, 429 on the other host and 200 for another address; got $PASSED, $REFUSED ($RETRY), $((AFTER - BEFORE)), $OTHER_HOST, $OTHER_IP"
fi

# AC-014.11: two addresses, each under its own limit, together pass the limit of the site; another host is not affected.
sleep 6
CODES="$(
  call 127.0.3.1 "$SITE" '/api/v1/me?[1-18]'
  call 127.0.3.2 "$SITE" '/api/v1/me?[1-18]'
)"
RETRY="$(tr -d '\r' </tmp/headers | grep -ic '^retry-after: [0-9]' || true)"
OTHER_HOST="$(call 127.0.3.3 "$BARE" /api/v1/me)"
PASSED="$(grep -c 200 <<<"$CODES" || true)"
REFUSED="$(grep -c 429 <<<"$CODES" || true)"
if [[ "$PASSED" == 30 && "$REFUSED" == 6 && "$RETRY" == 6 && "$OTHER_HOST" == 200 ]]; then
  pass "BUG-369 AC-014.11 one site over EDGE_RATE_PER_SITE gets 429 with Retry-After; another host still answers"
else
  bad "BUG-369 AC-014.11 expected 30 x 200, 6 x 429 with Retry-After and 200 on the other host; got $PASSED, $REFUSED ($RETRY), $OTHER_HOST"
fi

[[ "$FAILURES" == 0 ]] || { echo "---- edge log"; tail -n 20 /tmp/main.out; }
[[ "$FAILURES" == 0 ]]
