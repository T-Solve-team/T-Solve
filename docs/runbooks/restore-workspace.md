# Restore one Workspace from a nightly backup

Use this when a company asks to go back to an earlier night. It is the **only** way to restore one Workspace in
production (platform STORY-017, AC-017.7). The drill that restores a production Workspace on staging, and the
recovery of a whole server, are in [infra/RESTORE.md](../../infra/RESTORE.md).

**What it does:** the database and the files of that Workspace become those of the snapshot. Everything the company
did after the snapshot is no longer there. The database and files from before the restore are kept until you delete
them (step 5). No other Workspace changes, and the Workspace stays Suspended until you reactivate it.

## 1. Get the written consent

1. Write to an **Active Admin of that Workspace**, at the address of their T-Solve Account. Name the site, the time of
   the snapshot, and say:
   - all later work is lost;
   - Accounts and roles that were removed or deactivated after the snapshot come back, and the Admin must check them
     before users return;
   - jobs that were queued before the restore can still run later against the older data.
2. Wait for the written answer of that Admin. A chat message from somebody else, or a phone call, is no consent.
3. File the answer where the operators keep support cases. The **consent reference** is the id of that record, such as
   `CASE-2026-014`. Use an id, never an email address or the text of the answer: the reference is written into the
   company's own Audit Log. The script refuses a value with an at sign.

## 2. Choose the snapshot

On the application VPS, as `deploy`, in `/srv/tsolve/src`, in a **fresh shell** (a variable already set in the shell
wins over the env file). The first line is for the server you are on:

```bash
export TSOLVE_ENV_FILE=/srv/tsolve/production/.env   # on staging: /srv/tsolve/staging/.env
setting() { grep "^$1=" "$TSOLVE_ENV_FILE" | tail -n 1 | cut -d= -f2- | tr -d "\r\"'"; }
dc() { docker compose -f infra/compose.staging.yml --env-file "$TSOLVE_ENV_FILE" "$@"; }
```

List the snapshots with their time and tag (`complete` or `partial`):

```bash
RESTIC_PASSWORD="$(setting RESTIC_PASSWORD)" \
AWS_ACCESS_KEY_ID="$(setting BACKUP_R2_ACCESS_KEY)" AWS_SECRET_ACCESS_KEY="$(setting BACKUP_R2_SECRET_KEY)" \
RESTIC_REPOSITORY="s3:$(setting BACKUP_R2_ENDPOINT)/$(setting BACKUP_R2_BUCKET)" \
docker run --rm -e RESTIC_PASSWORD -e RESTIC_REPOSITORY -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY \
    restic/restic:0.18.1 --no-cache snapshots
```

The nightly job names a failure by database name or Workspace id, not by site name. Find both for the site:

```bash
dc exec -T db bash -c 'psql -U postgres -d "$REGISTRY_DB_NAME" -c \
    "SELECT site_name, workspace_id, db_name, status FROM tenant_workspace ORDER BY site_name"'
sudo journalctl -u tsolve-backup.service --since '8 days ago' | grep -E 'snapshot .* saved|FAILED'
```

Do not use a night whose job reported `FAILED` for this database or id. A `partial` snapshot is allowed: something
else failed that night. The script warns, and refuses if this Workspace's own dump or files folder is missing.

## 3. Suspend and restore

Do not start around 02:00, when the nightly backup runs: a backup taken during a restore can mix the two states.

```bash
infra/ops/workspace.sh suspend --site <site name>
infra/ops/restore-workspace.sh --site <site name> --snapshot <snapshot id> --consent-ref <reference>
```

You can also suspend the Workspace in the Platform Console. Keep it Suspended until step 4.

The disk needs free space for the dump, the files and a second copy of the database, and the file storage for the
replaced files. The script writes `WORKSPACE_RESTORED` into the Workspace's Audit Log and one entry into the Operator
Audit.

## 4. Reactivate

When the script ends with `restore: done`, reactivate the Workspace and ask the Admin to check it. The Admin sees the
restore in the Audit Log screen, with the snapshot time and the consent reference.

```bash
infra/ops/workspace.sh reactivate --site <site name>
```

## 5. The old database

A restore keeps what it replaced: the database `<db_name>_old` (closed to connections) and the replaced or removed
files under `restore-old/<workspace id>` in the file bucket. While `<db_name>_old` exists, the script refuses to
restore this Workspace again, because that database can be the only copy of the real data. Nothing deletes it
automatically.

Suspend the Workspace, then define these helpers (after the lines of step 2), with the values from the Registry query:

```bash
db=<db_name>
id=<workspace id>
psql_db() { dc exec -T db psql -X -v ON_ERROR_STOP=1 -U postgres -d postgres \
    -v db="$db" -v old="${db}_old" -v bad="${db}_bad"; }
storage() { # rclone on the file storage
    network="$(docker inspect -f '{{range $n, $_ := .NetworkSettings.Networks}}{{$n}}{{end}}' "$(dc ps -q garage)")"
    AWS_ACCESS_KEY_ID="$(setting FILE_STORAGE_ACCESS_KEY)" AWS_SECRET_ACCESS_KEY="$(setting FILE_STORAGE_SECRET_KEY)" \
        docker run --rm --network "$network" -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY rclone/rclone:v1.70.3 \
        "$@" --s3-provider Other --s3-env-auth --s3-region garage --s3-endpoint "$(setting FILE_STORAGE_ENDPOINT)"
}
bucket="$(setting FILE_STORAGE_BUCKET)"
```

**Go back to the state before the restore** (a restore that failed after the database step, or the wrong night). The
database first, then the files:

```bash
psql_db <<'SQL' # way-back
ALTER DATABASE :"db" WITH ALLOW_CONNECTIONS false;
SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = :'db';
BEGIN;
ALTER DATABASE :"db" RENAME TO :"bad";
ALTER DATABASE :"old" RENAME TO :"db";
COMMIT;
ALTER DATABASE :"db" WITH ALLOW_CONNECTIONS true;
DROP DATABASE :"bad" WITH (FORCE);
SQL
storage move ":s3:$bucket/restore-old/$id" ":s3:$bucket/$id"
```

If the block stops at a rename, both databases are still there; run the block again. Files that only the snapshot had
stay in the storage and do no harm. Then run step 3 again, or reactivate if you give the restore up.

**Delete the old database and files**, only after the Admin has checked the result:

```bash
psql_db <<'SQL' # delete-old
DROP DATABASE :"old";
SQL
storage purge ":s3:$bucket/restore-old/$id"
```

`storage purge` can say `directory not found` when the restore replaced no file; that is fine.

## When it stops

| Message | Meaning | What to do |
|---|---|---|
| `Refused: … Nothing was changed.` | The input, the Workspace or the snapshot does not fit | Correct what it names and run it again |
| `Refused: the database … exists` | An earlier restore of this Workspace was not cleaned up | Step 5: go back if that restore failed; delete if the Admin has checked it |
| `Refused: another restore is running` | A second run | Wait for the first one |
| `Refused at the swap: the Workspace is …` | Somebody reactivated it during the restore; the live database was not replaced | Suspend it and run the same command again |
| `FAILED at step: database` | The database was not replaced | Keep it Suspended, fix the cause and run the same command again |
| `FAILED at step: files` or `… migration, identity check and audit entries` | The database is already the snapshot's | Keep it Suspended, fix the cause, **go back** (step 5), then run the same command again |
| `The restore is done but not recorded …` | The Audit Log entry is missing | Do not reactivate. Fix the cause, go back (step 5), run again, so that the entry exists |
| `The action is not in the Operator Audit` | Only the operators' own entry is missing | Do not reactivate. Fix the Registry database, go back (step 5), run again |
| `… still refuses connections` | The script could not reopen the database | `psql_db <<<'ALTER DATABASE :"db" WITH ALLOW_CONNECTIONS true;'` (helpers of step 5) |

A failed or interrupted run leaves the snapshot files, with the unencrypted dump, in `.restore.*` folders under
`BACKUP_DIR`. After the restore has succeeded, list and delete **all** of them:

```bash
backups="$(setting BACKUP_DIR)"
backups="${backups:-/srv/tsolve/staging/backups}"
ls -ld "$backups"/.restore.*
rm -rf -- "$backups"/.restore.*
```
