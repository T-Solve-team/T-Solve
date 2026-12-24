#!/usr/bin/env bash
# Nightly PostgreSQL and Garage backup (STORY-014). Run through tsolve-backup.service.
set -euo pipefail
umask 077

failures=()
failed() {
    echo "backup: FAILED $1" >&2
    failures+=("$1")
}

finish() {
    local status=$? success=0 tmp
    # An unpublished folder holds unencrypted dumps.
    if [[ -n ${night:-} && $night != "$target" ]]; then
        rm -rf -- "$night" || failed "cleanup"
    fi
    if (( ${#failures[@]} )); then
        echo "backup: failures: ${failures[*]}" >&2
        status=1
    elif (( status == 0 )); then
        success=1
    fi
    local dir="${BACKUP_TEXTFILE_DIR:-/srv/tsolve/staging/backup-metrics}"
    mkdir -p "$dir" && chmod 755 "$dir" # Alloy may read as a non-root user
    tmp="$(mktemp "$dir/.backup.XXXXXX")"
    printf 'tsolve_backup_last_run_success %s\ntsolve_backup_last_run_timestamp_seconds %s\n' \
        "$success" "$(date +%s)" >"$tmp"
    chmod 644 "$tmp"
    mv -f "$tmp" "$dir/tsolve_backup.prom"
    exit "$status"
}
trap finish EXIT
trap 'exit 1' HUP INT TERM

root="$(cd "$(dirname "$0")/../.." && pwd)"
export TSOLVE_ENV_FILE="${TSOLVE_ENV_FILE:-/srv/tsolve/staging/.env}"
compose=(docker compose -f "${TSOLVE_COMPOSE_FILE:-$root/infra/compose.staging.yml}" --env-file "$TSOLVE_ENV_FILE")
if [[ ! -r "$TSOLVE_ENV_FILE" ]]; then
    echo "backup: cannot read TSOLVE_ENV_FILE at $TSOLVE_ENV_FILE" >&2
    exit 1
fi

# Read only named settings, without sourcing the server's env file.
pick() {
    local name=$1 line
    [[ -z ${!name:-} ]] || return 0
    line="$(grep "^$name=" "$TSOLVE_ENV_FILE" | tail -n 1 || true)"
    line="${line#*=}"
    line="${line%$'\r'}"
    line="${line%\"}"; line="${line#\"}"; line="${line%\'}"; line="${line#\'}"
    printf -v "$name" '%s' "$line"
}
pick BACKUP_TEXTFILE_DIR
pick BACKUP_DIR
pick KEYCLOAK_DB_NAME
: "${KEYCLOAK_DB_NAME:=keycloak}" # the default of the Compose file
: "${BACKUP_DIR:=/srv/tsolve/staging/backups}"
for key in REGISTRY_DB_NAME REGISTRY_DB_USER JOBS_DB_NAME FILE_STORAGE_ENDPOINT FILE_STORAGE_BUCKET \
    FILE_STORAGE_ACCESS_KEY FILE_STORAGE_SECRET_KEY RESTIC_PASSWORD BACKUP_R2_ENDPOINT BACKUP_R2_BUCKET \
    BACKUP_R2_ACCESS_KEY BACKUP_R2_SECRET_KEY; do
    pick "$key"
    value="${!key}"
    if [[ -z "${value//[[:space:]]/}" ]]; then
        echo "backup: $key is not set (or empty)" >&2
        exit 1
    fi
done

[[ "$BACKUP_DIR" == /* && "$BACKUP_DIR" != / ]] || { echo "backup: invalid BACKUP_DIR" >&2; exit 1; }
today="$(date -u +%F)"
target="$BACKUP_DIR/$today"
mkdir -p "$BACKUP_DIR"
# A killed run cannot clean up. Its folder name holds its process id, so a run that is still going is left alone.
for path in "$BACKUP_DIR"/.????-??-??.*; do
    pid="${path##*/}"; pid="${pid#.*.}"; pid="${pid%%.*}"
    if [[ -d $path && $pid =~ ^[0-9]+$ ]] && ! kill -0 "$pid" 2>/dev/null; then
        rm -rf -- "$path" || echo "backup: cannot remove leftover $path" >&2
    fi
done
# Build retries separately. Never send stale files or discard a previous night on startup.
night="$(mktemp -d "$BACKUP_DIR/.$today.$$.XXXXXX")"
mkdir "$night/objects"

dump() {
    local db=$1
    if [[ ! $db =~ ^[a-zA-Z0-9_][a-zA-Z0-9_-]*$ ]]; then
        failed "$db"
    elif ! "${compose[@]}" exec -T db pg_dump -Fc -U postgres -d "$db" >"$night/$db.dump" ||
        [[ ! -s "$night/$db.dump" ]]; then
        failed "$db"
        rm -f -- "$night/$db.dump"
    fi
}

copy_prefix() {
    local id=$1 dest="$night/objects/$1"
    if [[ ! $id =~ ^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$ ]]; then
        failed "$id/"
    elif [[ -z $network ]] || ! mkdir "$dest" ||
        ! AWS_ACCESS_KEY_ID="$FILE_STORAGE_ACCESS_KEY" AWS_SECRET_ACCESS_KEY="$FILE_STORAGE_SECRET_KEY" \
        docker run --rm --network "$network" --user "$(id -u):$(id -g)" -v "$dest:/out" \
            -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY rclone/rclone:1.70.3 copy \
            --s3-provider Other --s3-env-auth --s3-region garage --s3-endpoint "$FILE_STORAGE_ENDPOINT" \
            ":s3:$FILE_STORAGE_BUCKET/$id/" /out; then
        failed "$id/"
        rm -rf -- "$dest"
    fi
}

dump "$REGISTRY_DB_NAME"
dump "$JOBS_DB_NAME"
# Accounts, Organizations and the Google clients. Without it nobody can sign in after the server is lost.
dump "$KEYCLOAK_DB_NAME"
if rows="$("${compose[@]}" exec -T db psql -X -v ON_ERROR_STOP=1 -U "$REGISTRY_DB_USER" \
    -d "$REGISTRY_DB_NAME" -Atq -F '|' -c 'SELECT workspace_id, db_name FROM tenant_workspace ORDER BY workspace_id')"; then
    # Garage is attached only to the project's tsolve network.
    garage="$("${compose[@]}" ps -q garage)" || garage=""
    network="$(docker inspect -f '{{range $name, $_ := .NetworkSettings.Networks}}{{$name}}{{end}}' "$garage")" || network=""
    while IFS='|' read -r id db; do
        [[ -n $id || -n $db ]] || continue
        dump "${db%$'\r'}" </dev/null
        copy_prefix "$id" </dev/null
    done <<<"$rows"
else
    failed "Registry query"
fi

# Publish even a partial first run. A failed retry still goes to R2, but keep the earlier local copy.
if [[ ! -e $target ]] || (( ${#failures[@]} == 0 )); then
    if [[ -d $target ]]; then rm -rf -- "$target"; fi
    mv -T -- "$night" "$target"
    night=$target
fi

# Stable host and path keep all nights in one restic retention group.
export RESTIC_REPOSITORY="s3:${BACKUP_R2_ENDPOINT%/}/$BACKUP_R2_BUCKET" RESTIC_PASSWORD
restic() {
    AWS_ACCESS_KEY_ID="$BACKUP_R2_ACCESS_KEY" AWS_SECRET_ACCESS_KEY="$BACKUP_R2_SECRET_KEY" \
        docker run --rm --hostname tsolve-backup -v "$night:/backup:ro" \
        -e RESTIC_REPOSITORY -e RESTIC_PASSWORD -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY \
        restic/restic:0.18.1 "$@"
}

# Only exit 10 means the repository is missing. Never init on a bad password or network error.
repo_status=0
restic cat config >/dev/null || repo_status=$?
if (( repo_status == 10 )); then
    restic init || failed "restic init"
elif (( repo_status != 0 )); then
    failed "restic cat config"
fi
# Each tag is kept and pruned on its own, so failed nights never push out a complete snapshot.
tag=complete
if (( ${#failures[@]} )); then tag=partial; fi
uploaded=0
if restic backup --tag "$tag" /backup; then
    uploaded=1
    restic forget --tag "$tag" --keep-daily 7 --keep-weekly 4 --prune || failed "restic forget"
else
    failed "restic backup"
fi

# Local folders go only after a complete night that reached R2.
if [[ $tag == complete ]] && (( uploaded )); then
    oldest="$(date -u -d "$today -6 days" +%F)"
    for path in "$BACKUP_DIR"/????-??-??; do
        day="${path##*/}"
        if [[ -d $path && $day =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ && $day < $oldest ]]; then
            rm -rf -- "$path" || failed "retention $day"
        fi
    done
fi
