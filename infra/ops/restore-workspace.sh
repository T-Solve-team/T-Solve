#!/usr/bin/env bash
# Restores one Suspended Workspace from a nightly snapshot, with its Admin's consent (STORY-017). Read
# docs/runbooks/restore-workspace.md first: it replaces the Workspace's database and files.
#
#   infra/ops/restore-workspace.sh --site <site name> --snapshot <restic snapshot id> --consent-ref <reference>
#
# Runs on the application VPS as the user of the nightly backup. Prints no password, key or email address.
set -euo pipefail
umask 077

usage="Usage: restore-workspace.sh --site <site name> --snapshot <snapshot id> --consent-ref <reference>"
refuse() {
    echo "restore: Refused: $1 Nothing was changed." >&2
    exit 1
}

site="" snapshot="" consent=""
while (( $# )); do
    if (( $# < 2 )); then echo "$usage" >&2; exit 2; fi
    case "$1" in
        --site) site=$2 ;;
        --snapshot) snapshot=$2 ;;
        --consent-ref) consent=$2 ;;
        *) echo "$usage" >&2; exit 2 ;;
    esac
    shift 2
done
[[ -n "${consent//[[:space:]]/}" ]] || refuse "the consent reference (--consent-ref) is required."
[[ $consent != *@* ]] || refuse "the consent reference is the id of a record, not an email address."
[[ -n $site ]] || refuse "the site name (--site) is required."
[[ $snapshot =~ ^[0-9a-f]{8,64}$ ]] || refuse "--snapshot must be a snapshot id, as restic prints it."

root="$(cd "$(dirname "$0")/../.." && pwd)"
export TSOLVE_ENV_FILE="${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}"
compose=(docker compose -f "${TSOLVE_COMPOSE_FILE:-$root/infra/compose.staging.yml}" --env-file "$TSOLVE_ENV_FILE")
[[ -r $TSOLVE_ENV_FILE ]] || refuse "cannot read TSOLVE_ENV_FILE at $TSOLVE_ENV_FILE."

# Read only named settings, without sourcing the server's env file (as backup-db.sh).
pick() {
    local name=$1 line
    [[ -z ${!name:-} ]] || return 0
    line="$(grep "^$name=" "$TSOLVE_ENV_FILE" | tail -n 1 || true)"
    line="${line#*=}"
    line="${line%$'\r'}"
    line="${line%\"}"; line="${line#\"}"; line="${line%\'}"; line="${line#\'}"
    printf -v "$name" '%s' "$line"
}
pick BACKUP_DIR
: "${BACKUP_DIR:=/srv/tsolve/staging/backups}"
for key in DB_MIGRATION_USER FILE_STORAGE_ENDPOINT FILE_STORAGE_BUCKET FILE_STORAGE_ACCESS_KEY \
    FILE_STORAGE_SECRET_KEY RESTIC_PASSWORD BACKUP_R2_ENDPOINT BACKUP_R2_BUCKET BACKUP_R2_ACCESS_KEY \
    BACKUP_R2_SECRET_KEY; do
    pick "$key"
    [[ -n "${!key//[[:space:]]/}" ]] || refuse "$key is not set (or empty)."
done
# Two restores at once would mix their states.
exec 9>"$BACKUP_DIR/.restore-lock"
flock -n 9 || refuse "another restore is running."

# 1. Known and Suspended: the backend says so, and names the database.
status=0
answer="$("$root/infra/ops/workspace.sh" restore-preflight --site "$site" </dev/null)" || status=$?
printf '%s\n' "$answer"
(( status == 0 )) || refuse "the check of the Workspace did not pass (see above)."
read -r _ id db runtime < <(grep -oE 'RESTORE_TARGET .*' <<<"$answer" | tr -d '\r') || true
[[ ${id:-} =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ &&
    ${db:-} =~ ^[A-Za-z0-9_][A-Za-z0-9_-]*$ && ${runtime:-} =~ ^[A-Za-z0-9_][A-Za-z0-9_-]*$ ]] ||
    refuse "the check of the Workspace returned no database."
database_script="$(cat "$root/infra/ops/restore-database.sh")"
"${compose[@]}" exec -T db bash -c "$database_script" restore-database --check "$db" </dev/null ||
    refuse "the check of the databases did not pass (see above)."

# 2. The snapshot's dump and files of this Workspace alone.
work="$(mktemp -d "$BACKUP_DIR/.restore.XXXXXX")"
step="download of the snapshot"
changed=0
replaced=0
finish() {
    local status=$?
    if (( status == 0 )) || (( changed == 0 )); then
        rm -rf -- "$work"
    else
        echo "restore: FAILED at step: $step. Do not reactivate the Workspace." >&2
        echo "restore: the files of the snapshot are kept in $work." >&2
        if (( replaced )); then
            echo "restore: the database is already replaced: go back first, as the runbook says, then run again." >&2
        else
            echo "restore: run the same command again. If it is refused because ${db}_old exists, the database" \
                "was replaced: go back, as the runbook says." >&2
        fi
    fi
    exit "$status"
}
trap finish EXIT
trap 'exit 1' HUP INT TERM

export RESTIC_REPOSITORY="s3:${BACKUP_R2_ENDPOINT%/}/$BACKUP_R2_BUCKET" RESTIC_PASSWORD
restic() {
    AWS_ACCESS_KEY_ID="$BACKUP_R2_ACCESS_KEY" AWS_SECRET_ACCESS_KEY="$BACKUP_R2_SECRET_KEY" \
        docker run --rm --user "$(id -u):$(id -g)" -v "$work:/restore" \
        -e RESTIC_REPOSITORY -e RESTIC_PASSWORD -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY \
        restic/restic:0.18.1 --no-cache "$@" </dev/null
}
details="$(restic snapshots --json "$snapshot")" || refuse "the snapshot could not be read."
taken="$(grep -oE '"time":"[^"]+"' <<<"$details" | head -n 1 | cut -d'"' -f4 || true)"
[[ -n $taken ]] || refuse "there is no snapshot with that id."
tag="$(grep -oE '"tags":\["[^]]*\]' <<<"$details" | head -n 1 | cut -d: -f2 | tr -d '[]"' || true)"
restic restore "$snapshot" --target /restore --include "/backup/$db.dump" --include "/backup/objects/$id" ||
    refuse "the snapshot could not be downloaded."
[[ -s "$work/backup/$db.dump" ]] || refuse "the snapshot holds no dump of this Workspace."
# The nightly job leaves the folder out when its copy failed; an empty prefix has an empty folder.
[[ -d "$work/backup/objects/$id" ]] || refuse "the snapshot holds no files folder of this Workspace."
garage="$("${compose[@]}" ps -q garage)" || garage=""
network="$(docker inspect -f '{{range $name, $_ := .NetworkSettings.Networks}}{{$name}}{{end}}' "$garage")" || network=""
[[ -n $network ]] || refuse "the garage service is not running."

echo "restore: the snapshot of $taken is tagged ${tag:-nothing}"
[[ $tag == complete ]] ||
    echo "restore: WARNING: the snapshot is tagged ${tag:-nothing}: another part of that night's backup failed." \
        "The dump and the files folder of this Workspace are in it."

# 3. From here on the Workspace changes.
changed=1
step="database"
echo "restore: replacing the database of $site with the snapshot of $taken"
"${compose[@]}" exec -T db bash -c "$database_script" restore-database \
    "$db" "$DB_MIGRATION_USER" "$runtime" "$id" <"$work/backup/$db.dump"
replaced=1

step="files"
echo "restore: replacing the files of $site"
AWS_ACCESS_KEY_ID="$FILE_STORAGE_ACCESS_KEY" AWS_SECRET_ACCESS_KEY="$FILE_STORAGE_SECRET_KEY" \
    docker run --rm --network "$network" --user "$(id -u):$(id -g)" -v "$work/backup/objects/$id:/in:ro" \
    -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY rclone/rclone:1.70.3 sync \
    --s3-provider Other --s3-env-auth --s3-region garage --s3-endpoint "$FILE_STORAGE_ENDPOINT" \
    --backup-dir ":s3:$FILE_STORAGE_BUCKET/restore-old/$id" /in ":s3:$FILE_STORAGE_BUCKET/$id/" </dev/null

step="migration, identity check and audit entries (see the message above)"
"$root/infra/ops/workspace.sh" restore-finish --site "$site" --snapshot-time "$taken" --consent-ref "$consent" </dev/null
echo "restore: done. Check the Workspace, then reactivate it as the runbook says."
echo "restore: the earlier database ${db}_old and the earlier files under restore-old/$id stay until the Admin has checked."
