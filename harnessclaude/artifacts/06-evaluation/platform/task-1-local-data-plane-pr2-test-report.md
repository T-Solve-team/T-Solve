# Test Report: platform — Task 1: local-data-plane (PR 2, Redis volume and Garage, local and staging)

**Date:** 2026-12-10
**Tree:** `feat/KAN-249-platform-local-data-plane-garage` at `444246c4` plus the uncommitted changes (11 modified, 4
new paths), worktree `T-Solve-KAN-249`. `origin/main` is 2 commits ahead (`f5700a76`, `6360088c`, KAN-552 web); neither
touches a file of this PR (`git diff --stat 444246c4 origin/main -- docker-compose.yml compose.host-dev.yml .env.example infra .github README.md e2e/README.md` is empty).
**Commands (reviewer, fresh, per the card):**
- `bash infra/tests/data-plane.test.sh --static` (log outside the repo)
- `bun harnessclaude/hooks/sdd.ts trace platform STORY-008` and `... trace platform STORY-007 STORY-010`
- `gitleaks dir <file>` on the new fixture, test, init script, READMEs and env examples
- Not run by the reviewer (card): the full `data-plane.test.sh` (runtime part), `deploy-docker-config.test.sh`,
  `monitoring-config.test.sh`. The developer's verify on the same uncommitted tree: full `data-plane.test.sh`
  "KAN-249 data-plane: all checks passed" (249 s), `--static` "all checks passed", `deploy-docker-config.test.sh`
  "BUG-207: all checks passed", `monitoring-config.test.sh` "monitoring-config: all checks passed". File times are
  consistent with that run coming after the last code change (code files 22:09, hand-off 22:15; only `infra/README.md`
  changed at 22:15, and no check reads it).
- CI: no PR yet, so no `gh pr checks` result. The `--static` step in the `infra` job has not run on GitHub yet.

## Results
- `data-plane.test.sh --static`: 6 checks, 6 ok, 0 failed, 13.6 s, exit 0. Last line:
  `KAN-249 data-plane (static): all checks passed`
  - ok T14 AC-008.10 AC-008.11 no Redis or Garage port in the main file; host-dev publishes 6379 and 3900 on 127.0.0.1 only
  - ok T20 AC-008.6 garage.toml and the compose files hold no Garage secret; the env examples list the names with no value
  - ok T21 AC-008.6 the backend and worker never receive a Garage admin, metrics or RPC secret
  - ok T22 AC-010.11 AC-008.11 staging garage and garage-init are shaped like the other services and reuse the server volumes
  - ok T23 AC-008.11 the switch keeps the staging store (static part: garage.toml reads the server's store)
  - ok T24 AC-008.6 CD before the switch: the staging compose resolves with the server env plus the Garage names
- gitleaks: 0 leaks in each of the 6 files scanned.
- `git diff --check`: clean. New files are LF (`.gitattributes` eol=lf), not git-ignored.
- Typecheck / lint: not applicable (shell, YAML, TOML, Markdown; the repo has no shellcheck step).

## Coverage
No coverage tool for shell checks. The spec sets no threshold for `infra/tests`.

## Acceptance Criteria → Tests
`sdd.ts trace platform STORY-008` (exit 1 only because of criteria outside Task 1 PR 2):
```
✗ AC-008.1 / AC-008.2 / AC-008.3 / AC-008.7 / AC-008.8  no test under this module's paths (not in PR 2)
✓ AC-008.4  TenantMigratorTest, TenantStartupMigratorTest, TenantMigratorIT, RegistryChangelogIT
✓ AC-008.5  TenantMigratorTest, TenantPoolRegistryTest
✓ AC-008.6  infra/tests/data-plane.test.sh
✓ AC-008.9  TenantMigratorTest, TenantStartupMigratorTest, TenantMigratorIT
✓ AC-008.10  infra/tests/data-plane.test.sh
✓ AC-008.11  infra/tests/data-plane.test.sh
! ids in tests but not in the spec: AC-005.11
trace platform (STORY-008): 6/11 acceptance criteria have a test
```
`sdd.ts trace platform STORY-007 STORY-010` (the two PR 2 criteria):
```
✓ AC-007.15  infra/tests/data-plane.test.sh, backend/src/test/java/vn/tsolve/platform/ObjectFileStorageIT.java
✓ AC-010.11  infra/tests/data-plane.test.sh
```
Every criterion Task 1 PR 2 covers (AC-007.15, AC-008.6, AC-008.10, AC-008.11, AC-010.11; edge #46) has a test.

## Failures
None.

## Notes
- T22 matches the `docker compose config` output of Compose 5.1.0 (local) exactly (`mem_limit: "268435456"`,
  `cpus: 1`). The CI runner (`ubuntu-24.04`) may ship another Compose major; read the `infra` job with `gh pr checks`
  once the PR is open before calling the static part green (tasks.md "Done when").
- The runtime part (T13, T15–T19, T23 rehearsal) stays a by-hand run; its output goes into the PR body.
