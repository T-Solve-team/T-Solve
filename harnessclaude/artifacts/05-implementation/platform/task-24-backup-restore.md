# Task 24 · Nightly backup and restore drill (KAN-272)

**Module** platform  
**Assignee** Anh Tran Hai  
**Status** in-progress  
**Iteration** 2

## Session 2026-12-21

Implemented the STORY-014 backup job, systemd units, Docker-free shell test and CI step. Updated the staging
env template and Compose secret exclusions, Alloy mount and scrape, rule comment, README and restore procedure.
A failed copy or dump still allows other items to reach restic. The staging drill uses a fresh database and
role, the same Workspace UUID in an unused staging prefix, and password verification before activation.

### Verification

`bash infra/tests/backup.test.sh` passes 10 of 10 on Git Bash (2026-12-22), with a stub `docker`. ShellCheck and
`monitoring-config.test.sh` (needs Docker) did not run locally; CI runs the second.

The backup to R2, the Grafana alert and the timed restore drill in `infra/RESTORE.md` still need the server (Hiếu).
The feature stays in progress until the drill time is recorded.
