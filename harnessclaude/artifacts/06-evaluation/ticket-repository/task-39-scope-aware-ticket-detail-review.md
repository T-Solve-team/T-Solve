---
module: ticket-repository
feature: scope-aware-ticket-detail
task: 39
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer (Claude)
iteration: 1
---

# Review: ticket-repository — Task 39: Ticket Detail follows the Solution scope; audit action SOLUTION_VERSION_CHANGE

## Summary
Commit range 2ce98c56..1677a865 (code: 1166d77b, 2f8093d5, 1677a865). One access rule, `TicketOpenAccess.mayOpen`
(`backend/src/main/java/vn/tsolve/ticket/service/impl/TicketOpenAccessImpl.java`), now serves Ticket Detail, its
version list and the "report outdated or wrong" check. It follows the spec. Published and Needs update tickets are
checked by their Solution scope (DEPARTMENT: `canAccessDepartment` on the Project's current Department, read on every
call (D54); COMPANY: an ACTIVE account with the Ticket Resolver or Project Manager role; PROJECT: `ProjectRoles`
Resolver or PM of the Project). Any other status is open to the writer, a `project_membership` PROJECT_MANAGER, or the
writer of an open new version (D49 statuses DRAFT, PENDING_REVIEW, CHANGES_REQUESTED, EXPIRED). A missing or inactive
Department opens the ticket to nobody. The report checks access before status, so BUG-434 is fixed. The writer of the
open new version can read the old ticket, so BUG-435 is fixed. Audit entries use `SOLUTION_VERSION_CHANGE` with
`details.step` CREATE/SAVE/SUBMIT/ABANDON, and changeset 077 relabels old rows. I found no blocking issues.

Changeset 077 (the user accepted the exception to AGENTS.md §5) is safe as far as I can tell. It disables the
append-only trigger only around one UPDATE limited to `action = 'SOLUTION_UPDATE'`, re-enables it in the same
changeset, and Postgres DDL is transactional, so if the change fails the trigger stays enabled.
`AuditActionRenameMigrationIT.refusesTheOldActionAndKeepsTheLogAppendOnly_U6_AC_013_17` shows that UPDATE is refused
again afterwards. Its `--rollback` restores only the old CHECK (see Issue 2).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-008.1 (3 scopes + D54), AC-008.2 (writer, membership PM, open-version writer), AC-008.3, AC-012.1/012.3 (scope rule before status), AC-012.5 (Needs update same as Published), AC-013.17 (action, step, both ids, no Solution text) all implemented as written. AC-013.13's backend blocker (BUG-435) is removed. |
| Completeness | pass | Every file and test named in Task 39 is present (the changeset is 077, not 074, because Task 40 has not landed; the task allows this). OpenAPI text and generated client were regenerated. BUG-434 and BUG-435 rows are marked Fixed and name tests that exist and carry the bug ids. |
| Correctness | pass | Local: spotless clean; 82 unit tests in 5 classes pass. CI run 48405875352 (head 1677a865): every job green; all new and changed ITs ran and passed (see test report). |
| Integration | pass | `TicketReportService.report` signature lost `manager`; all callers updated (controller, NotificationSenderPortsIT). Sliced ITs of `review` gained the `TicketOpenAccessImpl` bean and `project_membership` seeding. The second change comes from the agreed rule change (the PM of a non-Published ticket is read from `project_membership` only); the ITs were not weakened. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-repository STORY-008 STORY-012 STORY-013` → **35/35 acceptance criteria
have a test.** Focus criteria:
- AC-008.1: TicketOpenAccessTest, ScopeTicketDetailIT, SolutionScopeDetailIT, TicketReportApiIT, TicketDetailVisibilityTest, TicketDetailIT
- AC-008.2: TicketOpenAccessTest, ScopeTicketDetailIT, TicketDetailVisibilityTest, TicketDetailIT
- AC-012.1 / AC-012.3: TicketReportServiceTest, TicketReportApiIT
- AC-013.13: TicketDraftEditorPage.test.tsx, UpdateSolutionButton.test.tsx (backend access path: ScopeTicketDetailIT BUG_435)
- AC-013.17: UpdateSolutionAuditIT, AuditActionRenameMigrationIT, UpdateSolutionApiIT, TicketIssueAssistMigrationIT

(The trace also lists ids found in tests but not in this spec: AC-005.7/9/11/12, AC-015.2/7, AC-016.1, AC-017.8–10. These come from other modules or older numbering and are not caused by this task.)

## Issues
None block the verdict. All are recommended follow-ups:

1. **Medium (outside Task 39, ticket-review code): the update-assignee check is still Department-only.**
   `backend/src/main/java/vn/tsolve/ticket/service/impl/TicketDecisionServiceImpl.java:221-229` (`assignUpdate`) and
   `TicketReviewReadServiceImpl.java:279-287` (`needsUpdateAssignees`) decide eligibility with `canAccessDepartment`.
   ticket-review D-R6 says the assignee must "may open the Ticket (ticket-repository AC-008.1)". This is the same drift
   BUG-434 had. For a PROJECT-scope ticket, a Department Resolver outside the Project can be assigned. Through D47 they
   can then start the new version and, through the new AC-008.2 clause, read the old PROJECT-scope ticket. For a COMPANY
   ticket, a valid assignee from another Department is refused. Fix: replace the Department check with
   `TicketOpenAccess.mayOpen(assigneeId, ticket)` in both places, with a bug-id test. Log it in `docs/bug-log.md`.
2. **Low: the rollback of changeset 077 cannot succeed once rows were relabelled.**
   `backend/src/main/resources/db/changelog/changes/077-ticket-audit-solution-version-change.sql:33-34`. The rollback
   re-adds the old CHECK without `SOLUTION_VERSION_CHANGE`, and it does not relabel rows back. On any database that holds
   such rows, `ADD CONSTRAINT` fails validation. It fails safely (the change is rolled back and no data is lost), and
   071/072 follow the same pattern. Either document the changeset as roll-forward only, or add the reverse relabel
   inside the same trigger-disable bracket.
3. **Low: N+1 on the version chain.** `TicketReviewReadServiceImpl.java:435-439` calls `mayOpen` for every other
   version. Each call runs `findPlacement` plus one to three access queries, and `detail()` already reads the placement
   at line 380. Chains are short, so the cost is small. A future fix is to resolve the placement once and pass it in.
4. **Low (test gap): no IT step for an EXPIRED open new version.** ScopeTicketDetailIT covers DRAFT, PENDING_REVIEW,
   CHANGES_REQUESTED, PUBLISHED and REJECTED, but not EXPIRED. The JPQL in `TicketRepository.isOpenVersionWriter`
   includes EXPIRED, so this is a test-coverage gap, not a defect.
5. **Info: rolling deploy.** After 077 runs, an instance still on the old code would write `SOLUTION_UPDATE` and hit the
   CHECK, so its Update Solution call would fail. This only matters if deploys overlap.
6. **Info (dashboard-audit AC-002.17, other module):** the OpenAPI `AuditAction` enum
   (`frontend/openapi/tsolve-api.yaml:4607`) and `frontend/src/features/audit-log/hooks/audit-filters.ts`
   `ACTION_LABELS` do not list `SOLUTION_VERSION_CHANGE` ("Solution version change"). `SOLUTION_UPDATE` was never listed
   either, so this is not a regression, but the audit log UI cannot filter or label these entries until
   dashboard-audit implements AC-002.17.

## Assumptions made
- A1: Issue 1 lives in ticket-review's code path (D-R6 / AC-018.2–018.3), not in Task 39's criteria, so it does not fail
  this task. **Judgment call for the user:** treat it as a new bug against ticket-review, or widen Task 39 and fail it?
- A2: The non-Published PM check reads only `project_membership` (session role ignored), as AC-008.2 is written and as
  the user decided on 09/12; the endpoints still require the Ticket Resolver or PM role (AC-008.4).
- A3: I accepted that the ITs cannot run locally (no Docker) and used CI run 48405875352 at head 1677a865 as evidence,
  after checking its log for each relevant IT class.
- A4: The changeset 077 trigger exception was accepted by the user. I reviewed only that it is safe (scoped,
  re-enabled, transactional), not whether it is allowed.

## Test Report
See `task-39-scope-aware-ticket-detail-test-report.md`. Local: spotless clean; 82/82 unit tests pass. CI 48405875352:
unit 4060/0 failures, it-other-a 394/0, it-other-b 904/0, it-keycloak-a 37/0, it-keycloak-b 31/0; frontend checks and
4 test shards green.
