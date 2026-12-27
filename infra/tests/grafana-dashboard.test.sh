#!/usr/bin/env bash
# KAN-524 Task 33 (platform AC-016.9): static checks of the Grafana "Tenant load" dashboard and the Console link to it.
# No stack is started. Test names below start with their AC id or edge number.
#
# YAML and JSON are read with a throwaway yq container (stdin only, no mounts), so only Docker and git are needed.
# Usage: bash infra/tests/grafana-dashboard.test.sh
set -Euo pipefail
export MSYS_NO_PATHCONV=1

cd "$(dirname "${BASH_SOURCE[0]}")/../.." || exit 1
YQ_IMAGE=mikefarah/yq:4.45.1
PROMETHEUS_IMAGE=prom/prometheus:v3.5.0
COMPOSE=infra/compose.monitoring.yml
STAGING_COMPOSE=infra/compose.staging.yml
STAGING_ENV_EXAMPLE=infra/staging.env.example
DASHBOARDS_YML=infra/monitoring/dashboards.yml
DASH=infra/monitoring/dashboards/tenant-load.json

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

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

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

# One "type :: expr ;; expr" line per panel with targets, each panel on one line.
panel_lines() {
  yq_json "$DASH" '.. | select(tag == "!!map") | select(has("targets"))
    | .type + " :: " + ([.targets[].expr] | join(" ;; ") | sub("\s+", " "))'
}
exprs() { yq_json "$DASH" '.. | select(tag == "!!map") | select(has("expr")) | .expr | sub("\s+", " ")'; }

# --------------------------------------------------------------------------------------------------------------------
NAME='AC-016.9 the "Tenant load" dashboard is provisioned with uid tenant-load and the variable workspace from tsolve_workspace_info'
if dash_missing; then
  bad "$NAME:$DETAIL"
else
  HEAD="$(yq_json "$DASH" '(.uid // "") + "|" + (.title // "")')"
  [[ "$HEAD" == "tenant-load|Tenant load" ]] || DETAIL+=" [expected uid|title 'tenant-load|Tenant load', got '$HEAD']"
  TYPE="$(yq_json "$DASH" '.templating.list[] | select(.name == "workspace") | .type')"
  [[ "$TYPE" == query ]] || DETAIL+=" [expected one variable 'workspace' of type query, got '${TYPE:-none}']"
  QUERY="$(yq_json "$DASH" '.templating.list[] | select(.name == "workspace") | .query
    | ((select(tag == "!!str")), (select(tag == "!!map") | .query))')"
  [[ "${QUERY// /}" == "label_values(tsolve_workspace_info,workspace)" ]] ||
    DETAIL+=" [variable query is '$QUERY', not label_values(tsolve_workspace_info, workspace)]"
  # the file reaches Grafana: mounted (the file, or its folder) below a provider path
  PATHS="$(yq_of "$DASHBOARDS_YML" '.providers[].options.path')"
  MOUNTS="$(yq_of "$COMPOSE" '.services.grafana.volumes[] | select(tag == "!!str")')"
  MOUNTED=""
  while IFS=: read -r source target _; do
    for path in $PATHS; do
      [[ "$source" == ./monitoring/dashboards/tenant-load.json && "$target" == "$path"/*.json ]] && MOUNTED=yes
      [[ "${source%/}" == ./monitoring/dashboards && ("${target%/}" == "$path" || "$target" == "$path"/*) ]] && MOUNTED=yes
    done
  done <<<"$MOUNTS"
  [[ -n "$MOUNTED" ]] ||
    DETAIL+=" [compose.monitoring.yml: grafana does not mount the dashboard below a provider path (${PATHS//$'\n'/ })]"
  grep -qE '^\./monitoring/dashboard\.json:' <<<"$MOUNTS" || DETAIL+=" [the existing dashboard.json mount is gone]"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.9 one panel over time for each Console load number, filtered on \$workspace"
if dash_missing; then
  bad "$NAME:$DETAIL"
else
  PANELS="$(panel_lines)"
  SERIES="$(grep '^timeseries :: ' <<<"$PANELS" || true)"
  STATES="$(grep -E '^(timeseries|state-timeline) :: ' <<<"$PANELS" || true)"

  # requests per minute: a rate times 60, or the increase over 1 minute (not the 5xx panel)
  grep -v 'status=~"5' <<<"$SERIES" | grep 'http_server_requests_seconds_count' |
    grep -qE '(rate\(.*(\* *60([^0-9]|$))|(^|[^0-9])60 *\*.*rate\(|increase\(.*\[1m\])' ||
    DETAIL+=" [no time series panel for requests per minute]"
  grep 'http_server_requests_seconds_count' <<<"$SERIES" | grep 'status=~"5\.\."' | grep '\[5m\]' | grep -q ' */ *' ||
    DETAIL+=" [no time series panel for the error rate: status=~\"5..\" divided by the total over [5m]]"
  grep -q 'tsolve_active_users_24h' <<<"$SERIES" || DETAIL+=" [no time series panel for tsolve_active_users_24h]"
  grep 'tsolve_workspace_jobs_waiting' <<<"$SERIES" | grep -q 'tsolve_workspace_jobs_failed_24h' ||
    DETAIL+=" [no time series panel with both jobs waiting and jobs failed]"
  grep -qE 'sum *((by|without) *\([^)]*\) *)?\(.*tsolve_ai_calls_total' <<<"$SERIES" ||
    DETAIL+=" [no time series panel with sum(...tsolve_ai_calls_total...)]"
  grep 'tsolve_workspace_database_bytes' <<<"$SERIES" | grep -q 'tsolve_workspace_object_storage_bytes' ||
    DETAIL+=" [no time series panel with both database and object storage bytes]"
  grep -qE 'time\(\) *-.*tsolve_jira_sync_last_success_timestamp_seconds' <<<"$SERIES" ||
    DETAIL+=" [no time series panel with time() - tsolve_jira_sync_last_success_timestamp_seconds]"
  grep -q 'tsolve_jira_sync_last_failure_timestamp_seconds' <<<"$STATES" ||
    DETAIL+=" [no panel over time queries tsolve_jira_sync_last_failure_timestamp_seconds]"

  # every metric selector of every query is filtered on the variable: nothing of another Workspace is shown
  ALL="$(exprs)"
  [[ -n "$ALL" ]] || DETAIL+=" [no panel query]"
  while IFS= read -r expr; do
    [[ -z "$expr" ]] && continue
    REST="$(sed -E 's/(tsolve[_:]|http_server_)[A-Za-z0-9_:]*\{[^}]*workspace=~?"\$\{?workspace\}?"[^}]*\}//g' <<<"$expr")"
    ! grep -qE '(tsolve[_:]|http_server_)' <<<"$REST" ||
      DETAIL+=" [a selector is not filtered with workspace=\"\$workspace\": $expr]"
  done <<<"$ALL"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME='edge 111 a metric not yet published shows "No data", never a made-up zero'
if dash_missing; then
  bad "$NAME:$DETAIL"
else
  ALL="$(exprs)"
  [[ -n "$ALL" ]] || DETAIL+=" [no panel query]"
  FAKED="$(grep -E 'or +(on *\( *\) *)?vector *\(|absent(_over_time)? *\(' <<<"$ALL" || true)"
  [[ -z "$FAKED" ]] || DETAIL+=" [a query replaces a missing series: ${FAKED//$'\n'/ }]"
  NO_VALUE="$(yq_json "$DASH" '[.. | select(tag == "!!map") | select(has("noValue") or .id == "noValue")] | length')"
  [[ "$NO_VALUE" == 0 ]] || DETAIL+=" [$NO_VALUE panel setting(s) replace 'No data' with noValue]"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME='BUG-595 the last synchronisation panel shows "Jira not connected", not Failed, for a Workspace without Jira'
if dash_missing; then
  bad "$NAME:$DETAIL"
else
  PANEL='.panels[] | select(.title == "Last Jira synchronisation result")'
  TEXT="$(yq_json "$DASH" "$PANEL | .fieldConfig.defaults.mappings[0].options.\"2\".text // \"\"")"
  [[ "$TEXT" == "Jira not connected" ]] || DETAIL+=" [the value 2 reads '$TEXT']"
  EXPR="$(yq_json "$DASH" "$PANEL | .targets[0].expr")"
  # expect WORKSPACE SYNC VALUE: one promtool check of the panel's own query
  expect() {
    printf "      - expr: '%s'\n        eval_time: 1m\n        exp_samples:\n" "${EXPR//\$workspace/$1}"
    printf "          - labels: '{workspace=\"%s\", sync=\"%s\"}'\n            value: %s\n" "$1" "$2" "$3"
  }
  OUT="$({
    cat <<'EOF'
tests:
  - interval: 1m
    input_series:
      - series: 'tsolve_jira_connected{workspace="never"}'
        values: '0 0'
      - series: 'tsolve_jira_sync_last_failure_timestamp_seconds{workspace="never", sync="users"}'
        values: '200 200'
      - series: 'tsolve_jira_connected{workspace="broken"}'
        values: '1 1'
      - series: 'tsolve_jira_sync_last_failure_timestamp_seconds{workspace="broken", sync="users"}'
        values: '200 200'
      - series: 'tsolve_jira_connected{workspace="good"}'
        values: '1 1'
      - series: 'tsolve_jira_sync_last_success_timestamp_seconds{workspace="good", sync="users"}'
        values: '300 300'
      - series: 'tsolve_jira_sync_last_failure_timestamp_seconds{workspace="unknown", sync="users"}'
        values: '200 200'
    promql_expr_test:
EOF
    expect never Jira 2
    expect broken users 1
    expect good users 0
    expect unknown users 1
  } | docker run --rm -i --entrypoint sh "$PROMETHEUS_IMAGE" -c \
    'cat >/tmp/t.yml && promtool test rules /tmp/t.yml && echo test-ok' 2>&1 | tr -d '\r')"
  grep -qx 'test-ok' <<<"$OUT" || DETAIL+=" [${OUT//$'\n'/ }]"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.9 the Console link template opens tenant-load filtered on {siteName}"
DETAIL=""
# The server .env built from the template: every uncommented name, an empty value filled with "dummy".
ENVF="$WORK/server.env"
: >"$ENVF"
while IFS= read -r line; do
  [[ "$line" =~ ^([A-Za-z_][A-Za-z0-9_]*)=(.*)$ ]] || continue
  n="${BASH_REMATCH[1]}"
  v="${BASH_REMATCH[2]%$'\r'}"
  unset "$n"
  [[ "$n" == TSOLVE_DOMAIN || "$n" == GRAFANA_TENANT_DASHBOARD_URL ]] || echo "$n=${v:-dummy}" >>"$ENVF"
done <"$STAGING_ENV_EXAMPLE"
unset GRAFANA_TENANT_DASHBOARD_URL
# given whether or not the template lists it, so that only this test's own subject can fail it
grep -q '^GRAFANA_OIDC_CLIENT_SECRET=' "$ENVF" || echo "GRAFANA_OIDC_CLIENT_SECRET=dummy" >>"$ENVF"
echo "TSOLVE_DOMAIN=tsolve.example" >>"$ENVF"
ENVF="$(winpath "$ENVF")"

# backend_url [NAME=VALUE]: the backend's GRAFANA_TENANT_DASHBOARD_URL in the rendered staging compose
backend_url() {
  local rendered
  rendered="$(env TSOLVE_ENV_FILE="$ENVF" "$@" docker compose --env-file "$ENVF" -f "$STAGING_COMPOSE" config 2>"$WORK/err")" || {
    echo "compose-failed: $(head -c 200 "$WORK/err")"
    return
  }
  printf '%s\n' "$rendered" | docker run --rm -i "$YQ_IMAGE" '.services.backend.environment.GRAFANA_TENANT_DASHBOARD_URL // ""' |
    tr -d '\r'
}
URL="$(backend_url)"
[[ "$URL" == 'https://grafana.tsolve.example/d/tenant-load?var-workspace={siteName}' ]] ||
  DETAIL+=" [staging backend, name unset: expected 'https://grafana.tsolve.example/d/tenant-load?var-workspace={siteName}', got '$URL']"
OWN='https://boards.example.org/d/tenant-load?var-workspace={siteName}'
GOT="$(backend_url "GRAFANA_TENANT_DASHBOARD_URL=$OWN")"
[[ "$GOT" == "$OWN" ]] || DETAIL+=" [a set GRAFANA_TENANT_DASHBOARD_URL does not win: got '$GOT']"

# the link and the dashboard agree: uid and variable name come from the JSON
if [[ ! -f "$DASH" ]]; then
  DETAIL+=" [$DASH does not exist]"
else
  UID_="$(yq_json "$DASH" '.uid // ""')"
  VAR="$(yq_json "$DASH" '.templating.list[0].name // ""')"
  REST="${URL//'{siteName}'/}"
  [[ $(((${#URL} - ${#REST}) / 10)) -eq 1 ]] || DETAIL+=" [the template does not contain {siteName} exactly once: '$URL']"
  [[ "${URL//'{siteName}'/bluefin}" == *"/d/$UID_?var-$VAR=bluefin" ]] ||
    DETAIL+=" [for bluefin the link does not end with /d/$UID_?var-$VAR=bluefin: '${URL//'{siteName}'/bluefin}']"
fi

# deploy.sh requires every uncommented name, and compose has the default: the template only mentions the name
tr -d '\r' <"$STAGING_ENV_EXAMPLE" | grep -qE '^#.*GRAFANA_TENANT_DASHBOARD_URL' ||
  DETAIL+=" [$STAGING_ENV_EXAMPLE has no comment that names GRAFANA_TENANT_DASHBOARD_URL]"
! tr -d '\r' <"$STAGING_ENV_EXAMPLE" | grep -qE '^[[:space:]]*GRAFANA_TENANT_DASHBOARD_URL=' ||
  DETAIL+=" [$STAGING_ENV_EXAMPLE has an uncommented GRAFANA_TENANT_DASHBOARD_URL= line]"
LINES="$(tr -d '\r' <.env.example | grep '^GRAFANA_TENANT_DASHBOARD_URL=' || true)"
[[ "$LINES" == "GRAFANA_TENANT_DASHBOARD_URL=" ]] ||
  DETAIL+=" [.env.example: expected one empty 'GRAFANA_TENANT_DASHBOARD_URL=' line, got '${LINES:-none}']"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.9 the dashboard JSON is importable: unique panel ids, a Prometheus datasource, no hard-coded Workspace"
if dash_missing; then
  bad "$NAME:$DETAIL"
else
  IDS="$(yq_json "$DASH" '.. | select(tag == "!!map") | select(has("gridPos") or has("targets")) | .id // "none"')"
  [[ -n "$IDS" ]] || DETAIL+=" [no panel]"
  ! grep -qx 'none' <<<"$IDS" || DETAIL+=" [a panel has no id]"
  TWICE="$(sort <<<"$IDS" | uniq -d)"
  [[ -z "$TWICE" ]] || DETAIL+=" [panel ids used twice: ${TWICE//$'\n'/ }]"
  SOURCES="$(yq_json "$DASH" '.. | select(tag == "!!map") | select(has("targets")) | .datasource.uid // "none"')"
  SOURCES+=$'\n'"$(yq_json "$DASH" '.. | select(tag == "!!map") | select(has("expr") and has("datasource")) | .datasource.uid')"
  OTHER="$(grep -v '^$' <<<"$SOURCES" | grep -vx 'prometheus' | sort -u || true)"
  [[ -z "$OTHER" ]] || DETAIL+=" [datasource other than the provisioned uid 'prometheus': ${OTHER//$'\n'/ }]"
  LITERAL="$(exprs | grep -E 'workspace *=~? *"[A-Za-z0-9_-]' || true)"
  [[ -z "$LITERAL" ]] || DETAIL+=" [a query names a Workspace: ${LITERAL//$'\n'/ }]"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

if [[ "$FAILURES" -ne 0 ]]; then
  echo "grafana-dashboard: $FAILURES check(s) failed"
  exit 1
fi
echo "grafana-dashboard: all checks passed"
