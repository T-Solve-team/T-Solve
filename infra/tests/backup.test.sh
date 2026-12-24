#!/usr/bin/env bash
# KAN-272, STORY-014. Exercise the nightly job without Docker, credentials or a running stack.
set -euo pipefail
cd "$(dirname "$0")/../.."
script=infra/scripts/backup-db.sh
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
export PATH="$work:$PATH" MSYS_NO_PATHCONV=1
export TSOLVE_ENV_FILE="$work/settings" TSOLVE_COMPOSE_FILE="$work/compose.yml"
export LOG="$work/docker.log" A=11111111-1111-1111-1111-111111111111 B=22222222-2222-2222-2222-222222222222
unset BACKUP_DIR BACKUP_TEXTFILE_DIR RESTIC_PASSWORD BACKUP_R2_ENDPOINT BACKUP_R2_BUCKET \
  BACKUP_R2_ACCESS_KEY BACKUP_R2_SECRET_KEY REGISTRY_DB_NAME REGISTRY_DB_USER JOBS_DB_NAME \
  FILE_STORAGE_ACCESS_KEY FILE_STORAGE_SECRET_KEY FILE_STORAGE_BUCKET FILE_STORAGE_ENDPOINT KEYCLOAK_DB_NAME
dir="$work/backups"
metrics="$work/metrics/tsolve_backup.prom"
night="$dir/$(date -u +%F)"
touch "$TSOLVE_COMPOSE_FILE"
cat >"$TSOLVE_ENV_FILE" <<EOF
BACKUP_DIR=$dir
BACKUP_TEXTFILE_DIR=$work/metrics
REGISTRY_DB_NAME=registry_db
REGISTRY_DB_USER=registry_user
JOBS_DB_NAME=jobs_db
FILE_STORAGE_BUCKET=files
FILE_STORAGE_ENDPOINT=http://garage:3900
FILE_STORAGE_ACCESS_KEY=sentinel-garage-id
FILE_STORAGE_SECRET_KEY=sentinel-garage-key
RESTIC_PASSWORD=sentinel-restic
BACKUP_R2_ENDPOINT=https://example.invalid
BACKUP_R2_BUCKET=nightly
BACKUP_R2_ACCESS_KEY=sentinel-r2-id
BACKUP_R2_SECRET_KEY=sentinel-r2-key
CATALOG_SECRET_KEY=sentinel-catalog
DB_PASSWORD=sentinel-db
EOF

cat >"$work/docker" <<'STUB'
#!/usr/bin/env bash
set -eu
echo "$*" >>"$LOG"
case "$*" in
  "compose -f $TSOLVE_COMPOSE_FILE --env-file $TSOLVE_ENV_FILE exec -T db psql "*)
    [[ "$*" == *"registry_user"* && "$*" == *"registry_db"* && "$*" == *"db_name"* &&
       "$*" == *"workspace_id"* && "$*" == *"FROM tenant_workspace"* ]]
    [[ $FAIL != query ]] || exit 1
    printf '%s|alpha\n%s|beta\n' "$A" "$B" ;;
  "compose "*" exec -T db pg_dump -Fc "*)
    echo "dump ${!#}"
    # Interrupt the job itself: KILL skips its trap, TERM runs it.
    case $FAIL in kill) kill -KILL "$PPID"; exit 1 ;; term) kill -TERM "$PPID"; exit 1 ;; esac
    [[ $FAIL != "${!#}" ]] ;;
  "compose "*" ps -q garage") echo garage-id ;;
  "inspect "*"garage-id") echo staging_tsolve ;;
  # BUG-550: only this tag; "v1.70.3" does not exist on Docker Hub.
  "run "*" rclone/rclone:1.70.3 copy "*)
    [[ "$*" == *"--network staging_tsolve "* && "$*" == *"-e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY"* ]]
    [[ $AWS_ACCESS_KEY_ID == sentinel-garage-id && $AWS_SECRET_ACCESS_KEY == sentinel-garage-key ]]
    # Only the destination directory of this copy is mounted.
    argv="$*"
    dest=${argv#* -v }
    dest=${dest%%:/out *}
    [[ "$dest" == "$workdir/."*/objects/* && "${!#}" == /out ]]
    for id in "$A" "$B"; do
      if [[ "$*" == *":files/$id/ "* ]]; then
        echo "$id" >"$dest/object"
        [[ $FAIL != "$id" ]] || exit 1
        exit 0
      fi
    done
    exit 2 ;;
  "run "*"restic/restic:"*)
    # One host and one path, or restic groups every night apart and prunes nothing.
    [[ "$*" == *"--hostname tsolve-backup "* ]]
    [[ "$*" == *"-e RESTIC_PASSWORD"* && "$*" == *"-e RESTIC_REPOSITORY"* &&
       "$*" == *"-e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY"* ]]
    [[ $RESTIC_REPOSITORY == s3:https://example.invalid/nightly && $RESTIC_PASSWORD == sentinel-restic &&
       $AWS_ACCESS_KEY_ID == sentinel-r2-id && $AWS_SECRET_ACCESS_KEY == sentinel-r2-key ]]
    case "$*" in
      *" cat config") [[ $FAIL != auth ]] || exit 12; [[ -f "$LOG.init" ]] || exit 10 ;;
      *" init") touch "$LOG.init" ;;
      *" backup "*)
        argv="$*"
        src=${argv#* -v }
        src=${src%%:/backup:ro *}
        [[ "$src" == "$workdir/"* && -d "$src" && "${!#}" == /backup && $FAIL != upload ]]
        if [[ $FAIL == alpha ]]; then
          [[ ! -e "$src/alpha.dump" && -s "$src/beta.dump" && -s "$src/objects/$A/object" ]] || exit 1
        fi
        echo 'uploaded' >>"$LOG" ;;
      *" forget --tag complete --keep-daily 7 --keep-weekly 4 --prune" | *" forget --tag partial --keep-daily 7 --keep-weekly 4 --prune") ;;
      *) exit 2 ;;
    esac ;;
  *) exit 2 ;;
esac
STUB
chmod +x "$work/docker"

bad() { echo "FAIL $*" >&2; exit 1; }
run() {
  local status=0
  : >"$LOG"
  FAIL="$1" workdir="$dir" bash "$script" >"$work/out" 2>"$work/err" || status=$?
  if grep -Eiq 'sentinel-|redis' "$LOG" "$work/out" "$work/err"; then bad "secret or excluded service in $1"; fi
  if [[ $2 == 1 ]]; then
    [[ $status == 0 ]] || { cat "$work/err" >&2; bad "expected successful backup"; }
  else
    [[ $status != 0 ]] || bad "expected failure for $1"
    grep -Fq "$3" "$work/err" || bad "failure did not name $3"
  fi
  grep -qx "tsolve_backup_last_run_success $2" "$metrics" || bad "metric for $1"
  grep -Eq '^tsolve_backup_last_run_timestamp_seconds [1-9][0-9]+$' "$metrics" || bad "timestamp"
}
dumped() { grep -qx "dump $1" "$night/$1.dump" || bad "missing dump $1"; }
copied() { grep -qx "$1" "$night/objects/$1/object" || bad "missing prefix $1"; }
sent() { grep -qx uploaded "$LOG" || bad "no restic backup"; }

[[ -f $script ]] || bad "AC-014.1 missing nightly backup script"
grep -q ' rclone/rclone:1\.70\.3 ' "$script" || bad "BUG-550 the script must use an rclone image tag that exists"
old="$(date -u -d '7 days ago' +%F)"
keep="$(date -u -d '6 days ago' +%F)"
mkdir -p "$dir/$old" "$dir/$keep" "$dir/other"
run success 1
for db in registry_db jobs_db keycloak alpha beta; do dumped "$db"; done
copied "$A"
copied "$B"
sent
grep -q ' init$' "$LOG"
grep -q ' backup --tag complete /backup$' "$LOG" || bad "AC-014.1 complete night not tagged"
grep -q ' forget --tag complete --keep-daily 7 --keep-weekly 4 --prune$' "$LOG" || bad "AC-014.1 complete night not pruned"
if grep -q ' forget --tag partial ' "$LOG"; then bad "AC-014.1 complete night pruned partial snapshots"; fi
[[ ! -e "$dir/$old" && -d "$dir/$keep" && -d "$dir/other" ]]
echo "ok   AC-014.1 dumps with Keycloak's, prefixes, R2 initialization, upload, seven days and four weeks"
echo "ok   AC-014.2 successful run publishes 1 and timestamp"
if grep -riEq 'sentinel-|redis' "$dir" "$script"; then bad "key or excluded service"; fi
echo "ok   AC-014.3 no catalog key, Redis or secrets in argv and output"

run alpha 0 "backup: FAILED alpha"
sent
dumped alpha
if grep -q ' forget --tag complete ' "$LOG"; then bad "pruned complete snapshots after partial retry"; fi
echo "ok   AC-014.1 failed retry protects the earlier copy and sends fresh files only"

mv "$night" "$work/previous"
mkdir "$dir/$old"
run alpha 0 "backup: FAILED alpha"
grep -q ' backup --tag partial /backup$' "$LOG" || bad "AC-014.2 partial night not tagged"
grep -q ' forget --tag partial --keep-daily 7 --keep-weekly 4 --prune$' "$LOG" || bad "AC-014.2 partial night not pruned"
if grep -q ' forget --tag complete ' "$LOG"; then bad "AC-014.1 partial first run pruned complete snapshots"; fi
[[ -d "$dir/$old" ]] || bad "AC-014.1 partial night deleted a local folder"
[[ ! -e "$night/alpha.dump" ]]
dumped beta
dumped registry_db
dumped jobs_db
copied "$A"
copied "$B"
sent
if grep -q ' init$' "$LOG"; then bad "reinitialized existing repository"; fi
echo "ok   AC-014.2 EDGE_65 dump failure still sends all other files and publishes 0"

mv "$night" "$work/failed-dump"
run "$A" 0 "backup: FAILED $A/"
[[ ! -e "$night/objects/$A" ]]
copied "$B"
dumped alpha
dumped beta
sent
echo "ok   AC-014.2 EDGE_65 prefix failure leaves no partial or stale copy"

mv "$night" "$work/failed-prefix"
run query 0 "backup: FAILED Registry query"
dumped registry_db
dumped jobs_db
[[ ! -e "$night/alpha.dump" ]]
sent
echo "ok   AC-014.2 Registry failure still sends system databases"

echo 'KEYCLOAK_DB_NAME=sign_in' >>"$TSOLVE_ENV_FILE"
mv "$night" "$work/failed-query"
run sign_in 0 "backup: FAILED sign_in"
[[ ! -e "$night/sign_in.dump" ]]
dumped alpha
sent
sed -i '/^KEYCLOAK_DB_NAME=/d' "$TSOLVE_ENV_FILE"
echo "ok   AC-014.2 the Keycloak database has the name of the env file, and its failure is named"

run upload 0 "backup: FAILED restic backup"
if grep -q ' forget ' "$LOG"; then bad "AC-014.1 pruned after a failed upload"; fi
[[ -d "$dir/$old" ]] || bad "AC-014.1 failed upload deleted a local folder"
echo "ok   AC-014.1 partial night and failed upload keep complete snapshots and local folders"
run auth 0 "backup: FAILED restic"
if grep -q ' init$' "$LOG"; then bad "tried init on authentication failure"; fi
echo "ok   AC-014.2 restic failures publish 0 and cannot trigger reinitialization"

echo 'RESTIC_PASSWORD=' >>"$TSOLVE_ENV_FILE"
echo 'tsolve_backup_last_run_success 1' >"$metrics"
run missing 0 RESTIC_PASSWORD
[[ ! -s "$LOG" ]]
echo "ok   AC-014.2 missing required setting overwrites previous success"

echo 'tsolve_backup_last_run_success 1' >"$metrics"
TSOLVE_ENV_FILE="$work/missing" BACKUP_TEXTFILE_DIR="$work/metrics" run no-file 0 TSOLVE_ENV_FILE
[[ ! -s "$LOG" ]]
echo "ok   AC-014.2 unreadable env file publishes 0"

# A run that was killed leaves its folder; the next run removes it, but not one whose run is still going.
hidden() { find "$dir" -mindepth 1 -maxdepth 1 -name '.*' -type d | wc -l; }
echo 'RESTIC_PASSWORD=sentinel-restic' >>"$TSOLVE_ENV_FILE"
status=0
FAIL=kill workdir="$dir" bash "$script" >"$work/out" 2>"$work/err" || status=$?
[[ $status != 0 && $(hidden) -eq 1 ]] || bad "AC-014.1 the killed run left no folder to clean"
live="$dir/.$(date -u +%F).$$.live"
mkdir "$live"
run success 1
[[ -d $live ]] || bad "AC-014.1 removed the folder of a running backup"
rmdir "$live"
[[ $(hidden) -eq 0 ]] || bad "AC-014.1 an interrupted run's unencrypted folder is still there"
echo "ok   AC-014.1 the next run removes an interrupted run's folder, never a running one"

status=0
FAIL=term workdir="$dir" bash "$script" >"$work/out" 2>"$work/err" || status=$?
[[ $status != 0 && $(hidden) -eq 0 ]] || bad "AC-014.2 a stopped run left its folder"
grep -qx 'tsolve_backup_last_run_success 0' "$metrics" || bad "AC-014.2 a stopped run kept success 1"
echo "ok   AC-014.2 a stopped run publishes 0 and removes its folder"
