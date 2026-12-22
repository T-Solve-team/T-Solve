# Restore one Workspace from a nightly backup

Use this when a company asks to go back to an earlier night. It is the **only** way to restore one Workspace in
production (platform STORY-017, AC-017.7). The drill that restores a production Workspace on staging, and the
recovery of a whole server, are in [infra/RESTORE.md](../../infra/RESTORE.md).

**What it does:** the database and the files of that Workspace become those of the snapshot. Everything the company
did after the snapshot is lost. No other Workspace changes, and the Workspace stays Suspended until you reactivate it.

## 1. Get the written consent

1. Write to an **Active Admin of that Workspace**, at the address of their T-Solve Account. Name the site, the time of
   the snapshot, and say that all later work is lost.
2. Wait for the written answer of that Admin. A chat message from somebody else, or a phone call, is no consent.
3. File the answer where the operators keep support cases. The **consent reference** is the id of that record, such as
   `CASE-2026-014`. Use an id, never an email address or the text of the answer: the reference is written into the
   company's own Audit Log.

## 2. Choose the snapshot

On the application VPS, as `deploy`, in `/srv/tsolve/src`: the nightly job prints each snapshot id.

```bash
sudo journalctl -u tsolve-backup.service --since '8 days ago' | grep -E 'snapshot .* saved|FAILED'
```

Do not use a night whose job reported `FAILED` for this Workspace.

## 3. Suspend and restore

```bash
infra/ops/workspace.sh suspend --site <site name>
infra/ops/restore-workspace.sh --site <site name> --snapshot <snapshot id> --consent-ref <reference>
```

You can also suspend the Workspace in the Platform Console. Keep it Suspended until step 4.

The disk needs free space for the dump, the files and a second copy of the database. The script writes
`WORKSPACE_RESTORED` into the Workspace's Audit Log and one entry into the Operator Audit.

## 4. Reactivate

When the script ends with `restore: done`, reactivate the Workspace and ask the Admin to check it. The Admin sees the
restore in the Audit Log screen, with the snapshot time and the consent reference.

```bash
infra/ops/workspace.sh reactivate --site <site name>
```

## When it stops

| Message | Meaning | What to do |
|---|---|---|
| `Refused: … Nothing was changed.` | The input, the Workspace or the snapshot does not fit | Correct what it names and run it again |
| `FAILED at step: …` | The restore began and did not finish | Keep the Workspace Suspended, fix the cause and run **the same command again**: every step starts from the beginning |
| `The restore is done but not recorded …` | The Audit Log entry is missing | Do not reactivate. Run the same command again, so that the entry exists |
| `The action is not in the Operator Audit` | Only the operators' own entry is missing | Do not reactivate. Fix the Registry database and run the same command again |

After a `FAILED`, the snapshot files stay in the folder the script names, under `BACKUP_DIR`. They hold the company's
data: delete that folder once the restore has succeeded.
