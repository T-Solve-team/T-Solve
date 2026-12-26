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
  PROXY_SOCK="$(yq_of "$COMPOSE" '.services | to_entries | .[] | .key as $s | (.value.volumes // [])[] | $s + "|" + to_json(0)' |
    grep 'docker\.sock' | cut -d'|' -f1 | sort -u | grep -v '^$' || true)"
  SERVICES="$(yq_of "$COMPOSE" '.services | to_entries | .[] | .key + "=" + ((
      [.value.networks | select(tag == "!!seq") | .[]] + [.value.networks | select(tag == "!!map") | keys | .[]]
    ) | join(","))')"
  [[ -n "$SERVICES" ]] || DETAIL+=" [no service found]"
  while IFS= read -r line; do
    [[ -z "$line" ]] && continue
    SVC="${line%%=*}"
    [[ -n "$PROXY_SOCK" && "$SVC" == "$PROXY_SOCK" ]] && continue
    [[ ",${line#*=}," == *,tsolve,* ]] || DETAIL+=" [not on the tsolve network: $SVC]"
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
NAME="edge 132 backend, worker and console receive no Grafana secret"
DETAIL=""
# They get only the names their environment lists (KAN-563).
for service in backend worker console; do
  LISTED="$(yq_of infra/compose.staging.yml "explode(.) | .services.$service.environment | keys | .[]")"
  grep -qx DB_PASSWORD <<<"$LISTED" || DETAIL+=" [$service: the environment cannot be read]"
  for secret in GRAFANA_ADMIN_PASSWORD GRAFANA_ALERT_WEBHOOK_URL GRAFANA_OIDC_CLIENT_SECRET; do
    ! grep -qx "$secret" <<<"$LISTED" || DETAIL+=" [$service: gets $secret]"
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
  for file in "$RULES_DIR/infra.yml" "$RULES_DIR/services.yml" "$RULES_DIR/tenant.yml"; do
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
  # KAN-525: the Workspace alerts name a Workspace, not a service, so they carry no labels.service
  EXPECTED+=" tsolve:workspace_sync_stale tsolve:workspace_jobs_piling"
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
    elif [[ "$series" != tsolve:workspace_* ]]; then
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
    TSOLVE_DOMAIN=tsolve.example GRAFANA_OIDC_CLIENT_SECRET=x \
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
NAME="BUG-537 KAN-572 the jobs exporter runs without the wal and database collectors; the server exporter keeps the defaults"
if [[ ! -f "$ALLOY" ]]; then
  bad "$NAME: $ALLOY does not exist"
else
  DETAIL=""
  # pg_block NAME: the block `prometheus.exporter.postgres "NAME" { ... }` without its comment lines
  pg_block() {
    tr -d '\r' <"$ALLOY" | grep -vE '^[[:space:]]*//' |
      awk -v head="prometheus.exporter.postgres \"$1\" {" '$0 == head {on=1} on {print} on && /^\}/ {exit}'
  }
  BLOCK="$(pg_block jobs)"
  if [[ -z "$BLOCK" ]]; then
    DETAIL+=" [no block 'prometheus.exporter.postgres \"jobs\"' in $ALLOY]"
  else
    LIST="$(tr '\n' ' ' <<<"$BLOCK" | grep -oE 'enabled_collectors[[:space:]]*=[[:space:]]*\[[^]]*\]' || true)"
    if [[ -z "$LIST" ]]; then
      DETAIL+=" [the jobs exporter has no enabled_collectors]"
    else
      # the defaults of the Alloy v1.10.0 exporter minus `database` and `wal`, which need pg_monitor
      WANT="locks replication replication_slot roles stat_bgwriter stat_database stat_user_tables statio_user_tables"
      GOT="$(grep -oE '"[^"]*"' <<<"$LIST" | tr -d '"' | LC_ALL=C sort | tr '\n' ' ' || true)"
      [[ "${GOT% }" == "$WANT" ]] || DETAIL+=" [jobs enabled_collectors: expected '$WANT', got '${GOT% }']"
      ! grep -qE '"(wal|database)"' <<<"$LIST" || DETAIL+=" [jobs enabled_collectors still has wal or database]"
    fi
    ! grep -qE '^[[:space:]]*autodiscovery[[:space:]]*\{' <<<"$BLOCK" || DETAIL+=" [the jobs exporter has an autodiscovery block]"
  fi
  SERVER_BLOCK="$(pg_block server)"
  if [[ -z "$SERVER_BLOCK" ]]; then
    DETAIL+=" [no block 'prometheus.exporter.postgres \"server\"' in $ALLOY]"
  else
    ! grep -q 'enabled_collectors' <<<"$SERVER_BLOCK" || DETAIL+=" [the server exporter sets enabled_collectors, so it loses the defaults]"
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
LOKI=infra/monitoring/loki.yml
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
NAME="BUG-482 AC-016.10 production Grafana takes no basic auth and serves no public metrics; no hash is left"
DETAIL=""
BASIC="$(yq_of "$COMPOSE" '.services.grafana.environment.GF_AUTH_BASIC_ENABLED')"
[[ "$BASIC" == false ]] || DETAIL+=" [compose.monitoring.yml: GF_AUTH_BASIC_ENABLED is '$BASIC', not false]"
METRICS="$(yq_of "$COMPOSE" '.services.grafana.environment.GF_METRICS_ENABLED')"
[[ "$METRICS" == false ]] || DETAIL+=" [compose.monitoring.yml: GF_METRICS_ENABLED is '$METRICS', not false]"
LEFT="$(git grep --untracked -lI 'GRAFANA_BASIC_AUTH_HASH' -- infra/caddy infra/*.yml infra/*.example .env.example || true)"
[[ -z "$LEFT" ]] || DETAIL+=" [GRAFANA_BASIC_AUTH_HASH is still in: ${LEFT//$'\n'/ }]"
HASHES="$(git grep --untracked -lIE '\$2[abxy]\$[0-9]{2}\$[./A-Za-z0-9]{20}' -- infra .env.example || true)"
[[ -z "$HASHES" ]] || DETAIL+=" [a bcrypt hash is committed in: ${HASHES//$'\n'/ }]"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
# Logs (Hiếu, Q7, 2026-12-15 option A): Alloy collects container logs through a Docker socket proxy that allows
# CONTAINERS (which also permits inspect/export/archive) and NETWORKS (GET /networks, which discovery.docker calls),
# with EVENTS, _ping and version on by default; network isolation (edge 138) is the real control.
# Only the proxy mounts the socket, read-only; the apps have no Loki or OTLP appender.
proxy_forbidden_flags() {
  local env_lines="$1" group
  for group in POST IMAGES EXEC VOLUMES SERVICES SWARM SECRETS CONFIGS NODES TASKS BUILD COMMIT PLUGINS SYSTEM AUTH DISTRIBUTION SESSION INFO GRPC ALLOW_RESTARTS ALLOW_START ALLOW_STOP ALLOW_PAUSE ALLOW_UNPAUSE; do
    if grep -qE "^$group=(1|true)$" <<<"$env_lines"; then
      echo "$group"
    fi
  done
}

NAME="edge 137 alloy reads container logs through a read-only Docker socket proxy (CONTAINERS+NETWORKS; isolated by network)"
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
  # NETWORKS=1 allowed, no forbidden API group) and wollomatic/socket-proxy (command: -allowGET naming containers only, no other verb).
  ENV_LINES="$(yq_of "$COMPOSE" ".services.\"$PROXY\" | (.environment | select(tag == \"!!map\") | to_entries | .[] | .key + \"=\" + (.value | tostring)), (.environment | select(tag == \"!!seq\") | .[])")"
  COMMAND="$(yq_of "$COMPOSE" ".services.\"$PROXY\".command | (select(tag == \"!!seq\") | join(\" \")), (select(tag == \"!!str\"))")"
  if grep -qE '^CONTAINERS=(1|true)$' <<<"$ENV_LINES"; then
    FORBIDDEN="$(proxy_forbidden_flags "$ENV_LINES")"
    [[ -z "$FORBIDDEN" ]] || DETAIL+=" [the socket proxy allows ${FORBIDDEN//$'\n'/ } (only CONTAINERS and NETWORKS may be on)]"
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
NAME="BUG-483 Loki keeps 15 days of logs and limits ingestion to at most 0.05 MB/s"
DETAIL=""
RETENTION="$(yq_of "$LOKI" '.limits_config.retention_period == "360h"
  and (.compactor.retention_enabled | tag) == "!!bool" and .compactor.retention_enabled == true')"
[[ "$RETENTION" == "true" ]] || DETAIL+=" [expected retention_period 360h and retention_enabled true]"
RATE_OK="$(yq_of "$LOKI" '.limits_config.ingestion_rate_mb | select(tag == "!!float" or tag == "!!int")
  | (. > 0 and . <= 0.05)')"
[[ "$RATE_OK" == "true" ]] || DETAIL+=" [ingestion_rate_mb must be a number above 0 and at most 0.05]"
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

# ====================================================================================================================
# Review 3 of PR C (KAN-273): socket-proxy isolation, Alloy storage, log redaction, dashboard, Grafana URL
# ====================================================================================================================

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 138 BUG-477 the docker socket proxy is only on its own internal network, shared with alloy alone"
DETAIL=""
if [[ -z "$PROXY" || "$(wc -l <<<"$PROXY")" -ne 1 ]]; then
  DETAIL+=" [no unique socket proxy service found]"
else
  # one "service=net1,net2" line per service, for the list and the map form of `networks:`
  SVC_NETS="$(yq_of "$COMPOSE" '.services | to_entries | .[] | .key + "=" + ((
      [.value.networks | select(tag == "!!seq") | .[]] + [.value.networks | select(tag == "!!map") | keys | .[]]
    ) | join(","))')"
  PROXY_NETS="$(grep "^$PROXY=" <<<"$SVC_NETS" | cut -d= -f2- | tr ',' '\n' | grep -v '^$' | sort -u || true)"
  if [[ -z "$PROXY_NETS" ]]; then
    DETAIL+=" [$PROXY has no networks declared]"
  else
    while IFS= read -r net; do
      [[ -z "$net" ]] && continue
      if [[ "$net" == "tsolve" || "$net" == "default" ]]; then
        DETAIL+=" [$PROXY is on forbidden network '$net']"
        continue
      fi
      IS_INTERNAL="$(yq_of "$COMPOSE" ".networks.\"$net\".internal // false")"
      [[ "$IS_INTERNAL" == "true" ]] || DETAIL+=" [network '$net' is not declared at top level with internal: true (got '$IS_INTERNAL')]"
      MEMBERS="$(while IFS= read -r svc_line; do
        [[ ",${svc_line#*=}," == *",$net,"* ]] && echo "${svc_line%%=*}"
      done <<<"$SVC_NETS" | sort -u | tr '\n' ' ' | sed 's/ *$//')"
      EXPECTED_MEMBERS="$(printf '%s\n' "$PROXY" "alloy" | sort -u | tr '\n' ' ' | sed 's/ *$//')"
      [[ "$MEMBERS" == "$EXPECTED_MEMBERS" ]] ||
        DETAIL+=" [network '$net' members: expected '$EXPECTED_MEMBERS', got '${MEMBERS:-none}']"
    done <<<"$PROXY_NETS"
  fi
  [[ ",$(grep '^alloy=' <<<"$SVC_NETS" | cut -d= -f2-)," == *",tsolve,"* ]] || DETAIL+=" [alloy is not on the tsolve network]"
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 139 BUG-478 alloy keeps --storage.path on the named volume alloy-data"
DETAIL=""
ALLOY_CMD="$(yq_of "$COMPOSE" '.services.alloy.command | (select(tag == "!!seq") | join(" ")), (select(tag == "!!str"))')"
STORAGE_PATH="$(grep -oE -- '--storage\.path=[^ ]+' <<<"$ALLOY_CMD" | head -n1 | cut -d= -f2- || true)"
if [[ -z "$STORAGE_PATH" ]]; then
  DETAIL+=" [alloy command has no --storage.path=<path>]"
else
  VOL_MATCH="$(yq_of "$COMPOSE" '.services.alloy.volumes // [] | .[] | to_json(0)' | while IFS= read -r v; do
    # short form: "alloy-data:/path" or "alloy-data:/path:rw"
    if [[ "$v" =~ ^\"alloy-data:${STORAGE_PATH}(:rw)?\"$ ]]; then
      echo "ok"
    elif [[ "$v" == *'"source":"alloy-data"'* && "$v" == *"\"target\":\"${STORAGE_PATH}\""* && "$v" != *'"read_only":true'* ]]; then
      echo "ok"
    fi
  done)"
  [[ "$VOL_MATCH" == *"ok"* ]] || DETAIL+=" [alloy volumes do not mount writable alloy-data at '$STORAGE_PATH']"
fi
HAS_VOL_DECL="$(yq_of "$COMPOSE" '.volumes | has("alloy-data")')"
[[ "$HAS_VOL_DECL" == "true" ]] || DETAIL+=" [top-level volumes does not declare alloy-data]"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 140 review3 N2 alloy labels every container stream with container from __meta_docker_container_name"
if [[ ! -f "$ALLOY" ]]; then
  bad "$NAME: $ALLOY does not exist"
else
  DETAIL=""
  BLOCK="$(tr -d '\r' <"$ALLOY" | awk '/^discovery\.relabel "containers" \{/ {on=1} on {print} on && /^\}/ {exit}')"
  if [[ -z "$BLOCK" ]]; then
    DETAIL+=" [no block 'discovery.relabel \"containers\"' in $ALLOY]"
  else
    HAS_CONTAINER_RULE="$(awk '
      /^[[:space:]]*rule[[:space:]]*\{/ { in_rule=1; buf="" }
      in_rule { buf = buf "\n" $0 }
      in_rule && /^[[:space:]]*\}/ {
        if (buf ~ /__meta_docker_container_name/ && buf ~ /target_label[[:space:]]*=[[:space:]]*"container"/) found=1
        in_rule=0
      }
      END { print (found ? "yes" : "no") }
    ' <<<"$BLOCK")"
    [[ "$HAS_CONTAINER_RULE" == "yes" ]] || DETAIL+=" [no rule mapping __meta_docker_container_name to target_label = \"container\"]"
    grep -qE 'target_label[[:space:]]*=[[:space:]]*"service"' <<<"$BLOCK" || DETAIL+=" [service target_label rule is missing]"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 141 review3 N4 grafana's root URL is https://grafana.<TSOLVE_DOMAIN>"
DETAIL=""
RAW_ROOT_URL="$(yq_of "$COMPOSE" '.services.grafana.environment | (. | select(tag == "!!map") | .GF_SERVER_ROOT_URL // ""), (. | select(tag == "!!seq") | .[] | select(test("^GF_SERVER_ROOT_URL=")) | sub("^GF_SERVER_ROOT_URL=", ""))')"
if [[ -z "$RAW_ROOT_URL" ]]; then
  DETAIL+=" [GF_SERVER_ROOT_URL is not set in compose.monitoring.yml]"
elif [[ ! "$RAW_ROOT_URL" =~ ^https://grafana\.\$\{TSOLVE_DOMAIN[^}]*\}/?$ ]]; then
  DETAIL+=" [raw GF_SERVER_ROOT_URL '$RAW_ROOT_URL' does not match ^https://grafana.\${TSOLVE_DOMAIN...}/?$]"
fi
# stderr goes to its own file: a Compose warning (e.g. an unset PG_MONITOR_USER) must not end up in the YAML that yq reads
COMPOSE_ERR="$(mktemp)"
RENDERED_COMPOSE="$(env POSTGRES_PASSWORD=x REDIS_PASSWORD=x JOBS_DB_USER=x JOBS_DB_PASSWORD=x \
  GARAGE_METRICS_TOKEN=x GRAFANA_ADMIN_USER=x GRAFANA_ADMIN_PASSWORD=x TSOLVE_DOMAIN=tsolve.example \
  PG_MONITOR_USER= PG_MONITOR_PASSWORD= GRAFANA_OIDC_CLIENT_SECRET=x \
  docker compose -f "$COMPOSE" config 2>"$COMPOSE_ERR")" || {
  DETAIL+=" [docker compose config failed: $(head -c 200 "$COMPOSE_ERR")]"
  RENDERED_COMPOSE=""
}
rm -f "$COMPOSE_ERR"
if [[ -n "$RENDERED_COMPOSE" ]]; then
  RENDERED_URL="$(printf '%s\n' "$RENDERED_COMPOSE" | docker run --rm -i "$YQ_IMAGE" '.services.grafana.environment.GF_SERVER_ROOT_URL // ""' | tr -d '\r')"
  if [[ "$RENDERED_URL" != "https://grafana.tsolve.example" && "$RENDERED_URL" != "https://grafana.tsolve.example/" ]]; then
    DETAIL+=" [rendered GF_SERVER_ROOT_URL: expected 'https://grafana.tsolve.example', got '${RENDERED_URL:-empty}']"
  fi
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME='AC-014.6 edge 142 BUG-481 every stat panel shows DOWN, not "No data", when its series is missing'
if [[ ! -f "$DASHBOARD" ]]; then
  bad "$NAME: $DASHBOARD does not exist"
else
  DETAIL=""
  STAT_COUNT="$(yq_json "$DASHBOARD" '[.. | select(tag == "!!map") | select(.type? == "stat")] | length')"
  if [[ -z "$STAT_COUNT" || "$STAT_COUNT" -eq 0 ]]; then
    DETAIL+=" [no stat panels found in $DASHBOARD]"
  else
    # Emit one line per stat panel: title|noValue|has_zero_down_mapping|has_red_no_data|expr1;;expr2...
    # has_red_no_data: Grafana paints a missing value with the base threshold colour (green by default), so the DOWN
    # tile needs a red null/NaN mapping or a red base threshold step.
    STAT_INFO="$(yq_json "$DASHBOARD" '.. | select(tag == "!!map" and .type == "stat") | [
      (.title // "untitled"),
      (.fieldConfig.defaults.noValue // ""),
      (((.fieldConfig.defaults.mappings // []) | map(select(.type == "value" and .options."0".text == "DOWN")) | length > 0) | tostring),
      ((((.fieldConfig.defaults.mappings // []) | map(select(.type == "special" and ((.options.match // "") | test("null|nan")) and ((.options.result.color // "") | test("red")))) | length > 0)
        or ((.fieldConfig.defaults.thresholds.steps[0].color // "") | test("red"))) | tostring),
      ([(.targets // [])[].expr // ""] | join(";;"))
    ] | join("|")')"
    if [[ -z "${STAT_INFO// /}" ]]; then
      DETAIL+=" [failed to extract stat panel info from $DASHBOARD]"
    fi
    RED_PANELS=0
    while IFS='|' read -r title no_val has_map has_red exprs; do
      [[ -z "$title" ]] && continue
      RED_PANELS=$((RED_PANELS + 1))
      if [[ "$has_map" != "true" ]]; then
        DETAIL+=" [$title: missing 0 -> DOWN value mapping]"
      fi
      if [[ "$has_red" != "true" ]]; then
        DETAIL+=" [$title: DOWN is not red (no null/NaN mapping with a red colour, no red base threshold)]"
      fi
      if [[ "$no_val" == "DOWN" ]]; then
        continue
      fi
      # Otherwise every target expr must end with `or vector(0)` or `or on() vector(0)`
      all_vec=true
      IFS=';' read -ra EXPR_ARR <<<"$exprs"
      has_expr=false
      for expr in "${EXPR_ARR[@]}"; do
        [[ -z "$expr" ]] && continue
        has_expr=true
        if [[ ! "$expr" =~ [[:space:]]or[[:space:]]+(on[[:space:]]*\([[:space:]]*\)[[:space:]]*)?vector\(0\)[[:space:]]*$ ]]; then
          all_vec=false
        fi
      done
      if [[ "$has_expr" != true || "$all_vec" != true ]]; then
        DETAIL+=" [$title: no noValue=\"DOWN\" and not all targets end with 'or vector(0)']"
      fi
    done <<<"$STAT_INFO"
    [[ "$RED_PANELS" -eq 6 ]] || DETAIL+=" [expected 6 stat panels, found $RED_PANELS]"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 143 review3 N6 the proxy flag check rejects GRPC and ALLOW_RESTARTS/ALLOW_START/ALLOW_STOP/ALLOW_PAUSE/ALLOW_UNPAUSE"
DETAIL=""
for flag in GRPC ALLOW_RESTARTS ALLOW_START ALLOW_STOP ALLOW_PAUSE ALLOW_UNPAUSE; do
  for val in 1 true; do
    GOT="$(proxy_forbidden_flags $'CONTAINERS=1\n'"$flag=$val")"
    [[ "$GOT" == "$flag" ]] || DETAIL+=" [self-check $flag=$val: expected '$flag', got '${GOT:-none}']"
  done
done
if [[ -n "${ENV_LINES:-}" ]] && grep -qE '^CONTAINERS=(1|true)$' <<<"$ENV_LINES"; then
  CURRENT_FORBIDDEN="$(proxy_forbidden_flags "$ENV_LINES")"
  [[ -z "$CURRENT_FORBIDDEN" ]] || DETAIL+=" [current proxy env allows: ${CURRENT_FORBIDDEN//$'\n'/ }]"
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
# Run the real proxy because a new image can change which requests it allows.
NAME='BUG-484 the socket proxy runs a supported HAProxy within its memory limit and allows only what it allowed before'
DETAIL=""
proxy_status() {
  docker exec "$PROXY_ID" sh -c '
    # HAProxy 3.4 can abort the request if the client closes its sending side.
    {
      printf "%s %s HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\nContent-Length: 0\r\n\r\n" "$1" "$2"
      sleep 1
    } | timeout 5 busybox nc 127.0.0.1 2375
  ' sh "$1" "$2" | awk 'NR == 1 {print $2}'
}
if [[ -z "${ENV_LINES:-}" ]]; then
  DETAIL+=" [no socket proxy environment found]"
else
  PROXY_IMAGE="$(yq_of "$COMPOSE" ".services.\"$PROXY\".image")"
  PROXY_MEMORY="$(yq_of "$COMPOSE" ".services.\"$PROXY\".mem_limit")"
  PROXY_ENV=()
  while IFS= read -r line; do
    PROXY_ENV+=(-e "$line")
  done <<<"$ENV_LINES"
  if ! PROXY_RUN="$(docker run -d --network none --memory "$PROXY_MEMORY" "${PROXY_ENV[@]}" \
    -v /var/run/docker.sock:/var/run/docker.sock:ro "$PROXY_IMAGE" 2>&1)"; then
    DETAIL+=" [docker run failed: $PROXY_RUN]"
  else
    PROXY_ID="$(tail -n 1 <<<"$PROXY_RUN" | tr -d '\r')"
    trap 'docker rm -f "$PROXY_ID" >/dev/null' EXIT
    DEADLINE=$((SECONDS + 15))
    until [[ "$(proxy_status GET /_ping 2>/dev/null)" == 200 ]]; do
      if (( SECONDS >= DEADLINE )); then
        DETAIL+=" [GET /_ping did not return 200: $(docker logs --tail 5 "$PROXY_ID" 2>&1)]"
        break
      fi
      sleep 1
    done
    if [[ -z "$DETAIL" ]]; then
      while read -r expected method path; do
        GOT="$(proxy_status "$method" "$path")"
        [[ "$GOT" == "$expected" ]] || DETAIL+=" [$method $path: expected $expected, got ${GOT:-no response}]"
      done <<'EOF'
200 GET /version
200 GET /containers/json
200 GET /networks
403 GET /images/json
403 GET /volumes
403 GET /info
403 GET /secrets
403 GET /exec/x/json
403 GET /system/df
403 POST /containers/x/stop
403 POST /containers/x/pause
403 POST /containers/x/unpause
403 POST /containers/create
403 DELETE /containers/x
EOF
    fi
    HAPROXY="$(docker exec "$PROXY_ID" haproxy -v 2>&1)"
    if [[ ! "$HAPROXY" =~ ^HAProxy\ version\ ([0-9]+)\.([0-9]+)\. ]] ||
      (( BASH_REMATCH[1] < 3 || (BASH_REMATCH[1] == 3 && BASH_REMATCH[2] < 2) )); then
      DETAIL+=" [expected HAProxy 3.2 or later, got '$HAPROXY']"
    fi
    STATE="$(docker inspect --format '{{.State.Running}} {{.State.OOMKilled}}' "$PROXY_ID" | tr -d '\r')"
    [[ "$STATE" == "true false" ]] || DETAIL+=" [expected running=true OOMKilled=false, got '$STATE']"
    docker rm -f "$PROXY_ID" >/dev/null || DETAIL+=" [could not remove $PROXY_ID]"
    trap - EXIT
  fi
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="NFR 7 edge 144 BUG-479 every container log line goes through the redaction stage before loki.write"
PROCESS_NAME=""
if [[ ! -f "$ALLOY" ]]; then
  bad "$NAME: $ALLOY does not exist"
else
  DETAIL=""
  DOCKER_SRC="$(tr -d '\r' <"$ALLOY" | awk '/^loki\.source\.docker "containers" \{/ {on=1} on {print} on && /^\}/ {exit}')"
  if [[ -z "$DOCKER_SRC" ]]; then
    DETAIL+=" [no block 'loki.source.docker \"containers\"' in $ALLOY]"
  else
    PROCESS_NAME="$(grep -oE 'loki\.process\.[A-Za-z0-9_]+\.receiver' <<<"$DOCKER_SRC" | head -n1 | sed 's/^loki\.process\.\(.*\)\.receiver$/\1/' || true)"
    if [[ -z "$PROCESS_NAME" ]]; then
      DETAIL+=" [loki.source.docker \"containers\" does not forward to a loki.process.<name>.receiver]"
    else
      PROC_BLOCK="$(tr -d '\r' <"$ALLOY" | awk -v p="$PROCESS_NAME" '$0 ~ "^loki\\.process \"" p "\" \\{" {on=1} on {print} on && /^\}/ {exit}')"
      if [[ -z "$PROC_BLOCK" ]]; then
        DETAIL+=" [no block 'loki.process \"$PROCESS_NAME\"' in $ALLOY]"
      else
        grep -q 'loki\.write\.loki\.receiver' <<<"$PROC_BLOCK" ||
          DETAIL+=" [loki.process \"$PROCESS_NAME\" does not forward to loki.write.loki.receiver]"
      fi
      # No component other than loki.process "<P>" names loki.write.loki.receiver
      OTHER_WRITERS="$(tr -d '\r' <"$ALLOY" | awk -v p="$PROCESS_NAME" '
        /^[a-zA-Z0-9_.]+ "[^"]*" \{/ { hdr=$0; in_blk=1; is_proc=(hdr ~ "^loki\\.process \"" p "\" \\{") }
        in_blk && !is_proc && /loki\.write\.loki\.receiver/ { print hdr }
        in_blk && /^\}/ { in_blk=0 }
      ')"
      [[ -z "$OTHER_WRITERS" ]] || DETAIL+=" [components bypass loki.process: ${OTHER_WRITERS//$'\n'/ }]"
    fi
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
# Sample-line harness for edges 145, 146, 147 (one throwaway Alloy run, no stack)
ALLOY_IMAGE="$(yq_of "$COMPOSE" '.services.alloy.image')"
SAMPLE_TMP="$(mktemp -d)"
trap 'rm -rf "$SAMPLE_TMP"' EXIT

RELABEL_BLOCK="$(tr -d '\r' <"$ALLOY" | awk '/^discovery\.relabel "containers" \{/ {on=1} on {print} on && /^\}/ {exit}')"
STATIC_TARGETS='targets = [
    { "__path__" = "/t/caddy.log", "__meta_docker_container_name" = "/tsolve-caddy-1", "__meta_docker_container_label_com_docker_compose_service" = "caddy" },
    { "__path__" = "/t/keycloak.log", "__meta_docker_container_name" = "/tsolve-keycloak-1", "__meta_docker_container_label_com_docker_compose_service" = "keycloak" },
    { "__path__" = "/t/other.log", "__meta_docker_container_name" = "/tsolve-backend-run-1a2b3c" },
  ]'
RELABEL_PATCHED=""
while IFS= read -r line; do
  if [[ "$line" =~ ^[[:space:]]*targets[[:space:]]*= ]]; then
    RELABEL_PATCHED+="  $STATIC_TARGETS"$'\n'
  else
    RELABEL_PATCHED+="$line"$'\n'
  fi
done <<<"$RELABEL_BLOCK"

PROC_PATCHED=""
SRC_FORWARD="loki.echo.out.receiver"
if [[ -n "$PROCESS_NAME" ]]; then
  PROC_RAW="$(tr -d '\r' <"$ALLOY" | awk -v p="$PROCESS_NAME" '$0 ~ "^loki\\.process \"" p "\" \\{" {on=1} on {print} on && /^\}/ {exit}')"
  if [[ -n "$PROC_RAW" ]]; then
    PROC_PATCHED="${PROC_RAW//loki.write.loki.receiver/loki.echo.out.receiver}"
    SRC_FORWARD="loki.process.${PROCESS_NAME}.receiver"
  fi
fi

cat >"$SAMPLE_TMP/config.alloy" <<EOF
$RELABEL_PATCHED

$PROC_PATCHED

loki.source.file "samples" {
  targets    = discovery.relabel.containers.output
  forward_to = [$SRC_FORWARD]
}

loki.echo "out" {}
EOF

cat >"$SAMPLE_TMP/caddy.log" <<'EOF'
{"level":"info","ts":1700000000.1,"logger":"http.log.access","msg":"handled request","request":{"remote_ip":"203.0.113.7","client_ip":"203.0.113.7","proto":"HTTP/2.0","method":"GET","uri":"/realms/tsolve/protocol/openid-connect/auth?client_id=tsolve-web&state=5tate5ecret1&code=c0de5ecret1","headers":{"X-Forwarded-For":["198.51.100.9"],"Referer":["https://acme.tsolve.example/cb?code=c0de5ecret2&state=5tate5ecret2"]}},"status":302,"resp_headers":{"Location":["https://acme.tsolve.example/callback?state=5tate5ecret3&session_state=abc&code=c0de5ecret3"]}}
{"level":"info","ts":1700000000.2,"logger":"http.log.access","msg":"handled request","request":{"remote_ip":"2001:db8::7","client_ip":"2001:db8::7","proto":"HTTP/2.0","method":"GET","uri":"/realms/tsolve/login-actions/authenticate?session_code=c0de5ecret4&execution=x&tab_id=y"},"status":200}
{"level":"error","logger":"http.stdlib","msg":"http: TLS handshake error from 203.0.113.8:51234: EOF"}
{"level":"info","ts":1700000000.4,"logger":"http.log.access","msg":"handled request","request":{"proto":"HTTP/2.0","method":"GET","uri":"/realms/tsolve/protocol/openid-connect/auth?client_id=tsolve-web&login_hint=bob%40acme.example"},"status":200}
EOF

# The fake JWTs and tokens are put together here, at run time, so that no secret scanner (gitleaks) finds a token-shaped
# literal in this file: the file on disk (sample) is the only place the whole value exists.
fake_jwt() { printf 'ey%s.ey%s.%s' "$1" "$2" "$3"; } # fake_jwt HEADER_REST PAYLOAD_REST SIGNATURE
JWT_BEARER="$(fake_jwt JhbGciOiJSUzI1NiJ9 zdWIiOiI1ZWNyZXQifQ c2lnNWVjcmV0)"
JWT_ID1="$(fake_jwt JhbGciOiJSUzI1NiJ9 zdWIiOiJ4In0 c2ln)"
JWT_ID2="$(fake_jwt JhbGciOiJSUzI1NiJ9 zdWIiOiJ4In0 c2ln2)"
OPAQUE="0paque5"
OPAQUE+="ecret"

cat >"$SAMPLE_TMP/keycloak.log" <<EOF
2026-12-16 01:00:00,000 WARN  [org.keycloak.events] (executor-thread-1) type="CODE_TO_TOKEN_ERROR", realmId="x", clientId="tsolve-web", username="alice@acme.example", error="invalid_code", code="c0de5ecret5", session_code="5e5510ncode", code_id="c0de1d5ecret", state="5tate5ecret5"
2026-12-16 01:00:00,100 DEBUG [org.keycloak.http] (executor-thread-1) Authorization: Bearer ${JWT_BEARER}
2026-12-16 01:00:00,200 DEBUG [org.keycloak.http] (executor-thread-1) body: access_token=${OPAQUE}1&refresh_token=${OPAQUE}2&id_token=${JWT_ID1}
2026-12-16 01:00:00,300 DEBUG [org.keycloak.http] (executor-thread-1) {"access_token":"${OPAQUE}3","refresh_token":"${OPAQUE}4","id_token":"${JWT_ID2}"}
2026-12-16 01:00:00,400 DEBUG [org.keycloak.http] (executor-thread-1) redirect_uri="https://acme.tsolve.example/callback?state=5tate5ecret6&code=c0de5ecret6"
2026-12-16 01:00:00,500 DEBUG [org.keycloak.http] (executor-thread-1) GET /realms/tsolve/protocol/openid-connect/auth?client_id=tsolve-web&login_hint=bob%40acme.example&scope=openid
EOF

cat >"$SAMPLE_TMP/other.log" <<'EOF'
plain line from a one-off container
EOF

ALLOY_OUT="$(tar -cf - -C "$SAMPLE_TMP" . | docker run --rm -i --entrypoint sh "$ALLOY_IMAGE" -c 'mkdir /t && tar -xf - -C /t && timeout 15 alloy run /t/config.alloy --storage.path=/tmp/alloy 2>&1' || true)"
ECHO_LINES="$(grep -E 'component_id=loki\.echo\.out.*entry=|loki\.echo.*entry=' <<<"$ALLOY_OUT" | tr -d '\r' || true)"
ALLOY_TAIL="$(tail -n 10 <<<"$ALLOY_OUT" | tr '\n' ' ')"

# --------------------------------------------------------------------------------------------------------------------
NAME="NFR 7 edge 145 BUG-479 caddy lines reach Loki with no client IP and no query string"
DETAIL=""
if [[ -z "$ECHO_LINES" ]]; then
  DETAIL+=" [harness: alloy produced no loki.echo output: $ALLOY_TAIL]"
else
  CADDY_LINES="$(grep 'service=\\*"*caddy' <<<"$ECHO_LINES" || true)"
  CADDY_COUNT="$(grep -c . <<<"$CADDY_LINES" || true)"
  [[ "$CADDY_COUNT" -eq 4 ]] || DETAIL+=" [expected 4 caddy echo entries, got $CADDY_COUNT]"
  for forbidden in '203.0.113.7' '203.0.113.8' '198.51.100.9' '2001:db8::7' 'c0de5ecret' '5tate5ecret'; do
    ! grep -qF "$forbidden" <<<"$CADDY_LINES" || DETAIL+=" [caddy entry leaked '$forbidden']"
  done
  ! grep -qE '\?[A-Za-z_]+=' <<<"$CADDY_LINES" || DETAIL+=" [caddy entry leaked query string (?name=)]"
  grep -qF '/realms/tsolve/protocol/openid-connect/auth' <<<"$CADDY_LINES" || DETAIL+=" [c1 path was blanked or dropped]"
  grep -qF 'GET' <<<"$CADDY_LINES" || DETAIL+=" [c1 method GET missing]"
  grep -qF '302' <<<"$CADDY_LINES" || DETAIL+=" [c1 status 302 missing]"
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="NFR 7 edge 146 BUG-479 keycloak lines reach Loki with no bearer, JWT, code, state or access/refresh/id token value"
DETAIL=""
if [[ -z "$ECHO_LINES" ]]; then
  DETAIL+=" [harness: alloy produced no loki.echo output: $ALLOY_TAIL]"
else
  KC_LINES="$(grep 'service=\\*"*keycloak' <<<"$ECHO_LINES" || true)"
  KC_COUNT="$(grep -c . <<<"$KC_LINES" || true)"
  [[ "$KC_COUNT" -eq 6 ]] || DETAIL+=" [expected 6 keycloak echo entries, got $KC_COUNT]"
  for forbidden in 'c0de5ecret' '5tate5ecret' '0paque5ecret' '5ecret' 'alice@acme.example' '5e5510ncode' 'c0de1d5ecret'; do
    ! grep -qF "$forbidden" <<<"$KC_LINES" || DETAIL+=" [keycloak entry leaked '$forbidden']"
  done
  ! grep -qE 'eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.' <<<"$KC_LINES" || DETAIL+=" [keycloak entry leaked a JWT]"
  grep -qF 'CODE_TO_TOKEN_ERROR' <<<"$KC_LINES" || DETAIL+=" [k1 type=CODE_TO_TOKEN_ERROR was blanked or dropped]"
  grep -qF 'invalid_code' <<<"$KC_LINES" || DETAIL+=" [k1 error=invalid_code was blanked or dropped]"
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 147 every stream carries a container label, also a container without a compose service label"
DETAIL=""
if [[ -z "$ECHO_LINES" ]]; then
  DETAIL+=" [harness: alloy produced no loki.echo output: $ALLOY_TAIL]"
else
  CADDY_LINES="$(grep 'service=\\*"*caddy' <<<"$ECHO_LINES" || true)"
  grep -qE 'container=\\*"/?tsolve-caddy-1' <<<"$CADDY_LINES" ||
    DETAIL+=" [caddy entries lack container label tsolve-caddy-1: '${CADDY_LINES:0:200}']"
  OTHER_LINE="$(grep 'plain line from a one-off container' <<<"$ECHO_LINES" || true)"
  if [[ -z "$OTHER_LINE" ]]; then
    DETAIL+=" [other.log entry did not arrive]"
  else
    grep -qE 'container=\\*"/?tsolve-backend-run-1a2b3c' <<<"$OTHER_LINE" ||
      DETAIL+=" [other.log entry lacks non-empty container label tsolve-backend-run-1a2b3c: '${OTHER_LINE:0:200}']"
  fi
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="NFR 7 edge 149 a URL-encoded email (%40) in a query string or a Keycloak request line does not reach Loki"
DETAIL=""
if [[ -z "$ECHO_LINES" ]]; then
  DETAIL+=" [harness: alloy produced no loki.echo output: $ALLOY_TAIL]"
else
  CADDY_LINES="$(grep 'service=\\*"*caddy' <<<"$ECHO_LINES" || true)"
  KC_LINES="$(grep 'service=\\*"*keycloak' <<<"$ECHO_LINES" || true)"
  # positive control: the sample lines arrived (the path survives redaction), so a missing 'bob' means redaction, not loss
  grep -qF 'GET /realms/tsolve/protocol/openid-connect/auth' <<<"$KC_LINES" ||
    DETAIL+=" [the keycloak request line did not arrive or its path was blanked]"
  grep -qF '/realms/tsolve/protocol/openid-connect/auth' <<<"$CADDY_LINES" ||
    DETAIL+=" [the caddy request lines did not arrive or their path was blanked]"
  ! grep -qF 'bob' <<<"$KC_LINES" || DETAIL+=" [keycloak entry leaked the encoded email (bob%40acme.example)]"
  ! grep -qF 'bob' <<<"$CADDY_LINES" || DETAIL+=" [caddy entry leaked the encoded email (bob%40acme.example)]"
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# ====================================================================================================================
# KAN-525 Task 34: Workspace alerts (AC-016.12 to AC-016.14)
# ====================================================================================================================
TENANT_RULES="$RULES_DIR/tenant.yml"
# The render script. Interface: `sh tenant-rules.sh <committed rules> <output rules>`, POSIX sh (it runs in the
# Prometheus image), thresholds from the environment, warnings on stderr or stdout, exit 0.
RENDER=infra/monitoring/tenant-rules.sh
PROMETHEUS_IMAGE=prom/prometheus:v3.5.0

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.12 AC-016.13 Prometheus loads and mounts the tenant rules"
DETAIL=""
[[ -f "$TENANT_RULES" ]] || DETAIL+=" [$TENANT_RULES does not exist]"
LOADED="$(yq_of "$PROMETHEUS" '.rule_files[]')"
grep -qE '(^|/)tenant\.yml$' <<<"$LOADED" || DETAIL+=" [prometheus.yml rule_files lacks tenant.yml: '${LOADED//$'\n'/ }']"
MOUNTS="$(yq_of "$COMPOSE" '.services.prometheus.volumes[]')"
grep -qE '^\./monitoring/rules/tenant\.yml:' <<<"$MOUNTS" ||
  DETAIL+=" [compose.monitoring.yml: prometheus does not mount ./monitoring/rules/tenant.yml]"
grep -qE '^\./monitoring/tenant-rules\.sh:' <<<"$MOUNTS" ||
  DETAIL+=" [compose.monitoring.yml: prometheus does not mount ./monitoring/tenant-rules.sh]"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
# tenant_alert_check TITLE SERIES LABEL...: the Grafana rule TITLE queries SERIES, keeps the labels and prints them.
tenant_alert_check() {
  local title="$1" series="$2" rule query summary label
  shift 2
  DETAIL=""
  rule=".groups[].rules[] | select(.title == \"$title\")"
  if [[ -z "$(yq_of "$ALERTS" "$rule | .title")" ]]; then
    DETAIL+=" [no Grafana rule with the title '$title' in $ALERTS]"
    return
  fi
  query="$(yq_of "$ALERTS" "$rule | .data[].model.expr | select(. != null)")"
  summary="$(yq_of "$ALERTS" "$rule | .annotations.summary // \"\"")"
  [[ "$query" == *"$series"* ]] || DETAIL+=" [no query on $series: '$query']"
  ! grep -qE '(^|[^a-z_])count *(\(|by|without)' <<<"$query" ||
    DETAIL+=" [the query counts the series, so the value is lost: '$query']"
  for label in "$@"; do
    if grep -qE '(^|[^a-z_])(sum|max|min|avg|group)([^a-z_]|$)' <<<"$query"; then
      grep -qE "by *\([^)]*$label" <<<"$query" || DETAIL+=" [the query drops the label $label: '$query']"
    fi
    grep -qE "\\\$labels\.$label" <<<"$summary" || DETAIL+=" [the summary does not print \$labels.$label: '$summary']"
  done
  grep -qE '\$values?([^a-z]|$)' <<<"$summary" || DETAIL+=" [the summary does not print the value: '$summary']"
}

NAME='AC-016.12 the alert "Workspace not synchronising" names the site, the sync and the age'
tenant_alert_check "Workspace not synchronising" tsolve:workspace_sync_stale workspace sync
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

NAME='AC-016.13 the alert "Workspace jobs piling up" names the site and the number'
tenant_alert_check "Workspace jobs piling up" tsolve:workspace_jobs_piling workspace
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.12 AC-016.13 compose gives the thresholds defaults 24, 100, 15 and lets .env override them"
DETAIL=""
# prometheus_env [NAME=VALUE...]: "stale|jobs|minutes|interval" of the rendered prometheus environment
prometheus_env() {
  local rendered
  rendered="$(env -u ALERT_STALE_SYNC_HOURS -u ALERT_JOBS_WAITING -u ALERT_JOBS_WAITING_MINUTES \
    -u TENANT_METRICS_INTERVAL_MINUTES POSTGRES_PASSWORD=x REDIS_PASSWORD=x JOBS_DB_USER=x JOBS_DB_PASSWORD=x \
    GARAGE_METRICS_TOKEN=x GRAFANA_ADMIN_USER=x GRAFANA_ADMIN_PASSWORD=x TSOLVE_DOMAIN=tsolve.example \
    PG_MONITOR_USER= PG_MONITOR_PASSWORD= GRAFANA_OIDC_CLIENT_SECRET=x "$@" \
    docker compose -f "$COMPOSE" config 2>/dev/null)" || {
    echo compose-failed
    return
  }
  printf '%s\n' "$rendered" | docker run --rm -i "$YQ_IMAGE" '.services.prometheus.environment as $e
    | [$e.ALERT_STALE_SYNC_HOURS // "unset", $e.ALERT_JOBS_WAITING // "unset",
       $e.ALERT_JOBS_WAITING_MINUTES // "unset", $e.TENANT_METRICS_INTERVAL_MINUTES // "unset"] | join("|")' |
    tr -d '\r'
}
GOT="$(prometheus_env)"
[[ "$GOT" == "24|100|15|"* ]] || DETAIL+=" [all unset: expected '24|100|15|...', got '$GOT']"
GOT="$(prometheus_env ALERT_STALE_SYNC_HOURS=1 ALERT_JOBS_WAITING=5 ALERT_JOBS_WAITING_MINUTES=20 \
  TENANT_METRICS_INTERVAL_MINUTES=7)"
[[ "$GOT" == "1|5|20|7" ]] || DETAIL+=" [all set: expected '1|5|20|7', got '$GOT']"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.13 .env.example lists the three ALERT_ names, infra/staging.env.example only as comments"
DETAIL=""
for var in ALERT_STALE_SYNC_HOURS ALERT_JOBS_WAITING ALERT_JOBS_WAITING_MINUTES; do
  tr -d '\r' <.env.example | grep -q "^$var=" || DETAIL+=" [.env.example: no '$var=' line]"
  # deploy.sh requires every uncommented name of the staging example in the server's .env; compose has the defaults
  tr -d '\r' <infra/staging.env.example | grep -qE "^#[[:space:]]*$var=" ||
    DETAIL+=" [infra/staging.env.example: no commented '# $var=' line]"
  ! tr -d '\r' <infra/staging.env.example | grep -qE "^[[:space:]]*$var=" ||
    DETAIL+=" [infra/staging.env.example: '$var=' is not commented out, so CD would require it in the server .env]"
done
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
# render_check HOURS JOBS MINUTES INTERVAL WANT_HOURS WANT_JOBS WANT_MINUTES
# Runs the render script with the four values in a throwaway Prometheus container, checks the output with promtool and
# then tests its behaviour against the WANT_ thresholds, whatever way the script writes them. Sets RENDER_DETAIL to the
# problems and RENDER_OUT to everything the script printed.
render_check() {
  local hours="$1" jobs="$2" minutes="$3" interval="$4" want_hours="$5" want_jobs="$6" want_minutes="$7"
  RENDER_DETAIL=""
  RENDER_OUT=""
  if [[ ! -f "$RENDER" || ! -f "$TENANT_RULES" ]]; then
    [[ -f "$RENDER" ]] || RENDER_DETAIL+=" [$RENDER does not exist]"
    [[ -f "$TENANT_RULES" ]] || RENDER_DETAIL+=" [$TENANT_RULES does not exist]"
    return
  fi
  local dir="$SAMPLE_TMP/render" now=$((want_minutes * 60 + 300)) threshold=$((want_hours * 3600)) out
  local window=$((want_hours > 0 ? want_hours : 1))
  rm -rf "$dir" && mkdir -p "$dir"
  tr -d '\r' <"$RENDER" >"$dir/tenant-rules.sh"
  tr -d '\r' <"$TENANT_RULES" >"$dir/tenant.yml"
  # jobs are high from 5m on, so "now" is exactly WANT_MINUTES later; the two sync ages sit 100 s around the threshold
  cat >"$dir/render-test.yml" <<EOF
rule_files:
  - out.yml
evaluation_interval: 15s
tests:
  - name: rendered thresholds
    interval: 15s
    input_series:
      - series: 'tsolve_workspace_info{workspace="over", status="ACTIVE"}'
        values: '1x600'
      - series: 'tsolve_workspace_info{workspace="under", status="ACTIVE"}'
        values: '1x600'
      - series: 'tsolve_workspace_jobs_waiting{workspace="over"}'
        values: '0x19 $((want_jobs + 1))x500'
      - series: 'tsolve_workspace_jobs_waiting{workspace="under"}'
        values: '0x19 ${want_jobs}x500'
      - series: 'tsolve_jira_sync_last_success_timestamp_seconds{workspace="over", sync="users"}'
        values: '$((now - threshold - 100))x600'
      - series: 'tsolve_jira_sync_last_success_timestamp_seconds{workspace="under", sync="users"}'
        values: '$((now - threshold + 100))x600'
    promql_expr_test:
      - expr: sum by (workspace) (tsolve:workspace_jobs_piling)
        eval_time: $((want_minutes + 4))m
        exp_samples: []
      - expr: sum by (workspace) (tsolve:workspace_jobs_piling)
        eval_time: $((want_minutes + 5))m
        exp_samples:
          - labels: '{workspace="over"}'
            value: $((want_jobs + 1))
      - expr: sum by (workspace) (tsolve:workspace_sync_stale)
        eval_time: ${now}s
        exp_samples:
          - labels: '{workspace="over"}'
            value: $((threshold + 100))
EOF
  out="$(tar -cf - -C "$dir" . | docker run --rm -i --entrypoint sh \
    -e "ALERT_STALE_SYNC_HOURS=$hours" -e "ALERT_JOBS_WAITING=$jobs" -e "ALERT_JOBS_WAITING_MINUTES=$minutes" \
    -e "TENANT_METRICS_INTERVAL_MINUTES=$interval" "$PROMETHEUS_IMAGE" -c '
      mkdir /tmp/t && cd /tmp/t && tar -xf - || exit 1
      sh tenant-rules.sh tenant.yml out.yml 2>&1; echo "render-exit=$?"
      cat out.yml
      echo "--- promtool"
      promtool check rules out.yml >check.log 2>&1 && echo check-ok || cat check.log
      promtool test rules render-test.yml >test.log 2>&1 && echo test-ok || cat test.log' 2>&1 | tr -d '\r')"
  RENDER_OUT="$(sed -n '/^render-exit=/q;p' <<<"$out")"
  grep -qx 'render-exit=0' <<<"$out" || RENDER_DETAIL+=" [the script failed: ${RENDER_OUT:0:200}]"
  [[ "$(grep -cF "min_over_time(tsolve_jira_connected[${window}h])" <<<"$out")" == 2 ]] ||
    RENDER_DETAIL+=" [expected a ${window}h Jira connection window for both syncs]"
  grep -qF "tsolve_jira_connected[1h] offset ${window}h" <<<"$out" || RENDER_DETAIL+=" [wrong Jira connection offset]"
  grep -qF "tsolve_jira_sync_last_success_timestamp_seconds[${window}h]" <<<"$out" || RENDER_DETAIL+=" [wrong success window]"
  grep -qx 'check-ok' <<<"$out" || RENDER_DETAIL+=" [promtool check rules fails on the output]"
  grep -qx 'test-ok' <<<"$out" ||
    RENDER_DETAIL+=" [the output does not apply ${want_hours} h, ${want_jobs} jobs, ${want_minutes} min: $(sed -n '/^--- promtool/,$p' <<<"$out" | tr '\n' ' ' | head -c 400)]"
}

# warned VARIABLE: RENDER_OUT has a warning line that names VARIABLE (not a longer name that starts with it)
warned() { grep -i 'warn' <<<"$RENDER_OUT" | grep -qE "$1([^A-Z_]|\$)"; }

NAME="AC-016.12 AC-016.13 BUG-596 AC-016.17 the render script writes the .env thresholds and sync windows into the rules"
render_check 1 5 20 "" 1 5 20
if [[ -z "$RENDER_DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$RENDER_DETAIL"; fi

NAME="edge 114 minutes shorter than the refresh interval are raised to it, with a warning"
DETAIL=""
# empty interval = 15
render_check 24 100 5 "" 24 100 15
DETAIL+="$RENDER_DETAIL"
[[ -n "$RENDER_DETAIL" ]] || warned ALERT_JOBS_WAITING_MINUTES ||
  DETAIL+=" [5 < 15: no warning naming ALERT_JOBS_WAITING_MINUTES: '$RENDER_OUT']"
render_check 24 100 15 30 24 100 30
DETAIL+="$RENDER_DETAIL"
[[ -n "$RENDER_DETAIL" ]] || warned ALERT_JOBS_WAITING_MINUTES ||
  DETAIL+=" [15 < 30: no warning naming ALERT_JOBS_WAITING_MINUTES: '$RENDER_OUT']"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

NAME="edge 114 an empty or non-numeric threshold falls back to the default, with a warning"
DETAIL=""
for value in "" abc; do
  render_check "$value" "$value" "$value" "" 24 100 15
  DETAIL+="$RENDER_DETAIL"
  [[ -z "$RENDER_DETAIL" ]] || continue
  for var in ALERT_STALE_SYNC_HOURS ALERT_JOBS_WAITING ALERT_JOBS_WAITING_MINUTES; do
    warned "$var" || DETAIL+=" ['$value': no warning naming $var: '$RENDER_OUT']"
  done
done
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

NAME="edge 114 a refresh interval below 1 counts as 15 and the rules stay valid"
DETAIL=""
# with minutes 0 too, an interval taken as 0 would write the range [0m], which Prometheus rejects
for minutes in 5 0; do
  render_check 24 100 "$minutes" 0 24 100 15
  DETAIL+="${RENDER_DETAIL:+ (minutes=$minutes, interval=0)$RENDER_DETAIL}"
done
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

NAME="edge 114 a threshold or interval with too many digits falls back to the default, with a warning"
DETAIL=""
HUGE=99999999999999999999 # does not fit in a shell's 64-bit integer
render_check "$HUGE" "$HUGE" "$HUGE" "" 24 100 15
DETAIL+="${RENDER_DETAIL:+ (thresholds)$RENDER_DETAIL}"
if [[ -z "$RENDER_DETAIL" ]]; then
  for var in ALERT_STALE_SYNC_HOURS ALERT_JOBS_WAITING ALERT_JOBS_WAITING_MINUTES; do
    warned "$var" || DETAIL+=" [no warning naming $var: '$RENDER_OUT']"
  done
fi
render_check 24 100 5 "$HUGE" 24 100 15
DETAIL+="${RENDER_DETAIL:+ (interval)$RENDER_DETAIL}"
[[ -n "$RENDER_DETAIL" ]] || warned TENANT_METRICS_INTERVAL_MINUTES ||
  DETAIL+=" [no warning naming TENANT_METRICS_INTERVAL_MINUTES: '$RENDER_OUT']"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

NAME="edge 114 leading zeros are read as decimal, never octal"
DETAIL=""
render_check 024 0100 020 "" 24 100 20
DETAIL+="$RENDER_DETAIL"
render_check 24 100 15 030 24 100 30
DETAIL+="${RENDER_DETAIL:+ (interval)$RENDER_DETAIL}"
render_check 00 000 15 00 0 0 15
DETAIL+="${RENDER_DETAIL:+ (all zeros)$RENDER_DETAIL}"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

if [[ "$FAILURES" -ne 0 ]]; then
  echo "monitoring-config: $FAILURES check(s) failed"
  exit 1
fi
echo "monitoring-config: all checks passed"
