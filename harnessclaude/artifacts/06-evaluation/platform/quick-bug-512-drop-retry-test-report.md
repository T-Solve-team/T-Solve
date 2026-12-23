# Test Report: platform — KAN-607 (quick change, BUG-512): retry the Workspace database drop

**Date:** 2026-12-23
**Commands:** `mvn -q -DskipITs test -Dtest=TenantDatabaseProvisionerTest` (in `backend/`) ·
`bun harnessclaude/hooks/sdd.ts trace platform STORY-013`

## Results
Run by the reviewer:
- `TenantDatabaseProvisionerTest`: Total: 3 · Passed: 3 · Failed: 0 · Skipped: 0 · Duration: 2.6 s, exit 0

Developer's result, not re-run (as the card says); the code and test files are older than both of its reports:
- `mvn spotless:check test`: "Tests run: 5501, Failures: 0, Errors: 0, Skipped: 0 / BUILD SUCCESS"
- `-Dit.test=WorkspaceProvisioningIT`: "Tests run: 20, Failures: 0 / BUILD SUCCESS" (its failsafe report says the same)
- Full suites: GitHub CI on the PR. There is no PR yet, so there is no CI result.

## Red evidence (run by the reviewer)
The same compiled tests against the base class (`c00f4609`), compiled outside the repo: found=3 failed=3.
- `retriesDropRefusedWith42501ThenDropsTheRole_BUG_512`: `IllegalStateException … (SQLState 42501)`
- `retriesDropRefusedWith55006_BUG_512`: `IllegalStateException … (SQLState 55006)`
- `givesUpAfterAFewRefusalsAndKeepsTheSqlState_BUG_512`: `TooFewActualInvocations`

With the changed class: found=3 failed=0.

## Time of one refusal (throwaway `pgvector/pgvector:pg16`, 16.15)
A superuser session held the database open; a NOSUPERUSER owner dropped it.

| Statement | Answer | Time |
|---|---|---|
| `DROP DATABASE … WITH (FORCE)` | 42501 permission denied to terminate process | 33 ms |
| `DROP DATABASE …` without FORCE | 55006 database is being accessed by other users | 5095 ms |

The second row shows PostgreSQL's own wait before it answers 55006. 55006 together with FORCE was not produced here.

## Coverage
Not measured. The spec sets no number for this change.

## Acceptance Criteria → Tests
```
✓ AC-013.6  ConsoleWorkspaceCreateIT.java, WorkspaceProvisioningIT.java, seed/OpsRunnerIT.java
! ids in tests but not in the spec: AC-003.8, AC-005.11
trace platform (STORY-013): 31/31 acceptance criteria have a test
```
The two unknown ids are not in the new test file.

## Failures
None.

## Notes
- The retry is tested with mocks only. The evidence on a real server is the QA measurement (300 drops, 15 refused at
  first, 0 databases left), which was not repeated here.
- Not tested: another SQLState is tried once only; an interrupt during the wait.
