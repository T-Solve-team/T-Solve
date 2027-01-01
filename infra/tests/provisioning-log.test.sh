#!/usr/bin/env bash
# KAN-727 Task 42 (platform AC-013.37): the Grafana "Workspace creation log" view. File checks, then one live check with
# throwaway Grafana and Loki containers on a private network (no published port). Test names start with their AC id or
# edge number.
#
# YAML and JSON are read with a throwaway yq container (stdin only, no mounts), so only Docker and git are needed.
# Usage: bash infra/tests/provisioning-log.test.sh
set -Euo pipefail
export MSYS_NO_PATHCONV=1

cd "$(dirname "${BASH_SOURCE[0]}")/../.." || exit 1
YQ_IMAGE=mikefarah/yq:4.45.1
COMPOSE=infra/compose.monitoring.yml
DASHBOARDS_YML=infra/monitoring/dashboards.yml
DATASOURCES_YML=infra/monitoring/datasources.yml
LOKI_YML=infra/monitoring/loki.yml
DASH=infra/monitoring/dashboards/provisioning-log.json
DASH_UID=tsolve-provisioning-log
# the only query the view may run; $ref and ${ref} are the same, the trailing space is required
QUERY_RE='\{service="console"\} \|= "ref=(\$ref|\$\{ref\}) "'

FAILURES=0
pass() { echo "ok   $1"; }
bad() {
  echo "FAIL $1"
  FAILURES=$((FAILURES + 1))
}

# yq_of FILE EXPRESSION: anchors and merge keys are resolved first. yq_json: the same for a JSON file.
yq_of() { docker run --rm -i "$YQ_IMAGE" "explode(.) | $2" <"$1" | tr -d '\r'; }
yq_json() { docker run --rm -i "$YQ_IMAGE" -p=json "$2" <"$1" | tr -d '\r'; }
winpath() { cygpath -m "$1" 2>/dev/null || echo "$1"; }

if ! docker run --rm "$YQ_IMAGE" --version >/dev/null; then
  echo "FAIL setup: cannot run $YQ_IMAGE (is Docker running?)"
  exit 1
fi

RUN="tsolve-provlog-$$-$RANDOM"
NET="$RUN-net"
LOKI="$RUN-loki"
GRAFANA="$RUN-grafana"
cleanup() {
  docker rm -f -v "$GRAFANA" "$LOKI" >/dev/null 2>&1
  docker network rm "$NET" >/dev/null 2>&1
}
trap cleanup EXIT

# dash_missing: sets DETAIL when the dashboard file is absent or is not JSON.
dash_missing() {
  DETAIL=""
  if [[ ! -f "$DASH" ]]; then
    DETAIL=" [$DASH does not exist]"
  elif ! docker run --rm -i "$YQ_IMAGE" -p=json '.' <"$DASH" >/dev/null 2>&1; then
    DETAIL=" [$DASH does not parse as JSON]"
  fi
  [[ -n "$DETAIL" ]]
}

# logs_expr: the queries of the logs panel, one per line
logs_expr() {
  yq_json "$DASH" '.. | select(tag == "!!map") | select(.type == "logs") | .targets[].expr'
}

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-013.37 dashboard has uid $DASH_UID and filters ref="
if dash_missing; then
  bad "$NAME:$DETAIL"
else
  HEAD="$(yq_json "$DASH" '(.uid // "") + "|" + (.title // "")')"
  [[ "$HEAD" == "$DASH_UID|Workspace creation log" ]] ||
    DETAIL+=" [expected uid|title '$DASH_UID|Workspace creation log', got '$HEAD']"
  VARS="$(yq_json "$DASH" '.templating.list[] | .name + ":" + .type')"
  [[ "$VARS" == ref:textbox ]] || DETAIL+=" [expected one variable 'ref' of type textbox, got '${VARS//$'\n'/ }']"
  PANELS="$(yq_json "$DASH" '[.. | select(tag == "!!map") | select(.type == "logs" and has("gridPos"))] | length')"
  [[ "$PANELS" == 1 ]] || DETAIL+=" [expected one logs panel, got $PANELS]"
  SOURCES="$(yq_json "$DASH" '.. | select(tag == "!!map") | select(.type == "logs" and has("gridPos"))
    | .datasource.uid // "none"')"
  [[ "$SOURCES" == loki ]] || DETAIL+=" [expected the datasource uid loki, got '${SOURCES:-none}']"
  EXPR="$(logs_expr)"
  [[ "$EXPR" =~ ^$QUERY_RE$ ]] || DETAIL+=" [expected the query {service=\"console\"} |= \"ref=\$ref \", got '$EXPR']"
  ORDER="$(yq_json "$DASH" '.. | select(tag == "!!map") | select(.type == "logs" and has("gridPos"))
    | .options.sortOrder // "none"')"
  [[ "$ORDER" == Ascending ]] || DETAIL+=" [expected sortOrder Ascending (oldest first), got '$ORDER']"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-013.37 compose mounts the dashboard"
DETAIL=""
PATHS="$(yq_of "$DASHBOARDS_YML" '.providers[].options.path')"
MOUNTS="$(yq_of "$COMPOSE" '.services.grafana.volumes[] | select(tag == "!!str")')"
MOUNTED=""
while IFS=: read -r source target _; do
  for path in $PATHS; do
    [[ "$source" == "./monitoring/dashboards/provisioning-log.json" && "$target" == "$path"/*.json ]] && MOUNTED=yes
  done
done <<<"$MOUNTS"
[[ -n "$MOUNTED" ]] ||
  DETAIL+=" [$COMPOSE: grafana does not mount provisioning-log.json below a provider path (${PATHS//$'\n'/ })]"
grep -qE '^\./monitoring/dashboard\.json:' <<<"$MOUNTS" || DETAIL+=" [the existing dashboard.json mount is gone]"
grep -qE '^\./monitoring/dashboards/tenant-load\.json:' <<<"$MOUNTS" ||
  DETAIL+=" [the existing tenant-load.json mount is gone]"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 1 the id in the address reaches the query"
if dash_missing; then
  bad "$NAME:$DETAIL"
else
  VAR='.templating.list[] | select(.name == "ref")'
  [[ -n "$(yq_json "$DASH" "$VAR | .name")" ]] || DETAIL+=" [no variable 'ref']"
  SKIP="$(yq_json "$DASH" "$VAR | .skipUrlSync // false")"
  [[ "$SKIP" != true ]] || DETAIL+=" [the variable sets skipUrlSync: the address cannot fill it]"
  HIDE="$(yq_json "$DASH" "$VAR | .hide // 0")"
  [[ "$HIDE" == 0 ]] || DETAIL+=" [the variable is hidden (hide=$HIDE)]"
  DEFAULTS="$(yq_json "$DASH" "$VAR"' | [.query, .current.value, .current.text, .options[].value]
    | .[] | select(. != null and . != "")')"
  [[ -z "$DEFAULTS" ]] || DETAIL+=" [a default id is committed: ${DEFAULTS//$'\n'/ }]"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 2 an address with only the id covers the whole log retention"
if dash_missing; then
  bad "$NAME:$DETAIL"
else
  RETENTION="$(yq_of "$LOKI_YML" '.limits_config.retention_period')"
  [[ "$RETENTION" == 360h ]] || DETAIL+=" [$LOKI_YML: retention_period is '$RETENTION', this test expects 360h = 15d]"
  RANGE="$(yq_json "$DASH" '(.time.from // "") + " to " + (.time.to // "")')"
  [[ "$RANGE" == "now-15d to now" ]] || DETAIL+=" [expected the default range 'now-15d to now', got '$RANGE']"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 3 no query leaves the filter"
if dash_missing; then
  bad "$NAME:$DETAIL"
else
  # every expr anywhere (panels, annotations), and the text of every query variable
  ALL="$(yq_json "$DASH" '.. | select(tag == "!!map") | select(has("expr")) | .expr | sub("\s+", " ")')"
  ALL+=$'\n'"$(yq_json "$DASH" '.templating.list[] | select(.type == "query") | .query
    | ((select(tag == "!!str")), (select(tag == "!!map") | .query))')"
  ALL="$(grep -v '^$' <<<"$ALL" || true)"
  [[ -n "$ALL" ]] || DETAIL+=" [no query]"
  UNFILTERED="$(grep -vE "$QUERY_RE" <<<"$ALL" || true)"
  [[ -z "$ALL" || -z "$UNFILTERED" ]] || DETAIL+=" [a query shows unfiltered lines: ${UNFILTERED//$'\n'/ ;; }]"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-013.37 a Viewer opens the view and gets only the Console lines of that id"
ID_A=3f2a9c1e-7b4d-4e0a-9c55-1d2e8f6a0b11
ID_B=8c41d7f0-2a6e-4b93-8f17-5e0c9a3d4c22
VIEWER=operator:viewer-pw-1

# wait_url CONTAINER URL TRIES: curl retries by itself, one second apart, until the answer is 2xx
wait_url() {
  docker exec "$1" curl -fsS -o /dev/null --retry "$3" --retry-delay 1 --retry-all-errors "$2" >/dev/null 2>&1
}
# api USER PATH [BODY]: sets CODE and BODY_OUT from Grafana's API
api() {
  local out args=(-sS -u "$1" -w '\n%{http_code}')
  [[ $# -lt 3 ]] || args+=(-H 'Content-Type: application/json' --data-binary "$3")
  out="$(docker exec "$GRAFANA" curl "${args[@]}" "http://127.0.0.1:3000$2" 2>&1 | tr -d '\r')"
  CODE="${out##*$'\n'}"
  BODY_OUT="${out%$'\n'*}"
}

start_stack() {
  docker network create "$NET" >/dev/null || return 1
  docker run -d --name "$LOKI" --network "$NET" --network-alias loki \
    -v "$(winpath "$PWD/$LOKI_YML"):/etc/loki/loki.yml:ro" \
    grafana/loki:3.5.0 -config.file=/etc/loki/loki.yml >/dev/null || return 1
  local mounts=(
    -v "$(winpath "$PWD/$DATASOURCES_YML"):/etc/grafana/provisioning/datasources/datasources.yml:ro"
    -v "$(winpath "$PWD/$DASHBOARDS_YML"):/etc/grafana/provisioning/dashboards/dashboards.yml:ro"
  )
  # a missing source file would be created as a directory by Docker: mount only what exists
  [[ ! -f "$DASH" ]] || mounts+=(-v "$(winpath "$PWD/$DASH"):/etc/grafana/dashboards/provisioning-log.json:ro")
  docker run -d --name "$GRAFANA" --network "$NET" "${mounts[@]}" \
    -e GF_SECURITY_ADMIN_USER=admin -e GF_SECURITY_ADMIN_PASSWORD=admin-pw-1 \
    grafana/grafana:12.1.0 >/dev/null || return 1
  wait_url "$GRAFANA" http://127.0.0.1:3000/api/health 120 || return 1
  wait_url "$GRAFANA" http://loki:3100/ready 90 || return 1
}

push_lines() {
  local ts="$(($(date +%s) - 60))000000000" body
  body='{"streams":[{"stream":{"service":"console"},"values":['
  body+="[\"$ts\",\"MARK-A-CONSOLE provisioning ref=$ID_A step=checks outcome=done\"],"
  body+="[\"$ts\",\"MARK-B-CONSOLE provisioning ref=$ID_B step=checks outcome=done\"],"
  body+="[\"$ts\",\"MARK-NO-ID console started, no reference\"]]},"
  body+='{"stream":{"service":"backend"},"values":['
  body+="[\"$ts\",\"MARK-A-BACKEND request ref=$ID_A handled\"]]}]}"
  docker exec "$GRAFANA" curl -fsS -H 'Content-Type: application/json' --data-binary "$body" \
    http://loki:3100/loki/api/v1/push >/dev/null
}

# viewer_lines EXPR: sets CODE and LINES (the markers of the lines the Viewer's query returns)
viewer_lines() {
  local expr="${1//\\/\\\\}"
  expr="${expr//\"/\\\"}"
  api "$VIEWER" /api/ds/query "{\"from\":\"now-15d\",\"to\":\"now\",\"queries\":[{\"refId\":\"A\",\
\"datasource\":{\"type\":\"loki\",\"uid\":\"loki\"},\"queryType\":\"range\",\"maxLines\":100,\"expr\":\"$expr\"}]}"
  LINES="$(grep -oE 'MARK-[A-Z]+(-[A-Z]+)*' <<<"$BODY_OUT" | sort -u | tr '\n' ' ' || true)"
  LINES="${LINES% }"
}

live_check() {
  if ! start_stack; then
    DETAIL+=" [setup: Grafana and Loki did not start: $(docker logs --tail 3 "$GRAFANA" 2>&1 | tr '\n' ' ' | head -c 300)]"
    return
  fi
  push_lines || { DETAIL+=" [setup: cannot push lines to Loki]"; return; }
  api admin:admin-pw-1 /api/admin/users \
    "{\"name\":\"operator\",\"login\":\"${VIEWER%%:*}\",\"password\":\"${VIEWER#*:}\"}"
  [[ "$CODE" == 200 ]] || { DETAIL+=" [setup: cannot create the user: $CODE $BODY_OUT]"; return; }
  api "$VIEWER" /api/user/orgs
  grep -qE '"role": *"Viewer"' <<<"$BODY_OUT" || { DETAIL+=" [setup: the user is not a Viewer: $BODY_OUT]"; return; }

  # provisioning can finish shortly after /api/health answers
  docker exec "$GRAFANA" curl -fsS -o /dev/null -u "$VIEWER" --retry 15 --retry-delay 1 --retry-all-errors \
    "http://127.0.0.1:3000/api/dashboards/uid/$DASH_UID" >/dev/null 2>&1
  api "$VIEWER" "/api/dashboards/uid/$DASH_UID"
  [[ "$CODE" == 200 ]] || { DETAIL+=" [the Viewer gets $CODE for dashboard uid $DASH_UID]"; return; }
  grep -qE '"provisioned": *true' <<<"$BODY_OUT" || DETAIL+=" [the dashboard is not provisioned]"

  local expr query
  expr="$(logs_expr)"
  [[ -n "$expr" ]] || { DETAIL+=" [no logs query in $DASH]"; return; }

  query="${expr//'${ref}'/$ID_A}"
  viewer_lines "${query//'$ref'/$ID_A}"
  [[ "$CODE" == 200 && "$LINES" == MARK-A-CONSOLE ]] ||
    DETAIL+=" [id A: expected only MARK-A-CONSOLE, got $CODE '${LINES:-no lines}']"
  query="${expr//'${ref}'/}"
  viewer_lines "${query//'$ref'/}"
  [[ "$CODE" == 200 && -z "$LINES" ]] || DETAIL+=" [empty id: expected no lines, got $CODE '$LINES']"
}

DETAIL=""
live_check
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

if [[ "$FAILURES" -ne 0 ]]; then
  echo "provisioning-log: $FAILURES check(s) failed"
  exit 1
fi
echo "provisioning-log: all checks passed"
