# Test Report: ticket-repository — Task 39: scope-aware-ticket-detail (attempt 1)

**Date:** 2026-12-10 · **Commit range:** 2ce98c56..1677a865 · **Branch:** feat/KAN-514-ticket-repository-scope-aware-ticket-detail

## Local (no Docker: Testcontainers ITs cannot run here)

| Check | Command (in `backend/`) | Result |
|-------|-------------------------|--------|
| Format | `mvn -q -o spotless:check` | pass |
| Unit tests | `mvn -o test -Dtest='TicketOpenAccessTest,TicketReportServiceTest,TicketDetailVisibilityTest,TicketReviewTextTest,UpdateSolutionServiceTest'` | 82 run, 0 failures, 0 errors |

Per class: TicketOpenAccessTest 20, TicketReportServiceTest 20, TicketDetailVisibilityTest 25, TicketReviewTextTest 14,
UpdateSolutionServiceTest 3.

## GitHub CI — run 48405875352 (workflow_dispatch, head 1677a865)

`gh run view 48405875352`: every job green.

| Job | Tests run | Failures / Errors |
|-----|-----------|-------------------|
| backend-tests (unit) | 4060 | 0 / 0 |
| backend-tests (it-other-a) | 394 | 0 / 0 |
| backend-tests (it-other-b) | 904 | 0 / 0 |
| backend-tests (it-keycloak-a) | 37 | 0 / 0 |
| backend-tests (it-keycloak-b) | 31 | 0 / 0 |
| frontend-checks, frontend-tests 1–4/4 | — | pass |

Task-relevant classes in the CI log (all 0 failures, 0 errors):
ScopeTicketDetailIT 6, UpdateSolutionAuditIT 1, AuditActionRenameMigrationIT 3, TicketReportApiIT 10,
SolutionScopeDetailIT 2, UpdateSolutionApiIT 17, TicketIssueAssistMigrationIT 5, TicketDetailIT 9,
NotificationSenderPortsIT 20, ReviewExpiryIT 5, NeedsUpdateSignalIT 5, ReviewDecisionApiIT 24, ReviewUpdateVersionIT 5,
TicketOpenAccessTest 20.

Note: the unit job log has an annotation `Exception in thread "review-queue-send-1" java.lang.AssertionError: unexpected
send failure`. It comes from a background review-queue thread, not from a Task 39 test, and the job passed. It looks like
flaky noise from an existing test; it is worth a look separately.

## Traceability

`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-008 STORY-012 STORY-013` → 35/35 acceptance criteria
have a test.

## Bug log

- BUG-434 (Critical, Fixed): its tests `TicketReportApiIT.refusesAProjectScopeTicketToADepartmentResolverOutsideTheProject_AC_012_3_AC_008_1_BUG_434`,
  `TicketReportApiIT.reportsACompanyScopeTicketFromAnotherDepartment_AC_012_1_AC_008_1_BUG_434` and
  `TicketReportServiceTest.reportUsesTheTicketOpenRuleBeforeTheStatus_AC_012_1_AC_012_3_BUG_434` exist and passed.
- BUG-435 (High, Fixed): its tests `ScopeTicketDetailIT.theWriterOfAnOpenNewVersionReadsTheOldTicketUntilItIsPublished_AC_008_2_BUG_435`
  and `TicketDetailVisibilityTest.theWriterOfTheOpenNewVersionReadsTheOldTicket_AC_008_2_BUG_435` exist and passed.

## Not run
- The full frontend suite and `generate:api` were not run locally. CI frontend jobs are green, and the diff to
  `src/shared/api/generated` contains doc comments only.
- Coverage numbers were not collected.
