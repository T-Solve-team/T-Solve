#!/usr/bin/env bash
# KAN-273 Task 25 (platform AC-014.7, AC-016.8): the real monitoring stack (infra/compose.monitoring.yml) with a real
# Redis and PostgreSQL, and stubs for backend, worker, Keycloak and the alert channel (fixtures/monitoring.compose.yml).
# Test names below start with their AC id or edge number. Local only, by hand; takes some minutes.
#
# It relies on: services `grafana` (:3000) and `prometheus` (:9090) on the `tsolve` network (not external);
# GRAFANA_ADMIN_USER / GRAFANA_ADMIN_PASSWORD are Grafana's admin; GRAFANA_ALERT_WEBHOOK_URL is the alert channel.
# Nothing publishes a port: every HTTP call is made from inside the webhook-sink container.
# Usage: bash infra/tests/monitoring.test.sh   (Docker Desktop must be running)
set -Euo pipefail
export MSYS_NO_PATHCONV=1

# Relative compose paths only: Git Bash paths mean nothing to docker.exe once path conversion is off.
cd "$(dirname "${BASH_SOURCE[0]}")/.." || exit 1

export GRAFANA_ADMIN_USER=admin
export GRAFANA_ADMIN_PASSWORD=monitoring-test-only
export GRAFANA_ALERT_WEBHOOK_URL=
export REDIS_PASSWORD=monitoring-test-only
export POSTGRES_PASSWORD=monitoring-test-only
SINK_URL=http://webhook-sink:8080/hook

NAME_ALERT='AC-014.7 stopping Redis sends "Redis unreachable" to the channel and resolves on restart'
NAME_EMPTY='edge 133 an empty webhook URL does not stop Grafana'
NAME_TARGETS='AC-016.8 the backend and worker targets are up'

FAILURES=0
pass() { echo "ok   $1"; }
bad() {
  echo "FAIL $1"
  FAILURES=$((FAILURES + 1))
}
stop_all() { # the stack could not start: no test can run
  for name in "$NAME_EMPTY" "$NAME_TARGETS" "$NAME_ALERT"; do bad "$name: $1"; done
  echo "monitoring: $FAILURES check(s) failed"
  exit 1
}

dc() {
  docker compose -p tsolve-monitoring-test -f compose.monitoring.yml -f tests/fixtures/monitoring.compose.yml "$@"
}

[[ -f compose.monitoring.yml ]] || stop_all "infra/compose.monitoring.yml does not exist"

trap 'dc down -v --remove-orphans >/dev/null 2>&1' EXIT
dc down -v --remove-orphans >/dev/null 2>&1

# Python helpers, run inside the sink container in front of each probe below.
HELPERS='
import base64, json, os, sys, time, urllib.parse, urllib.request

GRAFANA = "http://grafana:3000"
PROMETHEUS = "http://prometheus:9090"
SINK = "http://127.0.0.1:8080"

def call(url, method="GET"):
    request = urllib.request.Request(url, method=method)
    if url.startswith(GRAFANA):
        login = os.environ["GF_USER"] + ":" + os.environ["GF_PASSWORD"]
        request.add_header("Authorization", "Basic " + base64.b64encode(login.encode()).decode())
    with urllib.request.urlopen(request, timeout=5) as response:
        body = response.read()
    return json.loads(body) if body else None

def wait_for(what, seconds, check):
    deadline = time.time() + seconds
    while True:
        try:
            done, seen = check()
        except Exception as error:
            done, seen = False, repr(error)
        if done:
            return
        if time.time() > deadline:
            sys.exit("     " + what + ": not within " + str(seconds) + " s; last seen: " + str(seen)[:600])
        time.sleep(3)

def redis_rule():
    groups = call(GRAFANA + "/api/prometheus/grafana/api/v1/rules")["data"]["groups"]
    return [rule for group in groups for rule in group["rules"] if rule["name"] == "Redis unreachable"]

def evaluated(rule):
    return not rule["lastEvaluation"].startswith("0001") and rule["health"] != "error"

def query(expression):
    url = PROMETHEUS + "/api/v1/query?" + urllib.parse.urlencode({"query": expression})
    return call(url)["data"]["result"]

def message(word):
    received = call(SINK + "/messages")
    found = any("Redis unreachable" in body and word in body.lower() for body in received)
    return found, received
'

# probe <<'PY' ... PY : runs the helpers plus the given program; non-zero exit with a reason when a wait runs out.
probe() {
  { printf '%s\n' "$HELPERS" && cat; } |
    dc exec -T -e "GF_USER=$GRAFANA_ADMIN_USER" -e "GF_PASSWORD=$GRAFANA_ADMIN_PASSWORD" webhook-sink python3 -
}

dc up -d >/tmp/monitoring-up.log 2>&1 || {
  cat /tmp/monitoring-up.log
  stop_all "the stack did not start (docker compose up failed, output above)"
}
dc up -d --wait webhook-sink >/dev/null 2>&1 || stop_all "the webhook sink stub did not start"

# --------------------------------------------------------------------------------------------------------------------
# edge 133: with an empty webhook URL Grafana is healthy and the rule is evaluated.
if probe <<'PY'; then
def healthy():
    health = call(GRAFANA + "/api/health")
    return health.get("database") == "ok", health

def evaluating():
    rules = redis_rule()
    return bool(rules) and evaluated(rules[0]), rules

wait_for("Grafana healthy", 120, healthy)
wait_for('the rule "Redis unreachable" evaluated without error', 150, evaluating)
PY
  pass "$NAME_EMPTY"
else
  bad "$NAME_EMPTY"
  dc logs --tail 20 grafana
fi

# --------------------------------------------------------------------------------------------------------------------
# AC-016.8: Prometheus scrapes both processes successfully, every 15 s.
if probe <<'PY'; then
def targets():
    active = call(PROMETHEUS + "/api/v1/targets?state=active")["data"]["activeTargets"]
    seen = {t["scrapeUrl"]: (t["health"], t["scrapeInterval"]) for t in active}
    wanted = ["http://" + host + ":8080/actuator/prometheus" for host in ("backend", "worker")]
    return all(seen.get(url) == ("up", "15s") for url in wanted), seen

wait_for("backend and worker targets up at 15 s", 90, targets)
PY
  pass "$NAME_TARGETS"
else
  bad "$NAME_TARGETS"
  dc logs --tail 20 prometheus
fi

# --------------------------------------------------------------------------------------------------------------------
# AC-014.7: the alert reaches the channel when Redis stops, and resolves when it is back.
alert_test() {
  export GRAFANA_ALERT_WEBHOOK_URL="$SINK_URL"
  dc up -d >/tmp/monitoring-up.log 2>&1 || {
    cat /tmp/monitoring-up.log
    return 1
  }
  # Start from a quiet state, so a message left from the start of the stack cannot count.
  probe <<'PY' || return 1
def quiet():
    up = query("redis_up")
    down = query("tsolve:redis_down")
    rules = redis_rule()
    ok = bool(up) and up[0]["value"][1] == "1" and not down
    ok = ok and bool(rules) and evaluated(rules[0]) and rules[0]["state"] == "inactive"
    return ok, {"redis_up": up, "tsolve:redis_down": down, "rule": rules}

wait_for("Redis seen as up and the alert inactive", 180, quiet)
call(SINK + "/messages", "DELETE")
PY
  dc stop redis >/dev/null 2>&1 || return 1
  probe <<'PY' || return 1
wait_for('a firing "Redis unreachable" message in the channel', 180, lambda: message("firing"))
call(SINK + "/messages", "DELETE")
PY
  dc start redis >/dev/null 2>&1 || return 1
  # Grafana's default group interval is 5 minutes.
  probe <<'PY' || return 1
wait_for('a resolved "Redis unreachable" message in the channel', 420, lambda: message("resolved"))
PY
}

if alert_test; then
  pass "$NAME_ALERT"
else
  bad "$NAME_ALERT"
  dc logs --tail 20 grafana
fi

if [[ "$FAILURES" -ne 0 ]]; then
  echo "monitoring: $FAILURES check(s) failed"
  exit 1
fi
echo "monitoring: all checks passed"
