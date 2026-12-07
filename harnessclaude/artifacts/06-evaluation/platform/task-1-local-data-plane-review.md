---
module: platform
feature: local-data-plane
task: 1
verdict: fail
attempt: 1
date: 2026-12-07
reviewer: tsolve-code-reviewer (KAN-249 PR 1)
iteration: 1
---

# Review: platform — Task 1: local-data-plane (PR 1, PostgreSQL roles and databases)

## Summary
Reviewed `origin/main...HEAD` (`33872e0c`, plan split) plus the uncommitted tree of the worktree `T-Solve-KAN-249`
against spec AC-001.26, .32, .33 and AC-008.6, design "Roles and grants (R6)" and "Configuration", and tasks.md
"PR 1". The init script is sound: it is idempotent, refuses on a missing variable or a privileged role before it
changes anything, quotes every identifier through psql variables, and keeps passwords out of argv and output
(`\getenv`). `DataPlaneRolesIT` (5/5) and `data-plane.test.sh` (7/7) pass on a fresh run.

The verdict is **fail** for two High findings, both small fixes. First, the branch is 5 commits behind `main`, and
`main` (KAN-523) gives the Registry user `pg_read_all_stats` in the two scripts this PR rewrites or deletes. Because this
PR also revokes `CONNECT` from `PUBLIC`, losing that grant in the rebase breaks the Workspace size gauge on staging, and
the new IT asserts the opposite of the grant. Second, the staging compose file was reshaped so that its own T11 check
cannot see the `""`. That hides the problem from the test without fixing it, and it also makes T11 blind to a real secret
written on the next line.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Every AC of the PR is met in code (Stage 1 table below) |
| Completeness | fail | The tasks.md test list for PR 1 names two checks with no test (`template1` refusal for every user; the `SUPERUSER` branch); `.env.example` lacks two variable names that compose now reads (AC-008.6) |
| Correctness | fail | Tests pass on this tree. After the required rebase they cannot all pass (issue 1). T11 passes because of a formatting workaround (issue 2) |
| Integration | fail | Conflicts with `main` #424 (KAN-523, AC-016.5): Registry `pg_read_all_stats` grant, `WorkspaceGaugeCollectorIT`, `registry-db.test.sh` check |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-001.26 (each user connects to its own DB only; Workspace part comes with provisioning) | PASS (PR 1 scope) | `10-tsolve-dbs.sh:90-102,128-133`; `DataPlaneRolesIT.ac001_26_ac001_33_…` checks four users × six DBs, SQLSTATE 42501; template clone by owner `ac001_26_ownerCreates…` |
| 2 | AC-001.32 (catalog and Jobs users neither superuser nor BYPASSRLS) | PASS | `10-tsolve-dbs.sh:71,84` create `NOSUPERUSER NOBYPASSRLS`; `:28-48` refuses an existing privileged role; `DataPlaneRolesIT.ac001_32_*`, edge 74 test |
| 3 | AC-001.33 (Jobs DB on the same server, its user connects there only) | PASS | `10-tsolve-dbs.sh:114`; IT as row 1 |
| 4 | AC-008.6 (credentials from `.env`; `.env.example` lists every name, no value) | PASS with issues 2 and 4 | All credential keys are `${VAR:?…}`; `""` blanks are no secret; `KEYCLOAK_DB_NAME`, `KEYCLOAK_DB_USER` missing from `.env.example` |
| — | Edge #73, #74, #75, #14 | PASS | `data-plane.test.sh` T5, T6, T8, T9 |
| — | EXTRA | none | `web` does not depend on `db-init`; only keycloak, backend, worker do |

## Traceability
```
✓ AC-001.26  backend/src/test/java/vn/tsolve/platform/DataPlaneRolesIT.java
✓ AC-001.32  backend/src/test/java/vn/tsolve/platform/DataPlaneRolesIT.java, backend/src/test/java/vn/tsolve/common/tenant/ConventionGuardIT.java
✓ AC-001.33  backend/src/test/java/vn/tsolve/platform/DataPlaneRolesIT.java, backend/src/test/java/vn/tsolve/platform/registry/RegistryChangelogIT.java
✓ AC-008.6   infra/tests/data-plane.test.sh
trace platform: 99/222 acceptance criteria have a test
```

## Issues

1. **[High] Rebase drops main's Registry `pg_read_all_stats` grant.** Affects
   `infra/postgres/init/10-tsolve-dbs.sh:104-115` and `backend/src/test/java/vn/tsolve/platform/DataPlaneRolesIT.java:65-67`.
   `origin/main` (1a63051b, #424, KAN-523, AC-016.5/D3) added `GRANT pg_read_all_stats TO REGISTRY_DB_USER` to
   `10-tsolve-dbs.sh` and `registry-db-init.sh`, and added a check to `registry-db.test.sh`. `RegistryRepository` reads
   `pg_database_size` as the Registry user. This PR rewrites the first file and deletes the other two, so the rebase
   conflicts. It also revokes `CONNECT` from `PUBLIC` on every database, so without the grant the size gauge has no
   other path and is lost on staging. `DataPlaneRolesIT:65-67` asserts `memberCount == 0` for the Registry user,
   which contradicts the grant. `WorkspaceGaugeCollectorIT` (main) and this IT cannot both pass.
   Fix: rebase on `main` before the PR. In the script, grant `pg_read_all_stats` to `REGISTRY_DB_USER` on every run
   (idempotent). The IT should expect the Registry user's memberships to be exactly `{pg_read_all_stats}` and the others
   to be empty. Copy main's latest `10-tsolve-dbs.sh` over the T6 fixture `infra/tests/fixtures/10-tsolve-dbs.before-KAN-249.sh`,
   because that is the script that actually built staging. Move main's grant check from `registry-db.test.sh` into T6/T8.
   Drop main's "re-run registry-db-init.sh" lines in `infra/README.md` and `staging.env.example` (db-init does it now).
2. **[High] Config reshaped to slip past its own test.** Affects `infra/compose.staging.yml:24-37` and
   `infra/tests/data-plane.test.sh:350-357`. Each `""` was moved to its own YAML line because T11's line regex needs
   `(.+)$` on the key line. The YAML means the same thing (`docker compose config --no-interpolate` renders
   `POSTGRES_PASSWORD: ""`), so this only hides the line from the test. It also blinds T11: `KEY:` followed by
   `"real-secret"` on the next line now passes. The new comment, which claims the layout is "so static credential scans
   do not flag", is misleading. Fix: see the decision below. Restore `KEY: ""`, have T11 check the rendered model and
   allow an empty literal, and remove the comment.
3. **[Medium] Two checks from tasks.md have no test.** Affects `DataPlaneRolesIT.java:30-36` and `:197-226`.
   tasks.md "PR 1" lists "all of them are refused on `template1`" and "an existing user that is `SUPERUSER` … stops the
   script". `ALL_PROTECTED_DBS` has no `template1`, and the edge-74 test only sets `BYPASSRLS`. Fix: add `template1` to
   the refused list for the four users and the owner. Add a second case that sets `SUPERUSER` on a user (or
   parameterise the test over both attributes) and assert the output names `SUPERUSER`.
4. **[Low] `.env.example` misses two names that compose reads (AC-008.6).** Affects `.env.example` and
   `docker-compose.yml:21-22,55`. The local compose now reads `KEYCLOAK_DB_NAME` and `KEYCLOAK_DB_USER`, but
   `.env.example` does not list them, and AC-008.6 asks for every name. Fix: add both with an empty value and a
   "default keycloak" comment, as done for `JOBS_DB_NAME`/`REGISTRY_DB_NAME`.
5. **[Info] Plan edits sit in the uncommitted tree.** Affects `design.md:290-301` and `tasks.md:96-151`. The
   uncommitted tree also changes the design (dated "07/12": revoke on `postgres`/`template1`, the privileged-role stop,
   the required-variable list) and tasks.md. Fix: confirm these came from the plan owner and were agreed with Hiếu, and
   commit them as the harness commit, separate from the code commit. The developer did not raise them as questions.
6. **[Info] Staging rollout.** Affects `infra/README.md:79-82`. The note covers the new env names and the one
   `dc up -d --wait`. It does not say that this step recreates `db`, because its environment and health check changed,
   which means a few seconds of database downtime. Fix: one sentence in the runbook. `up --wait` with the one-shot
   `db-init` returns 0 on Compose v5.1.0 (reviewer probe). The VPS Compose version is not verified.

### Security review (roles, credentials) — 2026-12-07

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 |
| Code | 0 | 1 (issue 2) | 0 | 0 |
| STRIDE | 0 | 0 | 1 | 0 |

- Secrets: no literal credential in the changed compose, env-example, script or README files. Only the two
  `.env.example` files are tracked, and `.gitignore` covers `.env` and `.env.*`. Dependencies: no new package. The
  images are the existing `pgvector/pgvector:pg16` (a tag, not a digest, as before), so no audit tool applies.
- Code: `eval` only on fixed variable names. Values are expanded once and never re-parsed, so a password containing `$`
  or quotes is safe. Identifiers go through `:"name"` and passwords through `\getenv`, never on argv. The script
  refuses before any change.
- Elevation of privilege: the owner cannot create `SUPERUSER`/`BYPASSRLS` roles, alter another role, or grant itself
  `pg_read_all_data` (IT). `CONNECT` is revoked from `PUBLIC` on the service databases, `tsolve_template`, `postgres`
  and `template1`.
- [Medium] Least privilege: `env_file` hands the whole staging env file to `backend` and `worker`, and a deny-list
  blanks five names. The new `DB_MIGRATION_PASSWORD` (a `CREATEDB`/`CREATEROLE` role) and every future secret reach
  `worker` unless someone remembers to blank them. This is not new in this PR. It is handled in the later task of the
  decision.

## Decision — the `""` in `x-no-unrelated-secrets` (asked by Hiếu)

**Decision:** in this PR, restore the one-line `KEY: ""` and fix T11 so it checks the compose model rather than the
raw lines and accepts an empty literal. In a later task, replace the shared `env_file` and its blank-list with
per-service env files.

**In this PR (small; it is the PR's own test and config):**
- `infra/compose.staging.yml:24-37`: put each blank back on one line (`POSTGRES_PASSWORD: ""` …) and drop the sentence
  about static credential scans.
- `infra/tests/data-plane.test.sh` `check_t11`: for each compose file, run the regex on
  `docker compose -f <file> [-f compose.host-dev.yml] config --no-interpolate` instead of the raw file. Compose then
  resolves anchors and `<<:` merges and puts every key and value on one line, so a value moved to another line, or one
  that comes from an anchor, can no longer hide. The reviewer checked this on the staging file: it needs no env file,
  and it shows `${VAR:?…}` unexpanded and blanks as `""`. A credential key passes when its value is `${VAR}` or
  `${VAR:?…}`, or is exactly `""` (an explicit blank, never a secret). Anything else fails, including a `${VAR:-literal}`
  default. Keep the raw-file loop only for the `.env.example` files, which are not YAML.

Why this and not the alternatives:
- Accepting `""` but keeping the line regex: this is a one-line fix, but it stays blind to multi-line values and
  anchors, so the same trick works again.
- The YAML-aware check costs about 10 lines and follows how Compose reads the file, so later services (Garage, the
  monitoring stack) are covered with no change to the test.

**Later task (its own Jira sub-task under KAN-94, before Task 13 Garage-staging and Task 25 monitoring add more
secrets):**
- Problem: `env_file:` gives every name to `backend` and `worker`, and `x-no-unrelated-secrets` removes some of them
  again. That is a deny-list, so it fails open: each new secret in the env file reaches both processes until someone
  adds it to the list. `DB_MIGRATION_PASSWORD`, which this PR adds, already reaches `worker`.
- Change: split the server env file by consumer, for example `common.env`, `db.env` (superuser, role passwords),
  `backend.env`, `worker.env`, `keycloak.env`, and later `garage.env` and `monitoring.env`. Each service lists only the
  files it needs (`env_file: [common.env, backend.env]`), so a secret it does not list never reaches it. That fails
  closed, and the anchor goes away.
- What else changes: `deploy.sh`'s missing-name check runs per file against matching `*.env.example` templates, the
  runbook changes, and the staging files on the VPS are split once.
- Why it fits Hiếu's goals:
  - Scaling a service up or down reuses its env files unchanged.
  - One-button Workspace creation keeps the owner credential in `backend` only.
  - Monitoring gets its own file.
  - Docker `secrets:` files (Spring `configtree:`) are the next step if secrets must also leave `docker inspect`. They
    are not needed now.
- Why not in PR 1: it touches every backend variable, CD and the server's env file. None of that is part of PR 1's
  contract (roles and databases), and it would turn a medium PR into a deployment change.

## Assumptions made
- PR 1 traces AC-001.26 to the four service users and the template. The Workspace runtime-user part comes with
  provisioning (KAN-255). This review judged only the PR 1 part.
- The design and tasks edits in the uncommitted tree (issue 5) are taken as the plan. If they were not agreed, the
  `postgres`/`template1` revoke is still consistent with AC-001.26, AC-001.33 and AC-010.10.

## Test Report
`task-1-local-data-plane-test-report.md`:
- `DataPlaneRolesIT`: 5 run, 0 failures.
- `data-plane.test.sh`: 7/7.
- `trace platform`: 99/222, with the four PR criteria ✓.
- The full verify was not re-run (card). The developer's verify on this tree: 3642 unit tests and 37 ITs, 0 failures.
- No CI run yet; it is required after the rebase (issue 1).
- Proposed feature status: stays `pending`/`implementing` until issues 1–4 are fixed and PR 2 is merged. No
  `sdd.ts feature` change was made (not asked by the card).
