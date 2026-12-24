#!/usr/bin/env bash
# BUG-207 (KAN-14): the deploy script uses its own DOCKER_CONFIG and checks, before the build, that the deploy user can
# write to it. Test names below start with BUG-207.
#
# Runs infra/scripts/deploy.sh as a non-root user inside a throwaway Linux container (needs docker and the ubuntu image).
# Proves:
#   (a) a file under DOCKER_CONFIG owned by another user makes the script fail at step "docker config" with the chown hint;
#   (b) a clean folder passes that step (the script goes on to the next step);
#   (c) under SSH_ORIGINAL_COMMAND a DOCKER_CONFIG (or TSOLVE_STATE_DIR) from the environment is ignored;
#   (e) KAN-15: /etc/tsolve-deploy.conf sets the folder under SSH_ORIGINAL_COMMAND, and the environment still cannot.
# In those checks the script is stopped on purpose at its next step ("fetch": no git in the container), so nothing
# reaches the build. The KAN-600 and KAN-263 checks at the end stub git, docker and curl and run the whole script.
# Usage: bash infra/tests/deploy-docker-config.test.sh
set -Eeuo pipefail

if [[ -z "${INSIDE_CONTAINER:-}" ]]; then
  HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
  SCRIPT="$HERE/../scripts/deploy.sh"
  # MSYS_NO_PATHCONV: Git Bash on Windows must not rewrite the container paths.
  MSYS_NO_PATHCONV=1 docker run --rm -e INSIDE_CONTAINER=1 \
    -v "$SCRIPT:/deploy.sh:ro" -v "$HERE/deploy-docker-config.test.sh:/test.sh:ro" \
    ubuntu:24.04 bash /test.sh
  exit $?
fi

# ---- inside the container, as root ---------------------------------------------------------------------------------
FAILURES=0
pass() { echo "ok   BUG-207 $1"; }
bad() {
  echo "FAIL BUG-207 $1"
  FAILURES=$((FAILURES + 1))
}

SHA="$(printf 'a%.0s' {1..40})"
useradd -m deploy
useradd -m other
mkdir -p /srv/tsolve/staging /work
chown deploy:deploy /srv/tsolve/staging /work
install -m 755 /deploy.sh /usr/local/sbin/tsolve-deploy

# run_deploy <mode> <extra env...>: runs the script as `deploy`; prints the deploy log. mode: ssh | hand (state in /work)
run_deploy() {
  local mode="$1"
  shift
  local state=/work/state
  [[ "$mode" == ssh ]] && state=/srv/tsolve/staging
  mkdir -p "$state"
  chown deploy:deploy "$state"
  : >"$state/deploy.log"
  chown deploy:deploy "$state/deploy.log"
  if [[ "$mode" == ssh ]]; then
    su deploy -s /bin/bash -c "env -i PATH=\"$PATH\" HOME=/home/deploy $* SSH_ORIGINAL_COMMAND=$SHA /usr/local/sbin/tsolve-deploy" >/dev/null 2>&1 || true
  else
    su deploy -s /bin/bash -c "env -i PATH=\"$PATH\" HOME=/home/deploy TSOLVE_STATE_DIR=$state $* /usr/local/sbin/tsolve-deploy $SHA" >/dev/null 2>&1 || true
  fi
  cat "$state/deploy.log"
}

# A stub docker: `docker compose version` and `docker buildx version` succeed unless /work/no-<plugin> exists.
cat >/usr/local/bin/docker <<'STUB'
#!/bin/sh
[ -e "/work/no-$1" ] && exit 1
exit 0
STUB
chmod 755 /usr/local/bin/docker

# (a) a root-owned file (buildx/.lock) in a folder the user owns: only the `find` clause can trip
rm -rf /work/state
mkdir -p /work/state/.docker/buildx
touch /work/state/.docker/buildx/.lock
chown -R deploy:deploy /work/state/.docker
chown root:root /work/state/.docker/buildx/.lock
OUT="$(run_deploy hand)"
if grep -q "STEP docker config" <<<"$OUT" && grep -q "FAILED: /work/state/.docker not writable by deploy" <<<"$OUT" &&
  grep -q "run: sudo chown -R deploy:deploy /work/state/.docker" <<<"$OUT" && ! grep -q "STEP fetch" <<<"$OUT"; then
  pass "(a) a file owned by another user fails at step 'docker config' with the chown hint"
else
  bad "(a) expected a failure at 'docker config' with the chown hint; log was:"
  echo "$OUT"
fi

# (a2) the folder itself owned by root and not writable
rm -rf /work/state
mkdir -p /work/state/.docker
chown deploy:deploy /work/state
chown root:root /work/state/.docker
OUT="$(run_deploy hand)"
if grep -q "FAILED: /work/state/.docker not writable by deploy" <<<"$OUT" && ! grep -q "STEP fetch" <<<"$OUT"; then
  pass "(a2) a root-owned folder fails at step 'docker config' with the chown hint"
else
  bad "(a2) expected a failure at 'docker config'; log was:"
  echo "$OUT"
fi

# (d) a missing compose or buildx plugin fails at step 'docker config' with the system-wide hint
for plugin in compose buildx; do
  rm -rf /work/state
  mkdir -p /work/state/.docker
  chown -R deploy:deploy /work/state
  touch "/work/no-$plugin"
  OUT="$(run_deploy hand)"
  rm -f "/work/no-$plugin"
  if grep -q "FAILED: the docker $plugin plugin is not installed system-wide" <<<"$OUT" && ! grep -q "STEP fetch" <<<"$OUT"; then
    pass "(d) a missing $plugin plugin fails at step 'docker config' with the hint"
  else
    bad "(d) expected a failure for the missing $plugin plugin; log was:"
    echo "$OUT"
  fi
done

# (b) a clean folder (and a missing one, which the script creates with mode 700)
rm -rf /work/state
mkdir -p /work/state/.docker
chown -R deploy:deploy /work/state
OUT="$(run_deploy hand)"
if grep -q "STEP docker config" <<<"$OUT" && grep -q "STEP fetch" <<<"$OUT" && ! grep -q "not writable" <<<"$OUT"; then
  pass "(b) a clean folder passes step 'docker config'"
else
  bad "(b) expected the script to pass 'docker config'; log was:"
  echo "$OUT"
fi
rm -rf /work/state
OUT="$(run_deploy hand)"
MODE="$(stat -c %a /work/state/.docker 2>/dev/null || echo missing)"
if grep -q "STEP fetch" <<<"$OUT" && [[ "$MODE" == 700 ]]; then
  pass "(b) a missing folder is created with mode 700 (mode $MODE)"
else
  bad "(b) expected the folder to be created with mode 700 (mode $MODE); log was:"
  echo "$OUT"
fi

# (c) under SSH_ORIGINAL_COMMAND the environment cannot change the folder
rm -rf /srv/tsolve/staging/.docker
OUT="$(run_deploy ssh DOCKER_CONFIG=/work/evil TSOLVE_STATE_DIR=/work/state)"
if grep -q "docker config dir: /srv/tsolve/staging/.docker" <<<"$OUT" && [[ ! -e /work/evil ]]; then
  pass "(c) DOCKER_CONFIG cannot be overridden under SSH_ORIGINAL_COMMAND"
else
  bad "(c) expected /srv/tsolve/staging/.docker and no /work/evil; log was:"
  echo "$OUT"
fi

# (e) KAN-15: the server's own file wins over the default under SSH_ORIGINAL_COMMAND; the environment does not win over it
mkdir -p /srv/tsolve/production
chown deploy:deploy /srv/tsolve/production
printf 'TSOLVE_STATE_DIR=/srv/tsolve/production\n' >/etc/tsolve-deploy.conf
run_deploy ssh TSOLVE_STATE_DIR=/work/state >/dev/null
OUT="$(cat /srv/tsolve/production/deploy.log 2>/dev/null || true)"
rm -f /etc/tsolve-deploy.conf
if grep -q "docker config dir: /srv/tsolve/production/.docker" <<<"$OUT"; then
  pass "(e) KAN-15: /etc/tsolve-deploy.conf sets the state folder under SSH_ORIGINAL_COMMAND"
else
  bad "(e) KAN-15: expected /srv/tsolve/production/.docker; log was:"
  echo "$OUT"
fi

# KAN-600: a whole run of the script. Added last: the checks above rely on there being no git.
# git logs every call; `git diff --quiet` (did the monitoring files change?) says yes while /work/monitoring-changed exists.
cat >/usr/local/bin/git <<'STUB'
#!/bin/sh
echo "$*" >>/work/git.log
case "$*" in *"diff --quiet"*) [ ! -e /work/monitoring-changed ]; exit $? ;; esac
exit 0
STUB
# docker logs every call; `compose ... config --services` answers from /work/services, plus the monitoring services when
# the overlay is given (not with /work/no-monitors); with /work/monitoring-broken, `up` of the overlay fails. `inspect`
# answers name, state and restart count per container; with /work/monitoring-crashes, alloy restarts between two calls;
# with /work/monitoring-down it is not running; with /work/monitoring-missing, `ps` does not list grafana.
cat >/usr/local/bin/docker <<'STUB'
#!/bin/sh
echo "$*" >>/work/docker.log
case "$*" in
  *compose.monitoring.yml*"config --services"*) cat /work/services; [ -e /work/no-monitors ] || printf '%s\n' prometheus alloy docker-socket-proxy loki grafana ;;
  *"config --services"*) cat /work/services ;;
  *compose.monitoring.yml*" up "*) [ ! -e /work/monitoring-broken ]; exit $? ;;
  *compose.monitoring.yml*" ps "*)
    printf 'id-%s\n' prometheus alloy docker-socket-proxy loki
    [ -e /work/monitoring-missing ] || echo id-grafana
    ;;
  inspect*)
    count=0
    [ ! -e /work/monitoring-crashes ] || count="$(grep -c '^inspect' /work/docker.log)"
    printf '/%s running 0\n' prometheus docker-socket-proxy loki grafana
    state=running
    [ ! -e /work/monitoring-down ] || state=restarting
    echo "/alloy $state $count"
    ;;
esac
exit 0
STUB
# curl answers the three smoke checks: health UP, the site 200, /api/v1/me 401 MSG07.
cat >/usr/local/bin/curl <<'STUB'
#!/bin/sh
body=""
code=""
url=""
while [ "$#" -gt 0 ]; do
  case "$1" in
    -o) body="$2"; shift ;;
    -w) code=200; shift ;;
    http*) url="$1" ;;
  esac
  shift
done
case "$url" in
  */api/v1/me) echo '{"code":"MSG07"}' >"$body"; printf 401 ;;
  *) if [ -n "$code" ]; then printf 200; else echo '{"status":"UP"}'; fi ;;
esac
STUB
# no waiting in these checks
printf '#!/bin/sh\nexit 0\n' >/usr/local/bin/sleep
chmod 755 /usr/local/bin/git /usr/local/bin/docker /usr/local/bin/curl /usr/local/bin/sleep
touch /work/git.log
chmod 666 /work/git.log

# deploy_with <service...>: a deploy of a commit whose Compose file has these services; sets OUT and UP
deploy_with() {
  rm -rf /work/state /work/src
  mkdir -p /work/state /work/src/infra
  printf '%s\n' "$@" >/work/services
  echo 'NAME=' >/work/src/infra/staging.env.example
  echo 'NAME=value' >/work/state/.env
  : >/work/docker.log
  chmod 666 /work/docker.log
  chown -R deploy:deploy /work/state /work/src
  OUT="$(run_deploy hand TSOLVE_SRC=/work/src)"
  # the services of the `up` call for the application (not the caddy one), sorted
  UP="$(sed -n 's/^compose .* up -d --wait --no-deps //p' /work/docker.log | tr ' ' '\n' | sort | tr '\n' ' ')"
}

NAME="KAN-600 edge 6 CD updates console with backend, worker and web"
deploy_with caddy db db-init redis garage garage-init keycloak backend worker web console
if [[ "$UP" == "backend console web worker " ]] && grep -q "DEPLOYED $SHA" <<<"$OUT"; then
  echo "ok   $NAME"
else
  echo "FAIL $NAME: up named [$UP]; log was:"
  echo "$OUT"
  FAILURES=$((FAILURES + 1))
fi

NAME="KAN-600 edge 7 a commit without the console service still deploys"
deploy_with caddy db db-init redis garage garage-init keycloak backend worker web
if [[ "$UP" == "backend web worker " ]] && grep -q "DEPLOYED $SHA" <<<"$OUT"; then
  echo "ok   $NAME"
else
  echo "FAIL $NAME: up named [$UP]; log was:"
  echo "$OUT"
  FAILURES=$((FAILURES + 1))
fi

# KAN-263: CD applies the monitoring files (AC-010.13, AC-010.14).
# monitoring_deploy <applied commit or ""> : a deploy of a commit with a monitoring overlay; sets OUT, MON_UP and APPLIED
OLD="$(printf 'b%.0s' {1..40})"
monitoring_deploy() {
  rm -rf /work/state /work/src
  mkdir -p /work/state /work/src/infra
  printf '%s\n' caddy db backend worker web console >/work/services
  echo 'NAME=' >/work/src/infra/staging.env.example
  echo 'NAME=value' >/work/state/.env
  touch /work/src/infra/compose.monitoring.yml
  [[ -z "$1" ]] || echo "$1" >/work/state/MONITORING
  : >/work/docker.log
  : >/work/git.log
  chmod 666 /work/docker.log
  chown -R deploy:deploy /work/state /work/src
  OUT="$(run_deploy hand TSOLVE_SRC=/work/src)"
  OVERLAY_UPS="$(grep -c '^compose .*compose\.monitoring\.yml .* up ' /work/docker.log || true)"
  # the monitoring services the script started, sorted
  MON_UP="$(sed -n 's/^compose .*compose\.monitoring\.yml .* up .*--force-recreate .*--wait-timeout [0-9]* //p' /work/docker.log | tr ' ' '\n' | sort | tr '\n' ' ')"
  APPLIED="$(cat /work/state/MONITORING 2>/dev/null || true)"
}
ALL_MONITORING="alloy docker-socket-proxy grafana loki prometheus "
result() { # NAME PROBLEM
  if [[ -z "$2" ]]; then
    echo "ok   $1"
  else
    echo "FAIL $1:$2; log was:"
    echo "$OUT"
    FAILURES=$((FAILURES + 1))
  fi
}

monitoring_deploy ""
P=""
[[ "$MON_UP" == "$ALL_MONITORING" ]] || P+=" [started '$MON_UP']"
[[ "$APPLIED" == "$SHA" ]] || P+=" [recorded '$APPLIED']"
STEPS="$(sed -n 's/.* STEP //p' <<<"$OUT" | grep -nE '^(smoke: /api/v1/me|monitoring)$' | cut -d: -f2- | tr '\n' ',')"
[[ "$STEPS" == "smoke: /api/v1/me,monitoring," ]] || P+=" [steps '$STEPS']"
result "AC-010.13 with no applied commit recorded, the monitoring services are recreated after the smoke test" "$P"

touch /work/monitoring-changed
monitoring_deploy "$OLD"
rm -f /work/monitoring-changed
P=""
[[ "$MON_UP" == "$ALL_MONITORING" ]] || P+=" [started '$MON_UP']"
[[ "$APPLIED" == "$SHA" ]] || P+=" [recorded '$APPLIED']"
grep -qE -- " diff --quiet $OLD $SHA -- infra/compose\.monitoring\.yml infra/monitoring$" /work/git.log ||
  P+=" [does not compare exactly the monitoring files of the two commits: $(grep 'diff --quiet' /work/git.log)]"
result "AC-010.13 changed monitoring files are applied and the commit is recorded" "$P"

monitoring_deploy "$OLD"
P=""
[[ "$OVERLAY_UPS" == 0 ]] || P+=" [$OVERLAY_UPS starts with the overlay]"
[[ "$APPLIED" == "$OLD" ]] || P+=" [recorded '$APPLIED']"
grep -q "DEPLOYED $SHA" <<<"$OUT" || P+=" [not deployed]"
result "AC-010.13 a deploy that changes no monitoring file does not restart monitoring" "$P"

# failed_monitoring <file in /work that breaks it>: such a deploy fails at `monitoring`, the application stays deployed
failed_monitoring() {
  touch /work/monitoring-changed "/work/$1"
  monitoring_deploy "$OLD"
  rm -f /work/monitoring-changed "/work/$1"
  P=""
  [[ "$(cat /work/state/DEPLOYED 2>/dev/null)" == "$SHA" ]] || P+=" [the application is not recorded as deployed]"
  [[ -z "$APPLIED" ]] || P+=" [recorded '$APPLIED']"
  grep -q "FAILED at step 'monitoring'" <<<"$OUT" || P+=" [the run does not fail at step monitoring]"
}
failed_monitoring monitoring-broken
result "AC-010.14 monitoring that does not start fails the run, with the application still deployed" "$P"

# alloy and docker-socket-proxy have no health check, so `up --wait` accepts them while they restart in a loop
failed_monitoring monitoring-crashes
result "AC-010.14 a monitoring service that keeps restarting fails the run" "$P"

failed_monitoring monitoring-down
result "AC-010.14 a monitoring service that is not running fails the run" "$P"

failed_monitoring monitoring-missing
result "AC-010.14 a monitoring service without a container fails the run" "$P"

# `up` with no service name would recreate the whole stack, the database included
failed_monitoring no-monitors
[[ "$OVERLAY_UPS" == 0 ]] || P+=" [$OVERLAY_UPS starts with the overlay]"
result "AC-010.14 an overlay that adds no service starts nothing and fails the run" "$P"

if [[ "$FAILURES" -ne 0 ]]; then
  echo "deploy script: $FAILURES check(s) failed"
  exit 1
fi
echo "deploy script: all checks passed"
