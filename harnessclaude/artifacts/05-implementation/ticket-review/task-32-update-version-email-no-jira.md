# Task 32: No "Update in Jira" for a new version

**Module:** ticket-review
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

---

## Session 2026-12-18

### Working on: update-version-email-no-jira (KAN-585)
- `SolutionNotifier.decided` passes no `jiraIssueKey` when the decided Ticket is of source Update; the target `key`
  stays the Ticket ID for display. notification AC-005.10 then composes the SOLUTION_REJECTED and
  SOLUTION_CHANGES_REQUESTED email with only "Open in T-Solve" (AC-010.1, ticket-repository D58). `waitingReview`
  keeps passing its issue key as both keys.
- Tests in `backend/src/test/java/vn/tsolve/ticket/service/impl/SolutionNotifierTest.java`:
  `AC_010_1_aNewVersionGetsNoJiraIssueKeySoItsEmailHasNoUpdateInJira` (Reject and Request Changes) and
  `AC_010_1_aSolutionFormTicketKeepsItsJiraIssueKey`.
- Commit: default@b68f167d.
- `FILE_STORAGE_ENDPOINT= mvn -Dapi.version=1.44 verify`: unit 5034 passed; IT 1618, 1 failure — BUG-514
  (`HttpMetricsLabelIT`, platform), as in ticket-repository Tasks 44 and 45. Spotless passed.
- `sdd.ts trace ticket-review STORY-010` reports 0/4, as before this task: the notifier tests live under
  `vn/tsolve/ticket/service/impl`, outside the module's `paths` in module.md. Not changed here (harness file);
  adding that test path to ticket-review's `paths` would fix the report.

### Blockers
none

### Next up
all KAN-585 features complete
