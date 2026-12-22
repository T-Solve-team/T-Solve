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
   company's own Audit Log. The script refuses a value with an at sign. Use a new reference for every restore.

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

Define these helpers (after the lines of step 2), with the values from the Registry query:

```bash
db=<db_name>
id=<workspace id>
psql_db() { dc exec -T db psql -X -v ON_ERROR_STOP=1 -U postgres -d postgres \
    -v db="${db:?}" -v old="${db}_old" -v bad="${db}_bad" "$@"; }
storage() { # rclone on the file storage
    network="$(docker inspect -f '{{range $n, $_ := .NetworkSettings.Networks}}{{$n}}{{end}}' "$(dc ps -q garage)")"
    AWS_ACCESS_KEY_ID="$(setting FILE_STORAGE_ACCESS_KEY)" AWS_SECRET_ACCESS_KEY="$(setting FILE_STORAGE_SECRET_KEY)" \
        docker run --rm --network "$network" -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY rclone/rclone:1.70.3 \
        "$@" --s3-provider Other --s3-env-auth --s3-region garage --s3-endpoint "$(setting FILE_STORAGE_ENDPOINT)"
}
bucket="$(setting FILE_STORAGE_BUCKET)"
```

**Go back to the state before the restore** (a restore that failed after the database step, or the wrong night).
Suspend the Workspace first (`infra/ops/workspace.sh suspend --site <site name>`). The database first, then the files:

```bash
psql_db <<'SQL' # way-back
BEGIN;
SET LOCAL lock_timeout = '10s';
SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = :'db';
ALTER DATABASE :"db" RENAME TO :"bad";
ALTER DATABASE :"old" WITH ALLOW_CONNECTIONS true;
ALTER DATABASE :"old" RENAME TO :"db";
COMMIT;
DROP DATABASE :"bad" WITH (FORCE);
SQL
storage move ":s3:${bucket:?}/restore-old/${id:?}" ":s3:$bucket/$id"
```

The renames are one transaction: if one fails, no database changed (the files may already be back), so fix the cause
and paste the block again. Pasted again after it worked, it stops with `does not exist` and changes nothing. If only the `DROP` failed, run
`psql_db <<<'DROP DATABASE :"bad" WITH (FORCE);'`. `storage move` can say `directory not found` when the restore
replaced no file or the files are already back; that is fine. Files that only the snapshot had stay in the storage
after going back: they count in the storage gauge, go into the backups and can be files a user had deleted.

**Then** either run step 3 again (no restart needed), or give the restore up. Only to give it up, **restart the
backend** first: its start migrates every Workspace database, and the one you went back to can be behind after a deploy.
Every company is offline until it is healthy again:

```bash
dc restart backend
dc ps backend   # repeat until STATUS says (healthy)
```

When it is healthy, reactivate the Workspace.

**Delete the old database and files**, only after the Admin has checked the result. The block first looks for the
`WORKSPACE_RESTORED` entry of this restore in the live database. `division by zero` means there is none: nothing is
deleted, and `<db_name>_old` can be the only copy of the data.

```bash
ref=<consent reference of this restore>
psql_db -v ref="${ref:?}" <<'SQL' && # delete-old
\connect :"db"
SELECT 1 / (count(*) > 0)::int AS restore_recorded FROM audit_log_entry
WHERE action = 'WORKSPACE_RESTORED' AND details ->> 'consentRef' = :'ref';
\connect postgres
DROP DATABASE :"old";
SQL
storage purge ":s3:${bucket:?}/restore-old/${id:?}"
```

`storage purge` can say `directory not found` when the restore replaced no file; that is fine. If only `storage purge`
failed, run that line alone.

## When it stops

| Message | Meaning | What to do |
|---|---|---|
| `Refused: … Nothing was changed.` | The input, the Workspace or the snapshot does not fit | Correct what it names and run it again |
| `Refused: the database … exists` | An earlier restore of this Workspace was not cleaned up | Step 5: go back if that restore failed; delete if the Admin has checked it |
| `Refused: another restore is running` | A second run | Wait for the first one |
| `Refused at the swap: the Workspace is …` | Somebody reactivated it during the restore; the live database was not replaced | Suspend it and run the same command again |
| `canceling statement due to lock timeout` | Another session held the Workspace's Registry row; the live database was not replaced | Run the same command again |
| `FAILED at step: database` | The database was not replaced, unless the connection to the script was lost | Keep it Suspended, fix the cause and run the same command again. If it is refused because `<db_name>_old` exists, the swap did happen: go back (step 5) |
| `FAILED at step: files` or `… migration, identity check and audit entries` | The database is already the snapshot's | Keep it Suspended, fix the cause, **go back** (step 5), then run the same command again |
| `Refused: The Workspace is Active` together with `FAILED at step: …` | Somebody reactivated it after the database was replaced | Suspend it at once, then go back (step 5). Going back also drops what users did since the reactivation; tell the Admin |
| `The restore is done but not recorded …` | The Audit Log entry is missing | Do not reactivate. Fix the cause, go back (step 5), run again, so that the entry exists |
| `The action is not in the Operator Audit` | Only the operators' own entry is missing | Do not reactivate. Fix the Registry database, go back (step 5), run again |

A failed or interrupted run leaves the snapshot files, with the unencrypted dump, in `.restore.*` folders under
`BACKUP_DIR`. After the restore has succeeded, list and delete **all** of them:

```bash
backups="$(setting BACKUP_DIR)"
backups="${backups:-/srv/tsolve/staging/backups}"
ls -ld "$backups"/.restore.*
rm -rf -- "$backups"/.restore.*
```
