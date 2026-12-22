#!/usr/bin/env bash
# KAN-526, STORY-017. infra/ops/restore-workspace.sh without Docker, credentials or a running stack: a stub `docker`
# plays the ops profile, restic, the database container and rclone. OpsRunnerIT runs restore-database.sh on PostgreSQL.
set -euo pipefail
cd "$(dirname "$0")/../.."
script=infra/ops/restore-workspace.sh
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
export PATH="$work:$PATH" MSYS_NO_PATHCONV=1
export TSOLVE_ENV_FILE="$work/settings" TSOLVE_COMPOSE_FILE="$work/compose.yml" LOG="$work/docker.log"
export ID=11111111-1111-1111-1111-111111111111 SNAP=abcdef12
unset BACKUP_DIR DB_MIGRATION_USER RESTIC_PASSWORD BACKUP_R2_ENDPOINT BACKUP_R2_BUCKET BACKUP_R2_ACCESS_KEY \
  BACKUP_R2_SECRET_KEY FILE_STORAGE_ACCESS_KEY FILE_STORAGE_SECRET_KEY FILE_STORAGE_BUCKET FILE_STORAGE_ENDPOINT
mkdir "$work/backups"
touch "$TSOLVE_COMPOSE_FILE"
cat >"$TSOLVE_ENV_FILE" <<EOS
BACKUP_DIR=$work/backups
DB_MIGRATION_USER=owner_role
DB_MIGRATION_PASSWORD=sentinel-owner
FILE_STORAGE_BUCKET=files
FILE_STORAGE_ENDPOINT=http://garage:3900
FILE_STORAGE_ACCESS_KEY=sentinel-garage-id
FILE_STORAGE_SECRET_KEY=sentinel-garage-key
RESTIC_PASSWORD=sentinel-restic
BACKUP_R2_ENDPOINT=https://example.invalid
BACKUP_R2_BUCKET=nightly
BACKUP_R2_ACCESS_KEY=sentinel-r2-id
BACKUP_R2_SECRET_KEY=sentinel-r2-key
EOS

cat >"$work/docker" <<'STUB'
#!/usr/bin/env bash
set -eu
argv="$*"
case "$argv" in
  *" ops restore-preflight --site acme")
    echo preflight >>"$LOG"
    [[ $FAIL != active ]] || { echo "Refused: The Workspace is Active: suspend it first."; exit 1; }
    echo "INFO OpsRunner : RESTORE_TARGET $ID acme_db acme_user" ;;
  *" ops restore-finish "*)
    echo "finish ${argv#*restore-finish }" >>"$LOG"
    [[ $FAIL != audit ]] || { echo "The restore is done but not recorded in the Workspace's Audit Log."; exit 1; } ;;
  *" ps -q garage") echo garage-id ;;
  "inspect "*"garage-id") echo staging_tsolve ;;
  *" exec -T db bash -c "*" restore-database --check acme_db")
    echo "check acme_db" >>"$LOG"
    [[ $FAIL != olddb ]] || { echo "restore: Refused: the database acme_db_old exists." >&2; exit 1; } ;;
  *" exec -T db bash -c "*)
    echo "database ${*: -4} $(cat)" >>"$LOG"
    [[ $FAIL != database ]] ;;
  "run "*"restic/restic:"*)
    [[ $RESTIC_REPOSITORY == s3:https://example.invalid/nightly && $RESTIC_PASSWORD == sentinel-restic &&
       $AWS_ACCESS_KEY_ID == sentinel-r2-id && $AWS_SECRET_ACCESS_KEY == sentinel-r2-key ]]
    case "$argv" in
      *" snapshots --json $SNAP")
        [[ $FAIL != snapshot ]] || { echo '[]'; exit 0; }
        tag=complete
        [[ $FAIL != partial ]] || tag=partial
        echo '[{"time":"2026-12-20T02:03:04.5+07:00","tree":"x","tags":["'"$tag"'"]}]' ;;
      *" restore $SNAP --target /restore --include /backup/acme_db.dump --include /backup/objects/$ID")
        out=${argv#* -v }; out=${out%%:/restore *}
        mkdir -p "$out/backup/objects"
        [[ $FAIL == nofiles ]] || mkdir "$out/backup/objects/$ID"
        [[ $FAIL == nodump ]] || echo dump-bytes >"$out/backup/acme_db.dump" ;;
      *) exit 2 ;;
    esac ;;
  "run "*" rclone/rclone:1.70.3 sync "*) # the exact image: there is no v1.70.3 on Docker Hub
    [[ $argv == *"--network staging_tsolve "* && $argv == *"/backup/objects/$ID:/in:ro "* &&
       $argv == *" --backup-dir :s3:files/restore-old/$ID /in :s3:files/$ID/" &&
       $AWS_SECRET_ACCESS_KEY == sentinel-garage-key ]]
    echo files >>"$LOG"
    [[ $FAIL != files ]] ;;
  *) echo "unexpected: $argv" >&2; exit 2 ;;
esac
STUB
# Git Bash has no flock; the stub also plays a second run while the lock is held.
cat >"$work/flock" <<'STUB'
#!/usr/bin/env bash
[[ "$*" == "-n 9" && $FAIL != locked ]]
STUB
chmod +x "$work/docker" "$work/flock"

bad() { echo "FAIL $*" >&2; cat "$work/out" "$LOG" >&2; exit 1; }
run() { # run <failure> <expected status> <expected text> [arguments]
  local fail=$1 want=$2 text=$3 status=0
  shift 3
  if (( $# == 0 )); then set -- --site acme --snapshot "$SNAP" --consent-ref CASE-42; fi
  : >"$LOG"
  FAIL="$fail" bash "$script" "$@" >"$work/out" 2>&1 </dev/null || status=$?
  [[ $status == "$want" ]] || bad "$fail: exit $status, expected $want"
  grep -Fq -- "$text" "$work/out" || bad "$fail: no \"$text\""
  if grep -Eiq 'sentinel-|@' "$work/out" "$LOG"; then bad "$fail: a secret or an email was printed"; fi
}
kept() { find "$work/backups" -mindepth 1 -maxdepth 1 -name '.restore.*' | wc -l | tr -d ' '; }
unchanged() { ! grep -Eq '^(database|files|finish)' "$LOG" && [[ "$(kept)" == 0 ]] || bad "$1 changed something"; }

run none 0 "restore: done"
diff -u - "$LOG" <<EOS || bad "order or arguments"
preflight
check acme_db
database acme_db owner_role acme_user $ID dump-bytes
files
finish --site acme --snapshot-time 2026-12-20T02:03:04.5+07:00 --consent-ref CASE-42
EOS
[[ "$(kept)" == 0 ]] || bad "snapshot files left after success"
echo "ok   AC-017.1 AC-017.4 database, files, then finish with the snapshot time and the consent reference"

for consent in "" "  "; do
  run none 1 "consent reference" --site acme --snapshot "$SNAP" --consent-ref "$consent"
  [[ ! -s $LOG ]] || bad "a run without consent reached docker"
done
run none 1 "consent reference" --site acme --snapshot "$SNAP"
[[ ! -s $LOG ]] || bad "a run without consent reached docker"
echo "ok   AC-017.2 no consent reference: refused before anything runs"

run locked 1 "another restore is running"; unchanged locked
[[ ! -s $LOG ]] || bad "a second run reached docker"
run none 1 "not an email address" --site acme --snapshot "$SNAP" --consent-ref someone@example.invalid
[[ ! -s $LOG ]] || bad "a run with an email address as reference reached docker"
run olddb 1 "acme_db_old exists"; unchanged olddb
diff -u - "$LOG" <<EOS || bad "the old database must be refused before the download"
preflight
check acme_db
EOS
echo "ok   a second run, an email as reference or a kept old database: refused before the download"

run partial 0 "WARNING: the snapshot is tagged partial"
run none 0 "tagged complete"
! grep -q WARNING "$work/out" || bad "a complete snapshot warned"
echo "ok   the tag of the snapshot is printed, a partial one with a warning"

run active 1 "suspend it first"; unchanged active
run snapshot 1 "no snapshot with that id"; unchanged snapshot
run nodump 1 "no dump of this Workspace"; unchanged nodump
run nofiles 1 "no files folder"; unchanged nofiles
run none 1 "must be a snapshot id" --site acme --snapshot latest --consent-ref CASE-42; unchanged latest
run none 2 "Usage" --site acme --password x; unchanged usage
echo "ok   AC-017.3 Active, unknown snapshot, no dump or no files folder: refused, nothing changed"

run database 1 "FAILED at step: database"
! grep -Eq '^(files|finish)' "$LOG" || bad "went on after a failed database step"
! grep -q 'still Suspended' "$work/out" || bad "stated a status that was not read"
grep -q 'refused because acme_db_old exists' "$work/out" || bad "a swap that did happen is not mentioned"
run files 1 "FAILED at step: files"
grep -q 'go back first' "$work/out" || bad "no way back named after the database was replaced"
! grep -q '^finish' "$LOG" || bad "went on after a failed files step"
run audit 1 "done but not recorded"
[[ "$(kept)" == 3 ]] || bad "the snapshot files were not kept"
echo "ok   AC-017.5 AC-017.6 a failure names its step, keeps the files and exits non-zero"
runbook=docs/runbooks/restore-workspace.md
for text in "**only** way to restore one Workspace in" "AC-017.7" "**Active Admin of that Workspace**" \
  "written answer" "**consent reference**"; do
  grep -Fq -- "$text" "$runbook" || { echo "FAIL AC-017.7 the runbook lacks \"$text\"" >&2; exit 1; }
done
echo "ok   AC-017.7 the runbook names the Active Admin, the written answer and the consent reference, and is the only way"
echo "ok   AC-017.8 no password, key or email in the output or the arguments"

# The runbook's own storage commands: an empty id or bucket must not reach rclone (every company's saved files).
grep -q 'rclone/rclone:1\.70\.3' "$runbook" || { echo "FAIL AC-017.6 the runbook lacks the rclone image" >&2; exit 1; }
commands="$(grep -E '^storage (move|purge) ' "$runbook")"
[[ $(wc -l <<<"$commands") == 2 ]] || { echo "FAIL AC-017.6 expected storage move and purge" >&2; exit 1; }
while read -r line; do
  for empty in id bucket; do
    ran="$(bucket=files id=$ID; printf -v "$empty" '%s' ''; storage() { echo ran; }; eval "$line" 2>/dev/null)" || true
    [[ -z $ran ]] || { echo "FAIL AC-017.6 an empty $empty reaches: $line" >&2; exit 1; }
  done
done <<<"$commands"
echo "ok   AC-017.6 the runbook's storage commands stop on an empty id or bucket"
