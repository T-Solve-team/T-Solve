# Test Report: platform — Task 28: resend-invitation

**Date:** 2026-12-17
**Tree:** worktree `T-Solve-wt-KAN-521`, branch `feat/KAN-521-platform-resend-invitation`, uncommitted diff on `bf1a43c1`
(6 modified files + untracked `ResendInvitationIT.java`, the same set the developer verified).
**Commands (in `backend/`):**
`mvn verify "-Dtest=JobRunrInvitationJobQueueTest" "-Dit.test=ResendInvitationIT,OpsRunnerIT" "-Dsurefire.failIfNoSpecifiedTests=false"`
(includes `spotless:check`) · `bun harnessclaude/hooks/sdd.ts trace platform STORY-013`

The full suite was not re-run (reviewer rule): the developer's full `verify` on this tree reported 5124 unit + 69 IT,
0 failures, BUILD SUCCESS. No PR exists yet, so there is no GitHub CI result to read.

## Results
- Unit (surefire): `JobRunrInvitationJobQueueTest` — Tests run: 8, Failures: 0, Errors: 0, Skipped: 0 (2.1 s)
- IT (failsafe): `ResendInvitationIT` — Tests run: 13, Failures: 0, Errors: 0, Skipped: 0 (10.1 s)
- IT (failsafe): `OpsRunnerIT` — Tests run: 36, Failures: 0, Errors: 0, Skipped: 0 (14.5 s)
- IT total: Tests run: 49, Failures: 0, Errors: 0, Skipped: 0
- `spotless:check` (3.2.0) ran in the same build; `BUILD SUCCESS`, total time 42.6 s
- Typecheck: compile passed (part of the build) · Lint: spotless pass

## Coverage
No coverage command run for a targeted review; the spec sets no coverage threshold for STORY-013.

## Acceptance Criteria → Tests
```
✓ AC-013.10  OpsRunnerIT
✓ AC-013.13  ops-script-static.test.sh, WorkspaceRulesTest, WorkspaceProvisioningIT, WorkspaceProvisioningRulesIT, OpsRunnerIT
✓ AC-013.17  FirstAdminInvitationJobHandlerTest, JobRunrInvitationJobQueueTest, InvitationEmailIT, InvitationJobQueueIT, ResendInvitationIT, WorkspaceProvisioningIT, OpsRunnerIT
✓ AC-013.18  FirstAdminInvitationJobHandlerTest, JobRunrInvitationJobQueueTest, InvitationEmailIT, InvitationJobQueueIT, ResendInvitationIT, WorkspaceProvisioningIT
✓ AC-013.27  JobRunrInvitationJobQueueTest, ResendInvitationIT, OpsRunnerIT
✓ AC-013.28  ResendInvitationIT, OpsRunnerIT
✓ AC-013.29  ResendInvitationIT
✗ AC-013.30  no test (Task 29, out of scope)
✗ AC-013.31  no test (Task 29, out of scope)
! ids in tests but not in the spec: AC-003.8, AC-005.11 (pre-existing, not from this diff)
trace platform (STORY-013): 29/31 acceptance criteria have a test
```
All AC-013.1 – AC-013.26 rows are ✓ as well (unchanged by this task).

## Failures
None.

## Notes
- No flaky, skipped or slow (>5 s per test) tests seen in the three classes.
- `OpsRunnerIT` uses the real Jobs database: two `resend-invitation` runs leave two `ENQUEUED` rows in `jobrunr_jobs`
  holding the Account id and not the email (edge 62, edge 96 end to end).
- Log: `C:\Users\ADMIN\AppData\Local\Temp\claude\s\307373465382\scratchpad\kan521-targeted.log`.
