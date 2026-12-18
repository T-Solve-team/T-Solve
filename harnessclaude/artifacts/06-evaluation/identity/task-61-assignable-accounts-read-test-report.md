# Test Report: identity — Task 61: assignable-accounts-read

**Date:** 2026-12-14
**Commands:** `mvn -B verify -Dit.test=AssignableAccountsIT -Dtest=AssignableAccountsImplTest -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false` (backend/; log outside the repo)

## Results
- AssignableAccountsImplTest: 5 run, 0 failed (1.2 s). AssignableAccountsIT: 8 run, 0 failed, 0 skipped (20 s). Exit 0.
- Compile and spotless:check ran in the same `verify`: pass.

## Coverage
Not measured; the spec sets no coverage target.

## Acceptance Criteria -> Tests
`bun harnessclaude/hooks/sdd.ts trace identity STORY-015`: AC-015.8 covered by AssignableAccountsImplTest and AssignableAccountsIT. AC-015.9 and AC-015.10 show no test in this worktree (Tasks 62 and 63).

## Failures
None.

## Notes
The IT uses the shared TwoTenantDatabases container (about 13 s context start). No flaky or skipped tests.
