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
  FILE_STORAGE_ACCESS_KEY FILE_STORAGE_SECRET_KEY FILE_STORAGE_BUCKET FILE_STORAGE_ENDPOINT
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
    [[ $FAIL != "${!#}" ]] ;;
  "compose "*" ps -q garage") echo garage-id ;;
  "inspect "*"garage-id") echo staging_tsolve ;;
  "run "*"rclone/rclone:v"*" copy "*)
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
      *" forget --keep-daily 7 --prune") ;;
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
old="$(date -u -d '7 days ago' +%F)"
keep="$(date -u -d '6 days ago' +%F)"
mkdir -p "$dir/$old" "$dir/$keep" "$dir/other"
run success 1
for db in registry_db jobs_db alpha beta; do dumped "$db"; done
copied "$A"
copied "$B"
sent
grep -q ' init$' "$LOG"
grep -q ' forget --keep-daily 7 --prune$' "$LOG"
[[ ! -e "$dir/$old" && -d "$dir/$keep" && -d "$dir/other" ]]
echo "ok   AC-014.1 dumps, prefixes, R2 initialization, upload and seven-day retention"
echo "ok   AC-014.2 successful run publishes 1 and timestamp"
if grep -riEq 'sentinel-|redis' "$dir" "$script"; then bad "key or excluded service"; fi
echo "ok   AC-014.3 no catalog key, Redis or secrets in argv and output"

run alpha 0 "backup: FAILED alpha"
sent
dumped alpha
if grep -q ' forget ' "$LOG"; then bad "pruned after partial retry"; fi
echo "ok   AC-014.1 failed retry protects the earlier copy and sends fresh files only"

mv "$night" "$work/previous"
run alpha 0 "backup: FAILED alpha"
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

run upload 0 "backup: FAILED restic backup"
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
