#!/usr/bin/env bash
# KAN-273 Task 25 (platform AC-014.7, AC-016.8): static checks of the monitoring config files. No stack is started.
# Test names below start with their AC id or edge number.
#
# YAML is read with a throwaway yq container (stdin only, no mounts), so only Docker and git are needed.
# Usage: bash infra/tests/monitoring-config.test.sh
set -Euo pipefail
export MSYS_NO_PATHCONV=1

cd "$(dirname "${BASH_SOURCE[0]}")/../.." || exit 1
YQ_IMAGE=mikefarah/yq:4.45.1
COMPOSE=infra/compose.monitoring.yml
PROMETHEUS=infra/monitoring/prometheus.yml
ALERTS=infra/monitoring/alerts.yml

FAILURES=0
pass() { echo "ok   $1"; }
bad() {
  echo "FAIL $1"
  FAILURES=$((FAILURES + 1))
}

# yq_of FILE EXPRESSION: anchors and merge keys are resolved first.
yq_of() { docker run --rm -i "$YQ_IMAGE" "explode(.) | $2" <"$1" | tr -d '\r'; }

if ! docker run --rm "$YQ_IMAGE" --version >/dev/null; then
  echo "FAIL setup: cannot run $YQ_IMAGE (is Docker running?)"
  exit 1
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.8 backend and worker are scraped every 15 s on the private network"
if [[ ! -f "$PROMETHEUS" ]]; then
  bad "$NAME: $PROMETHEUS does not exist"
else
  DETAIL=""
  for job in backend worker; do
    GOT="$(yq_of "$PROMETHEUS" "(.global.scrape_interval // \"1m\") as \$every
      | .scrape_configs[] | select(.job_name == \"$job\")
      | (.metrics_path // \"/metrics\") + \" \" + (.scrape_interval // \$every) + \" \"
        + ([.static_configs[].targets[]] | join(\",\"))")"
    [[ "$GOT" == "/actuator/prometheus 15s $job:8080" ]] ||
      DETAIL+=" [job $job: expected '/actuator/prometheus 15s $job:8080', got '$GOT']"
  done
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.8 edge 131 no monitoring service publishes a port"
if [[ ! -f "$COMPOSE" ]]; then
  bad "$NAME: $COMPOSE does not exist"
else
  DETAIL=""
  PUBLISHED="$(yq_of "$COMPOSE" '.services | to_entries | .[]
    | select((.value | has("ports")) or (.value | has("network_mode"))) | .key')"
  [[ -z "$PUBLISHED" ]] || DETAIL+=" [ports or network_mode on: ${PUBLISHED//$'\n'/ }]"
  # one "service=net1,net2" line per service, for the list and the map form of `networks:`
  SERVICES="$(yq_of "$COMPOSE" '.services | to_entries | .[] | .key + "=" + ((
      [.value.networks | select(tag == "!!seq") | .[]] + [.value.networks | select(tag == "!!map") | keys | .[]]
    ) | join(","))')"
  [[ -n "$SERVICES" ]] || DETAIL+=" [no service found]"
  while IFS= read -r line; do
    [[ -z "$line" || ",${line#*=}," == *,tsolve,* ]] || DETAIL+=" [not on the tsolve network: ${line%%=*}]"
  done <<<"$SERVICES"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 132 no real webhook URL is committed"
DETAIL=""
# The pattern is written so that it does not match this file itself.
LEAKS="$(git grep --untracked -lIE 'discord(app)?\.com/api/webhooks/' -- infra .env.example || true)"
[[ -z "$LEAKS" ]] || DETAIL+=" [a Discord webhook URL is in: ${LEAKS//$'\n'/ }]"
for file in .env.example infra/staging.env.example; do
  LINES="$(tr -d '\r' <"$file" | grep '^GRAFANA_ALERT_WEBHOOK_URL=' || true)"
  [[ "$LINES" == "GRAFANA_ALERT_WEBHOOK_URL=" ]] ||
    DETAIL+=" [$file: expected one empty 'GRAFANA_ALERT_WEBHOOK_URL=' line, got '${LINES:-none}']"
done
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 132 backend and worker receive no Grafana secret"
DETAIL=""
# Both load the whole env file, so a secret they do not use must be set to "" in their environment.
for service in backend worker; do
  BLANKED="$(yq_of infra/compose.staging.yml ".services.$service.environment
    | to_entries | .[] | select(.value == \"\") | .key")"
  for secret in GRAFANA_ADMIN_PASSWORD GRAFANA_BASIC_AUTH_HASH GRAFANA_ALERT_WEBHOOK_URL; do
    grep -qx "$secret" <<<"$BLANKED" || DETAIL+=" [$service: $secret is not set to \"\"]"
  done
done
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME='AC-014.7 the Grafana alert "Redis unreachable" fires on the recorded series'
if [[ ! -f "$ALERTS" ]]; then
  bad "$NAME: $ALERTS does not exist"
else
  DETAIL=""
  RULE='.groups[].rules[] | select(.title == "Redis unreachable")'
  QUERIES="$(yq_of "$ALERTS" "$RULE | .data[].model.expr | select(. != null)")"
  [[ "$QUERIES" == *tsolve:redis_down* ]] || DETAIL+=" [no query on tsolve:redis_down: '$QUERIES']"
  NO_DATA="$(yq_of "$ALERTS" "$RULE | .noDataState")"
  [[ "$NO_DATA" == OK ]] || DETAIL+=" [noDataState is '$NO_DATA', not OK]"
  # The duration lives in the recording rule, so Grafana adds no pending period.
  PENDING="$(yq_of "$ALERTS" "$RULE | .for // \"0s\"")"
  [[ "$PENDING" =~ ^0[sm]?$ ]] || DETAIL+=" [pending period (for) is '$PENDING', not 0]"
  RECEIVERS="$(yq_of "$ALERTS" '.contactPoints[].receivers[] | .type + " " + .settings.url')"
  grep -qE '^discord \$\{?GRAFANA_ALERT_WEBHOOK_URL\}?$' <<<"$RECEIVERS" ||
    DETAIL+=" [no discord contact point with url \$GRAFANA_ALERT_WEBHOOK_URL: '$RECEIVERS']"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# ====================================================================================================================
# PR B: the other alerts (AC-014.8, AC-016.15)
# ====================================================================================================================
RULES_DIR=infra/monitoring/rules
ALLOY=infra/monitoring/alloy.river

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.15 Prometheus loads and mounts rules/services.yml"
DETAIL=""
if [[ ! -f "$RULES_DIR/services.yml" ]]; then
  DETAIL+=" [$RULES_DIR/services.yml does not exist]"
fi
LOADED="$(yq_of "$PROMETHEUS" '.rule_files[]')"
grep -qx 'rules/services.yml' <<<"$LOADED" || DETAIL+=" [prometheus.yml rule_files lacks rules/services.yml: '${LOADED//$'\n'/ }']"
MOUNTS="$(yq_of "$COMPOSE" '.services.prometheus.volumes[]')"
grep -qE '^\./monitoring/rules/services\.yml:/etc/prometheus/rules/services\.yml(:ro)?$' <<<"$MOUNTS" ||
  DETAIL+=" [compose.monitoring.yml does not mount ./monitoring/rules/services.yml at /etc/prometheus/rules/services.yml]"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-014.8 garage is scraped from garage:3903/metrics with GARAGE_METRICS_TOKEN as bearer token"
if [[ ! -f "$ALLOY" ]]; then
  bad "$NAME: $ALLOY does not exist"
else
  DETAIL=""
  # the text of the block `prometheus.scrape "garage" { ... }` (closing brace in column 0)
  BLOCK="$(tr -d '\r' <"$ALLOY" | awk '/^prometheus\.scrape "garage" \{/ {on=1} on {print} on && /^\}/ {exit}')"
  if [[ -z "$BLOCK" ]]; then
    DETAIL+=" [no block 'prometheus.scrape \"garage\"' in $ALLOY]"
  else
    grep -q 'garage:3903' <<<"$BLOCK" || DETAIL+=" [the garage scrape does not target garage:3903]"
    grep -qE '^[[:space:]]*job_name[[:space:]]*=[[:space:]]*"garage"' <<<"$BLOCK" ||
      DETAIL+=' [the garage scrape does not set job_name = "garage", so the series is not up{job="garage"}]'
    grep -E '^[[:space:]]*metrics_path' <<<"$BLOCK" | grep -qv '"/metrics"' &&
      DETAIL+=" [the garage scrape uses a metrics_path other than /metrics]"
    grep -qE 'bearer_token[[:space:]]*=[[:space:]]*sys\.env\("GARAGE_METRICS_TOKEN"\)|credentials[[:space:]]*=[[:space:]]*sys\.env\("GARAGE_METRICS_TOKEN"\)' <<<"$BLOCK" ||
      DETAIL+=' [the garage scrape does not take its token from sys.env("GARAGE_METRICS_TOKEN") (bearer_token or authorization credentials)]'
    grep -q 'prometheus.remote_write.prometheus.receiver' <<<"$BLOCK" ||
      DETAIL+=" [the garage scrape does not forward to prometheus.remote_write.prometheus]"
  fi
  # the Alloy container receives the token from the env file, and no token value is written in a committed file
  TOKEN_ENV="$(yq_of "$COMPOSE" '.services.alloy.environment | to_entries | .[] | select(.key == "GARAGE_METRICS_TOKEN") | .value')"
  [[ "$TOKEN_ENV" == '${GARAGE_METRICS_TOKEN'* ]] ||
    DETAIL+=" [compose.monitoring.yml: alloy does not get GARAGE_METRICS_TOKEN from \${GARAGE_METRICS_TOKEN...}, got '$TOKEN_ENV']"
  for file in .env.example infra/staging.env.example; do
    LINES="$(tr -d '\r' <"$file" | grep '^GARAGE_METRICS_TOKEN=' || true)"
    [[ "$LINES" == "GARAGE_METRICS_TOKEN=" ]] ||
      DETAIL+=" [$file: expected one empty 'GARAGE_METRICS_TOKEN=' line, got '${LINES:-none}']"
  done
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-014.8 AC-016.15 every alert fires on a recorded series and names what is down"
if [[ ! -f "$ALERTS" ]]; then
  bad "$NAME: $ALERTS does not exist"
else
  DETAIL=""
  RECORDED=""
  for file in "$RULES_DIR/infra.yml" "$RULES_DIR/services.yml"; do
    if [[ -f "$file" ]]; then
      RECORDED+="$(yq_of "$file" '.groups[].rules[] | .record')"$'\n'
    else
      DETAIL+=" [$file does not exist]"
    fi
  done
  # one line per Grafana rule: title|pending|noDataState|service label|queries|summary
  RULES="$(yq_of "$ALERTS" '.groups[].rules[] | [.title, (.for // "0s"), .noDataState, (.labels.service // ""),
    ([.data[].model.expr | select(. != null)] | join(" ")), (.annotations.summary // "")] | join("|")')"
  EXPECTED="tsolve:redis_down tsolve:jobs_db_down tsolve:garage_down tsolve:backup_failed tsolve:redis_memory_high tsolve:service_down"
  for series in $EXPECTED; do
    grep -qx "$series" <<<"$RECORDED" || DETAIL+=" [no recording rule '$series' in $RULES_DIR]"
    LINE="$(awk -F'|' -v s="$series" '{ n = split($5, parts, /[^a-z_:]+/); for (i = 1; i <= n; i++) if (parts[i] == s) { print; exit } }' <<<"$RULES")"
    if [[ -z "$LINE" ]]; then
      DETAIL+=" [no Grafana rule queries $series]"
      continue
    fi
    IFS='|' read -r title pending nodata service query summary <<<"$LINE"
    [[ "$pending" =~ ^0[sm]?$ ]] || DETAIL+=" [$title: pending period (for) is '$pending', not 0]"
    [[ "$nodata" == OK ]] || DETAIL+=" [$title: noDataState is '$nodata', not OK]"
    [[ -n "$summary" ]] || DETAIL+=" [$title: no annotations.summary]"
    if [[ "$series" == tsolve:service_down ]]; then
      # the service name comes from the series, so the query keeps the label and the text prints it
      grep -qE 'by *\( *service *\)' <<<"$query" || DETAIL+=" [$title: the query does not keep the service label (by (service)): '$query']"
      grep -q 'labels.service' <<<"$summary" || DETAIL+=" [$title: the summary does not print \$labels.service: '$summary']"
    else
      [[ -n "$service" ]] || DETAIL+=" [$title: no labels.service]"
    fi
  done
  # no Grafana rule queries a series that nothing records
  for used in $(grep -o 'tsolve:[a-z_]*' <<<"$RULES" | sort -u); do
    grep -qx "$used" <<<"$RECORDED" || DETAIL+=" [a Grafana rule queries $used, which no recording rule defines]"
  done
  # one channel for all of them: one contact point and a policy with no sub-route
  CONTACTS="$(yq_of "$ALERTS" '.contactPoints | length')"
  POLICIES="$(yq_of "$ALERTS" '.policies | length')"
  ROUTED="$(yq_of "$ALERTS" '[.policies[] | select(has("routes"))] | length')"
  [[ "$CONTACTS $POLICIES $ROUTED" == "1 1 0" ]] ||
    DETAIL+=" [expected one contact point, one policy and no sub-routes, got '$CONTACTS $POLICIES $ROUTED']"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# ====================================================================================================================
# Review of PR B (KAN-273): B1 (PG_MONITOR pair) and the Keycloak probe path
# ====================================================================================================================

# --------------------------------------------------------------------------------------------------------------------
NAME="review B1 the env examples set PG_MONITOR_USER and PG_MONITOR_PASSWORD both or neither, and staging ships both empty"
DETAIL=""
for file in .env.example infra/staging.env.example; do
  USER_LINES="$(tr -d '\r' <"$file" | grep '^PG_MONITOR_USER=' || true)"
  PASS_LINES="$(tr -d '\r' <"$file" | grep '^PG_MONITOR_PASSWORD=' || true)"
  if [[ "$(wc -l <<<"$USER_LINES")" -ne 1 || "$(wc -l <<<"$PASS_LINES")" -ne 1 || -z "$USER_LINES" || -z "$PASS_LINES" ]]; then
    DETAIL+=" [$file: expected one PG_MONITOR_USER= and one PG_MONITOR_PASSWORD= line, got '${USER_LINES:-none}' / '${PASS_LINES:-none}']"
    continue
  fi
  USER_VALUE="${USER_LINES#PG_MONITOR_USER=}"
  PASS_VALUE="${PASS_LINES#PG_MONITOR_PASSWORD=}"
  if [[ -n "$USER_VALUE" && -z "$PASS_VALUE" ]] || [[ -z "$USER_VALUE" && -n "$PASS_VALUE" ]]; then
    DETAIL+=" [$file: PG_MONITOR_USER='$USER_VALUE' but PG_MONITOR_PASSWORD='${PASS_VALUE:+set}': both set or both empty]"
  fi
done
# the staging example is what a server copies: it ships both empty, README step 4 sets them together
STAGING_USER="$(tr -d '\r' <infra/staging.env.example | grep '^PG_MONITOR_USER=' || true)"
[[ "$STAGING_USER" == "PG_MONITOR_USER=" ]] ||
  DETAIL+=" [infra/staging.env.example must ship an empty 'PG_MONITOR_USER=' line, got '${STAGING_USER:-none}']"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="review B1 alloy gets the set pair, falls back to the superuser pair when both are empty, and never pairs another user with the superuser password"
DETAIL=""
# Outcome checks only, on the rendered Alloy env (any expression shape passes). The half-set error is NOT raised by
# compose (a nested `:?` is evaluated eagerly on Compose 2.38.2); the init script and README step 4 reject it.
# Prints "user|password", or "compose-failed: ..." when `docker compose config` exits non-zero.
alloy_pg() { # alloy_pg MONITOR_USER MONITOR_PASSWORD
  local rendered
  rendered="$(env PG_MONITOR_USER="$1" PG_MONITOR_PASSWORD="$2" POSTGRES_PASSWORD=super-secret REDIS_PASSWORD=x \
    JOBS_DB_USER=x JOBS_DB_PASSWORD=x GARAGE_METRICS_TOKEN=x GRAFANA_ADMIN_USER=x GRAFANA_ADMIN_PASSWORD=x \
    docker compose -f "$COMPOSE" config 2>&1)" || {
    echo "compose-failed: ${rendered:0:200}"
    return
  }
  printf '%s\n' "$rendered" | docker run --rm -i "$YQ_IMAGE" \
    '.services.alloy.environment | .PG_MONITOR_USER + "|" + .PG_MONITOR_PASSWORD' | tr -d '\r'
}
# both set: Alloy uses them
GOT="$(alloy_pg tsolve_monitor monitor-secret)"
[[ "$GOT" == tsolve_monitor\|monitor-secret ]] ||
  DETAIL+=" [both set: expected 'tsolve_monitor|monitor-secret' (user|password), got '$GOT']"
# both empty: the superuser pair (an empty user is allowed: Alloy/Postgres then default it)
GOT="$(alloy_pg "" "")"
case "$GOT" in
  postgres\|super-secret | \|super-secret) ;;
  *) DETAIL+=" [both empty: expected 'postgres|<POSTGRES_PASSWORD>' (or an empty user), got '$GOT']" ;;
esac
# half set (user only, password only): a compose error is fine; if it renders, the superuser password must only
# be paired with the superuser (or an empty user)
for CASE in "tsolve_monitor||user only" "|monitor-secret|password only"; do
  IFS='|' read -r U P LABEL <<<"$CASE"
  GOT="$(alloy_pg "$U" "$P")"
  [[ "$GOT" == compose-failed:* ]] && continue
  RUSER="${GOT%%|*}"
  RPASS="${GOT#*|}"
  if [[ "$RPASS" == super-secret && "$RUSER" != postgres && -n "$RUSER" ]]; then
    DETAIL+=" [$LABEL: Alloy pairs user '$RUSER' with the superuser password (got '$GOT')]"
  fi
done
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="review N2 keycloak is probed on /health/live, not /health/ready"
if [[ ! -f "$ALLOY" ]]; then
  bad "$NAME: $ALLOY does not exist"
else
  DETAIL=""
  # the block `prometheus.exporter.blackbox "keycloak" { ... }` (closing brace in column 0)
  BLOCK="$(tr -d '\r' <"$ALLOY" | awk '/^prometheus\.exporter\.blackbox "keycloak" \{/ {on=1} on {print} on && /^\}/ {exit}')"
  if [[ -z "$BLOCK" ]]; then
    DETAIL+=" [no block 'prometheus.exporter.blackbox \"keycloak\"' in $ALLOY]"
  else
    ADDRESSES="$(grep -E '^[[:space:]]*address[[:space:]]*=' <<<"$BLOCK" || true)"
    grep -qE 'address[[:space:]]*=[[:space:]]*"http://keycloak:[0-9]+/health/live"' <<<"$ADDRESSES" ||
      DETAIL+=" [the keycloak probe target is not http://keycloak:<port>/health/live: '${ADDRESSES//$'\n'/ }']"
    ! grep -q '/health/ready' <<<"$BLOCK" || DETAIL+=" [the keycloak probe block still mentions /health/ready]"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME='review2 S1 AC-016.15 alerts.yml has no "$$": Grafana keeps annotations raw, so "$$labels" is printed literally'
if [[ ! -f "$ALERTS" ]]; then
  bad "$NAME: $ALERTS does not exist"
else
  DOLLARS="$(tr -d '\r' <"$ALERTS" | grep -n '\$\$' || true)"
  if [[ -z "$DOLLARS" ]]; then
    pass "$NAME"
  else
    bad "$NAME: use a single \$ in annotations, found: ${DOLLARS//$'\n'/ }"
  fi
fi

# ====================================================================================================================
# PR C: dashboard, grafana.<base>, logs to Loki (AC-014.6, edge 135, edge 137)
# ====================================================================================================================
DASHBOARD=infra/monitoring/dashboard.json
DASHBOARDS_YML=infra/monitoring/dashboards.yml
STAGING_COMPOSE=infra/compose.staging.yml

# yq_json FILE EXPRESSION: like yq_of, for a JSON file.
yq_json() { docker run --rm -i "$YQ_IMAGE" -p=json "$2" <"$1" | tr -d '\r'; }

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-014.6 one dashboard shows all five sources, with redis memory, clients and command rate"
if [[ ! -f "$DASHBOARD" ]]; then
  bad "$NAME: $DASHBOARD does not exist"
else
  DETAIL=""
  QUERIES="$(yq_json "$DASHBOARD" '[.. | select(tag == "!!map") | select(has("expr")) | .expr] | .[]' | tr '\n' ' ')"
  if [[ -z "${QUERIES// /}" ]]; then
    DETAIL+=" [$DASHBOARD does not parse as JSON, or has no panel query (targets[].expr)]"
  else
    # source|pattern (extended regex) over the text of every query of the dashboard
    for want in \
      'backend|job *=~? *"[^"]*backend' \
      'worker|job *=~? *"[^"]*worker' \
      'PostgreSQL|pg_' \
      'Redis memory|redis_memory_used_bytes' \
      'Redis clients|redis_connected_clients' \
      'Redis command rate|i?rate\(redis_commands_processed_total' \
      'Garage|garage'; do
      grep -qE "${want#*|}" <<<"$QUERIES" || DETAIL+=" [no panel query for ${want%%|*} (pattern ${want#*|})]"
    done
  fi
  # the dashboard is provisioned from files: Grafana reads a provider file and the compose file mounts both
  if [[ ! -f "$DASHBOARDS_YML" ]]; then
    DETAIL+=" [$DASHBOARDS_YML does not exist]"
  else
    PATHS="$(yq_of "$DASHBOARDS_YML" '.providers[].options.path')"
    [[ -n "$PATHS" ]] || DETAIL+=" [$DASHBOARDS_YML has no providers[].options.path]"
  fi
  MOUNTS="$(yq_of "$COMPOSE" '.services.grafana.volumes[]')"
  grep -qE '^\./monitoring/dashboard\.json:' <<<"$MOUNTS" || DETAIL+=" [compose.monitoring.yml: grafana does not mount ./monitoring/dashboard.json]"
  grep -qE '^\./monitoring/dashboards\.yml:/etc/grafana/provisioning/dashboards/' <<<"$MOUNTS" ||
    DETAIL+=" [compose.monitoring.yml: grafana does not mount ./monitoring/dashboards.yml under /etc/grafana/provisioning/dashboards/]"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 135 no basic-auth hash is committed, and an unset GRAFANA_BASIC_AUTH_HASH cannot stop compose"
DETAIL=""
for file in .env.example infra/staging.env.example; do
  LINES="$(tr -d '\r' <"$file" | grep '^GRAFANA_BASIC_AUTH_HASH=' || true)"
  [[ "$LINES" == "GRAFANA_BASIC_AUTH_HASH=" ]] ||
    DETAIL+=" [$file: expected one empty 'GRAFANA_BASIC_AUTH_HASH=' line, got '${LINES:-none}']"
done
HASHES="$(git grep --untracked -lIE '\$2[abxy]\$[0-9]{2}\$[./A-Za-z0-9]{20}' -- infra .env.example || true)"
[[ -z "$HASHES" ]] || DETAIL+=" [a bcrypt hash is committed in: ${HASHES//$'\n'/ }]"
# Caddy gets the value with a non-empty unusable default: no `:?` (an unset name must not stop compose on CD) and no empty
# default (an empty value makes Caddy's basic_auth invalid). caddy-hosts.test.sh runs Caddy with that default.
CADDY_HASH="$(yq_of "$STAGING_COMPOSE" '.services.caddy.environment | to_entries | .[] | select(.key == "GRAFANA_BASIC_AUTH_HASH") | .value')"
if [[ "$CADDY_HASH" != '${GRAFANA_BASIC_AUTH_HASH:-'?*'}' || "$CADDY_HASH" == *':?'* ]]; then
  DETAIL+=" [compose.staging.yml: caddy's GRAFANA_BASIC_AUTH_HASH must be \${GRAFANA_BASIC_AUTH_HASH:-<unusable non-empty default>} (no ':?', no empty default), got '$CADDY_HASH']"
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
# Logs (Hiếu, Q7, 2026-12-15 option A): Alloy collects container logs through a Docker socket proxy that allows only
# containers, logs and a read-only network list (GET /networks, which discovery.docker always calls);
# only the proxy mounts the socket, read-only; the apps have no Loki or OTLP appender.
NAME="edge 137 alloy reads container logs through a read-only Docker socket proxy that allows only containers, logs and a network list"
DETAIL=""
# one "service|volume as compact JSON" line per volume that mentions the socket
SOCK_LINES="$(yq_of "$COMPOSE" '.services | to_entries | .[] | .key as $s | (.value.volumes // [])[] | $s + "|" + to_json(0)' |
  grep 'docker\.sock' || true)"
PROXY="$(cut -d'|' -f1 <<<"$SOCK_LINES" | sort -u | grep -v '^$' || true)"
if [[ -z "$PROXY" ]]; then
  DETAIL+=" [no service in compose.monitoring.yml mounts the Docker socket, so there is no socket proxy]"
elif [[ "$(wc -l <<<"$PROXY")" -ne 1 ]]; then
  DETAIL+=" [more than one service mounts the Docker socket: ${PROXY//$'\n'/ }; only the proxy may]"
else
  [[ "$PROXY" != alloy ]] || DETAIL+=" [alloy mounts the Docker socket itself, not through a proxy]"
  # read-only: short form ends with :ro, long form has read_only true
  grep -qE ':ro"$|"read_only":true' <<<"$SOCK_LINES" || DETAIL+=" [$PROXY mounts the socket without :ro: '${SOCK_LINES//$'\n'/ }']"
  # What the proxy allows. Two image families are understood: tecnativa/docker-socket-proxy (environment: CONTAINERS=1,
  # NETWORKS=1 allowed, no other API group, POST off) and wollomatic/socket-proxy (command: -allowGET naming containers only, no other verb).
  ENV_LINES="$(yq_of "$COMPOSE" ".services.\"$PROXY\" | (.environment | select(tag == \"!!map\") | to_entries | .[] | .key + \"=\" + (.value | tostring)), (.environment | select(tag == \"!!seq\") | .[])")"
  COMMAND="$(yq_of "$COMPOSE" ".services.\"$PROXY\".command | (select(tag == \"!!seq\") | join(\" \")), (select(tag == \"!!str\"))")"
  if grep -qE '^CONTAINERS=(1|true)$' <<<"$ENV_LINES"; then
    for group in POST IMAGES EXEC VOLUMES SERVICES SWARM SECRETS CONFIGS NODES TASKS BUILD COMMIT PLUGINS SYSTEM AUTH DISTRIBUTION SESSION INFO; do
      ! grep -qE "^$group=(1|true)$" <<<"$ENV_LINES" || DETAIL+=" [the socket proxy allows $group (only CONTAINERS and NETWORKS may be on)]"
    done
  elif grep -q -- '-allowGET' <<<"$COMMAND"; then
    grep -qE -- '-allowGET[= ]+[^ ]*containers' <<<"$COMMAND" || DETAIL+=" [-allowGET does not name containers: '$COMMAND']"
    ! grep -qE -- '-allow(POST|PUT|DELETE|PATCH|HEAD)' <<<"$COMMAND" || DETAIL+=" [the socket proxy allows a verb other than GET: '$COMMAND']"
    ! grep -qE -- '-allowGET[= ]+[^ ]*(images|volumes|exec|swarm|secrets|build|system|info)' <<<"$COMMAND" ||
      DETAIL+=" [-allowGET allows more than containers and a network list:'$COMMAND']"
  else
    DETAIL+=" [the socket proxy '$PROXY' is neither tecnativa style (CONTAINERS=1 in environment) nor wollomatic style (-allowGET in command)]"
  fi
  # Alloy reaches the Docker API only through the proxy
  BLOCK="$(tr -d '\r' <"$ALLOY" | awk '/^discovery\.docker "/ {on=1} on {print} on && /^\}/ {exit}')"
  if [[ -z "$BLOCK" ]]; then
    DETAIL+=" [no block 'discovery.docker' in $ALLOY]"
  else
    grep -qE "host[[:space:]]*=[[:space:]]*\"tcp://$PROXY:[0-9]+\"" <<<"$BLOCK" ||
      DETAIL+=" [discovery.docker does not use host = \"tcp://$PROXY:<port>\"]"
  fi
  grep -q 'loki\.source\.docker' "$ALLOY" || DETAIL+=" [no 'loki.source.docker' in $ALLOY]"
  grep -qE 'url[[:space:]]*=[[:space:]]*"http://loki:3100/loki/api/v1/push"' "$ALLOY" ||
    DETAIL+=" [no loki.write with url \"http://loki:3100/loki/api/v1/push\" in $ALLOY]"
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 137 alloy never mounts /var/run/docker.sock and does not talk to a unix socket"
DETAIL=""
ALLOY_VOLUMES="$(yq_of "$COMPOSE" '(.services.alloy.volumes // [])[] | to_json(0)')"
! grep -q 'docker\.sock' <<<"$ALLOY_VOLUMES" || DETAIL+=" [alloy mounts the Docker socket: ${ALLOY_VOLUMES//$'\n'/ }]"
! grep -qE '"/var/run"|"/var/run:|"/run:|"/run"' <<<"$ALLOY_VOLUMES" || DETAIL+=" [alloy mounts /var/run or /run, which holds the socket]"
if [[ ! -f "$ALLOY" ]]; then
  DETAIL+=" [$ALLOY does not exist]"
else
  ! grep -q 'docker\.sock' "$ALLOY" || DETAIL+=" [$ALLOY names docker.sock]"
  BLOCK="$(tr -d '\r' <"$ALLOY" | awk '/^discovery\.docker "/ {on=1} on {print} on && /^\}/ {exit}')"
  if [[ -z "$BLOCK" ]]; then
    DETAIL+=" [no block 'discovery.docker' in $ALLOY: container logs are not collected]"
  else
    ! grep -qE 'host[[:space:]]*=[[:space:]]*"unix://' <<<"$BLOCK" || DETAIL+=" [discovery.docker uses a unix:// host]"
    grep -qE 'host[[:space:]]*=[[:space:]]*"tcp://' <<<"$BLOCK" || DETAIL+=" [discovery.docker sets no tcp:// host]"
  fi
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

if [[ "$FAILURES" -ne 0 ]]; then
  echo "monitoring-config: $FAILURES check(s) failed"
  exit 1
fi
echo "monitoring-config: all checks passed"
