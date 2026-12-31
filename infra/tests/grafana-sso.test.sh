#!/usr/bin/env bash
# KAN-524 Task 33 (platform AC-016.10, AC-016.11) and KAN-721 Task 40 (AC-016.18): Grafana sign-in through the
# tsolve-ops realm. No stack is started, only one Grafana container for the last two checks.
# Test names below start with their AC id or edge number.
#
# infra/monitoring/grafana-oauth.sh is a POSIX sh wrapper, `sh grafana-oauth.sh <command...>`: it builds
# GF_AUTH_GENERIC_OAUTH_ROLE_ATTRIBUTE_PATH from PLATFORM_OPERATOR_EMAILS (Viewer) and GRAFANA_ADMIN_EMAILS
# (GrafanaAdmin) and execs the command; warnings go to stderr.
# It runs here in the compose's Grafana image, and the expression it builds is evaluated on sample claims with the
# reference JMESPath engine in a throwaway Python container. Scripts go in over stdin (no mounts).
# Only Docker and git are needed (pip fetches the engine).
# Usage: bash infra/tests/grafana-sso.test.sh
set -Euo pipefail
export MSYS_NO_PATHCONV=1

cd "$(dirname "${BASH_SOURCE[0]}")/../.." || exit 1
YQ_IMAGE=mikefarah/yq:4.45.1
PYTHON_IMAGE=python:3.12-alpine
COMPOSE=infra/compose.monitoring.yml
STAGING_COMPOSE=infra/compose.staging.yml
LOCAL_COMPOSE=docker-compose.yml
STAGING_ENV_EXAMPLE=infra/staging.env.example
CADDYFILE=infra/caddy/Caddyfile
SCRIPT=infra/monitoring/grafana-oauth.sh
ROLE_VAR=GF_AUTH_GENERIC_OAUTH_ROLE_ATTRIBUTE_PATH

FAILURES=0
pass() { echo "ok   $1"; }
bad() {
  echo "FAIL $1"
  FAILURES=$((FAILURES + 1))
}

yq_of() { docker run --rm -i "$YQ_IMAGE" "explode(.) | $2" <"$1" | tr -d '\r'; }
# yq_in YAML EXPRESSION: the same for a text (a rendered compose file)
yq_in() { printf '%s\n' "$1" | docker run --rm -i "$YQ_IMAGE" "$2" | tr -d '\r'; }
winpath() { cygpath -m "$1" 2>/dev/null || echo "$1"; }

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

# A value exported in the shell would win over the test env files in `docker compose`.
unset GRAFANA_OIDC_CLIENT_SECRET GRAFANA_DISABLE_LOGIN_FORM PLATFORM_OPERATOR_EMAILS GRAFANA_ADMIN_PASSWORD \
  GRAFANA_ADMIN_USER GRAFANA_ADMIN_EMAILS TSOLVE_DOMAIN TSOLVE_ENV_FILE

# ---- the role expression ---------------------------------------------------------------------------------------------
EVAL='
import json, sys, jmespath
lines = sys.stdin.read().split("\n")
for line in lines[1:]:
    if not line:
        continue
    try:
        print(json.dumps(jmespath.search(lines[0], json.loads(line))))
    except Exception as error:
        print("ERROR " + type(error).__name__)
'
# roles EXPRESSION CLAIMS...: one line per claim set, the result as JSON ("Viewer", null, false, ...)
roles() {
  local expr="$1"
  shift
  printf '%s\n' "${expr//$'\n'/ }" "$@" | docker run --rm -i "$PYTHON_IMAGE" sh -c \
    'pip install -q --disable-pip-version-check --root-user-action=ignore jmespath==1.0.1 >&2 && python -c "$0"' "$EVAL" \
    2>"$WORK/eval-err" | tr -d '\r'
}

if ! docker run --rm "$YQ_IMAGE" --version >/dev/null; then
  echo "FAIL setup: cannot run $YQ_IMAGE (is Docker running?)"
  exit 1
fi
if [[ "$(roles 'email' '{"email":"x"}')" != '"x"' ]]; then
  echo "FAIL setup: cannot run jmespath in $PYTHON_IMAGE: $(tail -n 3 "$WORK/eval-err")"
  exit 1
fi
GRAFANA_IMAGE="$(yq_of "$COMPOSE" '.services.grafana.image')"

# oauth [NAME=VALUE...] -- COMMAND...: runs the wrapper in the Grafana image. Sets RC; stdout in $WORK/out, stderr in
# $WORK/err.
oauth() {
  local envs=()
  while [[ "$1" != -- ]]; do
    envs+=(-e "$1")
    shift
  done
  shift
  RC=0
  tr -d '\r' <"$SCRIPT" | docker run --rm -i "${envs[@]}" --entrypoint sh "$GRAFANA_IMAGE" \
    -c 'cat >/tmp/grafana-oauth.sh && exec sh /tmp/grafana-oauth.sh "$@"' sh "$@" >"$WORK/out" 2>"$WORK/err" || RC=$?
}

# build_expr [NAME=VALUE...]: runs the wrapper with a command that marks that it ran and prints the expression.
# Sets EXPR, or adds to DETAIL why there is none.
build_expr() {
  EXPR=""
  oauth "$@" -- sh -c "echo WRAPPED-RAN; printenv $ROLE_VAR"
  if [[ "$RC" -ne 0 ]]; then
    DETAIL+=" [the script exited $RC: $(head -c 200 "$WORK/err")]"
    return 1
  fi
  if [[ "$(head -n 1 "$WORK/out" | tr -d '\r')" != WRAPPED-RAN ]]; then
    DETAIL+=" [the wrapped command did not run]"
    return 1
  fi
  EXPR="$(tail -n +2 "$WORK/out" | tr -d '\r')"
  [[ -n "$EXPR" ]] || {
    DETAIL+=" [$ROLE_VAR is empty]"
    return 1
  }
}

# expect_roles viewer|admin|none LABEL CLAIMS [LABEL CLAIMS...]: evaluates EXPR; adds every wrong result to DETAIL.
# "none" is anything that is not a Grafana role, which role_attribute_strict refuses.
expect_roles() {
  local want="$1" labels=() claims=() i
  shift
  while [[ $# -gt 0 ]]; do
    labels+=("$1")
    claims+=("$2")
    shift 2
  done
  local got=()
  mapfile -t got < <(roles "$EXPR" "${claims[@]}")
  if [[ "${#got[@]}" -ne "${#claims[@]}" ]]; then
    DETAIL+=" [the evaluator failed: $(tail -n 2 "$WORK/eval-err")]"
    return
  fi
  for i in "${!claims[@]}"; do
    if [[ "${got[$i]}" == ERROR* ]]; then
      DETAIL+=" [${labels[$i]}: the expression does not evaluate (${got[$i]}): $EXPR]"
    elif [[ "$want" == viewer ]]; then
      [[ "${got[$i]}" == '"Viewer"' ]] || DETAIL+=" [${labels[$i]}: expected Viewer, got ${got[$i]}]"
    elif [[ "$want" == admin ]]; then
      [[ "${got[$i]}" == '"GrafanaAdmin"' ]] || DETAIL+=" [${labels[$i]}: expected GrafanaAdmin, got ${got[$i]}]"
    else
      case "${got[$i]}" in
        '"Viewer"' | '"Editor"' | '"Admin"' | '"GrafanaAdmin"') DETAIL+=" [${labels[$i]}: expected no role, got ${got[$i]}]" ;;
      esac
    fi
  done
}

# claims EMAIL: the claims of a verified address
claims() {
  local email="$1"
  email="${email//\\/\\\\}"
  email="${email//\"/\\\"}"
  printf '{"email":"%s","email_verified":true}' "$email"
}
ALICE="$(claims alice@example.com)"
BOB="$(claims bob@example.org)"
LIST=" Alice@Example.COM , ,bob@example.org "
ROOT="$(claims root@example.net)"
CHIEF="$(claims chief@example.org)"
ADMIN_LIST=" Root@Example.NET , ,chief@example.org "

# no script, no expression: says so once per test
script_missing() {
  DETAIL=""
  [[ -f "$SCRIPT" ]] || DETAIL=" [$SCRIPT does not exist]"
  [[ -n "$DETAIL" ]]
}

OUTSIDERS=(
  "an email outside the list" "$(claims carol@example.com)"
  "email_verified false" '{"email":"alice@example.com","email_verified":false}'
  "email_verified missing" '{"email":"alice@example.com"}'
  'email_verified the string "false"' '{"email":"alice@example.com","email_verified":"false"}'
  "no email claim" '{"email_verified":true}'
  "an empty email" "$(claims "")"
  "a longer address before" "$(claims xalice@example.com)"
  "a longer address after" "$(claims alice@example.com.evil.test)"
)

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.10 an allow-listed verified email gets Viewer: two entries, trimmed, any case"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST"; then
    expect_roles viewer alice "$ALICE" bob "$BOB"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.11 edge 109 an email outside the list, an unverified or a missing email gets no role"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST"; then
    expect_roles none "${OUTSIDERS[@]}"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# monitoring_render [NAME=VALUE...]: the rendered compose.monitoring.yml; every required name set, the sign-in names
# only when given. Returns the compose exit code; stderr in $WORK/err.
monitoring_render() {
  env POSTGRES_PASSWORD=x REDIS_PASSWORD=x JOBS_DB_USER=x JOBS_DB_PASSWORD=x GARAGE_METRICS_TOKEN=x \
    GRAFANA_ADMIN_USER=x GRAFANA_ADMIN_PASSWORD=x TSOLVE_DOMAIN=tsolve.example PG_MONITOR_USER= PG_MONITOR_PASSWORD= \
    "$@" docker compose -f "$COMPOSE" config 2>"$WORK/err"
}

# --------------------------------------------------------------------------------------------------------------------
NAME="edge 110 an empty or unset PLATFORM_OPERATOR_EMAILS gives nobody a role and Grafana still starts"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  EVERYBODY=(alice "$ALICE" bob "$BOB" "${OUTSIDERS[@]}")
  if build_expr "PLATFORM_OPERATOR_EMAILS="; then
    expect_roles none "${EVERYBODY[@]}"
  fi
  if build_expr "PLATFORM_OPERATOR_EMAILS= , "; then
    expect_roles none "${EVERYBODY[@]}"
  fi
  if build_expr; then # unset
    expect_roles none "${EVERYBODY[@]}"
  fi
  monitoring_render GRAFANA_OIDC_CLIENT_SECRET=x >/dev/null ||
    DETAIL+=" [compose.monitoring.yml does not render without PLATFORM_OPERATOR_EMAILS: $(head -c 200 "$WORK/err")]"
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.10 a list entry with a quote or that is not an email cannot widen access"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  # the second string holds a comma, so it is two entries of the list
  HOSTILE=(
    "x@y.z' ) || 'admin"
    "a@b.c'],email)||'GrafanaAdmin'||contains(['"
    "e@f.g\`||\`admin"
    "*"
    "@"
    "no-at-sign"
    'q@r.s\'
  )
  JOINED="$(IFS=,; echo "${HOSTILE[*]}")"
  if build_expr "PLATFORM_OPERATOR_EMAILS=alice@example.com,$JOINED"; then
    cp "$WORK/err" "$WORK/warnings"
    expect_roles viewer alice "$ALICE"
    STRANGERS=(mallory "$(claims mallory@evil.test)")
    mapfile -t PARTS < <(tr ',' '\n' <<<"$JOINED" | sed 's/^ *//; s/ *$//')
    for part in "${PARTS[@]}"; do
      STRANGERS+=("the entry $part as an email" "$(claims "$part")")
    done
    expect_roles none "${STRANGERS[@]}"
    # compared in bash, ignoring case: `grep -iF` aborts in Git Bash
    WARNINGS="$(<"$WORK/warnings")"
    for part in "${PARTS[@]}"; do
      [[ "$part" == 'q@r.s\' ]] && continue # only its effect is checked: it must not break the expression
      [[ "${WARNINGS,,}" == *"${part,,}"* ]] || DETAIL+=" [no warning on stderr naming the rejected entry $part]"
    done
    [[ "${WARNINGS,,}" != *alice@example.com* ]] || DETAIL+=" [the warning prints an accepted entry]"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.18 a verified email of the admin list gets GrafanaAdmin: two entries, trimmed, any case"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST" "GRAFANA_ADMIN_EMAILS=$ADMIN_LIST"; then
    expect_roles admin root "$ROOT" chief "$CHIEF"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.18 edge 126 the admin list works when the Operator list is empty or unset"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  NOT_ADMINS=(alice "$ALICE" "an email in neither list" "$(claims carol@example.com)")
  if build_expr "PLATFORM_OPERATOR_EMAILS=" "GRAFANA_ADMIN_EMAILS=$ADMIN_LIST"; then
    expect_roles admin "root (Operator list empty)" "$ROOT"
    expect_roles none "${NOT_ADMINS[@]}"
  fi
  if build_expr "GRAFANA_ADMIN_EMAILS=$ADMIN_LIST"; then # Operator list unset
    expect_roles admin "root (Operator list unset)" "$ROOT"
    expect_roles none "${NOT_ADMINS[@]}"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.18 an email in both lists gets GrafanaAdmin, not Viewer"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST,ROOT@example.net" "GRAFANA_ADMIN_EMAILS=$ADMIN_LIST"; then
    expect_roles admin root "$ROOT"
    expect_roles viewer alice "$ALICE"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.10 edge 124 an Operator outside the admin list stays Viewer"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST" "GRAFANA_ADMIN_EMAILS=$ADMIN_LIST"; then
    expect_roles viewer alice "$ALICE" bob "$BOB"
    expect_roles admin root "$ROOT" # control: the admin list is read
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.10 edge 126 an empty or unset admin list makes nobody server administrator"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  NOBODY=(root "$ROOT" "${OUTSIDERS[@]}")
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST" "GRAFANA_ADMIN_EMAILS="; then
    expect_roles viewer alice "$ALICE" bob "$BOB"
    expect_roles none "${NOBODY[@]}"
  fi
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST" "GRAFANA_ADMIN_EMAILS= , "; then
    expect_roles viewer alice "$ALICE" bob "$BOB"
    expect_roles none "${NOBODY[@]}"
  fi
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST"; then # admin list unset
    expect_roles viewer alice "$ALICE" bob "$BOB"
    expect_roles none "${NOBODY[@]}"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.11 an email in neither list, or one that only partly matches an admin entry, gets no role"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST" "GRAFANA_ADMIN_EMAILS=$ADMIN_LIST"; then
    expect_roles none \
      "an email in neither list" "$(claims carol@example.com)" \
      "a longer address before" "$(claims xroot@example.net)" \
      "a shorter address before" "$(claims oot@example.net)" \
      "a longer address after" "$(claims root@example.net.evil.test)" \
      "a shorter address after" "$(claims root@example.ne)" \
      "the local part only" "$(claims root)" \
      "the domain only" "$(claims @example.net)" \
      "an empty email" "$(claims "")"
    expect_roles admin root "$ROOT" # control: the admin list is read
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.11 edge 124 an unverified email gets no role from either list"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  UNVERIFIED=("no email claim" '{"email_verified":true}')
  # root: admin list; alice: Operator list; chief: both
  for email in root@example.net alice@example.com chief@example.org; do
    UNVERIFIED+=(
      "$email, email_verified false" "{\"email\":\"$email\",\"email_verified\":false}"
      "$email, email_verified missing" "{\"email\":\"$email\"}"
      "$email, email_verified the string \"false\"" "{\"email\":\"$email\",\"email_verified\":\"false\"}"
    )
  done
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST,chief@example.org" "GRAFANA_ADMIN_EMAILS=$ADMIN_LIST"; then
    expect_roles none "${UNVERIFIED[@]}"
    expect_roles admin "root, verified" "$ROOT" # control: the admin list is read
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# warned VARIABLE ITEM: one line of WARN_LINES names both, ignoring case
warned() {
  local line
  for line in "${WARN_LINES[@]}"; do
    [[ "${line,,}" == *"${1,,}"* && "${line,,}" == *"${2,,}"* ]] && return 0
  done
  return 1
}

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.18 edge 125 a bad admin-list entry cannot widen access and is named in a warning"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  SPACED="root@example.net carol@example.com"
  SEMICOLON="root@example.net;carol@example.com"
  BAD_LIST="$(IFS=,; echo "${HOSTILE[*]},$SPACED,$SEMICOLON")"
  mapfile -t BAD_PARTS < <(tr ',' '\n' <<<"$BAD_LIST" | sed 's/^ *//; s/ *$//')
  STRANGERS=(mallory "$(claims mallory@evil.test)" carol "$(claims carol@example.com)")
  for part in "${BAD_PARTS[@]}"; do
    STRANGERS+=("the entry $part as an email" "$(claims "$part")")
  done
  # (a) good and bad items together
  if build_expr "PLATFORM_OPERATOR_EMAILS=alice@example.com,operator-typo" \
    "GRAFANA_ADMIN_EMAILS=root@example.net,chief@example.org,$BAD_LIST"; then
    cp "$WORK/err" "$WORK/admin-warnings"
    expect_roles admin root "$ROOT"
    expect_roles viewer alice "$ALICE"
    expect_roles none "${STRANGERS[@]}"
    # (b) the warnings name the variable and the rejected item, and no accepted address
    mapfile -t WARN_LINES <"$WORK/admin-warnings"
    for part in "${BAD_PARTS[@]}"; do
      [[ "$part" == 'q@r.s\' ]] && continue # only its effect is checked: it must not break the expression
      warned GRAFANA_ADMIN_EMAILS "$part" || DETAIL+=" [no GRAFANA_ADMIN_EMAILS warning names the rejected entry $part]"
    done
    warned PLATFORM_OPERATOR_EMAILS operator-typo ||
      DETAIL+=" [no PLATFORM_OPERATOR_EMAILS warning names the rejected entry operator-typo]"
    REST="$(<"$WORK/admin-warnings")"
    REST="${REST,,}"
    REST="${REST//"$SPACED"/}"
    REST="${REST//"$SEMICOLON"/}"
    for accepted in root@example.net chief@example.org alice@example.com; do
      [[ "$REST" != *"$accepted"* ]] || DETAIL+=" [a warning prints the accepted entry $accepted]"
    done
  fi
  # (c) bad items only
  if build_expr "PLATFORM_OPERATOR_EMAILS=alice@example.com" "GRAFANA_ADMIN_EMAILS=$BAD_LIST"; then
    expect_roles viewer "alice (only bad admin entries)" "$ALICE"
    expect_roles none "root (only bad admin entries)" "$ROOT" "${STRANGERS[@]}"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.18 edge 127 an email taken off the admin list is Viewer if it is an Operator, else gets no role"
if script_missing; then
  bad "$NAME:$DETAIL"
else
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST,chief@example.org" "GRAFANA_ADMIN_EMAILS=$ADMIN_LIST"; then
    expect_roles admin "root, before" "$ROOT" "chief, before" "$CHIEF"
  fi
  if build_expr "PLATFORM_OPERATOR_EMAILS=$LIST,chief@example.org" "GRAFANA_ADMIN_EMAILS=other@example.net"; then
    expect_roles viewer "chief, after" "$CHIEF"
    expect_roles none "root, after" "$ROOT"
  fi
  if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi
fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.10 AC-016.11 Grafana signs in only through tsolve-ops with strict roles, no login form, no anonymous access"
DETAIL=""
RENDERED="$(monitoring_render GRAFANA_OIDC_CLIENT_SECRET=x PLATFORM_OPERATOR_EMAILS=op@tsolve.example)" || {
  DETAIL+=" [compose.monitoring.yml does not render: $(head -c 200 "$WORK/err")]"
  RENDERED=""
}
if [[ -n "$RENDERED" ]]; then
  GENV="$(yq_in "$RENDERED" '.services.grafana.environment | to_entries | .[] | .key + "=" + .value')"
  genv() { sed -n "s/^$1=//p" <<<"$GENV"; }
  want() { [[ "$(genv "$1")" == "$2" ]] || DETAIL+=" [$1: expected '$2', got '$(genv "$1")']"; }
  want GF_AUTH_GENERIC_OAUTH_ENABLED true
  want GF_AUTH_GENERIC_OAUTH_CLIENT_ID grafana
  want GF_AUTH_GENERIC_OAUTH_ROLE_ATTRIBUTE_STRICT true
  want GF_AUTH_DISABLE_LOGIN_FORM true
  want GF_AUTH_LOGIN_MAXIMUM_LIFETIME_DURATION 1d
  want PLATFORM_OPERATOR_EMAILS op@tsolve.example
  REALM=/realms/tsolve-ops/protocol/openid-connect/
  [[ "$(genv GF_AUTH_GENERIC_OAUTH_AUTH_URL)" == "https://login.tsolve.example$REALM"* ]] ||
    DETAIL+=" [GF_AUTH_GENERIC_OAUTH_AUTH_URL is not https://login.tsolve.example$REALM...: '$(genv GF_AUTH_GENERIC_OAUTH_AUTH_URL)']"
  for url in GF_AUTH_GENERIC_OAUTH_TOKEN_URL GF_AUTH_GENERIC_OAUTH_API_URL; do
    [[ "$(genv $url)" == *"$REALM"* ]] || DETAIL+=" [$url is not in the tsolve-ops realm: '$(genv $url)']"
  done
  SCOPES=" $(genv GF_AUTH_GENERIC_OAUTH_SCOPES | tr ',' ' ') "
  [[ "$SCOPES" == *" openid "* && "$SCOPES" == *" email "* ]] ||
    DETAIL+=" [GF_AUTH_GENERIC_OAUTH_SCOPES lacks openid or email: '$SCOPES']"
  # AC-016.18: the expression may give GrafanaAdmin, and the roles follow the lists at every sign-in
  want GF_AUTH_GENERIC_OAUTH_ALLOW_ASSIGN_GRAFANA_ADMIN true
  SKIP_SYNC="$(genv GF_AUTH_GENERIC_OAUTH_SKIP_ORG_ROLE_SYNC)"
  [[ "${SKIP_SYNC,,}" != true ]] || DETAIL+=" [GF_AUTH_GENERIC_OAUTH_SKIP_ORG_ROLE_SYNC is true]"
  # a server administrator cannot save other sign-in settings on Grafana's screen (they would win over these). Grafana
  # splits the list on commas and spaces, and ignores an empty variable, so it must be set.
  PROVIDERS=" $(genv GF_SSO_SETTINGS_CONFIGURABLE_PROVIDERS | tr ',' ' ') "
  [[ -n "${PROVIDERS// /}" && "$PROVIDERS" != *" generic_oauth "* ]] ||
    DETAIL+=" [GF_SSO_SETTINGS_CONFIGURABLE_PROVIDERS must be set and must not list generic_oauth, got '$(genv GF_SSO_SETTINGS_CONFIGURABLE_PROVIDERS)']"
  ANONYMOUS="$(genv GF_AUTH_ANONYMOUS_ENABLED)"
  [[ -z "$ANONYMOUS" || "$ANONYMOUS" == false ]] || DETAIL+=" [GF_AUTH_ANONYMOUS_ENABLED is '$ANONYMOUS']"
  # break-glass: the server can bring the login form back for the Grafana admin
  OFF="$(monitoring_render GRAFANA_OIDC_CLIENT_SECRET=x GRAFANA_DISABLE_LOGIN_FORM=false)" || OFF=""
  [[ -n "$OFF" && "$(yq_in "$OFF" '.services.grafana.environment.GF_AUTH_DISABLE_LOGIN_FORM // ""')" == false ]] ||
    DETAIL+=" [GRAFANA_DISABLE_LOGIN_FORM=false does not set GF_AUTH_DISABLE_LOGIN_FORM=false]"
  # the wrapper is mounted read-only and runs before /run.sh
  MOUNT="$(yq_in "$RENDERED" '.services.grafana.volumes[] | select(.source | test("grafana-oauth\.sh$"))
    | .target + " " + ((.read_only // false) | tostring)')"
  START="$(yq_in "$RENDERED" '.services.grafana | ((.entrypoint // []) + (.command // [])) | join(" ")')"
  if [[ -z "$MOUNT" ]]; then
    DETAIL+=" [grafana does not mount monitoring/grafana-oauth.sh]"
  else
    [[ "${MOUNT##* }" == true ]] || DETAIL+=" [grafana-oauth.sh is not mounted read-only]"
    [[ "$START" == *"${MOUNT% *}"*/run.sh* ]] ||
      DETAIL+=" [grafana does not start through ${MOUNT% *} before /run.sh: '$START']"
  fi
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# env_from EXAMPLE OUT [NAME=VALUE...]: every name of the template, an empty value filled with "dummy", then the given
# values replace or add.
env_from() {
  local example="$1" out="$2" line n v kv re=""
  shift 2
  for kv in "$@"; do re+="${re:+|}${kv%%=*}"; done
  : >"$out"
  while IFS= read -r line; do
    [[ "$line" =~ ^([A-Za-z_][A-Za-z0-9_]*)=(.*)$ ]] || continue
    n="${BASH_REMATCH[1]}"
    v="${BASH_REMATCH[2]%$'\r'}"
    unset "$n"
    [[ -n "$re" && "$n" =~ ^($re)$ ]] || echo "$n=${v:-dummy}" >>"$out"
  done <"$example"
  [[ $# -eq 0 ]] || printf '%s\n' "$@" >>"$out"
}
# compose_of ENVFILE ARGS...: `docker compose` with that env file for both interpolation and env_file:
compose_of() {
  local envf
  envf="$(winpath "$1")"
  shift
  TSOLVE_ENV_FILE="$envf" docker compose --env-file "$envf" "$@"
}

# requires_secret LABEL ENVFILE FILE: with the name `config` passes, without it fails and names it
requires_secret() {
  local label="$1" envf="$2" file="$3" out
  out="$(compose_of "$envf" -f "$file" config -q 2>&1)" ||
    DETAIL+=" [$label: config fails with the name set: $(tail -n 1 <<<"$out")]"
  grep -v '^GRAFANA_OIDC_CLIENT_SECRET=' "$envf" >"$envf.less"
  if out="$(compose_of "$envf.less" -f "$file" config -q 2>&1)"; then
    DETAIL+=" [$label: config passes without GRAFANA_OIDC_CLIENT_SECRET]"
  elif [[ "$out" != *GRAFANA_OIDC_CLIENT_SECRET* ]]; then
    DETAIL+=" [$label: config without the name fails but does not name it: $(tail -n 1 <<<"$out")]"
  fi
}
# one_empty_line FILE: exactly one empty GRAFANA_OIDC_CLIENT_SECRET= line
one_empty_line() {
  local lines
  lines="$(tr -d '\r' <"$1" | grep '^GRAFANA_OIDC_CLIENT_SECRET=' || true)"
  [[ "$lines" == "GRAFANA_OIDC_CLIENT_SECRET=" ]] ||
    DETAIL+=" [$1: expected one empty 'GRAFANA_OIDC_CLIENT_SECRET=' line, got '${lines:-none}']"
}
# holders YAML VALUE: the services whose rendered block contains VALUE, on one line
holders() {
  yq_in "$1" ".services | to_entries | .[] | select(.value | to_json(0) | test(\"$2\")) | .key" | sort | tr '\n' ' ' |
    sed 's/ *$//'
}
secret_of() { # secret_of YAML SERVICE: the service's GRAFANA_OIDC_CLIENT_SECRET, "<unset>" when it has none
  yq_in "$1" ".services.$2.environment.GRAFANA_OIDC_CLIENT_SECRET // \"<unset>\""
}

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.10 GRAFANA_OIDC_CLIENT_SECRET is required and reaches only Keycloak and Grafana"
DETAIL=""
SECRET=s3cr3t-oidc
one_empty_line "$STAGING_ENV_EXAMPLE"
env_from "$STAGING_ENV_EXAMPLE" "$WORK/staging.env" "GRAFANA_OIDC_CLIENT_SECRET=$SECRET"
requires_secret compose.staging.yml "$WORK/staging.env" "$STAGING_COMPOSE"

if OUT="$(monitoring_render)"; then
  DETAIL+=" [compose.monitoring.yml: config passes without GRAFANA_OIDC_CLIENT_SECRET]"
elif ! grep -q GRAFANA_OIDC_CLIENT_SECRET "$WORK/err"; then
  DETAIL+=" [compose.monitoring.yml: config without the name fails but does not name it]"
fi
OUT="$(monitoring_render "GRAFANA_OIDC_CLIENT_SECRET=$SECRET")" || OUT=""
if [[ -z "$OUT" ]]; then
  DETAIL+=" [compose.monitoring.yml does not render: $(head -c 200 "$WORK/err")]"
else
  GOT="$(yq_in "$OUT" '.services.grafana.environment.GF_AUTH_GENERIC_OAUTH_CLIENT_SECRET // "<unset>"')"
  [[ "$GOT" == "$SECRET" ]] || DETAIL+=" [grafana GF_AUTH_GENERIC_OAUTH_CLIENT_SECRET: expected the secret, got '$GOT']"
fi

# the `ops` profile too
if OUT="$(compose_of "$WORK/staging.env" --profile ops -f "$STAGING_COMPOSE" config 2>"$WORK/err")"; then
  GOT="$(secret_of "$OUT" keycloak)"
  [[ "$GOT" == "$SECRET" ]] || DETAIL+=" [keycloak GRAFANA_OIDC_CLIENT_SECRET: expected the secret, got '$GOT']"
  for service in backend worker console; do
    GOT="$(secret_of "$OUT" $service)"
    [[ "$GOT" == "<unset>" ]] || DETAIL+=" [$service: gets GRAFANA_OIDC_CLIENT_SECRET]"
  done
  GOT="$(holders "$OUT" "$SECRET")"
  [[ "$GOT" == keycloak ]] || DETAIL+=" [staging services that hold the secret: expected 'keycloak', got '$GOT']"
else
  DETAIL+=" [compose.staging.yml does not render: $(head -c 200 "$WORK/err")]"
fi

# local development: Keycloak needs it too (the dev realm file uses it)
one_empty_line .env.example
env_from .env.example "$WORK/local.env" "GRAFANA_OIDC_CLIENT_SECRET=$SECRET"
requires_secret docker-compose.yml "$WORK/local.env" "$LOCAL_COMPOSE"
if OUT="$(compose_of "$WORK/local.env" -f "$LOCAL_COMPOSE" config 2>"$WORK/err")"; then
  GOT="$(secret_of "$OUT" keycloak)"
  [[ "$GOT" == "$SECRET" ]] || DETAIL+=" [local keycloak GRAFANA_OIDC_CLIENT_SECRET: expected the secret, got '$GOT']"
else
  DETAIL+=" [docker-compose.yml does not render: $(head -c 200 "$WORK/err")]"
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.10 the Grafana admin password is no easier to reach than before"
DETAIL=""
ADMIN_PW=adm1n-pw
env_from "$STAGING_ENV_EXAMPLE" "$WORK/both.env" "GRAFANA_ADMIN_PASSWORD=$ADMIN_PW" GRAFANA_OIDC_CLIENT_SECRET=x
# (a) only Grafana holds the password
if OUT="$(compose_of "$WORK/both.env" --profile ops -f "$STAGING_COMPOSE" -f "$COMPOSE" config 2>"$WORK/err")"; then
  GOT="$(holders "$OUT" "$ADMIN_PW")"
  [[ "$GOT" == grafana ]] || DETAIL+=" [services that hold the admin password: expected 'grafana', got '$GOT']"
  # (b) an OAuth user whose email equals the admin's cannot take over the admin account
  GOT="$(yq_in "$OUT" '.services.grafana.environment.GF_AUTH_OAUTH_ALLOW_INSECURE_EMAIL_LOOKUP // "unset"')"
  [[ "$GOT" != true ]] || DETAIL+=" [GF_AUTH_OAUTH_ALLOW_INSECURE_EMAIL_LOOKUP is true]"
  # (c) a password sent from outside never reaches Grafana's own basic auth
  BLOCK="$(tr -d '\r' <"$CADDYFILE" | awk '/^grafana\.\{\$TSOLVE_DOMAIN\} \{/ {on=1} on {print} on && /^\}/ {exit}')"
  BASIC="$(yq_in "$OUT" '.services.grafana.environment.GF_AUTH_BASIC_ENABLED // "unset"')"
  if [[ "$BASIC" != false ]]; then
    grep -qE '^[[:space:]]*basic_auth' <<<"$BLOCK" && grep -qE '^[[:space:]]*header_up -Authorization' <<<"$BLOCK" ||
      DETAIL+=" [the grafana. host has no basic_auth with header_up -Authorization, and GF_AUTH_BASIC_ENABLED is not false]"
  fi
else
  DETAIL+=" [staging + monitoring compose do not render: $(head -c 200 "$WORK/err")]"
fi
# (d) the wrapper prints neither secret, also when it warns about a bad entry
if [[ ! -f "$SCRIPT" ]]; then
  DETAIL+=" [$SCRIPT does not exist]"
else
  oauth "PLATFORM_OPERATOR_EMAILS=alice@example.com,no-at-sign" "GF_SECURITY_ADMIN_PASSWORD=$ADMIN_PW" \
    "GF_AUTH_GENERIC_OAUTH_CLIENT_SECRET=$SECRET" -- true
  [[ "$RC" -eq 0 ]] || DETAIL+=" [the script exited $RC: $(head -c 200 "$WORK/err")]"
  for value in "$ADMIN_PW" "$SECRET"; do
    ! grep -qF "$value" "$WORK/out" "$WORK/err" || DETAIL+=" [the script prints a secret]"
  done
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# admins_of YAML: grafana's GRAFANA_ADMIN_EMAILS as "=value" ("=" when empty), nothing when it does not get the name
admins_of() {
  yq_in "$1" '.services.grafana.environment | to_entries | .[] | select(.key == "GRAFANA_ADMIN_EMAILS") | "=" + .value'
}

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.18 GRAFANA_ADMIN_EMAILS reaches only Grafana and is optional"
DETAIL=""
ADMINS=admin-list@tsolve.example
OUT="$(monitoring_render GRAFANA_OIDC_CLIENT_SECRET=x "GRAFANA_ADMIN_EMAILS=$ADMINS")" || OUT=""
if [[ -z "$OUT" ]]; then
  DETAIL+=" [compose.monitoring.yml does not render: $(head -c 200 "$WORK/err")]"
else
  GOT="$(admins_of "$OUT")"
  [[ "$GOT" == "=$ADMINS" ]] || DETAIL+=" [grafana GRAFANA_ADMIN_EMAILS: expected '=$ADMINS', got '${GOT:-not set}']"
fi
env_from "$STAGING_ENV_EXAMPLE" "$WORK/admins.env" "GRAFANA_ADMIN_EMAILS=$ADMINS" GRAFANA_OIDC_CLIENT_SECRET=x
if OUT="$(compose_of "$WORK/admins.env" --profile ops -f "$STAGING_COMPOSE" -f "$COMPOSE" config 2>"$WORK/err")"; then
  GOT="$(holders "$OUT" "$ADMINS")"
  [[ "$GOT" == grafana ]] || DETAIL+=" [services that hold the admin list: expected 'grafana', got '$GOT']"
else
  DETAIL+=" [staging + monitoring compose do not render: $(head -c 200 "$WORK/err")]"
fi
if OUT="$(monitoring_render GRAFANA_OIDC_CLIENT_SECRET=x)"; then
  ! grep -q 'GRAFANA_ADMIN_EMAILS.*variable is not set' "$WORK/err" ||
    DETAIL+=" [without the name compose warns that GRAFANA_ADMIN_EMAILS is not set]"
  GOT="$(admins_of "$OUT")"
  [[ "$GOT" == "=" ]] || DETAIL+=" [without the name: expected an empty value on grafana, got '${GOT:-not set}']"
else
  DETAIL+=" [compose.monitoring.yml does not render without GRAFANA_ADMIN_EMAILS: $(head -c 200 "$WORK/err")]"
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
# commented, because deploy.sh fails on an uncommented name that the server's .env does not have
NAME="AC-016.18 edge 126 staging.env.example names GRAFANA_ADMIN_EMAILS only as a commented line"
DETAIL=""
EXAMPLE="$(tr -d '\r' <"$STAGING_ENV_EXAMPLE")"
COMMENTED="$(grep -cE '^# ?GRAFANA_ADMIN_EMAILS=' <<<"$EXAMPLE" || true)"
[[ "$COMMENTED" -eq 1 ]] || DETAIL+=" [expected one '# GRAFANA_ADMIN_EMAILS=' line, got $COMMENTED]"
! grep -qE '^[[:space:]]*GRAFANA_ADMIN_EMAILS=' <<<"$EXAMPLE" || DETAIL+=" [there is an uncommented GRAFANA_ADMIN_EMAILS line]"
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# ---- what a running Grafana lets its server administrator do ----------------------------------------------------------
# One Grafana without network or volumes, with the compose's GF_ settings and the files it mounts as `configs`. Basic
# auth is turned on only here, so that the requests can sign in as the server administrator.
GRAFANA_ID=""
trap '[[ -z "$GRAFANA_ID" ]] || docker rm -f -v "$GRAFANA_ID" >/dev/null 2>&1; rm -rf "$WORK"' EXIT

# api METHOD PATH [JSON]: the status code of the request; the body is left in $WORK/body. It signs in as AUTH
# ("login:password", the server administrator unless set); with an empty AUTH it does not sign in.
AUTH=probe:probe-pw
api() {
  local out
  out="$(docker exec "$GRAFANA_ID" curl -s --max-time 20 ${AUTH:+-u "$AUTH"} -X "$1" -H 'Content-Type: application/json' \
    ${3:+-d "$3"} -w '\n%{http_code}' "http://127.0.0.1:3000$2")"
  printf '%s' "${out%$'\n'*}" >"$WORK/body"
  echo "${out##*$'\n'}"
}
# refused LABEL METHOD PATH JSON: the request is understood, from a signed-in administrator, and turned down
refused() {
  local code
  code="$(api "$2" "$3" "$4")"
  [[ "$code" == 4?? && "$code" != 401 ]] ||
    DETAIL+=" [$1: expected a refusal, got $code $(head -c 120 "$WORK/body")]"
}
start_grafana() {
  local rendered source target
  rendered="$(monitoring_render GRAFANA_OIDC_CLIENT_SECRET=x)" || return 1
  yq_in "$rendered" '.services.grafana.environment | to_entries | .[] | select(.key | test("^GF_"))
    | .key + "=" + .value' >"$WORK/grafana.env"
  GRAFANA_ID="$(docker create --network none --env-file "$(winpath "$WORK/grafana.env")" \
    -e GF_AUTH_BASIC_ENABLED=true -e GF_SECURITY_ADMIN_USER=probe -e GF_SECURITY_ADMIN_PASSWORD=probe-pw \
    -e GF_PLUGINS_PREINSTALL_DISABLED=true -e GF_ANALYTICS_REPORTING_ENABLED=false \
    -e GF_ANALYTICS_CHECK_FOR_UPDATES=false "$GRAFANA_IMAGE" 2>"$WORK/err" | tr -d '\r')"
  [[ -n "$GRAFANA_ID" ]] || return 1
  while read -r source target <&3; do
    [[ -n "$source" ]] || continue
    yq_in "$rendered" ".configs.\"$source\".content" >"$WORK/config"
    docker cp "$(winpath "$WORK/config")" "$GRAFANA_ID:$target" >/dev/null 2>"$WORK/err" || return 1
  done 3< <(yq_in "$rendered" '.services.grafana.configs // [] | .[] | .source + " " + .target')
  docker start "$GRAFANA_ID" >/dev/null 2>"$WORK/err" || return 1
  docker exec "$GRAFANA_ID" curl -sf -o /dev/null --max-time 5 --retry 120 --retry-delay 1 --retry-max-time 120 \
    --retry-all-errors http://127.0.0.1:3000/api/health || return 1
}
UP=""
if start_grafana && [[ "$(api GET /api/org)" == 200 ]]; then UP=yes; fi

# --------------------------------------------------------------------------------------------------------------------
# With public dashboards off, the call every dashboard page makes answers a bare 404 that Grafana shows as a "Not found"
# popup; on, with nothing published, it answers publicdashboards.notFound, which the page does not show.
NAME="BUG-831 with nothing published a dashboard page gets a silent answer and nothing is readable without sign-in"
DETAIL=""
if [[ -z "$UP" ]]; then
  DETAIL+=" [setup: Grafana does not answer the server administrator: $(head -c 200 "$WORK/err")]"
else
  CODE="$(api POST /api/dashboards/db '{"dashboard":{"uid":"probe","title":"probe"},"overwrite":true}')"
  [[ "$CODE" == 200 ]] || DETAIL+=" [setup: cannot create a dashboard: $CODE]"
  CODE="$(api POST /api/admin/users '{"name":"viewer","login":"viewer","password":"viewer-pw"}')"
  [[ "$CODE" == 200 ]] || DETAIL+=" [setup: cannot create a Viewer: $CODE]"
  for AUTH in probe:probe-pw viewer:viewer-pw; do
    CODE="$(api GET /api/dashboards/uid/probe/public-dashboards)"
    [[ "$CODE" == 404 && "$(<"$WORK/body")" == *'"publicdashboards.notFound"'* ]] ||
      DETAIL+=" [${AUTH%%:*}: expected 404 publicdashboards.notFound, got $CODE $(head -c 120 "$WORK/body")]"
  done
  AUTH=probe:probe-pw
  CODE="$(api GET /api/dashboards/public-dashboards)"
  [[ "$CODE" == 200 && "$(<"$WORK/body")" == *'"totalCount":0'* ]] ||
    DETAIL+=" [expected no published dashboard, got $CODE $(head -c 120 "$WORK/body")]"
  AUTH=""
  CODE="$(api GET /api/dashboards/uid/probe)"
  [[ "$CODE" == 401 ]] || DETAIL+=" [a dashboard without sign-in: expected 401, got $CODE]"
  AUTH=probe:probe-pw
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.11 a Viewer cannot publish a dashboard, and nobody can create a snapshot"
DETAIL=""
OUT="$(monitoring_render GRAFANA_OIDC_CLIENT_SECRET=x)" || OUT=""
GOT="$(yq_in "$OUT" '.services.grafana.environment.GF_SNAPSHOTS_ENABLED // "unset"')"
[[ "$GOT" == false ]] || DETAIL+=" [GF_SNAPSHOTS_ENABLED: expected 'false', got '$GOT']"
if [[ -z "$UP" ]]; then
  DETAIL+=" [setup: Grafana does not answer the server administrator: $(head -c 200 "$WORK/err")]"
else
  # a snapshot must name a dashboard that exists, else Grafana refuses it for that reason
  refused "snapshot" POST /api/snapshots '{"dashboard":{"uid":"probe","title":"probe"},"name":"probe","expires":60}'
  AUTH=viewer:viewer-pw
  CODE="$(api GET /api/dashboards/uid/probe)"
  [[ "$CODE" == 200 ]] || DETAIL+=" [setup: the Viewer cannot read the dashboard: $CODE]" # control: it signs in
  CODE="$(api POST /api/dashboards/uid/probe/public-dashboards '{"isEnabled":true,"share":"public"}')"
  [[ "$CODE" == 403 ]] || DETAIL+=" [a Viewer publishes: expected 403, got $CODE $(head -c 120 "$WORK/body")]"
  AUTH=probe:probe-pw
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

# --------------------------------------------------------------------------------------------------------------------
NAME="AC-016.10 the server administrator cannot save LDAP sign-in settings (the mounted grafana.ini)"
DETAIL=""
OUT="$(monitoring_render GRAFANA_OIDC_CLIENT_SECRET=x)" || OUT=""
SOURCE="$(yq_in "$OUT" '.services.grafana.configs // [] | .[] | select(.target == "/etc/grafana/grafana.ini") | .source')"
if [[ -z "$SOURCE" ]]; then
  DETAIL+=" [nothing is mounted at /etc/grafana/grafana.ini]"
else
  INI="$(yq_in "$OUT" ".configs.\"$SOURCE\".content")"
  awk '/^\[/ {on = ($0 == "[feature_toggles]")} on && /^ssoSettingsLDAP *= *false *$/ {found = 1} END {exit !found}' \
    <<<"$INI" || DETAIL+=" [the mounted grafana.ini does not set ssoSettingsLDAP = false under [feature_toggles]]"
fi
if [[ -z "$UP" ]]; then
  DETAIL+=" [setup: Grafana does not answer the server administrator: $(head -c 200 "$WORK/err")]"
else
  refused "LDAP settings" PUT /api/v1/sso-settings/ldap \
    '{"settings":{"enabled":true,"config":{"servers":[{"host":"ldap.example","port":389,"search_filter":"(uid=%s)","search_base_dns":["dc=example"]}]}}}}'
fi
if [[ -z "$DETAIL" ]]; then pass "$NAME"; else bad "$NAME:$DETAIL"; fi

if [[ "$FAILURES" -ne 0 ]]; then
  echo "grafana-sso: $FAILURES check(s) failed"
  exit 1
fi
echo "grafana-sso: all checks passed"
