---
module: platform
feature: local-data-plane
task: 1
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: tsolve-code-reviewer (KAN-249 PR 2)
iteration: 1
---

# Review: platform — Task 1: local-data-plane (PR 2, Redis volume and Garage, local and staging)

## Summary
Reviewed the uncommitted tree of worktree `T-Solve-KAN-249` (base `444246c4`) against spec AC-007.15, AC-008.6,
AC-008.10, AC-008.11, AC-010.11 and edge #46, design "Infrastructure" / configuration table, tasks.md Task 1 PR 2, and
the decisions Q1–Q8 and G1–G3. The code does what the spec and the decisions say. `garage-init.sh` checks before each
change, keeps every secret out of argv and output (token from a 0600 temp file, bodies on stdin, no `set -x`), rejects
values that would break the JSON, compares a stored secret before changing anything, and logs each right it removes with
names only. Staging reuses the server volumes as `external: true`, blanks the three Garage secrets for backend and
worker, and has limits from env names. The tests check the criteria, not only the happy path: wrong admin token,
Garage down, secret mismatch with nothing changed, and a switch rehearsal on a store built like staging's.

**Verdict: pass.** There is no Critical or High finding. One Medium (the root and e2e READMEs break for every developer
after the merge) and three Low documentation findings in the staging switch should be fixed before the merge. They are
doc lines only and need no re-review.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 below: every criterion PASS |
| Completeness | pass | All tasks.md PR 2 items present (Files list, Q1–Q8, G1–G3). EXTRA: none. The plan's Files list omits root `README.md` / `e2e/README.md` (issue 1) |
| Correctness | pass | `--static` 6/6 ok (fresh). The developer's full run is 249 s, all ok (card), on the same tree. gitleaks clean. No CRITICAL |
| Integration | pass with notes | CD before and after the switch analysed below. No CI workflow or staging script breaks. Local docs do (issue 1) |

### Stage 1 — spec compliance

| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-008.10 Redis: one container, persistence, password, `noeviction`, no port except host-dev 127.0.0.1 | PASS | `docker-compose.yml:71-85` (volume `redis-data`, port removed), `compose.host-dev.yml:8-10`. T13 (NOAUTH, noeviction, appendonly, key survives `--force-recreate -V`), T14 |
| 2 | AC-008.11 Garage: one container, persistent volumes, credentials from `.env`, bucket created if absent, no port (host-dev S3 only on 127.0.0.1) | PASS | `docker-compose.yml:87-114`, `infra/compose.staging.yml:175-216`, `garage-init.sh:127-138`. T14, T15, T17 (second run changes nothing), T22, T23 |
| 3 | AC-007.15 no anonymous access, read only through backend or signed URL | PASS | `garage-init.sh:139-143` (website off), `:153-186` (exactly RW on the bucket, owner / other buckets / `createBucket` removed). T15 (unsigned GET and list 403), T16 (other bucket 403, S3 CreateBucket 403, rights exactly `createBucket=false <bucket>:RW`), T23 |
| 4 | AC-008.6 no secret in compose / toml; examples list names with no value | PASS | `garage.toml` (no `rpc_secret`/`admin_token`/`metrics_token`), `.env.example:207-218`, `staging.env.example:116-138`. T20, T21, T9 (no secret in any run output) |
| 5 | AC-010.11 staging Redis and Garage: memory + CPU limit, health check | PASS | `compose.staging.yml:156` (`cpus: ${REDIS_CPUS:-1}`), `:180-197`. T22 (defaults and env override) |
| 6 | Edge #46 init fails → non-zero, backend/worker not started; secret mismatch → nothing changed | PASS | `garage-init.sh:11-14, 82-85, 121-125`; `compose.staging.yml` backend/worker `depends_on garage-init: service_completed_successfully`. T18, T23 step 5 |
| 7 | Decision: backend never receives the admin or metrics token | PASS | `compose.staging.yml:35-37` (blanked in `x-no-unrelated-secrets`, used by backend and worker only). T21 (also greps `backend/src/main`) |

### "Also check" (card)
- **Switch steps (README section 14), data loss:** none found. `docker rm` has no `-v`, the volumes are external with
  fixed names, the checks run first (`docker volume ls`, mount destinations, image version, `key info`,
  `bucket info`), and `garage-init` only changes rights and website access. The way back is incomplete (issue 3).
- **Other users of `docker-compose.yml` / `.env.example`:** no CI workflow runs compose (`ci.yml`, `cd-staging.yml`,
  `loadtest.yml`, `pr-checks.yml` checked). The staging scripts (`registry-adopt-workspace.sh`,
  `seed-first-admin.sh`) only `exec` into `db`. Root `README.md` "Run locally", `e2e/README.md`, `backend/AGENTS.md:38`
  and `docs/runbooks/chatbot-session-check.md:10` now fail at `docker compose up` until six new values are set
  (issue 1).
- **CD between merge and Hiếu's server step:**
  - If the before-merge `.env` step is done, `deploy.sh` passes "env file names" and `config -q` (T24 proves the second
    with every example name). It recreates only backend, worker and web (`--no-deps`). Those keep reaching the old
    Garage by the name `garage` on `tsolve`. Garage, `garage-init` and Redis are not touched. "Manual step needed" lists
    `compose.staging.yml`. The installed old `deploy.sh` does not list the Garage files until it is reinstalled, which
    section 14 says to do.
  - If the step is not done, CD fails at "env file names" after the checkout, the running containers stay as they are,
    and a redeploy after adding the names recovers.
  - Risk: any plain `dc up` before the switch reaches `garage` (issue 4).

## Traceability
```
trace platform STORY-008: AC-008.6 ✓, AC-008.10 ✓, AC-008.11 ✓ (infra/tests/data-plane.test.sh);
  AC-008.4/.5/.9 ✓ (backend tests); AC-008.1/.2/.3/.7/.8 ✗ — not covered by Task 1 PR 2
  "! ids in tests but not in the spec: AC-005.11" — pre-existing, not this PR
trace platform STORY-007 STORY-010: AC-007.15 ✓ (data-plane.test.sh, ObjectFileStorageIT); AC-010.11 ✓ (data-plane.test.sh)
```
Full output in the test report.

## Issues

Ordered by severity. None is CRITICAL, so none blocks this verdict. Issues 1–4 should be fixed before the merge.

1. **[Medium] `README.md:71-77`, `e2e/README.md:12-14`, `backend/AGENTS.md:38`, `docs/runbooks/chatbot-session-check.md:10`.**
   Problem: Compose interpolates the whole file, so after the merge `docker compose up -d db db-init redis` (and every
   other `docker compose` command) fails with `set GARAGE_RPC_SECRET in .env` until `GARAGE_RPC_SECRET`,
   `GARAGE_ADMIN_TOKEN`, `GARAGE_METRICS_TOKEN`, `FILE_STORAGE_ACCESS_KEY`, `FILE_STORAGE_SECRET_KEY` and
   `FILE_STORAGE_BUCKET` have values. The root README step 0 lists the values to fill and omits all six. The e2e README
   says to "fill in `.env` as described in the root README". `README.md:28` still calls `docker-compose.yml`
   "PostgreSQL 16 + pgvector".
   Fix: add the six names and the generator lines (or a pointer to `infra/README.md` "Local development (data plane)")
   to root README step 0. In `e2e/README.md`, say the Garage names are required. Fix the `README.md:28` description.
   Add both files to tasks.md PR 2 Files. Tell the team in the PR text.
2. **[Low] `infra/staging.env.example:117-118`, `infra/README.md:433`.**
   Problem: they say to copy the server's current "admin token" and "never generate new ones". Staging's `garage.toml`
   has no `[admin]` section (QA card, 10/12), so there is no admin token or metrics token to copy. Both must be
   generated.
   Fix: "copy rpc_secret, access key, secret and bucket; generate `GARAGE_ADMIN_TOKEN` and `GARAGE_METRICS_TOKEN`
   (`openssl rand -hex 32`)".
3. **[Low] `infra/README.md:451-465` (section 14 way back).**
   Problem: "start the old compose file again" gives no command. The owner, website and other-bucket rights that
   `garage-init` removes are not restored, and the checks' output is not kept.
   Fix: in the checks step, save `key info` and `bucket info` to a file under `/srv/tsolve/staging/garage/` (the CLI
   shows no secret). Write the exact command the server used for the old service (project `tsolve-staging`,
   `-f /srv/tsolve/staging/garage/compose.garage.yml`). Note that the removed rights come back only by hand, from
   that file.
4. **[Low] `infra/README.md:230-235` (section 8 `dc up -d --build --wait`), `:197` (`dc up -d backend worker`).**
   Problem: before the switch these reach `garage`. The warning is only at `:392-394`, in the "Manual step needed"
   subsection. If the old container belongs to project `tsolve-staging`, service `garage`, Compose recreates it, which
   is the switch without the "other bucket" check. If it does not, two Garage processes would open the same volumes.
   Fix: one line in section 8 and at the top of section 14 ("until section 14 is done, no plain `dc up`"), or do the
   switch right after the merge.

Informational (no change needed for this PR):
- `infra/tests/data-plane.test.sh:777, 778, 836-838`: T22 matches Compose 5.1.0 `config` output. The CI runner may
  print another format. Confirm the `infra` job with `gh pr checks` before calling the static part green.
- `docker-compose.yml:102`, `infra/compose.staging.yml:202`: `curlimages/curl:8.11.1` is a December 2024 build. Pin a
  current tag or digest when convenient. It is an internal one-shot.
- Locally, the host-run backend imports the whole root `.env` (`application.yml:7`), so the Garage admin and metrics
  tokens end up in its Spring Environment, as `POSTGRES_PASSWORD` already does. The staging rule holds (blanked, T21).
  Worth a note for Task 11, when the backend moves into compose.
- T22 does not assert staging Redis `mem_limit` or its health check. Both are older than this PR, and Task 13 checks
  AC-010.11 on the server.

### Assumptions made
- The old staging Garage runs as project `tsolve-staging`, service `garage` (QA card "Staging today"). The CD analysis
  and issue 4 depend on it. Hiếu's `docker ps` check in section 14 confirms it.
- Proposed feature status: `local-data-plane` stays open (not `passing`). tasks.md "Done when" also needs the static
  part green in CI on the PR and Hiếu's switch after the merge. No status was changed (the card did not ask).

## Security Review — platform (Garage credentials) — 2026-12-10

| Category | Critical | High | Medium | Low |
|----------|----------|------|--------|-----|
| Secrets | 0 | 0 | 0 | 0 |
| Dependencies | 0 | 0 | 0 | 0 (curl image age: informational) |
| Code | 0 | 0 | 0 | 0 |
| STRIDE | 0 | 0 | 0 | 0 |

- Secrets: gitleaks finds nothing in the six files. The only literal secret is the fixture's made-up `rpc_secret`
  (`7e57…`, low entropy). The test values are generated at run time. Only `.env.example` files are tracked.
- Information disclosure: `garage-init` output names only the variable, key id and bucket alias. The admin token goes
  to curl through `-H @file` (0600 temp file, removed on exit), and the import secret goes on stdin. The `fail`
  messages hold method, path, status and the Garage error code. T9 / T23 check every run's output for secrets.
- Elevation of privilege: the backend key ends with exactly read and write on one bucket, with `createBucket` off.
  Admin and metrics tokens reach only `garage` / `garage-init`. Admin 3903 and RPC 3901 are never published. Input
  values that go into URLs and JSON are limited to `[A-Za-z0-9._-]`.
- Tampering / DoS: `curl --max-time 10 --retry 5` per call, and the one-shot exits non-zero instead of hanging (T18
  checks exit ≠ 124).

## Test Report
`bash infra/tests/data-plane.test.sh --static` (reviewer, fresh): 6/6 ok, exit 0, last line
`KAN-249 data-plane (static): all checks passed`. The developer's full run on the same tree: all checks passed (249 s).
The developer also ran `deploy-docker-config.test.sh` and `monitoring-config.test.sh`, both passed. No CI run yet (no
PR). Details: `task-1-local-data-plane-pr2-test-report.md`.
