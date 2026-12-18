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
export GRAFANA_OIDC_CLIENT_SECRET=monitoring-test-only
export GRAFANA_ALERT_WEBHOOK_URL=
export REDIS_PASSWORD=monitoring-test-only
export POSTGRES_PASSWORD=monitoring-test-only
# PR B. The jobs database lives in the same PostgreSQL container as the main server (created below, before Alloy
# starts); Alloy reads these names for its jobs check. The Garage stub answers /metrics only to this bearer token.
export JOBS_DB_USER=tsolve_jobs
export JOBS_DB_PASSWORD=monitoring-test-only
export JOBS_DB_NAME=tsolve_test_jobs
export GARAGE_METRICS_TOKEN=monitoring-test-only-metrics
export TSOLVE_DOMAIN=tsolve.localhost
# KAN-525: a 1 minute wait for the jobs alert, so the live case does not take 15 minutes.
export TENANT_METRICS_INTERVAL_MINUTES=1
export ALERT_JOBS_WAITING_MINUTES=1
SINK_URL=http://webhook-sink:8080/hook

NAME_ALERT='AC-014.7 stopping Redis sends "Redis unreachable" to the channel and resolves on restart'
NAME_EMPTY='edge 133 an empty webhook URL does not stop Grafana'
NAME_TARGETS='AC-016.8 the backend and worker targets are up'
NAME_JOBS='AC-014.8 refused jobs database connections and a simulated backup failure alert'
NAME_MEMORY='edge 45 a full redis fails writes and the memory alert fires'
NAME_WORKER='AC-016.15 stopping the worker alerts "worker down"'
NAME_GARAGE='review S1 AC-014.8 stopping Garage alerts "Garage unreachable" (its bearer-token scrape works first)'
# PR C
NAME_SOURCES='AC-014.6 every target is up, and the dashboard that shows them is provisioned'
NAME_LOGS='edge 137 a container log line reaches Loki'
NAME_PROXY='edge 148 BUG-477 a container on tsolve cannot reach the docker socket proxy, which is running'
# KAN-525
NAME_PILING='AC-016.13 101 waiting jobs send "Workspace jobs piling up" with the site and 101, and draining resolves it'
NAME_STALE='AC-016.12 a 25 h old sync sends "Workspace not synchronising" with the site, sync and age'
NAME_SUSPEND='AC-016.14 edge 113 suspending the Workspace resolves the firing alert'

# Run one case only: MONITORING_ONLY=empty|targets|alert|jobs|memory|worker|garage|sources|logs|proxy|tenant bash infra/tests/monitoring.test.sh
# (the stack still starts; every other case is skipped). Unset runs all of them.
only() { [[ -z "${MONITORING_ONLY:-}" || "${MONITORING_ONLY}" == "$1" ]]; }

FAILURES=0
pass() { echo "ok   $1"; }
bad() {
  echo "FAIL $1"
  FAILURES=$((FAILURES + 1))
}
stop_all() { # the stack could not start: no test can run
  for name in "$NAME_EMPTY" "$NAME_TARGETS" "$NAME_ALERT" "$NAME_JOBS" "$NAME_MEMORY" "$NAME_WORKER" "$NAME_GARAGE" "$NAME_SOURCES" "$NAME_LOGS" "$NAME_PROXY" "$NAME_PILING" "$NAME_STALE" "$NAME_SUSPEND"; do bad "$name: $1"; done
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
    return alert_message("Redis unreachable", word)

# PR B helpers ---------------------------------------------------------------------------------------------------
def rules_named(title):
    groups = call(GRAFANA + "/api/prometheus/grafana/api/v1/rules")["data"]["groups"]
    return [rule for group in groups for rule in group["rules"] if rule["name"] == title]

def rule_evaluated(title):
    rules = rules_named(title)
    return bool(rules) and evaluated(rules[0]), rules

def alert_message(title, word, words=()):
    received = call(SINK + "/messages")
    found = any(
        title in body and word in body.lower() and all(w in body.lower() for w in words) for body in received
    )
    return found, received

def varint(number):
    out = bytearray()
    while True:
        low = number & 0x7F
        number >>= 7
        if number:
            out.append(low | 0x80)
        else:
            out.append(low)
            return bytes(out)

def field(number, payload):
    return varint(number << 3 | 2) + varint(len(payload)) + payload

def push(name, labels, value):
    """Prometheus remote write of one sample (protobuf + a literal-only snappy block; no library needed)."""
    import struct
    pairs = sorted([("__name__", name)] + list(labels.items()))
    series = b"".join(field(1, field(1, k.encode()) + field(2, v.encode())) for k, v in pairs)
    series += field(2, b"\x09" + struct.pack("<d", float(value)) + b"\x10" + varint(int(time.time() * 1000)))
    raw = field(1, series)
    assert len(raw) <= 256, "sample too large for the one-byte snappy literal"
    literal = bytes([60 << 2, len(raw) - 1]) if len(raw) > 60 else bytes([(len(raw) - 1) << 2])
    request = urllib.request.Request(
        PROMETHEUS + "/api/v1/write",
        data=varint(len(raw)) + literal + raw,
        method="POST",
        headers={
            "Content-Encoding": "snappy",
            "Content-Type": "application/x-protobuf",
            "X-Prometheus-Remote-Write-Version": "0.1.0",
        },
    )
    urllib.request.urlopen(request, timeout=5).read()
'

# probe <<'PY' ... PY : runs the helpers plus the given program; non-zero exit with a reason when a wait runs out.
probe() {
  { printf '%s\n' "$HELPERS" && cat; } |
    dc exec -T -e "GF_USER=$GRAFANA_ADMIN_USER" -e "GF_PASSWORD=$GRAFANA_ADMIN_PASSWORD" webhook-sink python3 -
}

# The jobs database exists before Alloy starts, so its first check is not a false outage.
dc up -d --wait db >/dev/null 2>&1 || stop_all "the PostgreSQL stub did not start"
dc exec -T db psql -U postgres -v ON_ERROR_STOP=1 >/dev/null <<SQL || stop_all "the jobs database could not be created"
CREATE ROLE $JOBS_DB_USER LOGIN PASSWORD '$JOBS_DB_PASSWORD';
CREATE DATABASE $JOBS_DB_NAME OWNER $JOBS_DB_USER;
SQL

dc up -d >/tmp/monitoring-up.log 2>&1 || {
  cat /tmp/monitoring-up.log
  stop_all "the stack did not start (docker compose up failed, output above)"
}
dc up -d --wait webhook-sink >/dev/null 2>&1 || stop_all "the webhook sink stub did not start"

# --------------------------------------------------------------------------------------------------------------------
# edge 133: with an empty webhook URL Grafana is healthy and the rule is evaluated.
if ! only empty; then
  :
elif probe <<'PY'; then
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
if ! only targets; then
  :
elif probe <<'PY'; then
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

if ! only alert; then
  :
elif alert_test; then
  pass "$NAME_ALERT"
else
  bad "$NAME_ALERT"
  dc logs --tail 20 grafana
fi

# --------------------------------------------------------------------------------------------------------------------
# PR B. Each test below first waits (at most 2 minutes) for its Grafana rule to exist and be evaluated, so a missing
# rule fails the test at once. The webhook URL is still the sink's (exported by alert_test above).
prepare_alerts() {
  export GRAFANA_ALERT_WEBHOOK_URL="$SINK_URL"
  dc up -d >/tmp/monitoring-up.log 2>&1 || {
    cat /tmp/monitoring-up.log
    return 1
  }
}

# AC-014.8: refused connections to the jobs database, and a failed backup (pushed through Prometheus remote write,
# the stand-in until Task 24), both reach the channel.
jobs_and_backup_test() {
  prepare_alerts || return 1
  probe <<'PY' || return 1
def quiet():
    first, _ = rule_evaluated("Jobs database unreachable")
    second, _ = rule_evaluated("Nightly backup failed")
    up = query('pg_up{instance="jobs"}')
    ok = first and second and bool(up) and up[0]["value"][1] == "1"
    return ok, {"jobs rule": first, "backup rule": second, "pg_up jobs": up}

wait_for('the rules "Jobs database unreachable" and "Nightly backup failed" evaluated, the jobs database seen up', 120, quiet)
call(SINK + "/messages", "DELETE")
PY
  dc exec -T db psql -U postgres -v ON_ERROR_STOP=1 >/dev/null <<SQL || return 1
ALTER DATABASE $JOBS_DB_NAME WITH ALLOW_CONNECTIONS false;
SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '$JOBS_DB_NAME';
SQL
  local result=0
  probe <<'PY' || result=1
wait_for('a firing "Jobs database unreachable" message', 240, lambda: alert_message("Jobs database unreachable", "firing"))
PY
  dc exec -T db psql -U postgres -c "ALTER DATABASE $JOBS_DB_NAME WITH ALLOW_CONNECTIONS true" >/dev/null 2>&1
  [[ "$result" -eq 0 ]] || return 1
  probe <<'PY' || return 1
def failed_backup():
    push("tsolve_backup_last_run_success", {"job": "backup"}, 0)
    return alert_message("Nightly backup failed", "firing")

wait_for('a firing "Nightly backup failed" message', 240, failed_backup)
PY
}

if ! only jobs; then
  :
elif jobs_and_backup_test; then
  pass "$NAME_JOBS"
else
  bad "$NAME_JOBS"
  dc logs --tail 20 grafana
fi

# edge 45: a full Redis (noeviction) answers OOM to writes, and the memory alert fires.
memory_test() {
  prepare_alerts || return 1
  probe <<'PY' || return 1
def quiet():
    ok, _ = rule_evaluated("Redis memory near its limit")
    limit = query("redis_memory_max_bytes")
    high = query("tsolve:redis_memory_high")
    return ok and bool(limit) and float(limit[0]["value"][1]) > 0 and not high, {"rule": ok, "max": limit, "high": high}

wait_for('the rule "Redis memory near its limit" evaluated, a memory limit seen and no high memory recorded', 120, quiet)
call(SINK + "/messages", "DELETE")
PY
  local answer
  # 1 MB values until the first write is refused
  answer="$(dc exec -T redis sh -c 'head -c 1000000 /dev/zero | tr "\000" x > /tmp/blob; i=0
    while [ $i -lt 300 ]; do
      r=$(redis-cli -x SET key$i < /tmp/blob 2>&1)
      [ "$r" = OK ] || { echo "$r"; exit 0; }
      i=$((i + 1))
    done
    echo FILLED_WITHOUT_ERROR' 2>&1)"
  local result=0
  if [[ "$answer" != *OOM* ]]; then
    echo "     the write answered: ${answer:0:200}"
    result=1
  else
    probe <<'PY' || result=1
wait_for('a firing "Redis memory near its limit" message', 240, lambda: alert_message("Redis memory near its limit", "firing"))
PY
  fi
  dc exec -T redis redis-cli FLUSHALL >/dev/null 2>&1
  return "$result"
}

if ! only memory; then
  :
elif memory_test; then
  pass "$NAME_MEMORY"
else
  bad "$NAME_MEMORY"
  dc logs --tail 20 grafana
fi

# AC-016.15: the worker stops and the alert names it; the backend, still up, is not named.
worker_test() {
  prepare_alerts || return 1
  probe <<'PY' || return 1
def quiet():
    ok, _ = rule_evaluated("Service down")
    down = query("tsolve:service_down")
    return ok and not down, {"rule": ok, "service_down": down}

wait_for('the rule "Service down" evaluated and no service recorded as down', 120, quiet)
call(SINK + "/messages", "DELETE")
PY
  dc stop worker >/dev/null 2>&1 || return 1
  local result=0
  probe <<'PY' || result=1
wait_for('a firing "Service down" message naming the worker', 420, lambda: alert_message("Service down", "firing", ("worker has been unreachable",)))
# review 2 S1: the summary is rendered, not the raw template ("{{ $labels.service }}" or a "$$" left in it)
raw = [body for body in call(SINK + "/messages") if "Service down" in body and ("{{" in body or "$$" in body)]
if raw:
    sys.exit("     a Service down message shows the raw template text: " + raw[0][:400])
wrong = [body for body in call(SINK + "/messages") if "Service down" in body and "backend" in body.lower()]
if wrong:
    sys.exit("     the backend is named in a Service down message: " + wrong[0][:400])
PY
  dc start worker >/dev/null 2>&1
  return "$result"
}

if ! only worker; then
  :
elif worker_test; then
  pass "$NAME_WORKER"
else
  bad "$NAME_WORKER"
  dc logs --tail 20 grafana
fi

# Review S1, AC-014.8: Garage's /metrics answers only to the bearer token. The scrape must succeed with the token first
# (up{job="garage"} is 1: the token wiring works), then stopping Garage makes "Garage unreachable" reach the channel.
garage_test() {
  prepare_alerts || return 1
  probe <<'PY' || return 1
def quiet():
    ok, _ = rule_evaluated("Garage unreachable")
    up = query('up{job="garage"}')
    down = query("tsolve:garage_down")
    seen = bool(up) and up[0]["value"][1] == "1"
    return ok and seen and not down, {"rule": ok, "up garage": up, "tsolve:garage_down": down}

wait_for('the rule "Garage unreachable" evaluated and up{job="garage"} = 1 (the bearer token accepted)', 150, quiet)
call(SINK + "/messages", "DELETE")
PY
  dc stop garage >/dev/null 2>&1 || return 1
  local result=0
  probe <<'PY' || result=1
wait_for('a firing "Garage unreachable" message', 300, lambda: alert_message("Garage unreachable", "firing"))
PY
  dc start garage >/dev/null 2>&1
  return "$result"
}

if ! only garage; then
  :
elif garage_test; then
  pass "$NAME_GARAGE"
else
  bad "$NAME_GARAGE"
  dc logs --tail 20 grafana
  dc logs --tail 20 alloy
fi

# --------------------------------------------------------------------------------------------------------------------
# PR C, AC-014.6: every source is up (backend, worker, PostgreSQL server and jobs, Redis; Garage is its own alert), and
# the one dashboard that shows them is provisioned in Grafana from its file.
sources_test() {
  probe <<'PY'
def all_up():
    wanted = {
        "backend": 'up{job="backend"}',
        "worker": 'up{job="worker"}',
        "redis": "redis_up",
        "postgres server": 'pg_up{instance="server"}',
        "postgres jobs": 'pg_up{instance="jobs"}',
    }
    seen = {}
    for name, expression in wanted.items():
        result = query(expression)
        seen[name] = result[0]["value"][1] if result else None
    return all(value == "1" for value in seen.values()), seen

wait_for("backend, worker, Redis and both PostgreSQL checks up", 150, all_up)

def provisioned_dashboard():
    found = call(GRAFANA + "/api/search?type=dash-db")
    if not found:
        return False, "Grafana lists no dashboard"
    full = call(GRAFANA + "/api/dashboards/uid/" + found[0]["uid"])
    panels = full["dashboard"].get("panels", [])
    return bool(full["meta"].get("provisioned")) and len(panels) >= 5, {
        "title": found[0]["title"], "provisioned": full["meta"].get("provisioned"), "panels": len(panels)}

wait_for("one provisioned dashboard with panels in Grafana", 120, provisioned_dashboard)
PY
}

if ! only sources; then
  :
elif sources_test; then
  pass "$NAME_SOURCES"
else
  bad "$NAME_SOURCES"
  dc logs --tail 20 grafana
fi

# --------------------------------------------------------------------------------------------------------------------
# PR C, edge 137: a line a container writes (the log-emitter stub prints one every 2 s) is found in Loki. Alloy reads it
# through the Docker socket proxy. The label that names the stream is the developer's choice, so every label Loki
# knows is tried.
logs_test() {
  probe <<'PY'
MARKER = "edge137-log-line-from-the-emitter"  # what fixtures/monitoring.compose.yml's log-emitter prints
LOKI = "http://loki:3100"

def found():
    labels = [l for l in call(LOKI + "/loki/api/v1/labels")["data"] if not l.startswith("__")]
    start = str(int((time.time() - 900) * 1e9))
    for label in labels:
        selector = '{' + label + '=~".+"} |= "' + MARKER + '"'
        url = LOKI + "/loki/api/v1/query_range?" + urllib.parse.urlencode({"query": selector, "start": start, "limit": "5"})
        if call(url)["data"]["result"]:
            return True, label
    return False, {"labels": labels}

wait_for("the emitter's log line in Loki", 240, found)
PY
}

if ! only logs; then
  :
elif logs_test; then
  pass "$NAME_LOGS"
else
  bad "$NAME_LOGS"
  dc logs --tail 20 loki
  dc logs --tail 20 alloy
fi

# --------------------------------------------------------------------------------------------------------------------
# PR C review 3, edge 148: a container on tsolve only (webhook-sink) cannot reach the docker socket proxy.
proxy_test() {
  probe <<'PY'
import urllib.error
for path in ("/version", "/containers/json"):
    url = "http://docker-socket-proxy:2375" + path
    try:
        with urllib.request.urlopen(url, timeout=5) as response:
            sys.exit("     webhook-sink reached " + url + " with status " + str(response.status))
    except urllib.error.HTTPError as error:
        sys.exit("     webhook-sink reached " + url + " with HTTP " + str(error.code))
    except (urllib.error.URLError, OSError):
        pass  # no name resolution, or a refused connection or a timeout: the proxy is out of reach, as it should be
PY
}

if ! only proxy; then
  :
elif ! dc ps --status running --services | tr -d '\r' | grep -qx 'docker-socket-proxy'; then
  # positive control: an unreachable proxy that is down proves nothing
  bad "$NAME_PROXY: the docker-socket-proxy container is not running (running: $(dc ps --status running --services | tr -d '\r' | tr '\n' ' '))"
elif proxy_test; then
  pass "$NAME_PROXY"
else
  bad "$NAME_PROXY"
fi

# --------------------------------------------------------------------------------------------------------------------
# KAN-525 Task 34 (AC-016.12 to AC-016.14). No backend publishes the Workspace gauges here: the samples are pushed by
# Prometheus remote write, one per probe loop, as the real gauges would keep arriving.
tenant_quiet() { # tenant_quiet TITLE
  prepare_alerts || return 1
  probe <<PY || return 1
wait_for('the rule "$1" evaluated without error', 120, lambda: rule_evaluated("$1"))
call(SINK + "/messages", "DELETE")
PY
}

piling_test() {
  tenant_quiet "Workspace jobs piling up" || return 1
  probe <<'PY'
TITLE = "Workspace jobs piling up"
SITE = "acme-jobs"

def send(jobs):
    push("tsolve_workspace_info", {"workspace": SITE, "status": "ACTIVE"}, 1)
    push("tsolve_workspace_jobs_waiting", {"workspace": SITE}, jobs)

def firing():
    send(101)
    return alert_message(TITLE, "firing", (SITE, "101"))

wait_for('a firing "' + TITLE + '" message naming the site and 101', 300, firing)
# it fires once: 100 more seconds (beyond the 1 minute group interval) bring no second firing message
until = time.time() + 100
while time.time() < until:
    send(101)
    time.sleep(3)
sent = [body for body in call(SINK + "/messages") if TITLE in body and "firing" in body.lower()]
if len(sent) != 1:
    sys.exit("     expected exactly one firing message, got " + str(len(sent)) + ": " + str(sent)[:600])
if "{{" in sent[0] or "$$" in sent[0]:
    sys.exit("     the message shows the raw template text: " + sent[0][:400])
call(SINK + "/messages", "DELETE")

def resolved():
    send(0)
    return alert_message(TITLE, "resolved", (SITE,))

wait_for('a resolved "' + TITLE + '" message after draining', 420, resolved)
PY
}

STALE_HELPERS='
TITLE = "Workspace not synchronising"
SITE = "acme-sync"

def send(status):
    push("tsolve_workspace_info", {"workspace": SITE, "status": status}, 1)
    push("tsolve_jira_sync_last_success_timestamp_seconds", {"workspace": SITE, "sync": "users"},
         time.time() - 25 * 3600)
'

stale_test() {
  tenant_quiet "Workspace not synchronising" || return 1
  { printf '%s\n' "$STALE_HELPERS" && cat <<'PY'; } | probe
import re

def firing():
    send("ACTIVE")
    return alert_message(TITLE, "firing", (SITE, "users"))

wait_for('a firing "' + TITLE + '" message naming the site and the sync', 300, firing)
sent = [body for body in call(SINK + "/messages") if TITLE in body and "firing" in body.lower()][0]
# 25 hours, in whichever unit the template prints it: 1d 1h, 25h, or about 90000 seconds
if not re.search(r"1d 1h|\b25 ?h|\b9\d{4}\b|\b9\.\d+e\+0?4", sent):
    sys.exit("     the message does not give the age (25 h): " + sent[:600])
if "{{" in sent or "$$" in sent:
    sys.exit("     the message shows the raw template text: " + sent[:400])
call(SINK + "/messages", "DELETE")
PY
}

suspend_test() {
  { printf '%s\n' "$STALE_HELPERS" && cat <<'PY'; } | probe
def resolved():
    send("SUSPENDED")  # the sync stays stale; the ACTIVE info series stops arriving and ages out after 5 minutes
    return alert_message(TITLE, "resolved", (SITE,))

wait_for('a resolved "' + TITLE + '" message after suspending', 600, resolved)
PY
}

if only tenant; then
  if piling_test; then
    pass "$NAME_PILING"
  else
    bad "$NAME_PILING"
    dc logs --tail 20 grafana
  fi
  if stale_test; then
    pass "$NAME_STALE"
    if suspend_test; then
      pass "$NAME_SUSPEND"
    else
      bad "$NAME_SUSPEND"
      dc logs --tail 20 grafana
    fi
  else
    bad "$NAME_STALE"
    bad "$NAME_SUSPEND: no firing alert to resolve (the case above failed)"
    dc logs --tail 20 grafana
  fi
fi

if [[ "$FAILURES" -ne 0 ]]; then
  echo "monitoring: $FAILURES check(s) failed"
  exit 1
fi
echo "monitoring: all checks passed"
