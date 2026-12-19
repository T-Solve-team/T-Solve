# Test Report: platform — Task 29: ops-operator-audit

**Date:** 2026-12-17
**Tree:** worktree `T-Solve-wt-KAN-522`, branch `feat/KAN-522-platform-ops-operator-audit`, uncommitted diff on
`db306dfd` (7 modified files + untracked `OpsAuditRecorder.java`, `OpsAuditRecorderTest.java`). Last source change
13:14:58; the developer's surefire/failsafe reports are from 13:19–13:21, so their verify ran on this tree.
**Commands (in `backend/`):**
`mvn -B verify -Dtest=OpsAuditRecorderTest,ProvisioningPortsCheckTest,AccountFirstAdminCreatorOpsProfileTest
-Dsurefire.failIfNoSpecifiedTests=false -Dit.test=OpsRunnerIT,OpsStartupIT,OperatorAuditIT
-Dfailsafe.failIfNoSpecifiedTests=false` (includes `spotless:check`) · `bun harnessclaude/hooks/sdd.ts trace platform STORY-013`

The full suite was not re-run (reviewer rule). Developer's verify on this tree: `mvn spotless:check test` 5141 run,
0 failed; ITs `OpsRunnerIT`, `OpsStartupIT`, `OperatorAuditIT` 43 run, 0 failed. No PR exists yet, so there is no
GitHub CI result.

## Results
- Unit (surefire): `AccountFirstAdminCreatorOpsProfileTest` 1 (1.6 s) · `ProvisioningPortsCheckTest` 11 (0.7 s) ·
  `OpsAuditRecorderTest` 15 (0.2 s) — Tests run: 27, Failures: 0, Errors: 0, Skipped: 0
- IT (failsafe): `OperatorAuditIT` 5 (8.4 s) · `OpsRunnerIT` 37 (12.1 s) · `OpsStartupIT` 1 (19.3 s) —
  Tests run: 43, Failures: 0, Errors: 0, Skipped: 0
- `spotless:check` (3.2.0) ran in the same build; `BUILD SUCCESS`, Maven total time 54.2 s (57 s wall clock)
- Typecheck: compile passed (part of the build) · Lint: spotless pass
- `trace`: under 1 s

## Coverage
No coverage command run for a targeted review; the spec sets no coverage threshold for STORY-013.

## Acceptance Criteria → Tests
```
✓ AC-013.15  JobRunrInvitationJobQueueTest, ProvisioningPortsCheckTest
✓ AC-013.27  JobRunrInvitationJobQueueTest, ResendInvitationIT, OpsRunnerIT
✓ AC-013.30  OpsAuditRecorderTest, OpsStartupIT
✓ AC-013.31  OpsAuditRecorderTest, ProvisioningPortsCheckTest
! ids in tests but not in the spec: AC-003.8, AC-005.11 (pre-existing, not from this diff)
trace platform (STORY-013): 31/31 acceptance criteria have a test
```
AC-013.1 – AC-013.29 rows are ✓ as well.

## Failures
None.

## Notes
- No flaky or skipped tests. `OpsStartupIT` (19.3 s) is slow by design: it starts a real `ops` process and reads the
  `operator_audit_entry` row it wrote (actor `ops-script:startup-tester`, `create`, `startup`, `DONE`, time set).
- Untested branches (see review findings 1–3): the `@` guard on the site and the OS user, the 63-character cut, and
  "usage error / no site records nothing". `OpsRunnerIT` uses a mock trail but never verifies it.
- `ops-script-static.test.sh` was not re-run (the card does not list it); it does not assert the new
  `-e TSOLVE_OPS_ACTOR` argument.
- Log: `C:\Users\ADMIN\AppData\Local\Temp\claude\s\177629687518\scratchpad\kan522-tests.log`.
