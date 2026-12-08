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

if [[ "$FAILURES" -ne 0 ]]; then
  echo "monitoring-config: $FAILURES check(s) failed"
  exit 1
fi
echo "monitoring-config: all checks passed"
