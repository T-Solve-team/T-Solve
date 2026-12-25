---
module: identity
date: 2026-12-14
---

# Design: identity — iteration 2: ports for knowledge-gap and project-integration (KAN-552)

Master: artifacts/04-plans/identity/design.md
Spec: artifacts/03-modules/identity/spec.md, STORY-015 (AC-015.8, AC-015.9, AC-015.10) and STORY-013 (AC-013.1, AC-013.2)

Builds on: [iteration-1 design, "Jira identity synchronisation — KAN-539"](../iteration-1/design.md#jira-identity-synchronisation--kan-539)
and its Tasks 43–54. Knowledge-gap side: `04-plans/knowledge-gap/iteration-1/design.md` (OD5-A, OD8-A) and its
Task 22 (`kg-adapter-identity`). Project side: `04-plans/project-integration/design.md` W2, W3.

## Architecture Overview

Three criteria of STORY-015 are approved but have no task and no code on `main` (Changelog row 2026-12-08). They are
identity reads and one event that other modules already wait for:

| AC | Consumer on `main` | What waits today |
|----|--------------------|------------------|
| AC-015.8 | `knowledgegap/service/KnowledgeGapAssignees`, injected as `ObjectProvider` in `knowledgegap/service/impl/GapPorts` | No bean: `searchAssignees` answers `List.of()`, `isEligibleAssignee` false |
| AC-015.9 | `project/service/JiraSyncRequests` (consumer port, `void requestRun()`) | `LoggingJiraSyncRequests` stand-in via `ProjectPortsConfig` `@ConditionalOnMissingBean` |
| AC-015.10 | `project/service/impl/ProjectSyncListener` (`@TransactionalEventListener(AFTER_COMMIT, fallbackExecution = true)` on `common/event/JiraSyncFinished`) | Nobody publishes the event, so the listener never runs |

The plan adds, all inside `vn.tsolve.identity`:

1. **`AssignableAccounts`** (Task 61) — identity's own read of the Active Accounts holding PROJECT_MANAGER,
   TICKET_RESOLVER or KNOWLEDGE_MANAGER. It does not import `knowledgegap`.
2. **`JiraSync`** (Task 62) — the Spring bean of AC-015.9. `JiraSyncServiceImpl` implements it, and "Sync now"
   (`JiraSyncController` → `JiraSyncService.queueRun()`) goes through the same method.
3. **Publishing `JiraSyncFinished`** (Task 63) — `JiraSyncJobHandler` publishes the event after the transaction that
   records `SUCCEEDED` has committed.
4. **`DepartmentNames`** (Task 64, **blocked** on the open question below) — the read that knowledge-gap's
   `GapDepartmentNames` adapter needs (OD5-A).

```
knowledge-gap                       vn.tsolve.integration (KG Task 22)          identity (this plan)
GapPorts ─► KnowledgeGapAssignees ◄─ KnowledgeGapAssigneesAdapter ───────────► AssignableAccounts       (Task 61)
GapPorts ─► GapDepartmentNames    ◄─ KnowledgeGapDepartmentNamesAdapter ─────► DepartmentNames          (Task 64)

project-integration                                                          identity
JiraSyncRequests (W2) ── (project-integration follow-up, see below) ───────► JiraSync.requestRun()    (Task 62)
ProjectSyncListener ◄── JiraSyncFinished (common/event, after commit) ◄──── JiraSyncJobHandler       (Task 63)
```

### How identity meets AC-015.8 ("THE identity module SHALL implement knowledge-gap's port")

Knowledge-gap decision OD8-A (user, 09/12) applies. A class in `vn.tsolve.identity` that implemented
`vn.tsolve.knowledgegap.service.KnowledgeGapAssignees` would make identity depend on knowledge-gap. Knowledge-gap
already depends on identity (`module-map.md`; `GapPorts` imports `identity.service.UserListService`), so that would
be a module cycle, which `backend/AGENTS.md` §1 forbids. So:

- identity holds every rule of AC-015.8 in its own read `vn.tsolve.identity.service.AssignableAccounts`: which
  Accounts qualify (Active, holding one of the three Roles), the match (full name or email contains `q`, ignoring
  case), the `limit`, the order (full name) and the eligibility answer. Its tests are named `…_AC_015_8`.
- knowledge-gap Task 22 (`kg-adapter-identity`) writes
  `vn.tsolve.integration.KnowledgeGapAssigneesAdapter implements KnowledgeGapAssignees`. The adapter only delegates
  and maps `DirectoryAccount(id, email, fullName, active)` to `AssigneeOption(id, fullName, email)`. It has no rule of
  its own. This is the pattern of `integration/KnowledgeGapSolutionLinksAdapter` over ticket-repository's
  `SolutionUses.publishedTitle`.

So identity provides the behaviour of `KnowledgeGapAssignees` through its own service, and the port is wired in the
neutral `integration` package. This is the reading of "implements" that OD8-A recorded ("No spec text changes:
'implements' is met through the owner's service"). The identity spec needs no edit. Task 22 stays a knowledge-gap task:
this plan neither writes nor tests the adapter, and it shapes `AssignableAccounts` so that the adapter is a one-line
mapping for each method.

## Data Model

No new table, column or changeset.

- `AssignableAccounts` reads `app_user` (`id`, `full_name`, `email`, `status`) and `user_role` (`user_id`, `role`).
- `JiraSync.requestRun()` uses `jira_sync_run` (changeset `065-identity-jira-sync-run.sql`) and its partial unique index
  `uq_jira_sync_run_in_flight ON ((true)) WHERE status IN ('QUEUED','RUNNING')`. At most one run is in flight per
  Workspace database, and that run's `jira_sync_run_id` is the id to return.
- `JiraSyncFinished(UUID workspaceId, UUID runId)` already exists in `common/event` (project-integration Task 16, W3).
  `runId` is `jira_sync_run.jira_sync_run_id`, and `workspaceId` is the Workspace bound while the job runs.
- `DepartmentNames` (Task 64) reads `department` (`public_id`, `name`) of every `status`.

## Interfaces (new, in `vn.tsolve.identity.service`)

```java
/** Active Accounts holding PROJECT_MANAGER, TICKET_RESOLVER or KNOWLEDGE_MANAGER in the bound Workspace (AC-015.8). */
public interface AssignableAccounts {
    /** At most {@code limit} such Accounts whose full name or email contains {@code q}, ignoring case, by full name. */
    List<DirectoryAccount> search(String q, int limit);

    /** True exactly when the Account is such an Account. */
    boolean isAssignable(UUID accountId);
}

/** Queues a Jira user synchronisation run of the bound Workspace, as "Sync now" does (AC-015.9, AC-013.2). */
public interface JiraSync {
    /** Id of the queued run, or of the run already queued or running. */
    UUID requestRun();
}

/** Task 64, blocked on the open question: names of Departments of any status, by public id. */
public interface DepartmentNames {
    Map<UUID, String> names(Set<UUID> departmentIds);
}
```

`DirectoryAccount` (`identity/dto`) is reused as the row type. It already carries `id`, `email`, `fullName` and
`active`, and knowledge-gap already reads it through `AccountDirectory`. No knowledge-gap type crosses into identity.

## Rules (how the criteria are met)

### AC-015.8 — `AssignableAccounts` (Task 61)

- `AssignableAccountsImpl` (`@Service`, `service/impl`) calls `tenantScope.currentWorkspaceId()` before anything
  else, so an unbound call throws as every STORY-015 read does (AC-015.3 pattern). It then delegates to
  `repository/AssignableAccountsRepository` (`NamedParameterJdbcTemplate`, like `UserListRepository`).
- Search SQL: `SELECT u.id, u.email, u.full_name FROM app_user u WHERE u.status = 'ACTIVE' AND EXISTS (SELECT 1 FROM
  user_role r WHERE r.user_id = u.id AND r.role IN ('PROJECT_MANAGER','TICKET_RESOLVER','KNOWLEDGE_MANAGER')) AND
  (lower(coalesce(u.full_name,'')) LIKE :pattern ESCAPE '\' OR lower(u.email) LIKE :pattern ESCAPE '\') ORDER BY …
  LIMIT :limit`. The `EXISTS` returns an Account with several Roles once. The pattern escapes `\`, `%` and `_` as
  `UserListQuery.pattern()` does, so `q = "a_b"` matches only the literal text.
- `isAssignable(id)` uses the same Active-and-Role condition with `u.id = :id`.
- The read writes no row, records no audit event and logs no Account id or email (applied by analogy: AC-015.6 names only AC-015.1, .4 and .5; a design choice for STORY-015
  reads).

Decided in planning (builder check, minor):

- **Order.** "Ordered by full name" is read as `lower(full_name)` ignoring case, as every other identity list is
  ordered (AC-007.9, AC-004.x). An Account with a null or empty full name (an Account that has not signed in yet,
  AC-010.1) sorts after the named ones. The tie-breakers are `lower(email)` and then `id`, so the order is stable
  under `limit`.
- **`q`.** A null `q` is treated as `""` and matches every eligible Account ("contains" the empty string). identity
  does not trim; knowledge-gap trims `q` itself (KG AC-004.4) before it calls the port.
- **`limit`.** `limit <= 0` returns an empty list without a query. identity sets no upper cap of its own, because the
  caller passes 20 (KG AC-004.4).
- **`isAssignable(null)`** and an unknown id return false without throwing.

### AC-015.9 — `JiraSync.requestRun()` (Task 62)

- `JiraSyncServiceImpl implements JiraSyncService, JiraSync`. `queueRun()` (the POST of AC-013.2) becomes
  `requestRun()` with its result ignored, so the Java call and "Sync now" run the same code: the same reservation, the
  same offer to `TenantJobService`/`WebJobQueue`, and the same `recoverRunning = false`. `queueRecurringRun()` is
  unchanged.
- `JiraSyncRunRepository.reserve()` changes from `void` to `UUID`:
  1. `INSERT INTO jira_sync_run DEFAULT VALUES ON CONFLICT ((true)) WHERE status IN ('QUEUED','RUNNING') DO NOTHING
     RETURNING jira_sync_run_id`. A returned row means this call queued the run.
  2. Otherwise `SELECT jira_sync_run_id FROM jira_sync_run WHERE status IN ('QUEUED','RUNNING')`, in a new statement,
     so that a row committed by a concurrent caller is visible under READ COMMITTED.
  3. If step 2 finds nothing, the in-flight run has finished in between, so repeat from step 1. After 3 attempts,
     throw `IllegalStateException`. That bound is a design choice, not a spec requirement; it is only reached under a pathological race.
  The reservation commits in its own transaction before the offer (existing behaviour), and the id is returned even
  when the offer to JobRunr fails. That run stays `QUEUED`, not `enqueued`, and the next recurring tick offers it
  again (existing `catch` in `reserveAndOffer`). This is the same as AC-013.2, which answers 202 in that case.
- `requestRun()` makes no role check. AC-013.22 guards the HTTP endpoint, and the Java caller (project-integration
  AC-014.4) is responsible for its own authorization. An unbound call throws through `scope.currentWorkspaceId()`.
- The controller keeps `202` with an empty body. The OpenAPI contract does not change.

### AC-015.10 — publish `JiraSyncFinished` (Task 63)

- `JiraSyncJobHandler` gains `ApplicationEventPublisher events`. In `run(runId)`, the success transaction returns
  whether `runs.lockAttempt(...)` held and `runs.succeed(...)` ran. **After** `transactions.execute(...)` has returned
  (the commit is done), and only in that case, the handler calls
  `events.publishEvent(new JiraSyncFinished(workspaceId, runId))` with no transaction open. It still runs inside `runs.withExecutionLock`, so the listeners (`ProjectSyncListener`) run while the session advisory lock is held; accepted, because the lock only serialises sync runs of the same Workspace. `workspaceId` is the value
  of `scope.currentWorkspaceId()` read at the start of `execute`.
- The event is not published from inside the transaction. A plain `@EventListener` would then see uncommitted data,
  and the spec says "after the commit". `ProjectSyncListener` declares `fallbackExecution = true`, so it runs
  synchronously on publication outside a transaction. Its nested `tenantContext.runIn(workspaceId, …)` is allowed
  because the same Workspace is already bound (`ThreadLocalTenantContext.runIn`).
- No event is published in these cases:
  - the read fails (`JiraDirectoryUnavailableException` or any other `RuntimeException`, the `FAILED` path of
    AC-013.18);
  - reconciliation throws (the transaction rolls back and the run is recorded `FAILED`);
  - `lockAttempt` is false (another attempt owns the run);
  - `claim` is false (the run is already finished).
- A listener that throws must not turn a committed `SUCCEEDED` run into a failure log or a second attempt. The publish
  is wrapped in its own `try/catch (RuntimeException)`, which logs only the exception class name (no Workspace id, as
  the current handler does). Without it, the outer `catch` would call `fail(...)`. `fail` would match no row, because
  `attempt_id` is already null, but it would log "Jira sync failed" for a run that succeeded.

Decided in planning (builder check, minor): Ordering with STORY-016. `ProjectHandoverServiceImpl` delivers
`ProjectHandedOver` in an `afterCommit` synchronisation of the same transaction, so it runs before
`JiraSyncFinished`. Neither listener depends on the other.

### Task 64 — `DepartmentNames` (blocked)

Knowledge-gap OD5-A (user, 09/12) chose "identity gains a read of names including Deleted Departments". Its port
`GapDepartmentNames.names(Set<UUID>)` today falls back to `UserListService.departments()` (Active only). The read
itself would be one query: `SELECT public_id, name FROM department WHERE public_id IN (:ids)`, any `status`, an empty
map for a null or empty set, and the Workspace bound first. The **identity spec has no criterion for it**. STORY-015
lists AC-015.1–015.10, the Interface Contracts list no Department-names read, and identity's iteration-1 Task 47
covers only `ProjectCategoryDepartments`. The plan rules say a task cannot code behaviour that no approved criterion
asks for.

[RESOLVED 14/12, answer A — the user chose Change Mode on identity: AC-015.11 added to the spec. Original question: Where does the "Department names including Deleted Departments" read that knowledge-gap OD5-A
needs come from? A) Change Mode on identity: add AC-015.11, "THE identity module SHALL offer `DepartmentNames.names(Set<UUID>)`
answering the name of every Department of the bound Workspace with one of those public ids, whatever its status,
and nothing for an unknown id; read-only as AC-015.6". Then Task 64 is written as planned, after `sdd.ts diff` and the
user's approval. B) The workspace module, which owns `department` and its delete (workspace UC-14/15, Change Mode
later), offers the read under a workspace criterion. Task 64 then leaves this plan, and KG Task 22's second adapter
calls workspace. C) Drop OD5-A's read for now. `GapDepartmentNames` keeps its Active-only default until Department
deletion exists (workspace UC-14 is not built, so no Department is Deleted on `main` today). Recommendation: A. It is
the owner OD5-A already named, it is one query next to `UserListRepository.departments()`, and KG Task 22 needs no
change.]

Until this is answered, Task 64 is not registered as a feature, and knowledge-gap Task 22 ships only its assignees
adapter. The names port keeps its default.

## Key Decisions

| Decision | Chosen | Alternatives | Rationale |
|----------|--------|--------------|-----------|
| Who implements `KnowledgeGapAssignees` | identity read `AssignableAccounts` plus knowledge-gap's adapter in `vn.tsolve.integration` (KG Task 22) | identity implements the KG interface (module cycle); move the port to `common` (spec change) | Knowledge-gap OD8-A, user 09/12. This is the same pattern as `KnowledgeGapSolutionLinksAdapter`. No spec edit |
| Row type of `AssignableAccounts` | existing `identity.dto.DirectoryAccount` | a new identity record; knowledge-gap's `AssigneeOption` | `DirectoryAccount` already has id, email and full name, and KG already consumes it. Using `AssigneeOption` would import knowledgegap |
| Where `JiraSync` lives | interface `identity.service.JiraSync`, implemented by `JiraSyncServiceImpl`, with `queueRun()` delegating to it | a separate bean wrapping `JiraSyncService`; `JiraSyncService.queueRun()` returning `UUID` | AC-015.9 names the bean `JiraSync`. One implementation means the Java call and AC-013.2 cannot drift apart ("exactly as AC-013.2 does") |
| Returning the in-flight run's id | `INSERT … ON CONFLICT DO NOTHING RETURNING`, then `SELECT` in a new statement, retried at most 3 times | an advisory lock around `reserve`; `SELECT … FOR UPDATE` first | This keeps the existing partial unique index as the only guard, needs no new lock, and is correct under READ COMMITTED (the CTE form would miss a concurrently committed row) |
| When `JiraSyncFinished` is published | after `TransactionTemplate.execute` returns, outside any transaction, guarded by a "succeeded" flag | `publishEvent` inside the transaction, relying on `AFTER_COMMIT`; a `TransactionSynchronization.afterCommit` | Any listener kind sees committed data. The failure of a listener cannot be mistaken for a failed run. The flag makes the "no event for `FAILED`" rule explicit |
| Wiring project's `JiraSyncRequests` to `JiraSync` | **not in this plan**: a project-integration follow-up | identity implements `JiraSyncRequests` (identity would import project, a cycle) | project-integration depends on identity, so its own `JiraSyncRequests` implementation (or a direct `JiraSync` call) replaces `LoggingJiraSyncRequests`. Design W2 of project-integration owns it |

## File Structure

```
backend/src/main/java/vn/tsolve/identity/
  service/AssignableAccounts.java                     (new, Task 61)
  service/impl/AssignableAccountsImpl.java            (new, Task 61)
  repository/AssignableAccountsRepository.java        (new, Task 61)
  service/JiraSync.java                               (new, Task 62)
  service/impl/JiraSyncServiceImpl.java               (modify, Task 62)
  repository/JiraSyncRunRepository.java               (modify: reserve() returns UUID, Task 62)
  service/impl/JiraSyncJobHandler.java                (modify: publish JiraSyncFinished, Task 63)
  service/DepartmentNames.java, service/impl/DepartmentNamesImpl.java      (Task 64, blocked)
backend/src/test/java/vn/tsolve/identity/
  AssignableAccountsIT.java                           (new, Task 61)
  service/impl/AssignableAccountsImplTest.java        (new, Task 61)
  JiraSyncRunIT.java                                  (extend, Tasks 62–63)
  service/impl/JiraSyncServiceImplTest.java           (new, Task 62)
  service/impl/JiraSyncJobHandlerTest.java            (new, Task 63)
  DepartmentNamesIT.java                              (Task 64, blocked)
```

All paths are inside identity's `module.md` `paths`. No file of `knowledgegap/`, `project/` or `integration/` is
touched.

## External Dependencies

None. The plan uses Spring `ApplicationEventPublisher`, `NamedParameterJdbcTemplate` and the existing
`TwoTenantDatabases` containers.

## Follow-ups owned by other modules (tell teammates)

- **knowledge-gap (Trần Trung Hiếu), Task 22 `kg-adapter-identity`:** when Task 61 merges,
  `KnowledgeGapAssigneesAdapter` calls `AssignableAccounts.search(q, limit)` and maps each `DirectoryAccount` to
  `new AssigneeOption(a.id(), a.fullName(), a.email())`. `isEligible(id)` maps to `isAssignable(id)`. The Department
  names adapter waits for the open question of Task 64.
- **project-integration (Đặng Tấn Bình), design W2:** when Task 62 merges, `JiraSyncRequests` can be backed by
  `JiraSync.requestRun()`, which makes `LoggingJiraSyncRequests` drop out. The run id can be ignored, or the
  project port can be widened to return it. That is a project-integration task, not one of these. When Task 63
  merges, `ProjectSyncListener` starts running after every `SUCCEEDED` run. Its own tests are unchanged.

## Edge Cases & Risks

Dimensions analyzed: user types, input extremes, timing, scale, state transitions, error cascades, authorization,
data integrity, integration, compliance. Skipped: environment (backend only, no UI), business logic (no amounts or
quotas).

| # | Story | Dimension | Scenario | Severity | Expected behavior | Test task |
|---|-------|-----------|----------|----------|-------------------|-----------|
| I2-1 | STORY-015 | User types | Deactivated Account holding TICKET_RESOLVER; Active Employee-only Account; Active Admin-only Account | High | None is returned by `search`, and `isAssignable` is false for each (AC-015.8) | Task 61 |
| I2-2 | STORY-015 | User types | Account holding PROJECT_MANAGER and KNOWLEDGE_MANAGER | Medium | Returned once (EXISTS, not JOIN) | Task 61 |
| I2-3 | STORY-015 | Input extremes | `q` = `%`, `_`, `\` or mixed case; `q` null or empty | High | Wildcards are matched literally; case is ignored; null or empty `q` matches every eligible Account | Task 61 |
| I2-4 | STORY-015 | Input extremes | Account with empty or null full name; match only on email | Medium | Found by email, and sorted after the named Accounts | Task 61 |
| I2-5 | STORY-015 | Scale | 25 eligible Accounts, `limit` 20; `limit` 0 or negative | Medium | Exactly 20 in full-name order; an empty list for `limit <= 0` | Task 61 |
| I2-6 | STORY-015 | Authorization / data integrity | Same email or name in Workspace B while A is bound; no Workspace bound | Critical | Only A's Accounts are returned; an unbound call throws `TenantScope`'s exception (AC-013.21 pattern, AC-015.3 pattern) | Tasks 61, 62 |
| I2-7 | STORY-015 | Compliance | Search or eligibility called | Medium | No row written, no audit event, no id or email in logs | Task 61 |
| I2-8 | STORY-015 | Timing | `requestRun()` while a run is QUEUED, and again while it is RUNNING | High | The same id both times; no second `jira_sync_run` row (AC-015.9 = AC-013.2) | Task 62 |
| I2-9 | STORY-015 | Timing | Two concurrent `requestRun()` / POST calls with no run in flight | High | One row inserted; both calls return its id (the SELECT in a new statement sees the committed row) | Task 62 |
| I2-10 | STORY-015 | Timing | The in-flight run finishes between the conflicting INSERT and the SELECT | Medium | The loop inserts a new run and returns its id; it gives up after 3 attempts with an exception | Task 62 |
| I2-11 | STORY-015 | Error cascades | JobRunr offer fails after the reservation commits | High | The id is still returned and the run stays QUEUED; the next recurring tick offers it (existing behaviour, as AC-013.2) | Task 62 |
| I2-12 | STORY-015 | Integration | "Sync now" POST after the refactor | High | Still 202 with no body and one queued run; the existing `JiraSyncRunIT` and `JiraSyncControllerTest` tests stay green | Task 62 |
| I2-13 | STORY-015 | State transitions | Run SUCCEEDED (including a warning-only run with zero changes) | High | Exactly one `JiraSyncFinished(workspaceId, runId)`, published after commit: the listener reads status SUCCEEDED from a new connection | Task 63 |
| I2-14 | STORY-015 | Error cascades | Jira read fails, there is no token, or reconciliation throws and rolls back | Critical | Run FAILED; no event (AC-015.10). Publishing for a rolled-back run would make project-integration reconcile against unchanged data and record a success | Task 63 |
| I2-15 | STORY-015 | Timing | Duplicate delivery: `claim` false or `lockAttempt` false | High | No event from the attempt that did not finish the run; one event per run | Task 63 |
| I2-16 | STORY-015 | Error cascades | `ProjectSyncListener` (or any listener) throws | High | Run stays SUCCEEDED; no `fail(...)` and no "Jira sync failed" log; the handler returns normally | Task 63 |
| I2-17 | STORY-015 | Error cascades | Process dies after the commit and before the publish | Medium | The event for that run is lost. Accepted: the next run's event makes project-integration reconcile every ACTIVE Project again (its pass is a full, idempotent reconcile) | — (documented) |
| I2-18 | STORY-015 | Integration | Existing ITs that execute the job now trigger `ProjectSyncListener`, which calls `TrackerProjectService.listProjects()` | Medium | Those ITs keep passing; where Jira is stubbed per test, `TrackerProjectService` is `@MockBean`. The listener already catches its planning failure | Task 63 |
| I2-19 | STORY-015 | Authorization | Two Workspaces run at once | Critical | Each event carries its own bound `workspaceId`; the listener binds that Workspace | Task 63 |

Open questions for the spec owner: the Department-names read (Task 64), recorded above.

## Builder check (inline, one round)

The plan was re-read against the spec, the iteration-1 design and the code on `main`:

- `blocking`: Task 64 has no identity criterion. This is recorded as NEEDS CLARIFICATION above, and no task code
  depends on a guess.
- `minor`, decided above: the search order and empty names, null `q`, `limit <= 0`, the unbound call, the row type,
  publication outside the transaction, listener failure, and the ordering against `ProjectHandedOver`.
- Already answered: the package (`vn.tsolve.identity.service`, as AC-015.1), the event record (`common/event`), and the
  consumer listener (project-integration Task 16/W3).

KAN-614 (Tasks 67, 68): see the master design, "Console signals — KAN-614".
