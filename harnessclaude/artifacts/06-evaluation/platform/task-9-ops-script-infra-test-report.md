# Test Report: platform — Task 9b: ops script, compose `ops` services, runbook (KAN-257)

## Attempt 2 — B1 and S1 fixes (2026-12-16)

**State tested:** `feat/KAN-257-platform-ops-script` at `e1dca077` (fixes `2bfd8c27`, `e1dca077`). The PR #578 head is
the same commit. The working tree has no code change; only the two review files are untracked.
**Commands:** `mvn -f backend/pom.xml test -Dtest=KeycloakAdminClientTest` (PowerShell) · `bash infra/tests/ops-script-static.test.sh` ·
`bun harnessclaude/hooks/sdd.ts trace platform STORY-013` · `gh pr checks 578`, `gh run list --branch …`, `gh pr view 578`
**Not run (card):** full verify, the stack, the README commands (read only).

### Results
- `KeycloakAdminClientTest`: `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS, 9.8 s. The two new
  tests are `callsTheAdminBaseUrl_BUG_488` and `plainHttpOnlyInsideTheStack_BUG_488`.
- `ops-script-static.test.sh`: 19 ok, 0 failed, last line `KAN-257 ops-script-static: all checks passed`.
- Developer verify, from the card on the committed files: `spotless:check test` 5092/0, 4 Keycloak/OpsRunner ITs
  45/0, static test pass, staging `compose config -q` rc 0. No code changed after it ran.
- CI: `gh pr checks 578` gives "no checks reported". `gh pr view` shows `CONFLICTING / DIRTY`. A conflict with `main`
  is in `harnessclaude/artifacts/_registry/artifact-index.md`, after #577 merged. The last CI run, 49765155823, is on
  `f2059f5b` with success. No CI has run on `2bfd8c27` or `e1dca077`.

### Acceptance Criteria → Tests
`sdd.ts trace platform STORY-013`: 26/31. `✓ AC-013.22 infra/tests/ops-script-static.test.sh, WorkspaceProvisioningIT`.
The new BUG-488 tests also name AC-013.22. They sit under identity's paths, so trace does not list them. ✗ AC-013.27
– .31 are not in 9b and were not touched by these commits.

### Failures
None.

### Notes
- Regression check by reading: with the old `trimmedBaseUrl()` (`properties.baseUrl()`), `callsTheAdminBaseUrl_BUG_488`
  would call `http://localhost:1`, where nothing listens, and fail. The developer reports it red before the fix.
- BUG-489 has no automated test. The developer ran the README blocks by hand against a throwaway Postgres.

---

## Attempt 1 (2026-12-16)

**State tested:** branch `feat/KAN-257-platform-ops-script`, head `f2059f5b` (merge of main after `88fc64a9`, `eb20533e`, `c067a72f`), working tree clean
**Commands:** `bash infra/tests/ops-script-static.test.sh` · `bun harnessclaude/hooks/sdd.ts trace platform STORY-013` · `gh pr checks 578` · one extra read-only check: `docker compose -f infra/compose.staging.yml --profile ops config <svc>` on a throwaway env (every value `x`), filtered to four key names
**Not run (card):** Maven, the full suites (CI on #578), the create / suspend / reactivate walkthrough, the README orphan commands (read only).

### Results
- `ops-script-static.test.sh`: 19 checks, 19 passed, 0 failed, 0 skipped, 7.6 s; shellcheck ran inside it (daemon reachable), no finding. Exit 0, last line `KAN-257 ops-script-static: all checks passed`.
- Developer verify (from the card, not re-run): static test all pass, `docker compose config -q` local / staging / +host-dev / +monitoring rc 0, `caddy-hosts: all checks passed`, shellcheck ok. The code has not changed since: the merge `f2059f5b` touched only monitoring files and a monitoring part of `infra/README.md`; the static test, run fresh at head, still passes.
- Secret blanking (throwaway env): `backend` and `worker` keep `KEYCLOAK_ADMIN_CLIENT_SECRET`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `POSTGRES_PASSWORD` blank after the anchor split; `ops` gets the three Keycloak/Google values and a blank `POSTGRES_PASSWORD`. No resolved config with real values was printed.
- CI on #578 (`gh pr checks 578`): infra pass (46 s), frontend pass, gitleaks pass, pr-title pass, changes pass; backend-tests (unit, it-keycloak-a/b, it-other-a/b) pending; frontend-checks / frontend-tests skipping.

### Coverage
Shell and compose only; no coverage tool. The spec sets no threshold for infra scripts.

### Acceptance Criteria → Tests
`sdd.ts trace platform STORY-013` — 26/31 criteria have a test. The 9b criteria:

```
✓ AC-013.1   infra/tests/ops-script-static.test.sh, WorkspaceProvisioningIT, OpsRunnerIT
✓ AC-013.2   infra/tests/ops-script-static.test.sh, WorkspaceRulesTest, WorkspaceProvisioningRulesIT, OpsRunnerIT
✓ AC-013.3   infra/tests/ops-script-static.test.sh, WorkspaceRulesTest, WorkspaceProvisioningRulesIT, OpsRunnerIT
✓ AC-013.4   infra/tests/ops-script-static.test.sh, WorkspaceRulesTest, WorkspaceProvisioningRulesIT, OpsRunnerIT
✓ AC-013.7   WorkspaceSuspendIT, OpsRunnerIT            (stack check is Task 11's ops-script.test.sh)
✓ AC-013.11  TenantResolverFilterTest, WorkspaceProvisioningIT  (stack check is Task 11's)
✓ AC-013.12  infra/tests/ops-script-static.test.sh, OpsRunnerIT
✓ AC-013.13  infra/tests/ops-script-static.test.sh, WorkspaceRulesTest, WorkspaceProvisioningIT, WorkspaceProvisioningRulesIT, OpsRunnerIT
✓ AC-013.22  infra/tests/ops-script-static.test.sh, WorkspaceProvisioningIT
```

Not 9b: ✗ AC-013.29, AC-013.30, AC-013.31 (Tasks 28 and 29). `!` ids in tests but not in the spec: AC-003.8, AC-005.11 (other modules' tags).

### Failures
None.

### Notes
- For AC-013.1 – .4 the static test checks only the script's part (message and exit code pass through a stub `docker`); the rules themselves are tested by the 9a Java tests listed above. This matches AC-013.13 (no logic in the script).
- The static test proves the staging `ops` service *has* the three Keycloak/Google values; it cannot prove that a staging `create` reaches the Keycloak Admin API. By reading, it does not (review finding B1).
- No flaky or slow test; the test is run by hand, not in CI (its header says so).
