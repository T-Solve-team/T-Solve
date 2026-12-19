# Test Report: identity — KAN-577: BUG-509 Jira sync audit port

**Date:** 2026-12-17
**Commands:**
- Developer (card): `mvn -B spotless:check test verify -Dit.test=JiraSyncAuditLogIT,JiraSyncRunIT,JiraUserReconciliationIT`
- Reviewer: `mvn -B verify -Dtest=NONE -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dit.test=JiraMappingIT,JiraSyncAuditLogIT -Dfailsafe.runOrder=alphabetical`
  (log outside the repo: `C:\Users\ADMIN\AppData\Local\Temp\claude\s\043968000785\scratchpad\kan577-order.log`)

## Results
- Developer: unit 5149 / 0 failed; IT 47 / 0 failed (JiraSyncAuditLogIT 2, JiraSyncRunIT 21,
  JiraUserReconciliationIT 24); spotless pass. Failsafe reports written 20:45–20:51, after the last edit (20:43).
- Reviewer order run: Total 8 · Passed 7 · Errors 1 · Skipped 0. JiraMappingIT 6/6 pass; JiraSyncAuditLogIT 1 error.
- Full suites: not run locally (CLAUDE.local.md §3); no PR yet, so no `gh pr checks` result.

## Coverage
Not measured (no coverage command in the card; the spec sets no threshold).

## Acceptance Criteria → Tests
```
trace identity (STORY-012, STORY-013): 35/35 acceptance criteria have a test
  ✓ AC-012.7  JiraMappingIT, JiraSyncAuditLogIT (mis-tag, see review finding 4)
  ✓ AC-013.12 JiraSyncRunIT, JiraUserReconciliationIT
  ✓ AC-013.20 JiraUserReconciliationIT
trace platform (STORY-016): ✓ AC-016.12 infra/tests/monitoring-config.test.sh, infra/tests/monitoring.test.sh
```

## Failures
### `JiraSyncAuditLogIT` — `recordsMappingChange_BUG_509_AC_012_7`
- Error: `org.springframework.dao.IncorrectResultSizeDataAccessException: Incorrect result size: expected 1, actual 9`
  at `JiraSyncAuditLogIT.java:90`.
- Cause: `JiraMappingIT` writes `JIRA_MAPPING` audit rows for ACME into the shared `tenant_a` and does not delete
  them; the new test's `queryForObject` expects exactly one. Both classes run in CI part `it-other-b` in one JVM, so
  the result depends on class order. Real, not flaky: deterministic for this order.
- Suggested fix: query only this test's row (random marker in details, or count before/after).

## Notes
- BUG-509 regression test (`recordsSyncAuditWithRealPort_BUG_509`) is real: its context registers no test double
  for `JiraSyncAuditLog` (`JiraUserReconciliationIT.Fixtures` is a `@TestConfiguration`, not scanned), so without
  the adapter the `@Autowired JiraSyncAuditLog` field has no bean and the reconciler throws "audit port missing".
  Not confirmed by reverting (reviewer makes no edits).
- The reviewer run overwrote `backend/target/failsafe-reports` in the worktree (gitignored build output).
