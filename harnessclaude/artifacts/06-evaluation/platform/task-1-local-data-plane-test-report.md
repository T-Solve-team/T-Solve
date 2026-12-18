# Test Report: platform — Task 1: local-data-plane (PR 1, PostgreSQL roles and databases)

**Date:** 2026-12-07
**Tree:** `feat/KAN-249-platform-local-data-plane` at `33872e0c` plus the uncommitted changes (16 paths), worktree
`T-Solve-KAN-249`. The branch is 5 commits behind `origin/main` (see the review, issue 1).
**Commands (reviewer, fresh):**
- `mvn -B -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false -Dit.test=DataPlaneRolesIT -Dspotless.check.skip=true -Djacoco.skip=true verify` (in `backend/`)
- `MSYS_NO_PATHCONV=1 bash infra/tests/data-plane.test.sh`
- `bun harnessclaude/hooks/sdd.ts trace platform`
- Not run by the reviewer (card): the full verify. The developer's verify on the same uncommitted tree:
  `mvn spotless:check test` 3642 tests, 0 failures; ITs DataPlaneRolesIT, RegistryChangelogIT, WorkspaceCatalogIT
  37 tests, 0 failures. No CI run yet (no PR).

## Results
- `DataPlaneRolesIT`: Tests run 5, Failures 0, Errors 0, Skipped 0 (7.7 s) · BUILD SUCCESS
- `data-plane.test.sh`: 7/7 — T7, T10, T11, T5, T6, T8, T9 `ok`; "KAN-249 data-plane: all checks passed"; its containers
  and network were removed afterwards
- Typecheck/lint: Spotless skipped in the reviewer's IT run; the developer's `mvn spotless:check test` passed
- Extra probe (scratch project `kan249-waitprobe`, not the repo's compose project): `docker compose up -d --wait` with
  a one-shot service that another service needs `service_completed_successfully` returns rc 0 on Compose v5.1.0

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line coverage | not measured (shell script and compose files; the IT covers the SQL end state) | spec is silent |

## Acceptance Criteria → Tests
`trace platform`: 99/222 acceptance criteria have a test (rc 1 for the module-wide gaps, which belong to other tasks).
The criteria of this PR:
```
✓ AC-001.26  backend/src/test/java/vn/tsolve/platform/DataPlaneRolesIT.java
✓ AC-001.32  backend/src/test/java/vn/tsolve/platform/DataPlaneRolesIT.java, backend/src/test/java/vn/tsolve/common/tenant/ConventionGuardIT.java
✓ AC-001.33  backend/src/test/java/vn/tsolve/platform/DataPlaneRolesIT.java, backend/src/test/java/vn/tsolve/platform/registry/RegistryChangelogIT.java
✓ AC-008.6   infra/tests/data-plane.test.sh
```

## Failures
None in the runs above.

## Notes
- T11 passes only because `infra/compose.staging.yml:27-37` puts each `""` on the next line; the T11 regex
  (`data-plane.test.sh:350`, `(.+)$`) never sees a value on a following line, so a real secret placed there would pass
  as well. See review issue 2 and the decision.
- The tests listed in tasks.md for PR 1 that have no test: every user refused on `template1`; the `SUPERUSER` branch
  of the privileged-role check (only `BYPASSRLS` is exercised). Review issue 3.
- After a rebase on `origin/main`, `WorkspaceGaugeCollectorIT` (main, AC-016.5) needs the Registry user's
  `pg_read_all_stats`, and `DataPlaneRolesIT:65-67` asserts zero role memberships: they cannot both pass. Review
  issue 1.
- No slow test (>5 s per test) and no skipped test.
