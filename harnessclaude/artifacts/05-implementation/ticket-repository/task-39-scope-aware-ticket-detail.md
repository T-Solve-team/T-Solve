# Task 39: Ticket Detail follows the Solution scope; audit action SOLUTION_VERSION_CHANGE

**Module:** ticket-repository
**Assignee:** Trần Trung Hiếu (with Claude)
**Status:** evaluating
**Iteration:** 1

---

## Session 2026-12-09

### Working on: scope-aware-ticket-detail
- Task 39 as extended on 09/12 after the Task 35 and Task 38 reviews: one access rule `TicketOpenAccess.mayOpen`
  (AC-008.1 by Solution scope, AC-008.2 incl. the writer of an open new version, AC-008.3) used by
  `TicketReviewReadServiceImpl.detail`, `visibleVersions` and `TicketReportServiceImpl.report` (its Department-only
  copy removed; access is still checked before status). Fixes BUG-434 (Task 35) and BUG-435 (Task 38).
- Audit (AC-013.17, U6): `SOLUTION_UPDATE` → `SOLUTION_VERSION_CHANGE`, detail key `operation` → `step`
  (START → CREATE, SAVE, SUBMIT, ABANDON).
- Changeset `077-ticket-audit-solution-version-change.sql`, not 074: 074 stays reserved for Task 40 (not landed).
- Decisions with the user (09/12):
  1. Changeset 077 relabels existing audit rows as U6 says; the append-only trigger of 018 is disabled only around
     that one UPDATE in the changeset's transaction (exception to `backend/AGENTS.md` §5, accepted).
     `AuditActionRenameMigrationIT` checks the log is append-only afterwards.
  2. For a non-Published Ticket the Project Manager check uses only the `project_membership` PROJECT_MANAGER row
     (AC-008.2 as written), no longer the session's PM role; the endpoints still require the Resolver or PM role.
  3. BUG-434 and BUG-435 logged in `docs/bug-log.md` as Fixed; their tests carry the bug ids.
- Other deviations: `TicketReportService.report` lost its unused `manager` parameter (controller and
  `NotificationSenderPortsIT` follow); `TicketRepository.holdsTicketRole` (COMPANY scope) reuses
  `isEligibleUpdateAssigneeAccount`; `isOpenVersionWriter` added. The OpenAPI audit-action enum never listed
  `SOLUTION_UPDATE`, so only operation texts changed and the client was regenerated (doc comments only).
- Files: new `TicketOpenAccess`, `TicketOpenAccessImpl`, changeset 077, `TicketOpenAccessTest`, `ScopeTicketDetailIT`,
  `UpdateSolutionAuditIT`, `AuditActionRenameMigrationIT`; changed `AuditAction`, `TicketReportController`,
  `TicketRepository`, `TicketReportService(Impl)`, `TicketReviewReadServiceImpl`, `UpdateSolutionServiceImpl`,
  `db.changelog-master.xml`, tests `SolutionScopeDetailIT` (COMPANY case inverted), `TicketReportApiIT`,
  `UpdateSolutionApiIT`, `TicketIssueAssistMigrationIT`, `TicketReportServiceTest`, `TicketDetailVisibilityTest`,
  `TicketReviewTextTest`, `NotificationSenderPortsIT`; `frontend/openapi/tsolve-api.yaml` and the generated
  `review.ts`, `tickets.ts`; `docs/bug-log.md`.

### Verification (local, no Docker on this machine)
- `mvn spotless:check`: pass. `mvn test-compile`: pass (all ITs compile).
- Unit tests of the changed area (`TicketOpenAccessTest`, `TicketDetailVisibilityTest`, `TicketReviewTextTest`,
  `TicketReportServiceTest`, `UpdateSolutionServiceTest`, `TicketStatusAssistTest`, `SolutionScopeTicketTest`):
  89 run, 0 failures, 0 errors.
- CI unit job locally (`mvn -B -ntp verify -DskipITs`): 4060 run, 0 failures, 151 errors — all from 13 identity /
  security classes that need Docker (`TwoTenantDatabases`), not from this change.
- Frontend: `generate:api` (only the two regenerated files differ, committed with the YAML), `format:check`, `lint`,
  `typecheck`, `test` (146 files, 2210 tests) and `build`: pass.
- `sdd.ts trace ticket-repository STORY-008 STORY-012 STORY-013`: 35/35 acceptance criteria have a test.
- Code commit: default@1166d77b.
- Not run locally: every `*IT` (Testcontainers) and changeset 077 on PostgreSQL — they run on GitHub CI.

### Blockers
none

### Next up
Push the branch and run CI; then evaluate Task 39 and re-evaluate Task 35 (`needs-update-report`) and Task 38
(`update-solution-web`).

## Session 2026-12-09 (CI)

### Working on: scope-aware-ticket-detail — GitHub CI (workflow_dispatch on the branch)
- Run 48398059506 (head 39b84434): `it-other-a` red — `ReviewExpiryIT` and `NeedsUpdateSignalIT` sliced contexts had
  no `TicketOpenAccess` bean; `ReviewDecisionApiIT` (3) and `ReviewUpdateVersionIT` (1) got 403 because they stub the
  review port and never seed `project_membership`, which the new AC-008.2 check reads (in production the port reads
  the same table). Fixed in the tests only: default@2f8093d5. `it-keycloak-a` red on the Keycloak image build
  (environment; main's last run was red on a Keycloak part too).
- Run 48404285368 (head 2f8093d5): `it-other-b` red — `ProjectMembersIT` lists at most 20 ACTIVE Resolvers of the shared
  tenant A, and the accounts added by `ScopeTicketDetailIT` and `UpdateSolutionAuditIT` pushed its nameless candidate
  out. Those ITs now deactivate their accounts in `@AfterAll`: default@1677a865. `it-keycloak-b` red on the Keycloak
  image build again (environment).
- Run 48405875352 (head 1677a865): every job green — backend unit, it-other-a, it-other-b, it-keycloak-a,
  it-keycloak-b; frontend checks and the 4 test parts.

### Next up
Evaluate Task 39; re-evaluate Task 35 (`needs-update-report`) and Task 38 (`update-solution-web`).
