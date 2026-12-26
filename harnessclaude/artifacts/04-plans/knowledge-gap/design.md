---
module: knowledge-gap
date: 2026-12-09
owner: Dev
---

# Design: knowledge-gap

Spec: `artifacts/03-modules/knowledge-gap/spec.md` (approved; decisions KG1–KG12) · Module: `artifacts/03-modules/knowledge-gap/module.md`
Conventions: `backend/AGENTS.md`, `frontend/AGENTS.md` and `frontend/guidelines/` · System decisions: `artifacts/03-modules/architecture.md`
Jira: KAN-552 (assignee Phạm Tùng Dương) · Iteration: `iteration-1/` (all tasks).

**Open decisions OD1–OD8, all decided by the user on 09/12 (every recommendation accepted), are at the top of `iteration-1/design.md`.** Where a section below
depends on one, it names it and describes the chosen option.

## Architecture Overview

```
 chatbot (web + Jira App)                 triage (suggestion job, worker)            identity (Jira sync run)
 stores a NO_SOURCE answer                stores a suggestion below threshold        commits a hand-over
   └ publishEvent(ChatbotKnowledgeGapEvent)  └ publishEvent(TriageKnowledgeGapEvent)    └ publishEvent(ProjectHandedOver)
            │ AFTER_COMMIT                           │ AFTER_COMMIT                           │ @EventListener (no tx)
            ▼                                        ▼                                        ▼
 service/impl/ChatbotGapListener          service/impl/TriageGapListener            service/impl/GapHandoverListener
            └──────────────┬─────────────────────────┘                                        │
                           ▼                                                                   ▼
          GapSignalService.record(GapSignalInput)  (REQUIRES_NEW)                   GapHandoverService.handOver(event)
            validate · INSERT … ON CONFLICT DO NOTHING RETURNING id                   moves open topics, publishes
            then (committed) GapJobQueue.enqueue("knowledge-gap.group", signalId)     KnowledgeGapAssignedEvent per topic
                           │ JobRunr (Jobs database)                                           │
                           ▼                                                                   │
 worker: GapGroupJobHandler.execute(signalId) in runInTenant                                  │
            └ GapGroupingService.group(signalId)  (one transaction)                           │
                 pg_advisory_xact_lock(KG) · nearest topic (pgvector <=>) · join or create     │
                 · centre = avg(vectors) · reopen rule → KnowledgeGapReopenedEvent             │
                                                                                               ▼
 web: KnowledgeGapController ─► KnowledgeGapQueryService (list, detail, departments)   integration/KnowledgeGapNotifier
                            └─► KnowledgeGapCommandService (assign, rename, close)       AFTER_COMMIT, REQUIRES_NEW
                                  publishes KnowledgeGapAssignedEvent                      → NotificationService.notify
 analytics (dashboard-audit) ─► KnowledgeGapTopics.openCount(departmentIds)               (ASSIGNED / REOPENED)
 web app: features/knowledge-gap  /knowledge-gaps, /knowledge-gaps/:gapId   (MSW mocks first, then the real API)
```

- **No module calls this one.** Signals arrive only as Spring application events (Requirement 1, module.md decompose
  decision); `dashboard-audit` reads `KnowledgeGapTopics`; the web app calls the REST endpoints.
- **Tenancy.** The listeners run on the publisher's thread with its Workspace still bound (chatbot: web request or
  Jira App request; triage: the worker's `runInTenant`); every table is a tenant table with no `workspace_id`
  (Non-Functional 1). The grouping job carries only the signal id; the worker binds its Workspace.
- **Vectors come in the events** (spec "Required from other modules", `ai`: none at run time). The module never calls
  `EmbeddingClient`; it reuses the bge-m3 vectors chatbot and triage already embedded, and the pgvector cosine
  operator `<=>` the way `search` and `wiki` do (`1 - (a <=> b)` = cosine similarity).
- **Notifications go through one bridge** in `vn.tsolve.integration` (lead's card, KAN-552; same shape as
  `NeedsUpdateNotifier` / `UpdateAssignedNotifier`): knowledge-gap publishes its own events in its transaction; the
  bridge calls `NotificationService.notify` after commit in a new transaction and swallows failures (N9).

### Signal sources — what exists on `main` (checked 2026-12-09, `28a33fa6`)

| Source | Spec | On `main` | Plan |
|--------|------|-----------|------|
| `vn.tsolve.chatbot.answer.event.ChatbotKnowledgeGapEvent(UUID answerId, String question, float[] queryVector, List<UUID> departmentIds, UUID projectId, Source source, Instant occurredAt)`, `enum Source { WEB, JIRA_APP }` | chatbot AC-018.1–018.6 (WP-05, Trần Hải Anh) | **No.** chatbot publishes no event at all; `ChatbotAnswerServiceImpl` stores `NO_SOURCE` rows (lines ~307, ~337) with no `publishEvent` | OD1 |
| `vn.tsolve.triage.event.TriageKnowledgeGapEvent(String issueKey, UUID projectId, List<UUID> departmentIds, String summary, float[] issueVector, Instant occurredAt)` | triage AC-011.1–011.3 (WP-17, Trần Hải Anh); record declared in this spec | **No.** `triage/` has no `event/` package; no `publishEvent` in triage or tracker | OD1 |
| `vn.tsolve.identity.dto.ProjectHandedOver(projectId, previousAccountId, recipientAccountIds, time, projectKey, departmentName, notificationText, eventKey)` | identity STORY-016 | **Yes.** Synchronous listeners, outside a transaction, replayable (its Javadoc) | Task 14 |
| Search queries without results | Out of Scope | `search` publishes only `TicketFeedbackChangedEvent` | not a signal |

**Recommended (OD1-A):** Task 5 adds the two event records exactly as their specs declare them, in their owners'
packages, with no publishing code, so the listeners and the AC tests compile against the real types. chatbot and
triage then only add `events.publishEvent(new …)` in the transaction that stores the row (their AC-018.1 /
AC-011.1). Until they do, no signal arrives in a running system ("Until then: no Issue signals; tests publish it").
The listeners map each event to one neutral input, `GapSignalInput`, so the store logic is written once.

## Data Model

One forward-only changeset **`076-knowledge-gap.sql`**, author `knowledge-gap`, id `076-knowledge-gap`, included in
`db/changelog/db.changelog-master.xml` before the `053-platform-tenant-guard-policies` installer (which must stay the
last element; `ConventionGuardIT` AC-001.18). `main` ends at `073`; `074` is taken by ticket-repository's planned
`074-ticket-solution-use.sql` and `075` by tracker (KAN-544). The number is re-checked at merge and the next free one
taken (be-foundation rule).
The tenant changelog runs in every Workspace database (ADR-0002); the guard installer adds the `tenant_guard` policy
to the two new tables on its own (`runAlways`), so the changeset writes no policy.

```sql
--liquibase formatted sql

--changeset knowledge-gap:076-knowledge-gap
CREATE TABLE knowledge_gap_topic (
    knowledge_gap_topic_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    department_id       UUID NULL,                       -- Department public id; NULL = No Department
    title               VARCHAR(120) NOT NULL,
    centre              vector(1024) NOT NULL,
    status              VARCHAR(10) NOT NULL CHECK (status IN ('OPEN', 'CLOSED')),
    signal_count        INTEGER NOT NULL CHECK (signal_count >= 1),
    last_signal_at      TIMESTAMPTZ NOT NULL,
    assignee_id         UUID NULL,                       -- Account id
    due_date            DATE NULL,
    assigned_by         UUID NULL,
    assigned_at         TIMESTAMPTZ NULL,
    closed_at           TIMESTAMPTZ NULL,
    closed_by           UUID NULL,
    link_type           VARCHAR(10) NULL CHECK (link_type IN ('SOLUTION', 'WIKI_PAGE')),
    link_id             UUID NULL,
    link_title          TEXT NULL,
    reopened_at         TIMESTAMPTZ NULL,
    previous_link_type  VARCHAR(10) NULL CHECK (previous_link_type IN ('SOLUTION', 'WIKI_PAGE')),
    previous_link_id    UUID NULL,
    previous_link_title TEXT NULL,
    created_at          TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_knowledge_gap_topic_department ON knowledge_gap_topic (department_id, status);
CREATE INDEX idx_knowledge_gap_topic_assignee ON knowledge_gap_topic (assignee_id) WHERE assignee_id IS NOT NULL;

CREATE TABLE knowledge_gap_signal (
    knowledge_gap_signal_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    kind          VARCHAR(20) NOT NULL CHECK (kind IN ('CHATBOT_WEB', 'CHATBOT_JIRA_APP', 'ISSUE')),
    source_group  VARCHAR(10) GENERATED ALWAYS AS (CASE WHEN kind = 'ISSUE' THEN 'ISSUE' ELSE 'CHATBOT' END) STORED,
    source_ref    TEXT NOT NULL,                         -- answerId (Chatbot) or Issue key (ISSUE)
    department_id UUID NULL,
    project_id    UUID NULL,
    text          TEXT NOT NULL,
    vector        vector(1024) NOT NULL,
    occurred_at   TIMESTAMPTZ NOT NULL,
    received_at   TIMESTAMPTZ NOT NULL,
    topic_id      UUID NULL REFERENCES knowledge_gap_topic (knowledge_gap_topic_id),  -- NULL = not grouped yet
    CONSTRAINT uq_knowledge_gap_signal_source UNIQUE (source_group, source_ref)
);
CREATE INDEX idx_knowledge_gap_signal_topic_occurred ON knowledge_gap_signal (topic_id, occurred_at DESC);

--rollback DROP TABLE knowledge_gap_signal; DROP TABLE knowledge_gap_topic;
```

- Columns are the spec's Interface Contracts table. Decided in planning (builder check): `source_group` is a
  **stored generated column**, so the unique key of AC-001.5 cannot drift from `kind`; the spec's
  `UNIQUE (source_group, source_ref)` names it but lists no column.
- No `updated_at`: the convention guard checks only the type of `created_at` / `updated_at` when present
  (`ConventionGuardIT`), and the spec's table has none. Names are singular snake_case; keys follow AC-001.20.
- No vector index on `centre`: topics are compared only within one Department (tens to hundreds of rows), so an exact
  scan is cheaper and exact (AC-002.1 asks for "every topic"); an HNSW index would also make the answer approximate.
- **Entities** map every column except `centre`, `vector` and `source_group`, which only native SQL reads and writes
  (as `search`'s `TicketEmbedding`). `KnowledgeGapTopic` has no setters: `assign(…)`, `rename(…)`, `close(…)`,
  `reopen(…)`, `moveAssignee(…)`. `KnowledgeGapSignal` is read-only in Java (inserted by native SQL).
- Enums `GapStatus { OPEN, CLOSED }`, `GapSignalKind { CHATBOT_WEB, CHATBOT_JIRA_APP, ISSUE }`,
  `GapLinkType { SOLUTION, WIKI_PAGE }` as `@Enumerated(EnumType.STRING)`.

## Topic grouping (STORY-002, STORY-006)

`GapGroupJobHandler` (`TenantJobHandler`, type `knowledge-gap.group`, record id = signal id) calls
`GapGroupingService.group(signalId)`, one `@Transactional` method:

1. `SELECT pg_advisory_xact_lock(:KG_GROUPING_LOCK)` — a constant key. Each Workspace has its own database, so the
   lock serialises grouping **per Workspace** and is released at commit or rollback (AC-002.7, Non-Functional 4).
2. Load the signal; missing or already grouped → return (AC-002.5).
3. Nearest topic of the same Department, open and closed alike (AC-002.1, AC-002.4), native SQL:
   ```sql
   SELECT knowledge_gap_topic_id, 1 - (centre <=> CAST(:vector AS vector)) AS similarity
   FROM knowledge_gap_topic
   WHERE department_id IS NOT DISTINCT FROM :departmentId
   ORDER BY centre <=> CAST(:vector AS vector), created_at, knowledge_gap_topic_id
   LIMIT 1
   ```
   `:vector` is the signal's own stored vector (`SELECT vector FROM knowledge_gap_signal …` inside the same query, so
   no vector crosses into Java).
4. `similarity >= joinSimilarity - GapGroupingService.SIMILARITY_EPSILON` (`1e-9`; inclusive, AC-002.2) → join.
   The epsilon absorbs the float rounding of `1 - (a <=> b)`, so a pair whose exact cosine is the threshold joins
   (Decided in planning, review 2026-12-09). Test fixtures use integer vectors whose cosine is exact:
   `(1, 0, 0, …)` against `(4, 3, 0, …)` = 4/5 = 0.8 joins; `(1, 0, 0, …)` against `(3, 4, 0, …)` = 0.6 does not.
   Join: `UPDATE knowledge_gap_signal SET topic_id`, then
   `UPDATE knowledge_gap_topic SET signal_count = signal_count + 1, last_signal_at = GREATEST(last_signal_at, :occurredAt),
   centre = (SELECT avg(vector) FROM knowledge_gap_signal WHERE topic_id = :id)` (pgvector `avg(vector)`; KG4).
   Otherwise create the topic from the signal (AC-002.3): its vector as centre, count 1, title `GapTitle.of(text)`.
5. If the joined topic is `CLOSED`, apply the reopen rule (below).
6. Any exception rolls the grouping transaction back (the signal stays ungrouped) and JobRunr retries the job
   (AC-002.6, worker STORY-002). `GapGroupJobHandler.execute` catches every `RuntimeException` from `group(…)` (after
   the rollback) and rethrows a **sanitised** `KnowledgeGapGroupingException("Knowledge gap grouping failed for signal
   <signalId> (<cause class simple name>)")` built **without a cause**, so JobRunr's stored failure (message and stack
   trace in the Jobs database and dashboard) never holds a question, Issue summary or SQL parameter
   (Non-Functional 2, 3; review 2026-12-09).

**Reopen rule** (AC-006.1, AC-006.4): read the `occurred_at` of the topic's signals with `occurred_at > closed_at`,
newest first, `LIMIT reopenSignals`. Reopen when there are `reopenSignals` of them and
`newest − oldest <= reopenDays × 24 h`. Reopen = status `OPEN`, `reopened_at = now`, link → previous link, current
link cleared; then the assignee (AC-006.2, AC-006.3): `AccountDirectory.findById(assignee)` active → keep, clear due
date, publish `KnowledgeGapReopenedEvent(gapId, assigneeId, reopenedAt, signalsAfterClose)`; else clear assignee and
due date, no event. `<n>` in "Reopened after <n> new signals" is the number of signals after closing (Decided in
planning, builder check: the spec does not say which count; the count since closing is what the PM can verify on the
detail).

`GapTitle.of(text)`: trim; when longer than 120 **code points**, the first 119 code points plus `…` (120 in all). Decided
in planning (builder check): the column is `VARCHAR(120)` and AC-007.1 caps a title at 120, so "cut to 120 with … added"
must fit in 120; PostgreSQL counts characters as code points, so the cut never splits a surrogate pair.

Row-level consistency: REST commands load the topic with `@Lock(PESSIMISTIC_WRITE)`; the grouping's `UPDATE` takes the
same row lock, so a Close and a reopen of one topic run one after the other, never interleaved.

## Signal recording (STORY-001)

`GapSignalService.record(GapSignalInput)` — `@Transactional(propagation = REQUIRES_NEW)`, called by the listeners
after the publisher's commit (AC-001.8: an `AFTER_COMMIT` listener never runs on rollback):

- Department = first of `departmentIds`, none when empty (AC-001.4).
- Blank text, null vector or a length other than 1024 → no signal, one `WARN` "Knowledge gap signal ignored: {kind}
  workspace={id}" (AC-001.6). 1024 is a constant of this module (`GapVectors.DIMENSIONS`) — `ai.client` may not be
  imported (`backend/AGENTS.md` §1).
- `INSERT … ON CONFLICT ON CONSTRAINT uq_knowledge_gap_signal_source DO NOTHING RETURNING knowledge_gap_signal_id`
  → empty for a signal already received: no job (AC-001.5). `ON CONFLICT` keeps the transaction usable (a caught
  unique violation would not).
- `record` queues the job through `GapJobQueue` itself, after its own commit (AC-001.3); listeners only call `record` (lead decision 09/12, review of PR #485).
- Any exception in store or queue → one `ERROR` "Knowledge gap signal not recorded: {kind} workspace={id}
  ({exception class})"; never rethrown (AC-001.7). Nothing else is logged (Non-Functional 2, 3).

The signal of an Issue takes another path (26/12, BUG-516, AC-001.2, AC-001.10): `TriageGapListener` runs in the
publisher's transaction, so the signal and triage's `issue_embedding` row commit or roll back together, and the retried
suggestion job publishes the event again. A failed store is logged and rethrown; the job is still queued after the
commit, and a failure to queue it is only logged. An invalid event is ignored with the `WARN`, never thrown, or the
suggestion job would fail for ever.

`GapJobQueue` (package-private helper in `service/impl`) follows `WikiTrashServiceImpl` (line ~115):
`ObjectProvider<TenantJobService>` first and **`enqueueFromRequest("knowledge-gap.group", signalId)`**, which works on
a bound thread and binds an unbound after-commit thread to the request's Workspace (worker process,
`tsolve.worker.enabled`); else `ObjectProvider<WebJobQueue>.enqueue(…)` (web process with
`tsolve.worker.web-jobs-enabled`, BUG-342); neither → `IllegalStateException` → the `ERROR` of AC-001.7. chatbot's
events are published in the web process, triage's in the worker, so both paths are used. What happens to a signal
whose job was never queued is OD3.

## Scope rules (STORY-003, STORY-004, STORY-007, STORY-008)

`GapScope` (record, built per request by `GapScopeResolver` from the session user):

| Field | Source |
|-------|--------|
| `accountId` | `TSolveUser` |
| `managedDepartmentIds` | `ProjectMembershipLookup.findProjects(accountId)` rows with `roleInProject == PROJECT_MANAGER` → `departmentId` (AC-003.2) |
| `knowledgeManager` | `TSolveUser` holds `KNOWLEDGE_MANAGER` |
| `projectManager` | `TSolveUser` holds `PROJECT_MANAGER` |

- **Sees** a topic: `department_id IN managedDepartmentIds` OR `knowledgeManager` OR `assignee_id = accountId`
  (AC-003.2). One JPQL predicate, used by list, detail, departments and every command; a topic outside it is 404 MSG04
  (AC-003.9).
- **Manages** a topic (assign, rename): sees it by Department or as Knowledge Manager — not only as assignee — and holds
  PROJECT_MANAGER or KNOWLEDGE_MANAGER; else 403 MSG08 (AC-004.8, AC-007.3).
- **May close**: the assignee, or a manager as above (AC-005.1, AC-005.5).
- **Hand-over** (AC-008.1–008.3) uses the same port: the Department of the Project is the `departmentId` of that
  Project in `findProjects(recipient)`; "still manages another Project of that Department" =
  `findProjects(previous)` has another `PROJECT_MANAGER` row with that `departmentId`.

The lead's card asked for identity `ProjectRoles`; the approved spec names `ProjectMembershipLookup.findProjects`
(AC-003.2, AC-008.1), and `ProjectRoles` answers per Project, not "the Departments a user manages". The design follows
the spec — **OD2** asks the user to confirm.

## REST API (STORY-003 to STORY-007)

`KnowledgeGapController`, `@Tag(name = "knowledge-gap")`, class-level
`@PreAuthorize("hasAnyRole('PROJECT_MANAGER','TICKET_RESOLVER','KNOWLEDGE_MANAGER')")` (401 MSG07 / 403 MSG08 from the
security chain, AC-003.8). Each endpoint calls one service method.

| Method, path | operationId | Service | ACs |
|---|---|---|---|
| `GET /api/v1/knowledge-gaps` | `listKnowledgeGaps` | `KnowledgeGapQueryService.list(user, GapListQuery)` | 003.1–003.4, 003.6, 003.10 |
| `GET /api/v1/knowledge-gaps/{gapId}` | `getKnowledgeGap` | `.detail(user, gapId)` | 003.5, 003.9, 003.11 |
| `GET /api/v1/knowledge-gaps/departments` | `listKnowledgeGapDepartments` | `.departments(user)` | 003.7 |
| `GET /api/v1/knowledge-gaps/assignees?q=` | `searchKnowledgeGapAssignees` | `.assignees(q)` → `KnowledgeGapAssignees.search(q, 20)` | 004.4 |
| `PUT /api/v1/knowledge-gaps/{gapId}/assignment` | `assignKnowledgeGap` | `KnowledgeGapCommandService.assign(…)` | 004.1–004.8 |
| `PUT /api/v1/knowledge-gaps/{gapId}/title` | `renameKnowledgeGap` | `.rename(…)` | 007.1–007.4 |
| `POST /api/v1/knowledge-gaps/{gapId}/close` | `closeKnowledgeGap` | `.close(…)` | 005.1–005.6 |

- `gapId` is bound as `String` and parsed in the service, so a non-UUID is 404 MSG04 like an unknown id (AC-003.9).
  `/departments` and `/assignees` are literal paths, matched before `{gapId}`.
- Query parameters (`status`, `assignedToMe`, `departmentId` = UUID or `none`, `page` ≥ 0, `size` ≥ 1) are parsed by
  `GapListQuery.parse(…)`; anything invalid → 400 MSG06 before any read (AC-003.10); `size > 100` → 100 (AC-003.4).
- **List query** (JPQL, Hibernate 6): select the topic and a correlated
  `(select count(s) from KnowledgeGapSignal s where s.topicId = t.id and s.occurredAt >= :since)` as `recent`,
  `:since = now − 30 days`; `order by recent desc, t.lastSignalAt desc, t.id`; separate count query; scope and
  filters as one `where`. Assignee names for a page in one `AccountDirectory` call per distinct id (no N+1).
  Department names: OD5.
- **Detail**: the 5 newest grouped signals (`order by occurredAt desc, id desc`), `issueKey` = `source_ref` for
  `ISSUE`, else null; closer name = `AccountDirectory` full name, else email (AC-003.5). No field of an asker exists
  anywhere (AC-003.11).
- `overdue` = open AND `dueDate < today` (AC-003.6), `today` from `GapWorkspaceZone` (below).
- **Error order** for commands (Decided in planning, builder check): Bean Validation of the body (400 MSG01 with
  field / MSG02) → topic visible (404 MSG04) → manager or closer (403 MSG08) → closed (409 `MSG_NEW_KG_2`) → due date
  in the past (400 `MSG_NEW_KG_1`) → assignee eligible (400 MSG06) / link openable (400 `MSG_NEW_KG_3`).
  Exceptions: `KnowledgeGapNotFoundException extends NotFoundException` (MSG04),
  `KnowledgeGapClosedException extends BusinessRuleException` (409 `MSG_NEW_KG_2`), field/message errors through
  `FieldMessageCodeException` / `MessageCodeException` with `MSG_NEW_KG_1`, `MSG_NEW_KG_3`, MSG06.
- **Assign** stores assignee, due date, assigner, `assignedAt = now`; publishes `KnowledgeGapAssignedEvent` only when the
  assignee changed (AC-004.2, AC-004.3).
- **Close** resolves the title through `GapSolutionLinks.solution(caller, id)` or `GapWikiLinks.wikiPage(caller, id)`
  (in-process reads, no outbound call) and stores type, id and title; assignee, due date, signals and centre stay
  (AC-005.1, AC-005.2).

`frontend/openapi/tsolve-api.yaml` gains the seven paths and the schemas `KnowledgeGap`, `KnowledgeGapPage`
(`PagedModel`), `KnowledgeGapDetail`, `KnowledgeGapExample`, `KnowledgeGapLink`, `KnowledgeGapDepartment`,
`KnowledgeGapAssignee`, `AssignKnowledgeGapRequest`, `RenameKnowledgeGapRequest`, `CloseKnowledgeGapRequest`, exactly
as the spec's Interface Contracts (Task 1, before any code — `backend/AGENTS.md` rule 8).

## Ports and fail-closed defaults (consumer names the port)

All in `vn.tsolve.knowledgegap.service`. **No stand-in classes.** Each consumer injects the port as
`ObjectProvider<Port>` and uses `getIfAvailable()`; when no bean exists it applies the inline fail-closed default of
the table below. Decided in planning (review 2026-12-09): the spec ("Required from other modules") says "a fail-closed
stand-in `@ConditionalOnMissingBean` in `service/impl/`"; that names a mechanism, not behaviour. `@ConditionalOnMissingBean`
on a component-scanned class depends on bean-definition order (Spring Boot documents it as reliable only in
auto-configuration), so a real implementation in another package could lose to the stand-in or start two beans. The
answers stay exactly the spec's fail-closed ones; no acceptance criterion changes. One small helper per port in
`service/impl/` (e.g. `GapPorts`) holds the providers and the defaults, so every caller gets the same answer.

| Port | Implementer (spec) | Inline default when no bean | On `main` |
|------|--------------------|----------|-----------|
| `KnowledgeGapAssignees` + `AssigneeOption` | identity AC-015.8 | `search` → `List.of()`, `isEligible` → `false` | No (identity plan has no task yet) |
| `GapSolutionLinks` | ticket-repository AC-014.6 (its Task 40) | `Optional.empty()` | No — and its Task 40 lists `T/service/GapSolutionLinks.java`, a second interface (OD7) |
| `GapWikiLinks` | wiki AC-001.13 | `Optional.empty()` | No |
| `GapDepartmentNames` (`Map<UUID, String> names(Set<UUID>)`, OD5-A) | identity (a names read that includes Deleted Departments) | identity `UserListService.departments()` (Active only) | No |
| `GapWorkspaceZone` (`ZoneId zone()`) | becomes an adapter over workspace `vn.tsolve.common.workspace.WorkingHours` (workspace AC-018.1) | `Asia/Ho_Chi_Minh` | No (`WorkingHours` not on `main`) |

`GapWorkspaceZone` is this module's own small port, because `WorkingHours` does not exist yet and a type that does not
exist cannot be injected; when workspace ships it, a one-class adapter in `vn.tsolve.integration` supplies the bean and
the default stops being used.

**Merge order (OD7).** The port interfaces (Task 3) go in their own small PR and merge first. Under OD8-A the rule
binds only the adapter author (Tasks 22–24): ticket-repository Task 40, the wiki plan and the identity plan no longer
implement any knowledge-gap port. Task 40 drops its own `T/service/GapSolutionLinks.java` and keeps its Solution read
under its own name; the adapter calls it.

**Dependency direction (OD8).** `module-map.md` has no arrow from `ticket-repository`, `wiki` or `identity` to
`knowledge-gap`; all three are upstream of it (`identity` directly, `ticket-repository` and `wiki` through `search` /
`triage` / `chatbot`). A class in `vn.tsolve.ticket`, `vn.tsolve.wiki` or `vn.tsolve.identity` that implements a
`knowledgegap.service` port would make that module depend on knowledge-gap, a cycle at the module level
(`backend/AGENTS.md` §1). Recommended: each implementation is an adapter in `vn.tsolve.integration` (notification
design D1: "bridges that would create a reverse dependency"), calling the owner's own service. The adapters are this
module's Tasks 22–24, named `KnowledgeGap*Adapter` so the module.md path `integration/KnowledgeGap*.java` covers them:
`KnowledgeGapAssigneesAdapter` and `KnowledgeGapDepartmentNamesAdapter` (identity), `KnowledgeGapSolutionLinksAdapter`
(ticket-repository), `KnowledgeGapWikiLinksAdapter` (wiki). Until an owner's read exists, its port has no bean and
keeps its fail-closed default.
A `Clock` bean (or `Clock.systemUTC()` default) is injected for tests.

Consumed and already on `main`: `ProjectMembershipLookup` (common/session/lookup, identity), `AccountDirectory`
(identity: name, email, active), `ProjectHandedOver` (identity), `TenantJobService` / `TenantJobHandler` /
`WebJobQueue` (worker), `NotificationService`, `NotificationType.KNOWLEDGE_GAP_ASSIGNED` and `KNOWLEDGE_GAP_REOPENED`,
`NotificationTargetType.KNOWLEDGE_GAP` and the `/knowledge-gaps/<id>` link (notification).

## Notifications (KG8, notification N2)

Two events of this module, `vn.tsolve.knowledgegap.event`:

```java
public record KnowledgeGapAssignedEvent(UUID gapId, UUID assigneeId, String title, String departmentName,
                                        LocalDate dueDate, String eventKey) {}
public record KnowledgeGapReopenedEvent(UUID gapId, UUID assigneeId, String title, String departmentName,
                                        int newSignals, Instant reopenedAt) {}
```

`vn.tsolve.integration.KnowledgeGapNotifier` (shape of `UpdateAssignedNotifier`): `@TransactionalEventListener(AFTER_COMMIT)`,
a `REQUIRES_NEW` `TransactionTemplate`, catch `RuntimeException` → one `WARN` naming only the gap id and the exception
class (AC-004.9, AC-006.5).

| Event | `notify(…)` arguments |
|-------|------------------------|
| Assigned (assign, AC-004.2) | `{assigneeId}`, `KNOWLEDGE_GAP_ASSIGNED`, `NotificationTarget(KNOWLEDGE_GAP, gapId, title, null, null, departmentName)`, `"Due " + dueDate` (ISO `yyyy-MM-dd`), `assign:<assignedAt>` |
| Assigned (hand-over, AC-008.2) | same, key `handover:<previous Account id>:<event time>` |
| Reopened (AC-006.2) | `{assigneeId}`, `KNOWLEDGE_GAP_REOPENED`, same target, `"Reopened after " + n + " new signals"`, `reopen:<reopenedAt>` |

`departmentName` for "No Department" topics: the notification's `projectName` is null (Decided in planning: the
target's `projectName` is nullable in notification's contract; the text "No Department" is a UI label, not a stored
value). The due-date text format is ISO (Decided in planning: the spec writes `<due date>`, and the bell shows the
text as given; the web app's date format is not available to the backend).

## Hand-over (STORY-008)

Decided in planning (review 2026-12-09): the spec says "WHEN identity publishes `ProjectHandedOver` and its run commits"
(AC-008.1, and "listened to after commit" in Interface Contracts). identity already publishes the event **after** its
run commits and documents synchronous `@EventListener` consumers outside a transaction (`ProjectHandedOver` Javadoc);
a `@TransactionalEventListener(AFTER_COMMIT)` would never fire there, because no transaction is active. So the listener
is a plain synchronous `@EventListener`, which meets "after its run commits" as written.

`GapHandoverListener` — `@EventListener(ProjectHandedOver)` (synchronous, no transaction, as identity documents) →
`GapHandoverService.handOver(event)` in one `@Transactional`, wrapped in try/catch: on failure the transaction is
rolled back, one `ERROR` naming only the Project id, nothing rethrown (AC-008.6). Steps: no recipient → WARN, stop;
new assignee = recipients sorted by full name, else email, then id (`AccountDirectory`); Department from
`findProjects(newAssignee)` — not found → WARN, stop (AC-008.4); previous PM still manages another Project of that
Department → stop (AC-008.3); else every **open** topic of that Department with `assignee_id = previous` →
`moveAssignee(new)`, due date kept, one `KnowledgeGapAssignedEvent` each with the hand-over key (AC-008.2). A replay
finds no topic of the previous PM left, so it moves nothing and sends nothing (AC-008.5); the notification event key is
a second guard.

## Dashboard count (STORY-009)

`KnowledgeGapTopics.openCount(Set<UUID> departmentIds)` in `vn.tsolve.knowledgegap.service`, implemented by
`KnowledgeGapTopicsImpl` (`@Transactional(readOnly = true)`): null → `IllegalArgumentException`; no Workspace bound →
the routing `DataSource` / tenant scope throws (AC-009.3); empty → `countByStatus(OPEN)` (AC-009.2); else
`countByStatusAndDepartmentIdIn(OPEN, ids)` (AC-009.1). No access check (AC-009.4). dashboard-audit's interface and
stand-in are not on `main`; when dashboard-audit builds AC-006.15 it injects this interface (its stand-in, nullable,
gives way to this bean — the spec's Proposed shared change).

## Configuration

`knowledgegap/config/KnowledgeGapProperties` — `@ConfigurationProperties(prefix = "tsolve.knowledge-gap")`,
`@Validated` record: `joinSimilarity` (`@DecimalMin("0") @DecimalMax("1")`, default 0.8), `reopenSignals`
(`@Min(1)`, default 3), `reopenDays` (`@Min(1)`, default 14). An invalid value fails the start (AC-002.8, AC-006.6).
`application.yml`: `join-similarity: ${KNOWLEDGE_GAP_JOIN_SIMILARITY:0.8}`, `reopen-signals: ${KNOWLEDGE_GAP_REOPEN_SIGNALS:3}`,
`reopen-days: ${KNOWLEDGE_GAP_REOPEN_DAYS:14}`; `.env.example` lists the three names (non-sensitive, defaults allowed —
architecture "Configuration").

## Background jobs

One job type, `knowledge-gap.group` (AC-001.3, KG10), on the worker through `TenantJobHandler`; retries are JobRunr's
(worker STORY-002). No recurring job: the spec has no retention job (KG5), no reminder (Out of Scope) and no catch-up
(OD3 asks whether one is wanted).

## Frontend (STORY-010)

New feature folder `frontend/src/features/knowledge-gap/` (the 18th folder; the eslint boundary rules pick it up
automatically). Mocks first: the generated `knowledge-gap.msw.ts` handlers plus realistic `mocks/handlers.ts`; the
screens are built against MSW, then checked against the real backend (Task 21).

```
features/knowledge-gap/
├── index.ts                     exports knowledgeGapRoutes
├── routes.ts                    /knowledge-gaps (list), /knowledge-gaps/:gapId (detail); roles PM, TR, KM
├── pages/
│   ├── KnowledgeGapsPage.tsx    list, filters in the URL (AC-010.2, 010.3, 010.8)
│   ├── KnowledgeGapsPage.test.tsx
│   ├── KnowledgeGapDetailPage.tsx  detail, examples, links, actions (AC-010.4–010.6)
│   └── KnowledgeGapDetailPage.test.tsx
├── components/
│   ├── KnowledgeGapFilters.tsx         Open/Closed/All, Assigned to me, Department
│   ├── KnowledgeGapsTable.tsx          DataTable rows, overdue due date, "Reopened" mark
│   ├── AssignKnowledgeGapModal.tsx     assignee search + due date ≥ today
│   ├── RenameKnowledgeGapModal.tsx     120-character limit
│   ├── CloseKnowledgeGapModal.tsx      Solution or Wiki page picker (OD4)
│   └── *.test.tsx
├── hooks/
│   ├── useKnowledgeGaps.ts             list + departments (feature names, not the generated ones)
│   └── useKnowledgeGapActions.ts       assign / rename / close: handlesOwnErrors, invalidate list + detail
└── mocks/
    ├── data.ts                         two Departments, one No Department, closed, reopened, overdue topics
    ├── state.ts                        mutable copy + resetMockData()
    └── handlers.ts                     every endpoint + the errors of STORY-003–007 (AC-010.10)
```

- Detail is a routed page (`/knowledge-gaps/:gapId`), because the notification link opens it (notification "Targets
  and links"); Decided in planning (builder check).
- Who may act is computed from the session and the detail: `canManage` = `hasAnyRole(PM, KM)` and the topic is visible
  other than only as assignee — the UI cannot tell "only as assignee" for a PM by itself, so the detail response tells
  it. Decided in planning (builder check): `KnowledgeGapDetail` would need a `canManage` flag that the spec's contract
  does not have → the web app shows Assign / Rename to PM and KM users and relies on the 403 MSG08 toast (AC-010.7)
  for the rare PM who sees a topic only as assignee; Close is shown to the assignee and to PM / KM users.
- Links: Solution → `paths.ticketDetail(id)`; Wiki page → `paths.wikiDocument(id)`; Issue example →
  `paths.issueAssistDetail(key)` = `/issue-assist/<encoded key>` (triage AC-012.3), a new entry in `paths.ts`.
- Text only: titles and examples are rendered as React text, never `dangerouslySetInnerHTML` (AC-010.9).
- Shared files the shell task edits (FE Lead review, `frontend/guidelines/02-conflict-avoidance.md`; the spec's
  Proposed shared changes; precedent: the `notifications` feature, PR #435): `shared/routing/paths.ts`
  (`knowledgeGaps`, `knowledgeGapDetail`, `issueAssistDetail`), `app/layout/menu-config.ts` (entry "Knowledge gaps" for
  PROJECT_MANAGER, TICKET_RESOLVER, KNOWLEDGE_MANAGER), `app/router/feature-routes.ts`, `app/router/route-table.test.tsx`,
  `src/mocks/handlers.ts`, `shared/messages/catalog.ts` (`MSG_NEW_KG_1`–`MSG_NEW_KG_4`, texts from the spec).

## Key Decisions

| # | Decision | Chosen | Alternatives | Rationale |
|---|----------|--------|--------------|-----------|
| K1 | Per-Workspace serialisation of grouping (AC-002.7) | `pg_advisory_xact_lock(constant)` at the start of the grouping transaction | a lock row `SELECT … FOR UPDATE`; JobRunr concurrency cap of 1 | One database per Workspace makes a constant key a per-Workspace lock; released by commit or rollback; no extra table; JobRunr OSS has no per-type cap |
| K2 | Similarity computation | pgvector `<=>` in SQL, nearest first, ties by `created_at` | load centres into Java and compute cosine | Same operator as `search`/`wiki`; no 1024-float arrays through JPA; tie rule in `ORDER BY` |
| K3 | Centre update (KG4) | `avg(vector)` over all the topic's signals in SQL on every join | incremental running mean in Java | Exactly the spec's "mean of all signals"; no drift; cost bounded by the topic's size |
| K4 | Dedupe (AC-001.5) | `INSERT … ON CONFLICT DO NOTHING RETURNING id` on a generated `source_group` | check-then-insert; catch unique violation | Race-free and keeps the transaction usable |
| K5 | Queueing from both processes | `Optional<TenantJobService>` then `Optional<WebJobQueue>` (as `JiraSyncServiceImpl`) | a port with two conditional beans (as tracker's `SuggestionJobQueue`) | Fewer classes; the same rule already ships in identity |
| K6 | Notifications | Module events + `integration/KnowledgeGapNotifier` | call `NotificationService` directly from the services (allowed: knowledge-gap depends on notification) | Lead's card (KAN-552); one place for after-commit / new-transaction / N9 handling, like `NeedsUpdateNotifier` |
| K7 | Vector handling in Java | none: vectors stay in SQL (inserted from the event's `float[]` through a `vector` literal) | map `vector` with a Hibernate type | As `TicketEmbedding`; no new dependency; `PgVector.literal` is copied into `knowledgegap/repository/GapVectors` because another module's `repository/` may not be imported and `common/util` would be a `common/` change |
| K8 | Time zone (AC-003.6, AC-004.5) | own port `GapWorkspaceZone`, inline default Asia/Ho_Chi_Minh | inject workspace `WorkingHours` | It is not on `main`; adapter later |
| K9 | List order by "signals of the last 30 days" | JPQL correlated subquery as a select alias | a stored counter; native SQL | No stored counter to keep in sync; JPQL keeps to AGENTS §3 (native only for pgvector) |
| K10 | Event records of chatbot / triage | OD1 (recommended: create the records now) | — | — |

## File Structure

`KG` = `backend/src/main/java/vn/tsolve/knowledgegap`, `KGT` = `backend/src/test/java/vn/tsolve/knowledgegap`,
`F` = `frontend/src/features/knowledge-gap`.

```
KG/config/KnowledgeGapProperties.java
KG/controller/KnowledgeGapController.java
KG/dto/          KnowledgeGapResponse, KnowledgeGapDetailResponse, KnowledgeGapExampleResponse, KnowledgeGapLinkResponse,
                 GapDepartmentResponse, GapPersonResponse, AssignKnowledgeGapRequest, RenameKnowledgeGapRequest,
                 CloseKnowledgeGapRequest, GapListQuery, GapSignalInput, GapScope
KG/entity/       KnowledgeGapTopic, KnowledgeGapSignal, GapStatus, GapSignalKind, GapLinkType
KG/event/        KnowledgeGapAssignedEvent, KnowledgeGapReopenedEvent
KG/exception/    KnowledgeGapNotFoundException, KnowledgeGapClosedException
KG/mapper/       KnowledgeGapMapper
KG/repository/   KnowledgeGapTopicRepository, KnowledgeGapSignalRepository, GapGroupingRepository (native pgvector), GapVectors
KG/service/      KnowledgeGapQueryService, KnowledgeGapCommandService, KnowledgeGapTopics, GapSignalService,
                 GapGroupingService, GapHandoverService, KnowledgeGapAssignees, AssigneeOption, GapSolutionLinks,
                 GapWikiLinks, GapWorkspaceZone, GapDepartmentNames
KG/service/impl/ *Impl of the above, ChatbotGapListener, TriageGapListener, GapHandoverListener (listeners sit in
                 service/impl/ as search's TicketsPublishedListener does), GapScopeResolver, GapTitle, GapJobQueue, GapGroupJobHandler,
                 GapPorts (ObjectProvider of each port + inline fail-closed defaults)
KG/exception/    + KnowledgeGapGroupingException (sanitised job failure, no cause)
backend/src/main/java/vn/tsolve/integration/KnowledgeGapNotifier.java
backend/src/main/java/vn/tsolve/chatbot/answer/event/ChatbotKnowledgeGapEvent.java   (OD1-A, record only)
backend/src/main/java/vn/tsolve/triage/event/TriageKnowledgeGapEvent.java             (OD1-A, record only)
backend/src/main/resources/db/changelog/changes/076-knowledge-gap.sql (+ master include)
backend/src/main/resources/application.yml, .env.example
frontend/openapi/tsolve-api.yaml, frontend/src/shared/api/generated/** (generated)
F/** (see Frontend), plus the shared files listed there
```

`module.md` `paths` gain `backend/src/main/java/vn/tsolve/integration/KnowledgeGap*.java`,
`backend/src/test/java/vn/tsolve/integration/KnowledgeGap*.java` and `frontend/src/shared/api/generated/**` (done
in this planning change), so the gate and `sdd.ts trace` count the bridge and the generated client for this module.

## External Dependencies

None new. PostgreSQL 16 + pgvector (`vector`, `<=>`, `avg(vector)`), JobRunr OSS (worker), Testcontainers
`pgvector/pgvector:pg16` in the shared `TwoTenantDatabases` / `WorkerJobsDatabase` fixtures (no new container per IT,
`backend/AGENTS.md` §8); frontend: orval, MSW, TanStack Query, antd — all present.

## Edge Cases & Risks

Dimensions analyzed: user types, input extremes, timing, scale, state transitions, error cascades, authorization,
data integrity, integration, compliance, business logic · Skipped: environment — no device-specific behaviour; the
screen is a standard antd page tested by role/label (`frontend/guidelines/10-testing.md`).

| # | Story | Dimension | Scenario | Severity | Expected behavior | Test task |
|---|-------|-----------|----------|----------|-------------------|-----------|
| 1 | STORY-001 | Data integrity | The same `answerId` (or Issue key) arrives twice, e.g. a replayed event | High | One signal, one job; second insert returns nothing (AC-001.5) | T4, T5 |
| 2 | STORY-001 | Input extremes | Vector null, 1023 dims, or `NaN` component; text blank or only spaces | High | No signal; one WARN with kind and Workspace id only (AC-001.6); `NaN` is rejected by `GapVectors` like a wrong length | T4 |
| 3 | STORY-001 | Error cascades | Jobs database down when the job is queued | High | Signal stays stored and ungrouped; ERROR; the chatbot answer / suggestion result unchanged (AC-001.7); see OD3 | T4 |
| 4 | STORY-001 | Data integrity | The publisher's transaction rolls back | High | No signal (AC-001.8); `AFTER_COMMIT` never fires | T5 |
| 5 | STORY-001 | Authorization (tenancy) | Events in Workspace A and B at once | Critical | Each signal in its own Workspace database; job carries only the signal id (Non-Functional 1) | T5, T6 |
| 6 | STORY-001 | Compliance | Event text or vector reaches a log line; an asker id stored | Critical | No table column for an asker; log lines carry only kind / ids (AC-001.9, NFR 2, 3); log captured in tests | T4, T6 |
| 7 | STORY-002 | Timing | Two near-identical signals grouped by two worker threads at once | High | Advisory lock serialises them: one topic with 2 signals (AC-002.7) | T6 |
| 8 | STORY-002 | Timing | The job runs twice for one signal (JobRunr redelivery) | High | Second run sees `topic_id` set and does nothing (AC-002.5) | T6 |
| 9 | STORY-002 | Business logic | Similarity exactly 0.8; two topics with the same best similarity | Medium | Joins (inclusive); joins the one created first (AC-002.2, AC-002.4) | T6 |
| 10 | STORY-002 | Authorization | Signal of Department A near a topic of Department B; signal without Department near a Department topic | High | Never crosses Departments; "No Department" only with "No Department" (AC-002.1) | T6 |
| 11 | STORY-002 | Input extremes | First text 300 characters with emoji / Vietnamese diacritics | Medium | Title = 119 code points + "…", never splits a surrogate pair, fits `VARCHAR(120)` (AC-002.3) | T6 |
| 12 | STORY-002 | Error cascades | The DB fails after the topic insert, before the signal update | High | Whole grouping rolled back; signal ungrouped; retried (AC-002.6) | T6 |
| 13 | STORY-002 | Scale | A topic with thousands of signals | Medium | Centre recomputed by `avg(vector)` in SQL; no vectors loaded in Java | T6 |
| 14 | STORY-003 | Authorization | PM of Department A opens a Department B topic by id, or a random UUID, or `abc` | Critical | 404 MSG04 for all three, same body (AC-003.9) | T8 |
| 15 | STORY-003 | User types | Admin-only user; Resolver with no assigned topic; Employee | High | Admin / Employee 403 MSG08; Resolver gets an empty page (AC-003.8, AC-003.2) | T7 |
| 16 | STORY-003 | Input extremes | `size=500`, `size=0`, `page=-1`, `status=open`, `departmentId=x`, `assignedToMe=maybe` | Medium | 500 → 100; the others 400 MSG06, no read (AC-003.4, AC-003.10) | T7 |
| 17 | STORY-003 | Compliance | Response JSON of list and detail | Critical | No asker or Reporter field; only assignee and closer named (AC-003.11) | T8 |
| 18 | STORY-003 | Business logic | Due date = today in Vietnam at 00:30 local (still yesterday in UTC) | Medium | Not overdue; overdue only the next Vietnam day (AC-003.6) | T7 |
| 19 | STORY-004 | Authorization | PM sees a Department-B topic only because it is assigned to them, and tries to reassign | High | 403 MSG08, nothing stored (AC-004.8) | T9 |
| 20 | STORY-004 | User types | Assignee is Deactivated, or holds only EMPLOYEE / ADMIN | High | 400 MSG06 (AC-004.6); with no identity bean every assignee is refused until AC-015.8 ships | T9 |
| 21 | STORY-004 | Timing | Double submit of the same assignment | Medium | Second call is "same assignee" → stored, no second notification (AC-004.3); the dialog disables Save while pending | T9, T19 |
| 22 | STORY-004 | Error cascades | `notify` throws | High | Assignment kept; 200 as AC-004.1; WARN with the gap id (AC-004.9) | T10 |
| 23 | STORY-005 | Authorization | Closer links a Solution of a Department / scope they cannot open | Critical | 400 `MSG_NEW_KG_3`; the title of the hidden Solution is never returned (AC-005.3) | T11 |
| 24 | STORY-005 | Timing | Close and a reopen of the same topic at the same moment | High | Row lock: one after the other; final state is either closed-with-link or reopened-with-previous-link, never a mix | T11, T12 |
| 25 | STORY-005 | State transitions | Close an already closed topic; close with a missing `linkType` | Medium | 409 `MSG_NEW_KG_2`; 400 MSG01 with field (AC-005.3, AC-005.4) | T11 |
| 26 | STORY-006 | Business logic | 4 signals after closing over 20 days, the 3 newest within 14 days; signals before closing | High | Reopens; signals before closing never count (AC-006.1, AC-006.4) | T12 |
| 27 | STORY-006 | State transitions | A topic closed, reopened, closed again with a new link, reopened again | Medium | `previous_link` = the latest link; `reopened_at` the latest reopening | T12 |
| 28 | STORY-006 | User types | Assignee Deactivated when the topic reopens | Medium | Unassigned, no due date, no notification (AC-006.3) | T12 |
| 29 | STORY-007 | Input extremes | Title of 121 characters after trim; only spaces; `<script>alert(1)</script>` | High | MSG02 `max_length` 120; MSG01; stored and shown as text (AC-007.2, AC-010.9) | T13, T17 |
| 30 | STORY-008 | Integration | `ProjectHandedOver` replayed by identity | High | No second move, no second notification (AC-008.5) | T14 |
| 31 | STORY-008 | Business logic | Previous PM still manages another Project of the Department | High | Nothing moves (AC-008.3) | T14 |
| 32 | STORY-008 | Error cascades | Failure after moving 2 of 3 topics | High | All 3 rolled back; ERROR with Project id; not thrown to identity (AC-008.6) | T14 |
| 33 | STORY-009 | Input extremes | `openCount(Set.of())`, `openCount(null)`, no Workspace bound | Medium | Whole Workspace incl. No Department; `IllegalArgumentException`; tenant exception (AC-009.2, AC-009.3) | T15 |
| 34 | STORY-002, 006 | Input extremes | `KNOWLEDGE_GAP_JOIN_SIMILARITY=1.5`, `KNOWLEDGE_GAP_REOPEN_DAYS=0` | Medium | Start fails (AC-002.8, AC-006.6) | T2 |
| 35 | STORY-010 | Error cascades | List or detail request fails; empty list | Medium | MSG06 with Try again; `MSG_NEW_KG_4` (AC-010.8) | T17, T18 |
| 36 | STORY-010 | Error cascades | Assign answers 400 `MSG_NEW_KG_1` / 403 / 409 | Medium | Message from the catalog, dialog keeps its input (AC-010.7) | T19, T20 |
| 37 | STORY-004, 005 | Integration | Ports still without a bean (identity, ticket-repository, wiki not shipped) | Medium | Assign always 400 MSG06, close always `MSG_NEW_KG_3` in a running system; tests use test beans. Documented in the PR; follow-up when the owners ship | T3 |
| 38 | STORY-001 | Timing | The after-commit listener runs on a thread with no Workspace bound | High | `enqueueFromRequest` binds the request's Workspace; with none, the ERROR of AC-001.7 and no job | T4 |
| 39 | STORY-002 | Compliance | Grouping fails with an SQL error that quotes the question text | Critical | JobRunr stores only "grouping failed for signal <id> (<class>)", no cause chain (NFR 2, 3) | T6 |
| 40 | STORY-002 | Business logic | Cosine exactly at the threshold, computed with float rounding | Medium | Joins (epsilon 1e-9); exact integer fixtures (4,3)·(1,0) = 0.8 | T6 |

Questions put to the user (all decided 09/12, recommended options): OD3 (unqueued signals), OD4 (how the Close dialog finds a Solution or Wiki page),
OD5 (Department name of a non-Active Department), OD6 (Departments offered to a Knowledge Manager), OD8 (which side
implements the ports) — see `iteration-1/design.md`.

## Review changes — 2026-12-09

Independent review (CHANGES), applied before approval: stand-in classes replaced by `ObjectProvider` defaults
(section "Ports and fail-closed defaults"); changeset `076-knowledge-gap.sql` (tracker KAN-544 takes 075);
`enqueueFromRequest` and the sanitised job failure; Task 3 merges before ticket-repository Task 40 and the dependency
direction question OD8; the 18th feature folder; the synchronous `ProjectHandedOver` listener; the similarity epsilon
and exact fixtures.

## Builder Check — 2026-12-09 (inline)

Done inline (no subagent tool in this session): the spec, this design, the tasks, module.md and architecture.md read
as the builder. Items settled as "Decided in planning (builder check)" above: `source_group` as a generated column;
title cut to 119 code points + "…"; `<n>` of the reopen text; the command error order; detail as a routed page; the
web app shows Assign / Rename by role and relies on 403 for an assignee-only PM; ISO date in "Due <date>"; null
`projectName` for No Department. Blocking items went to Open decisions OD1–OD8 (none needs a spec edit unless the
user picks an option that says so).
