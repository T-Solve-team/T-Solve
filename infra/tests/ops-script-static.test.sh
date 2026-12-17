#!/usr/bin/env bash
# KAN-257 Task 9b: infra/ops/workspace.sh, the compose `ops` services and the runbook, without a running stack.
# The script runs against a stub `docker` that records its arguments; `docker compose config` needs only the CLI.
# The stack checks (create, refusals, suspend) are Task 11's ops-script.test.sh.
#
# Run by hand (not in CI), Git Bash on Windows; a running Docker daemon adds the shellcheck step:
#   bash infra/tests/ops-script-static.test.sh
set -u -o pipefail
export MSYS_NO_PATHCONV=1

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$HERE/../.." && pwd)"
SCRIPT="$REPO_ROOT/infra/ops/workspace.sh"
README="$REPO_ROOT/infra/README.md"
mixed() { cygpath -m "$1" 2>/dev/null || echo "$1"; }

REAL_DOCKER="$(command -v docker)"
if [[ -z "$REAL_DOCKER" ]] || ! "$REAL_DOCKER" compose version >/dev/null 2>&1; then
  echo "harness: the docker compose CLI is needed"
  exit 2
fi

unset COMPOSE_FILE COMPOSE_PROFILES COMPOSE_PROJECT_NAME TSOLVE_COMPOSE_FILE TSOLVE_ENV_FILE \
  DB_MIGRATION_USER DB_MIGRATION_PASSWORD JOBS_DB_URL JOBS_DB_USER JOBS_DB_PASSWORD

WORK="$(mktemp -d)"
WORK_M="$(mixed "$WORK")"
trap 'rm -rf "$WORK"' EXIT

FAILURES=0
pass() { echo "ok   $1"; }
bad() {
  echo "FAIL $1"
  FAILURES=$((FAILURES + 1))
}
note() { printf '       %s\n' "$@"; }
# check <name> <problem>...  (no problem = pass)
check() {
  local name="$1"
  shift
  if [[ $# -eq 0 ]]; then
    pass "$name"
  else
    bad "$name"
    note "$@"
  fi
}

# ---- stub docker and env file ----------------------------------------------------------------------------------------
mkdir -p "$WORK/bin" "$WORK/elsewhere"
ARGV="$WORK/argv" # NUL-separated arguments of the last call
CALLS="$WORK/calls"
cat >"$WORK/bin/docker" <<EOF
#!/usr/bin/env bash
echo call >>"$CALLS"
printf '%s\0' "\$@" >"$ARGV"
[[ -z "\${STUB_OUT:-}" ]] || printf '%s\n' "\$STUB_OUT"
exit "\${STUB_RC:-0}"
EOF
chmod +x "$WORK/bin/docker"

OWNER_PW="own-$RANDOM-$RANDOM-$RANDOM"
JOBS_PW="job-$RANDOM-$RANDOM-$RANDOM"
REG_PW="reg-$RANDOM-$RANDOM-$RANDOM"
SUPER_PW="su-$RANDOM-$RANDOM-$RANDOM"
CATALOG_KEY="key-$RANDOM-$RANDOM-$RANDOM"
KC_SECRET="kc-$RANDOM-$RANDOM-$RANDOM"
EMAIL="admin-$RANDOM@gamma.test"
ALL_OUTPUTS=""
ENV_M="$WORK_M/test.env"
cat >"$WORK/test.env" <<EOF
DB_MIGRATION_USER=tsolve_test_owner
DB_MIGRATION_PASSWORD=$OWNER_PW
JOBS_DB_URL=jdbc:postgresql://localhost:5432/tsolve_local_jobs
JOBS_DB_USER=tsolve_jobs
JOBS_DB_PASSWORD=$JOBS_PW
REGISTRY_DB_PASSWORD=$REG_PW
POSTGRES_PASSWORD=$SUPER_PW
CATALOG_SECRET_KEY=$CATALOG_KEY
KEYCLOAK_ADMIN_CLIENT_SECRET=$KC_SECRET
EOF

# run [VAR=value ...] -- script arguments. Runs from a directory outside the repo. Sets OUT and RC.
run() {
  local -a envs=()
  while [[ "$1" != "--" ]]; do
    envs+=("$1")
    shift
  done
  shift
  rm -f "$ARGV" "$CALLS"
  if [[ ! -f "$SCRIPT" ]]; then
    OUT="infra/ops/workspace.sh does not exist"
    RC=127
    return
  fi
  OUT="$(cd "$WORK/elsewhere" && env PATH="$WORK/bin:$PATH" TSOLVE_COMPOSE_FILE="$WORK_M/compose.yml" \
    TSOLVE_ENV_FILE="$ENV_M" "${envs[@]+"${envs[@]}"}" bash "$SCRIPT" "$@" 2>&1 </dev/null)"
  RC=$?
  ALL_OUTPUTS+=$'\n'"$OUT"
}
: >"$WORK/compose.yml"
calls() { [[ -f "$CALLS" ]] && wc -l <"$CALLS" | tr -d ' ' || echo 0; }
read_argv() {
  DOCKER_ARGV=()
  [[ -f "$ARGV" ]] || return 0
  local a
  while IFS= read -r -d '' a; do DOCKER_ARGV+=("$a"); done <"$ARGV"
}
# The arguments after the service name `ops` must be exactly the given ones; before it: compose ... run ... --rm.
ops_call_problem() {
  read_argv
  local i ops=-1 run=0
  for i in "${!DOCKER_ARGV[@]}"; do
    [[ "${DOCKER_ARGV[$i]}" == "run" ]] && run=1
    # the service name, not the value of --profile
    if [[ $run -eq 1 && "${DOCKER_ARGV[$i]}" == "ops" && "${DOCKER_ARGV[$((i - 1))]}" != "--profile" ]]; then
      ops=$i
      break
    fi
  done
  if [[ $(calls) -ne 1 ]]; then
    echo "expected exactly 1 docker call, got $(calls)"
    return
  fi
  if [[ $ops -lt 0 || "${DOCKER_ARGV[0]}" != "compose" ]]; then
    echo "not a 'docker compose ... ops' call: ${DOCKER_ARGV[*]}"
    return
  fi
  local head=" ${DOCKER_ARGV[*]:0:ops} "
  if [[ "$head" != *" run "* || "$head" != *" --rm "* ]]; then
    echo "not 'run --rm': $head"
    return
  fi
  local -a got=("${DOCKER_ARGV[@]:ops+1}")
  if [[ "$(printf '<%s>' "${got[@]+"${got[@]}"}")" != "$(printf '<%s>' "$@")" ]]; then
    echo "arguments changed: $(printf '<%s>' "${got[@]+"${got[@]}"}")"
  fi
}

# ---- AC-013.13 script parses and lints clean -------------------------------------------------------------------------
name="AC-013.13 script parses and lints clean"
if [[ ! -f "$SCRIPT" ]]; then
  check "$name" "infra/ops/workspace.sh does not exist"
else
  problems=()
  bash -n "$SCRIPT" 2>"$WORK/syntax" || problems+=("bash -n: $(cat "$WORK/syntax")")
  if "$REAL_DOCKER" info >/dev/null 2>&1; then
    lint="$("$REAL_DOCKER" run --rm -v "$(mixed "$REPO_ROOT/infra/ops"):/s:ro" koalaman/shellcheck:stable \
      /s/workspace.sh 2>&1)" || problems+=("shellcheck: $lint")
  else
    echo "skip shellcheck: the docker daemon is not reachable"
  fi
  check "$name" "${problems[@]+"${problems[@]}"}"
fi

# ---- AC-013.13 no provisioning logic ---------------------------------------------------------------------------------
name="AC-013.13 no provisioning logic"
if [[ ! -f "$SCRIPT" ]]; then
  check "$name" "infra/ops/workspace.sh does not exist"
else
  problems=()
  hits="$(grep -nE '\b(psql|curl|wget|pg_dump|pg_restore|liquibase|java)\b|CREATE |DROP |INSERT |UPDATE ' "$SCRIPT")" &&
    problems+=("database or HTTP work in the script: $hits")
  hits="$(grep -nE '^[^#]*(set -[a-wyz]*x|-o xtrace)' "$SCRIPT")" && problems+=("tracing prints values: $hits")
  hits="$(grep -nE '^[^#]*\b(echo|printf)\b.*\$\{?[A-Za-z_]*(PASSWORD|SECRET|KEY)\b' "$SCRIPT")" &&
    problems+=("prints a secret variable: $hits")
  check "$name" "${problems[@]+"${problems[@]}"}"
fi

# ---- AC-013.12 runnable on the VPS -----------------------------------------------------------------------------------
name="AC-013.12 runnable on the VPS"
if [[ ! -f "$SCRIPT" ]]; then
  check "$name" "infra/ops/workspace.sh does not exist"
else
  problems=()
  grep -q $'\r' "$SCRIPT" && problems+=("CRLF line endings")
  mode="$(git -C "$(mixed "$REPO_ROOT")" ls-files -s infra/ops/workspace.sh | cut -c1-6)"
  if [[ "$mode" != "100755" ]] && ! grep -q 'bash infra/ops/workspace\.sh' "$README"; then
    problems+=("not mode 100755 in git (git add --chmod=+x) and the README does not call it with bash")
  fi
  check "$name" "${problems[@]+"${problems[@]}"}"
fi

# ---- AC-013.12 stops when DB_MIGRATION_PASSWORD is missing -----------------------------------------------------------
problems=()
for variant in empty absent; do
  if [[ $variant == empty ]]; then
    sed 's/^DB_MIGRATION_PASSWORD=.*/DB_MIGRATION_PASSWORD=/' "$WORK/test.env" >"$WORK/nopw.env"
  else
    grep -v '^DB_MIGRATION_PASSWORD=' "$WORK/test.env" >"$WORK/nopw.env"
  fi
  run TSOLVE_ENV_FILE="$WORK_M/nopw.env" -- create --site acme
  [[ $RC -ne 0 && $RC -ne 127 ]] || problems+=("$variant: rc=$RC")
  grep -q DB_MIGRATION_PASSWORD <<<"$OUT" || problems+=("$variant: output does not name it: $OUT")
  [[ $(calls) -eq 0 ]] || problems+=("$variant: docker was called")
done
check "AC-013.12 stops when DB_MIGRATION_PASSWORD is missing" "${problems[@]+"${problems[@]}"}"

# ---- AC-013.13 arguments reach the service unchanged -----------------------------------------------------------------
problems=()
args=(create --site gamma --admin-email "$EMAIL" --google-domain gamma.test --company-name "Công ty Á 'B' & C \$HOME *")
run -- "${args[@]}"
[[ $RC -eq 0 ]] || problems+=("rc=$RC: $OUT")
p="$(ops_call_problem "${args[@]}")"
[[ -z "$p" ]] || problems+=("$p")
# local or staging is picked by TSOLVE_COMPOSE_FILE / TSOLVE_ENV_FILE
read_argv
joined=" ${DOCKER_ARGV[*]-} "
[[ "$joined" == *"$WORK_M/compose.yml "* ]] || problems+=("TSOLVE_COMPOSE_FILE is not passed to docker compose")
[[ "$joined" == *"$ENV_M "* ]] || problems+=("TSOLVE_ENV_FILE is not passed to docker compose")
# no check of its own on the values: the service refuses them
args=(create --site 'Bad_Name!' --admin-email not-an-email --company-name "")
run -- "${args[@]}"
p="$(ops_call_problem "${args[@]}")"
[[ -z "$p" ]] || problems+=("$p")
check "AC-013.13 arguments reach the service unchanged" "${problems[@]+"${problems[@]}"}"

# ---- AC-013.1 the staging compose file by default, from any directory ------------------------------------------------
problems=()
run TSOLVE_COMPOSE_FILE= -- suspend --site acme
[[ $RC -eq 0 ]] || problems+=("rc=$RC: $OUT")
read_argv
found=""
for a in "${DOCKER_ARGV[@]+"${DOCKER_ARGV[@]}"}"; do
  [[ "$a" == */infra/compose.staging.yml && -f "$a" ]] && found=1
done
[[ -n "$found" ]] || problems+=("no absolute path of infra/compose.staging.yml in: ${DOCKER_ARGV[*]-}")
check "AC-013.1 script uses the staging compose file by default, from any directory" "${problems[@]+"${problems[@]}"}"

# ---- AC-013.13 usage exit passes through -----------------------------------------------------------------------------
problems=()
for case_args in "suspend" "resend-nothing --site acme" "suspend --site acme --odd"; do
  read -r -a args <<<"$case_args"
  run STUB_RC=2 STUB_OUT="Usage: create | suspend | reactivate" -- "${args[@]}"
  [[ $RC -eq 2 ]] || problems+=("$case_args: rc=$RC, want 2")
  grep -q '^Usage:' <<<"$OUT" || problems+=("$case_args: the Usage line is lost: $OUT")
  p="$(ops_call_problem "${args[@]}")"
  [[ -z "$p" ]] || problems+=("$case_args: $p")
done
check "AC-013.13 usage exit passes through" "${problems[@]+"${problems[@]}"}"

# ---- AC-013.1 .. AC-013.4 message and exit code pass through ---------------------------------------------------------
for spec in \
  "AC-013.1 create prints the address the service logs|0|Workspace created: http://acme.localhost:8080" \
  "AC-013.2 label refusal passes through|1|Refused: the label rule" \
  "AC-013.3 reserved or taken site refusal passes through|1|Refused: the site name is reserved" \
  "AC-013.4 bad email refusal passes through|1|Refused: the email rule"; do
  IFS='|' read -r name want_rc line <<<"$spec"
  problems=()
  run STUB_RC="$want_rc" STUB_OUT="$line" -- create --site acme --admin-email "$EMAIL"
  [[ $RC -eq $want_rc ]] || problems+=("rc=$RC, want $want_rc")
  grep -qF -- "$line" <<<"$OUT" || problems+=("message lost: $OUT")
  check "$name" "${problems[@]+"${problems[@]}"}"
done

# ---- AC-013.12 edge 62 prints no password or email (reads every output above) ----------------------------------------
name="AC-013.12 edge 62 prints no password or email"
if [[ ! -f "$SCRIPT" ]]; then
  check "$name" "infra/ops/workspace.sh does not exist"
else
  problems=()
  for s in "$OWNER_PW" "$JOBS_PW" "$REG_PW" "$SUPER_PW" "$CATALOG_KEY" "$KC_SECRET" "$EMAIL"; do
    grep -qF -- "$s" <<<"$ALL_OUTPUTS" && problems+=("a secret or the admin email is in the output (${s%%-*})")
  done
  check "$name" "${problems[@]+"${problems[@]}"}"
fi

# ---- compose config --------------------------------------------------------------------------------------------------
# A throwaway env file from a template: every empty key is x, and the hosts are x so an override shows.
throwaway_env() { # template target
  sed -E -e 's/^([A-Z0-9_]+)=[[:space:]]*$/\1=x/' \
    -e 's/^(DB_HOST|TENANT_DB_HOST|REDIS_HOST)=.*/\1=x/' "$1" >"$2"
  printf '\nOPS_ENV_FILE_MARKER=read\n' >>"$2"
}
# The `ops` block of `docker compose config` output
ops_block() {
  awk '/^services:/{s=1;next} s && /^  ops:$/{p=1;print;next} p && (/^  [^ ]/ || /^[^ ]/){exit} p' <<<"$1"
}
has_env() { grep -qE "^      $1: $2\$" <<<"$BLOCK"; }
depends() {
  awk '/^    depends_on:$/{p=1;next} p && /^    [^ ]/{exit} p && /^      [^ ]/{sub(/:.*/,""); print $1}' <<<"$BLOCK" |
    sort | tr '\n' ' '
}

mkdir -p "$WORK/local"
throwaway_env "$REPO_ROOT/.env.example" "$WORK/local/.env"
local_dc() {
  "$REAL_DOCKER" compose --project-directory "$WORK_M/local" -f "$(mixed "$REPO_ROOT/docker-compose.yml")" \
    --env-file "$WORK_M/local/.env" "$@" 2>&1
}

# ---- AC-013.1 local ops service exists, profile-gated ----------------------------------------------------------------
problems=()
services="$(local_dc config --services)" || problems+=("compose config failed: $services")
grep -qx ops <<<"$services" && problems+=("ops starts without --profile ops")
if ! cfg="$(local_dc --profile ops config ops)"; then
  problems+=("docker-compose.yml: $(tail -n 1 <<<"$cfg")")
else
  BLOCK="$(ops_block "$cfg")"
  grep -qE '^      context: .*[/\\]backend$' <<<"$BLOCK" || problems+=("build.context is not backend")
  has_env SPRING_PROFILES_ACTIVE ops || problems+=("SPRING_PROFILES_ACTIVE is not ops")
  has_env OPS_ENV_FILE_MARKER read || problems+=("env_file .env is not read")
  for var in JOBS_DB_URL REGISTRY_DB_URL; do
    has_env "$var" '.*//db:5432/.*' || problems+=("$var does not point at db:5432")
  done
  has_env TENANT_DB_HOST db || problems+=("TENANT_DB_HOST is not db")
  # Q1: the container cannot reach Keycloak at localhost, so local create skips the Organization
  for var in KEYCLOAK_ADMIN_CLIENT_SECRET GOOGLE_CLIENT_ID GOOGLE_CLIENT_SECRET; do
    has_env "$var" '""' || problems+=("$var is not blank")
  done
  grep -q '^    ports:' <<<"$BLOCK" && problems+=("ops publishes a port")
  [[ "$(depends)" == "db db-init " ]] || problems+=("depends_on is [$(depends)], want db and db-init")
  grep -q 'condition: service_healthy' <<<"$BLOCK" || problems+=("db is not awaited as healthy")
  grep -q 'condition: service_completed_successfully' <<<"$BLOCK" || problems+=("db-init is not awaited")
  grep -qE '^      - ops$' <<<"$BLOCK" || problems+=("profile ops is missing")
fi
check "AC-013.1 local ops service exists, profile-gated" "${problems[@]+"${problems[@]}"}"

throwaway_env "$REPO_ROOT/infra/staging.env.example" "$WORK/staging.env"
staging_dc() {
  TSOLVE_ENV_FILE="$WORK_M/staging.env" "$REAL_DOCKER" compose \
    -f "$(mixed "$REPO_ROOT/infra/compose.staging.yml")" --env-file "$WORK_M/staging.env" "$@" 2>&1
}
staging_ok=1
if staging_cfg="$(staging_dc --profile ops config ops)"; then
  BLOCK="$(ops_block "$staging_cfg")"
else
  staging_ok=0
  BLOCK=""
fi

# ---- AC-013.22 staging ops keeps the provisioning secrets ------------------------------------------------------------
problems=()
if [[ $staging_ok -eq 0 ]]; then
  problems+=("compose.staging.yml: $(tail -n 1 <<<"$staging_cfg")")
else
  for var in KEYCLOAK_ADMIN_CLIENT_SECRET GOOGLE_CLIENT_ID GOOGLE_CLIENT_SECRET; do
    has_env "$var" x || problems+=("$var is not the env-file value")
  done
  has_env SPRING_PROFILES_ACTIVE ops || problems+=("SPRING_PROFILES_ACTIVE is not ops")
  has_env OPS_ENV_FILE_MARKER read || problems+=("the env file is not read")
  grep -qx '    image: tsolve-backend:staging' <<<"$BLOCK" || problems+=("image is not tsolve-backend:staging")
  grep -qE '^      tsolve: ' <<<"$BLOCK" || problems+=("not on the tsolve network")
  grep -q '^    ports:' <<<"$BLOCK" && problems+=("ops publishes a port")
  [[ " $(depends)" == *" caddy "* ]] && problems+=("depends_on caddy")
  grep -qE '^      - ops$' <<<"$BLOCK" || problems+=("profile ops is missing")
  services="$(staging_dc config --services)" || problems+=("compose config failed")
  grep -qx ops <<<"$services" && problems+=("ops starts without --profile ops")
fi
check "AC-013.22 staging ops keeps the provisioning secrets" "${problems[@]+"${problems[@]}"}"

# ---- edge 62 staging ops gets no unrelated secret --------------------------------------------------------------------
problems=()
if [[ $staging_ok -eq 0 ]]; then
  problems+=("compose.staging.yml: $(tail -n 1 <<<"$staging_cfg")")
else
  for var in POSTGRES_PASSWORD KEYCLOAK_DB_PASSWORD GRAFANA_ADMIN_PASSWORD GRAFANA_BASIC_AUTH_HASH \
    GRAFANA_ALERT_WEBHOOK_URL GARAGE_RPC_SECRET GARAGE_ADMIN_TOKEN GARAGE_METRICS_TOKEN PG_MONITOR_USER \
    PG_MONITOR_PASSWORD; do
    has_env "$var" '""' || problems+=("$var is not blank")
  done
  has_env DB_HOST db || problems+=("DB_HOST is not db")
  has_env TENANT_DB_HOST db || problems+=("TENANT_DB_HOST is not db")
  has_env REDIS_HOST redis || problems+=("REDIS_HOST is not redis")
  has_env DB_MIGRATION_PASSWORD x || problems+=("DB_MIGRATION_PASSWORD is missing")
fi
check "edge 62 staging ops gets no unrelated secret" "${problems[@]+"${problems[@]}"}"

# ---- edge 59 runbook -------------------------------------------------------------------------------------------------
# The heading sections of the README (a # inside a code block is not a heading) that speak of orphan databases
orphan="$(awk '
  /^```/ { fence = !fence }
  !fence && /^#/ { if (tolower(s) ~ /orphan/) printf "%s", s; s = "" }
  { s = s $0 "\n" }
  END { if (tolower(s) ~ /orphan/) printf "%s", s }' "$README")"
problems=()
if [[ -z "$orphan" ]]; then
  problems+=("infra/README.md has no section on orphan databases")
else
  grep -q 'pg_database' <<<"$orphan" || problems+=("no command listing the databases (pg_database)")
  grep -q 'tenant_workspace' <<<"$orphan" || problems+=("the listing does not compare with tenant_workspace")
  grep -q 'DROP DATABASE' <<<"$orphan" || problems+=("no DROP DATABASE command")
fi
check "edge 59 runbook lists and drops orphan databases" "${problems[@]+"${problems[@]}"}"

problems=()
for command in create suspend reactivate resend-invitation; do
  grep -qE "workspace\.sh +$command\b" "$README" || problems+=("no 'workspace.sh $command' line")
done
grep -qE 'TSOLVE_COMPOSE_FILE="?[^ <]*docker-compose\.yml' "$README" ||
  problems+=("no local line with TSOLVE_COMPOSE_FILE=docker-compose.yml")
grep -qE 'TSOLVE_ENV_FILE="?([^ <]*/)?\.env\b' "$README" || problems+=("no local line with TSOLVE_ENV_FILE=.env")
check "edge 59 runbook has the ops-script usage, local and staging" "${problems[@]+"${problems[@]}"}"

problems=()
grep -q 'SPRING_PROFILES_ACTIVE=worker' "$README" ||
  problems+=("no line starting the worker on the host (SPRING_PROFILES_ACTIVE=worker)")
for key in $(grep -oE '\b(SPRING_MAIL|TSOLVE_SMTP|SMTP)_[A-Z_]+[A-Z]' "$README" | sort -u); do
  grep -q "$key" "$REPO_ROOT/backend/src/main/resources/application.yml" "$REPO_ROOT/.env.example" ||
    problems+=("mail key that no file reads: $key")
done
check "edge 59 runbook has the host worker line with existing mail keys" "${problems[@]+"${problems[@]}"}"

problems=()
tr '\n' ' ' <"$README" | grep -q 'no company provisioning' &&
  problems+=("section 10 still says the stack has no company provisioning")
check "edge 59 runbook no longer says there is no company provisioning" "${problems[@]+"${problems[@]}"}"

# ---- BUG_489 the orphan list and drop touch only this environment -----------------------------------------------------
problems=()
grep -qF "starts_with(datname, :'p')" <<<"$orphan" || problems+=("the list does not use starts_with(datname, :'p')")
grep -qF 'TENANT_DB_NAME_PREFIX' <<<"$orphan" || problems+=("the prefix is not read from TENANT_DB_NAME_PREFIX")
grep -qF 'refused: $name does not start with $PREFIX' <<<"$orphan" || problems+=("the drop does not refuse another prefix")
grep -qF 'refused: the Registry holds $name' <<<"$orphan" || problems+=("the drop does not refuse a Registry name")
grep -qF "LIKE 'tsolve\_%\_ws\_%'" "$README" && problems+=("the LIKE pattern of every environment is still there")
check "BUG_489 orphan list and drop are limited to this environment" "${problems[@]+"${problems[@]}"}"

# ---- BUG_499 the published database port follows DB_PORT -------------------------------------------------------------
problems=()
for spec in "|5432" "5433|5433"; do
  IFS='|' read -r value want <<<"$spec"
  sed "s/^DB_PORT=.*/DB_PORT=$value/" "$WORK/local/.env" >"$WORK/local/port.env"
  cfg="$("$REAL_DOCKER" compose --project-directory "$WORK_M/local" -f "$(mixed "$REPO_ROOT/docker-compose.yml")" \
    -f "$(mixed "$REPO_ROOT/compose.host-dev.yml")" --env-file "$WORK_M/local/port.env" config db 2>&1)" ||
    problems+=("compose config failed: $(tail -n 1 <<<"$cfg")")
  grep -qE "published: \"$want\"" <<<"$cfg" || problems+=("DB_PORT='$value' does not publish $want")
done
check "BUG_499 the published database port follows DB_PORT" "${problems[@]+"${problems[@]}"}"

# ---- BUG_500 the worker step starts the file storage the worker needs ------------------------------------------------
worker="$(awk '/^### Company Workspaces/{p=1;next} p && /^##/{exit} p' "$README")"
problems=()
grep -qE '^docker compose up -d .*\bgarage garage-init\b' <<<"$worker" ||
  problems+=("the ops-script section does not start garage and garage-init")
check "BUG_500 the runbook starts garage before the host worker" "${problems[@]+"${problems[@]}"}"

# ---- result ----------------------------------------------------------------------------------------------------------
if [[ "$FAILURES" -ne 0 ]]; then
  echo "KAN-257 ops-script-static: $FAILURES check(s) failed"
  exit 1
fi
echo "KAN-257 ops-script-static: all checks passed"
