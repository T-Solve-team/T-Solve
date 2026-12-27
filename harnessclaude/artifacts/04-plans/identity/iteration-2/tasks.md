---
module: identity
date: 2026-12-14
total_tasks: 4
owner: Dev
---

# Tasks: identity — iteration 2 (KAN-552)

Spec: artifacts/03-modules/identity/spec.md
Design: artifacts/04-plans/identity/iteration-2/design.md
Master: artifacts/04-plans/identity/design.md

The numbering continues from iteration 1 (the last task there is Task 60). Each task is test-first
(`harnessclaude-tdd`): the named tests fail before the code is written. Every backend test method name cites its AC id
(`…_AC_015_8`). ITs share the existing `TwoTenantDatabases` containers (`backend/AGENTS.md` §8). "Edge I2-n" means row
I2-n of the iteration-2 design's Edge Cases table.

Order: Task 61 is independent. Task 62 comes before Task 63, because both change the Jira sync run classes and Task 63's
IT queues runs through `requestRun()`. Task 64 implements AC-015.11 (answer A of the design's question, decided 14/12).

Knowledge-gap Task 22 (`kg-adapter-identity`, `04-plans/knowledge-gap/iteration-1/tasks.md`) consumes Tasks 61 and
64. It stays a knowledge-gap task and is not part of this plan. The wiring of project-integration's `JiraSyncRequests`
to Task 62 is likewise a project-integration follow-up (design, "Follow-ups owned by other modules").

---

## Task 61: Assignable Accounts read for knowledge-gap — backend (KAN-552)

**Story:** STORY-015
**Feature:** assignable-accounts-read
**Acceptance criteria:** AC-015.8
**Description:** Add identity's own read `AssignableAccounts` in `vn.tsolve.identity.service`:
`List<DirectoryAccount> search(String q, int limit)` and `boolean isAssignable(UUID accountId)`. It returns the
Active Accounts of the bound Workspace that hold PROJECT_MANAGER, TICKET_RESOLVER or KNOWLEDGE_MANAGER and whose full
name or email contains `q` (ignoring case, LIKE wildcards escaped as `UserListQuery.pattern()` does), at most `limit`.
The order is `lower(full_name)`, with empty names last, then `lower(email)`, then `id`. Rules for edge inputs: a null
`q` matches every such Account, `limit <= 0` returns an empty list, a null or unknown id is not assignable, and an
unbound call throws through `TenantScope`. The read is read-only and logs no id or email. This is how identity meets
AC-015.8 under knowledge-gap OD8-A (design, "How identity meets AC-015.8"). Knowledge-gap Task 22's
`integration/KnowledgeGapAssigneesAdapter` maps each `DirectoryAccount` to `AssigneeOption(id, fullName, email)`.
Do not import `vn.tsolve.knowledgegap`, and do not write the adapter here.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/service/AssignableAccounts.java`, `backend/src/main/java/vn/tsolve/identity/service/impl/AssignableAccountsImpl.java`, `backend/src/main/java/vn/tsolve/identity/repository/AssignableAccountsRepository.java`
- Reuse: `backend/src/main/java/vn/tsolve/identity/dto/DirectoryAccount.java`, `backend/src/main/java/vn/tsolve/identity/signin/port/TenantScope.java`
- Test: `backend/src/test/java/vn/tsolve/identity/AssignableAccountsIT.java`:
  - `searchesActiveRoleHoldersByNameOrEmailIgnoringCase_AC_015_8`
  - `excludesDeactivatedEmployeeOnlyAndAdminOnlyAccounts_AC_015_8` (Edge I2-1)
  - `returnsAnAccountWithSeveralRolesOnce_AC_015_8` (Edge I2-2)
  - `matchesWildcardCharactersLiterally_AC_015_8` (Edge I2-3)
  - `findsAnUnnamedAccountByEmailAndSortsItLast_AC_015_8` (Edge I2-4)
  - `returnsAtMostLimitOrderedByFullName_AC_015_8` (Edge I2-5)
  - `answersEligibilityOnlyForActiveRoleHolders_AC_015_8` (Edge I2-1)
  - `readsOnlyTheBoundWorkspace_AC_015_8` (Edge I2-6)
- Test: `backend/src/test/java/vn/tsolve/identity/service/impl/AssignableAccountsImplTest.java`:
  - `returnsEmptyWithoutQueryForNonPositiveLimit_AC_015_8`
  - `treatsNullQueryAsMatchAll_AC_015_8`
  - `isNotAssignableForNullId_AC_015_8`
  - `throwsWhenNoWorkspaceIsBound_AC_015_8` (Edge I2-6)
  - `logsNoAccountIdOrEmail_AC_015_8` (Edge I2-7)
**Dependencies:** none (the `app_user` and `user_role` tables exist). It unblocks knowledge-gap Task 22's assignees adapter.
**Verification:** `cd backend && mvn verify` (it includes `spotless:check`); `bun harnessclaude/hooks/sdd.ts trace identity STORY-015` from the root.
**Estimated size:** small

---

## Task 62: JiraSync.requestRun() — backend (KAN-552)

**Story:** STORY-015, STORY-013
**Feature:** jira-sync-request-run
**Acceptance criteria:** AC-015.9 (and AC-013.2 unchanged)
**Description:** Add the interface `vn.tsolve.identity.service.JiraSync` with `UUID requestRun()`.
`JiraSyncServiceImpl` implements both `JiraSyncService` and `JiraSync`, and `queueRun()` (the POST of AC-013.2) calls
`requestRun()` and ignores the id, so both callers run one code path. `JiraSyncRunRepository.reserve()` returns the
in-flight run's id:
1. Run `INSERT … ON CONFLICT … DO NOTHING RETURNING jira_sync_run_id`.
2. If no row comes back, read the `QUEUED`/`RUNNING` row in a new statement.
3. Retry at most 3 times if the run has finished in between.

The reservation still commits before the offer, and the id is returned even when the offer fails (the run stays
`QUEUED` for the next tick). The method makes no role check, because the HTTP guard of AC-013.22 stays on the
controller. An unbound call throws. The controller still answers 202 with no body, and the OpenAPI contract does not
change.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/service/JiraSync.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/service/impl/JiraSyncServiceImpl.java`, `backend/src/main/java/vn/tsolve/identity/repository/JiraSyncRunRepository.java`
- Test: `backend/src/test/java/vn/tsolve/identity/JiraSyncRunIT.java` (extend):
  - `requestRunQueuesOneRunAndReturnsItsId_AC_015_9`
  - `requestRunReturnsTheQueuedOrRunningRunId_AC_015_9` (Edge I2-8)
  - `concurrentRequestRunAndSyncNowShareOneRunId_AC_015_9_AC_013_2` (Edge I2-9)
  - `requestRunInsertsAgainWhenTheInFlightRunFinishes_AC_015_9` (Edge I2-10)
  - `requestRunReturnsTheIdWhenTheOfferFails_AC_015_9` (Edge I2-11)
  - `requestRunUsesOnlyTheBoundWorkspace_AC_015_9` (Edge I2-6)
  - The existing `coalescesConcurrentManualAndRecurringEnqueues_AC_013_1_AC_013_2` and `recoversInterruptedReservations_AC_013_2` stay green (Edge I2-12).
- Test: `backend/src/test/java/vn/tsolve/identity/service/impl/JiraSyncServiceImplTest.java`:
  - `queueRunDelegatesToRequestRun_AC_013_2_AC_015_9`
  - `requestRunThrowsWhenNoWorkspaceIsBound_AC_015_9`
- `backend/src/test/java/vn/tsolve/identity/controller/JiraSyncControllerTest.java` is unchanged and stays green (`rejectsAnonymousAndNonAdminWithoutQueueOrResult_AC_013_22`; Edge I2-12).
**Dependencies:** none (iteration-1 Task 54 is merged). It unblocks the project-integration follow-up that backs `JiraSyncRequests` with `JiraSync`.
**Verification:** `cd backend && mvn verify`; `bun harnessclaude/hooks/sdd.ts trace identity STORY-015` from the root.
**Estimated size:** small

---

## Task 63: Publish JiraSyncFinished after a succeeded run — backend (KAN-552)

**Story:** STORY-015, STORY-013
**Feature:** jira-sync-finished-event
**Acceptance criteria:** AC-015.10 (for runs of AC-013.1 and AC-013.2)
**Description:** Change `JiraSyncJobHandler`:
- Inject `ApplicationEventPublisher`.
- Read the bound `workspaceId` at the start of `execute`.
- Have the success transaction return true only when `lockAttempt` held and `runs.succeed(...)` ran.
- After that `TransactionTemplate` has returned (the commit is done), publish
  `new vn.tsolve.common.event.JiraSyncFinished(workspaceId, runId)` with no transaction open, and only then.

No event is published for a `FAILED` run: a failed or timed-out Jira read, a missing token, or a reconciliation that
throws and rolls back. No event is published either when `claim` or `lockAttempt` is false. Wrap the publication in its
own `try/catch (RuntimeException)` that logs only the exception class name, so a listener failure leaves the run
`SUCCEEDED` and never reaches `fail(...)`. In the ITs that execute the job, add `@MockBean TrackerProjectService` so
that `ProjectSyncListener`, which now runs, does not reach Jira (Edge I2-18).
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/identity/service/impl/JiraSyncJobHandler.java`
- Reuse: `backend/src/main/java/vn/tsolve/common/event/JiraSyncFinished.java` (unchanged; consumer `backend/src/main/java/vn/tsolve/project/service/impl/ProjectSyncListener.java` unchanged)
- Test: `backend/src/test/java/vn/tsolve/identity/JiraSyncRunIT.java` (extend; a `@TestConfiguration` listener records each event and the run's status read from a new connection):
  - `publishesJiraSyncFinishedOnceAfterTheSucceededRunCommits_AC_015_10` (Edge I2-13: also a warning-only run with zero changes)
  - `publishesNothingForAFailedJiraRead_AC_015_10` (Edge I2-14)
  - `publishesNothingWhenReconciliationRollsBack_AC_015_10` (Edge I2-14)
  - `publishesTheEventOfEachWorkspaceWithItsOwnId_AC_015_10` (Edge I2-19)
  - `publishesAfterScheduledAndSyncNowRuns_AC_015_10_AC_013_1_AC_013_2`
- Test: `backend/src/test/java/vn/tsolve/identity/service/impl/JiraSyncJobHandlerTest.java`:
  - `publishesNothingWhenTheClaimOrAttemptLockIsLost_AC_015_10` (Edge I2-15)
  - `keepsTheRunSucceededWhenAListenerThrows_AC_015_10` (Edge I2-16: `fail` never called, no "Jira sync failed" log)
  - `publishesOutsideAnyTransaction_AC_015_10`
- Modify if needed (Edge I2-18): `backend/src/test/java/vn/tsolve/identity/JiraUserReconciliationIT.java`, `backend/src/test/java/vn/tsolve/identity/ProjectHandoverIT.java` (`@MockBean TrackerProjectService` where they execute the job)
**Dependencies:** Task 62 (same classes; the IT queues runs with `requestRun()`). Consumer: project-integration Task 16's `ProjectSyncListener`, which is already on `main`.
**Verification:** `cd backend && mvn verify`; `bun harnessclaude/hooks/sdd.ts trace identity STORY-015` from the root, which must list a test for AC-015.8, AC-015.9 and AC-015.10.
**Estimated size:** small

---

## Task 64: Department names including Deleted Departments — backend (KAN-552)

**Story:** STORY-015
**Feature:** department-names-read
**Acceptance criteria:** AC-015.11 (answer A, user decision 14/12)
**Description:** Add
`vn.tsolve.identity.service.DepartmentNames` with `Map<UUID, String> names(Set<UUID> departmentIds)`, the exact shape
of knowledge-gap's `GapDepartmentNames`. It answers the name of every Department of the bound Workspace with one of
those public ids, whatever its `status`; nothing for an unknown id; an empty map for a null or empty set; read-only;
the Workspace is bound first. Knowledge-gap Task 22's `integration/KnowledgeGapDepartmentNamesAdapter` delegates to it
unchanged.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/service/DepartmentNames.java`, `backend/src/main/java/vn/tsolve/identity/service/impl/DepartmentNamesImpl.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/repository/UserListRepository.java` (add `namesByPublicIds(Set<UUID>)` next to `departments()`)
- Test: `backend/src/test/java/vn/tsolve/identity/DepartmentNamesIT.java` (`returnsNamesOfActiveAndDeletedDepartments_AC_015_11`, `omitsUnknownIdsAndAnswersEmptyForEmptySet_AC_015_11`, `readsOnlyTheBoundWorkspace_AC_015_11`)
**Dependencies:** the approved spec change adding AC-015.11. It unblocks knowledge-gap Task 22's Department names adapter.
**Verification:** `cd backend && mvn verify`; `bun harnessclaude/hooks/sdd.ts trace identity STORY-015`.
**Estimated size:** small

---

## Task 65: Jira account of an Account — backend (KAN-544)

**Story:** STORY-001
**Feature:** account-tracker-id-lookup
**Acceptance criteria:** AC-001.83 (tracker OD4 option (a), user decision 09/12)
**Description:** `JiraAccountLinkLookup.trackerAccountId(UUID accountId)` reads `jira_account_links` by `account_id`
(unique since changeset 059). `integration.ResolverJiraAccountsAdapter` serves the tracker's `ResolverJiraAccounts`, so
a hand-over assigns the default or recommended Resolver in Jira (tracker AC-021.1, AC-021.3, AC-023.3).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/integration/ResolverJiraAccountsAdapter.java`
- Modify: `backend/src/main/java/vn/tsolve/identity/service/JiraAccountLinkLookup.java`, `backend/src/main/java/vn/tsolve/identity/service/impl/JiraAccountLinkLookupImpl.java`, `backend/src/main/java/vn/tsolve/identity/jiralink/JiraAccountLinkRepository.java`
- Test: `JiraAccountLinkLookupImplTest`, `JiraAccountLinkRepositoryIT`, `ResolverJiraAccountsAdapterTest`, `IssueAssistContextIT`
**Dependencies:** none
**Estimated size:** small

---

## Task 66: My Solutions leaves My Profile (KAN-335)

**Story:** STORY-003
**Feature:** my-solutions-link
**Acceptance criteria:** AC-003.25, AC-003.7, AC-003.10, AC-003.14 (reworded)
**Description:** The Solutions screen with the Mine filter replaces My Solutions (search Purpose 8; user decision and UX review
23/12). Remove the hidden section, its hooks and mocks, `GET /me/solutions`, `GET /me/solutions/summary` and the
`WrittenTicketLookup` port with its DTOs; add the link "My Solutions" to the Account card. Replaces Tasks 17–19c (My
Solutions parts), 20 and 21; the features `my-solutions-*` in progress.json are history only.
**Files:** `frontend/src/features/my-profile/**`, `frontend/openapi/tsolve-api.yaml`, `backend/src/main/java/vn/tsolve/{identity,common/session}/**` and their tests
**Dependencies:** none
**Estimated size:** small

---

## Task 67: Jira connection reader for the platform gauge — backend (KAN-614, PR 1)

**Story:** STORY-013
**Feature:** jira-connected-signal
**Acceptance criteria:** AC-013.26, AC-013.27
**Description:** `JiraConnectionReader` as in the design "Console signals — KAN-614". The gauge itself is platform
Task 38.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/identity/service/JiraConnectionReader.java`, `backend/src/main/java/vn/tsolve/identity/service/impl/JiraConnectionReaderImpl.java`
- Test: `backend/src/test/java/vn/tsolve/identity/service/impl/JiraConnectionReaderImplTest.java`
  - `connectedWhileATokenIsHeld_AC_013_26`
  - `connectedAfterAUsersSyncHasSucceeded_AC_013_26`
  - `notConnectedWithoutTokenOrSuccess_AC_013_26`
  - `notConnectedWithOnlyFailedRuns_AC_013_26`
  - `failedReadThrows_AC_013_27`
  - `logsNoToken_AC_013_27`
**Dependencies:** none
**Visible result:** none on screen until platform Task 38.
**Estimated size:** small

## Task 68: Sign-in activity of one Workspace — backend (KAN-614, PR 3)

**Story:** STORY-001
**Feature:** sign-in-activity-port
**Acceptance criteria:** AC-001.85, AC-001.86
**Description:** `signInActivity` on `WorkspaceAccountReader`, as in the design "Console signals — KAN-614".
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/identity/service/WorkspaceAccountReader.java`, `service/impl/WorkspaceAccountReaderImpl.java`, `account/AccountRepository.java` (or the repository that holds the sign-in queries)
- Create: `backend/src/main/java/vn/tsolve/identity/dto/SignInActivity.java`
- Test: `backend/src/test/java/vn/tsolve/identity/WorkspaceSignInActivityIT.java`
  - `answersTheLatestSignInAndTheCountSince_AC_001_85`
  - `countsAccountsOfEveryStatus_AC_001_85`
  - `answersNothingAndZeroWithoutSignIns_AC_001_85`
  - `readsOnlyTheAskedWorkspace_AC_001_85`
  - `unreadableWorkspaceThrowsWithoutAccountData_AC_001_86`
**Dependencies:** none. Platform Console Task 25 uses it.
**Visible result:** none on screen until platform-console Task 25.
**Estimated size:** small

## Task 69: No hand-over to the same Project Manager — backend (BUG-667, KAN-652)

**Story:** STORY-016
**Feature:** handover-same-manager
**Acceptance criteria:** AC-016.7
**Description:** `ProjectHandoverServiceImpl.stage` removes a waiting hand-over when its previous Project Manager is an
Active Project Manager of the Project again, before it is marked ready.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/identity/service/impl/ProjectHandoverServiceImpl.java`
- Test: `backend/src/test/java/vn/tsolve/identity/service/impl/ProjectHandoverServiceImplTest.java`, named with BUG-667
**Dependencies:** none
**Visible result:** no "Handed over from A to A" notification.
**Estimated size:** small

## Task 70: Project key of a Jira role in the mapping options (BUG-665, KAN-665)

**Story:** STORY-012
**Feature:** jira-role-project-key
**Acceptance criteria:** AC-012.2, AC-012.11
**Description:** The options carry an optional `projectKey` for a role of one team-managed project; the tab Jira mapping
shows "Administrator (HR)". The saved mapping keeps the plain role name.
**Files:**
- Modify: `backend/src/main/java/vn/tsolve/identity/dto/JiraMappingOptionsResponse.java`, `service/impl/JiraDirectoryReaderImpl.java`, `frontend/openapi/tsolve-api.yaml` and the generated client, `frontend/src/features/users/components/JiraMappingForm.tsx`
- Test: `JiraDirectoryReaderImplTest.java`, `JiraMappingPage.test.tsx`, named with BUG-665
**Dependencies:** none
**Visible result:** roles with the same name can be told apart on the tab Jira mapping.
**Estimated size:** small

## Task 71: Project members written by T-Solve — backend (KAN-675)

**Story:** STORY-017
**Feature:** project-members-port
**Acceptance criteria:** AC-017.1, AC-017.2, AC-017.3, AC-017.4, AC-017.5, AC-017.6
**Description:** The port `ProjectMembers` for the Members tab of project-integration: the source of the members, the candidates,
add and remove under the lock of role updates, the derived Roles of the changed Accounts only, and the pending hand-over
of a removed Project Manager. Saving a Jira mapping takes the same lock.
**Files:**
- Create: `identity/service/ProjectMembers.java`, `service/impl/ProjectMembersImpl.java`, `repository/ProjectMembersRepository.java`, `dto/ProjectMemberCandidate.java`, four exceptions in `identity/exception/`
- Modify: `identity/repository/JiraMappingRepository.java`
- Test: `backend/src/test/java/vn/tsolve/project/ProjectMemberChangesIT.java` (named with AC-017.x)
**Dependencies:** none
**Visible result:** none on screen until project-integration Task 30.
**Estimated size:** medium

## Task 72: Say where Project roles come from (KAN-675)

**Story:** STORY-012, STORY-014
**Feature:** project-roles-source
**Acceptance criteria:** AC-012.12, AC-014.2
**Description:** The tab Jira mapping asks with `MSG_NEW_IDENTITY_3` before the first role mapping is saved; User Detail
labels the Roles Project Manager and Resolver "From Projects" while no Jira project role is mapped.
**Files:**
- Modify: `frontend/src/features/users/components/{JiraMappingForm,FromJiraLabel,UserRolesForm}.tsx`, `src/shared/messages/catalog.ts`
- Test: `JiraMappingPage.test.tsx`, `UserRolesPage.test.tsx`
**Dependencies:** none
**Visible result:** the question before the save, and the label on User Detail.
**Estimated size:** small

## Task 73: Several Departments per user (KAN-676)

**Story:** STORY-004, STORY-005, STORY-007, STORY-013, STORY-014, STORY-015
**Feature:** several-departments
**Acceptance criteria:** AC-004.9, AC-004.10, AC-005.9, AC-005.12, AC-007.10, AC-007.13, AC-013.7, AC-013.30
**Description:** Changeset 096 adds `user_department` and copies the Department every Account has now; the old columns stay,
unused, until a later changeset drops them. The Jira synchronisation gives a person every Department of their groups. The
User List, User Detail, Add user and the role form show and take several Departments; the mark "Department conflict" is gone.
**Files:**
- Create: `db/changelog/changes/096-identity-user-department.sql`, `identity/repository/UserDepartments.java`
- Modify: `identity/repository/{JiraUserSync,ScopeAccess,UserCreation,UserDetail,UserList,UserRoleUpdate}Repository.java`, their services, `common/session`, `frontend/openapi/tsolve-api.yaml`, `frontend/src/features/users`
- Test: `UserDepartmentMigrationIT.java`, `UserListIT.java`, `UserCreationIT.java`, `UserRoleUpdateIT.java`, `JiraUserReconciliationIT.java`, `UserRolesPage.test.tsx`, `UserListPage.test.tsx`
**Dependencies:** none
**Visible result:** a user can have several Departments on every user screen.
**Estimated size:** large
