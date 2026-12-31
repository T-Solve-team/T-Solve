---
module: knowledge-gap
date: 2026-12-09
total_tasks: 24
owner: Dev
---

# Tasks: knowledge-gap — Iteration 1 (KAN-552)

Spec: `artifacts/03-modules/knowledge-gap/spec.md`
Design: `artifacts/04-plans/knowledge-gap/iteration-1/design.md` (Master: `artifacts/04-plans/knowledge-gap/design.md`)

Paths are relative to the repo root. `KG` = `backend/src/main/java/vn/tsolve/knowledgegap`,
`KGT` = `backend/src/test/java/vn/tsolve/knowledgegap`, `F` = `frontend/src/features/knowledge-gap`.
Every backend test method name cites its AC id (`…_AC_001_2`), every frontend `it` starts with it
(`it('AC-010.2 …')`). Each task is test-first (`harnessclaude-tdd`): the named tests fail before the code. ITs share
the existing containers (`TwoTenantDatabases`, `WorkerJobsDatabase`), never a new one per class
(`backend/AGENTS.md` §8). "Edge n" = row n of the master design's Edge Cases table.

Order: backend foundation (1–3) → signals (4–5) → grouping (6) → read / assign / close / reopen / rename / move
(7–14) → dashboard (15) → frontend (16–21). Tasks 16–20 need only Task 1 (they run on MSW) and may start in parallel
with the backend; Task 21 needs Tasks 1–20. Tasks 5, 9, 11 depend on open decisions OD1, OD5/OD6, OD4/OD7/OD8.
Task 3 ships as its own small PR. Tasks 22–24 (OD8-A adapters) each wait for Task 3 **and** for the owner's read; until
then the port keeps its fail-closed default, so they may land after Task 21. ticket-repository Task 40, the wiki plan
and the identity plan no longer implement a knowledge-gap port.

## Task 1: OpenAPI contract for the Knowledge gap endpoints

**Story:** STORY-003, STORY-004, STORY-005, STORY-007, STORY-010
**Feature:** kg-contract
**Description:** Add the seven paths of the spec's Interface Contracts to `tsolve-api.yaml`, tag `knowledge-gap`,
operationIds `listKnowledgeGaps`, `getKnowledgeGap`, `listKnowledgeGapDepartments`, `searchKnowledgeGapAssignees`,
`assignKnowledgeGap`, `renameKnowledgeGap`, `closeKnowledgeGap`; schemas `KnowledgeGap`, `KnowledgeGapPage`
(`PagedModel`), `KnowledgeGapDetail`, `KnowledgeGapExample`, `KnowledgeGapLink`, `KnowledgeGapDepartment`
(`id` nullable), `KnowledgeGapAssignee`, `AssignKnowledgeGapRequest`, `RenameKnowledgeGapRequest`,
`CloseKnowledgeGapRequest`; the 400/401/403/404/409 Problem responses per endpoint. Regenerate the client.
**Files:**
- Modify: `frontend/openapi/tsolve-api.yaml`
- Modify: `frontend/src/shared/api/generated/**` (generated only)
**Dependencies:** none
**Estimated size:** small

---

## Task 2: Schema, entities, repositories and settings

**Story:** STORY-001, STORY-002, STORY-006
**Feature:** kg-schema
**Description:** Changeset `076-knowledge-gap.sql` (next free number at merge) exactly as the master design's Data
Model, included before the `053` installer. Entities `KnowledgeGapTopic` (intention methods, no setters; `centre`
unmapped) and `KnowledgeGapSignal` (read-only; `vector`, `source_group` unmapped), enums `GapStatus`, `GapSignalKind`,
`GapLinkType`; `KnowledgeGapTopicRepository` (with a `@Lock(PESSIMISTIC_WRITE)` finder), `KnowledgeGapSignalRepository`;
`GapVectors` (vector literal, 1024 check, finite components). `KnowledgeGapProperties` with validation and the three
`application.yml` / `.env.example` keys.
**Files:**
- Create: `backend/src/main/resources/db/changelog/changes/076-knowledge-gap.sql`, `KG/entity/KnowledgeGapTopic.java`, `KG/entity/KnowledgeGapSignal.java`, `KG/entity/GapStatus.java`, `KG/entity/GapSignalKind.java`, `KG/entity/GapLinkType.java`, `KG/repository/KnowledgeGapTopicRepository.java`, `KG/repository/KnowledgeGapSignalRepository.java`, `KG/repository/GapVectors.java`, `KG/config/KnowledgeGapProperties.java`
- Modify: `backend/src/main/resources/db/changelog/db.changelog-master.xml`, `backend/src/main/resources/application.yml`, `.env.example`
- Test: `KGT/repository/KnowledgeGapSchemaIT.java` (tables in both tenant databases, guard policy, generated `source_group`, unique key, `ConventionGuardIT` still green), `KGT/config/KnowledgeGapPropertiesTest.java` (AC-002.8, AC-006.6; Edge 34), `KGT/repository/GapVectorsTest.java`
**Dependencies:** none
**Estimated size:** medium

---

## Task 3: Ports with fail-closed defaults (own small PR)

**Story:** STORY-003, STORY-004, STORY-005
**Feature:** kg-ports
**Description:** Declare `KnowledgeGapAssignees` + `AssigneeOption`, `GapSolutionLinks`, `GapWikiLinks` (spec
signatures), `GapWorkspaceZone` and, per OD5-A, `GapDepartmentNames` (`Map<UUID, String> names(Set<UUID>)`) in
`KG/service`. **No stand-in classes:** `GapPorts` (`KG/service/impl`) injects each port as `ObjectProvider<Port>` and
uses `getIfAvailable()`; with no bean it applies the inline fail-closed default: `List.of()` / `false` (assignees),
`Optional.empty()` (both links), `ZoneId.of("Asia/Ho_Chi_Minh")` (zone), identity `UserListService.departments()`
(names). This replaces the spec's "`@ConditionalOnMissingBean` stand-in" mechanism with the same answers (master design
"Ports and fail-closed defaults", Decided in planning); no AC changes (Edge 37). The interfaces ship as their own small
PR, which merges before the adapters of Tasks 22–24 (OD7; under OD8-A no other module implements these ports).
**Files:**
- Create: `KG/service/KnowledgeGapAssignees.java`, `KG/service/AssigneeOption.java`, `KG/service/GapSolutionLinks.java`, `KG/service/GapWikiLinks.java`, `KG/service/GapWorkspaceZone.java`, `KG/service/GapDepartmentNames.java`, `KG/service/impl/GapPorts.java`
- Test: `KGT/service/impl/GapPortsTest.java` (each fail-closed default with an empty provider; a provider with a bean is used), `KGT/GapPortsBootIT.java` (`@SpringBootTest`: the application context starts with no implementation of any port and `GapPorts` answers the defaults; with a test `@Component` implementing `GapSolutionLinks` in a component-scanned package, that bean is used)
**Dependencies:** none. Merges before Tasks 22–24; OD5, OD7, OD8 decide where the implementations live
**Estimated size:** small

---

## Task 4: Store a signal and queue its grouping job

**Story:** STORY-001
**Feature:** kg-signal-store
**Description:** `GapSignalService.record(GapSignalInput)` (`REQUIRES_NEW`): Department = first id (AC-001.4); blank
text / bad vector → WARN, nothing stored (AC-001.6); native `INSERT … ON CONFLICT DO NOTHING RETURNING id`
(AC-001.5); no asker field anywhere (AC-001.9). `GapJobQueue` (as `WikiTrashServiceImpl`):
`ObjectProvider<TenantJobService>` → `enqueueFromRequest("knowledge-gap.group", id)`, else
`ObjectProvider<WebJobQueue>` → `enqueue`, after the store committed (AC-001.3); store or queue failure → one ERROR with kind and Workspace
id, never thrown (AC-001.7). Log capture proves no text or vector is logged (Non-Functional 2, 3).
**Files:**
- Create: `KG/dto/GapSignalInput.java`, `KG/service/GapSignalService.java`, `KG/service/impl/GapSignalServiceImpl.java`, `KG/service/impl/GapJobQueue.java`
- Modify: `KG/repository/KnowledgeGapSignalRepository.java` (native insert)
- Test: `KGT/service/impl/GapSignalServiceImplTest.java` (AC-001.3, AC-001.4, AC-001.6, AC-001.7, AC-001.9; Edge 2, 3, 6), `KGT/service/impl/GapJobQueueTest.java` (worker path uses `enqueueFromRequest`, web path, neither → ERROR), `KGT/GapJobQueueIT.java` (after-commit listener on an **unbound** thread: the job is queued for the request's Workspace through `enqueueFromRequest`, real `TenantJobService` on `WorkerJobsDatabase`; Edge 38), `KGT/GapSignalStoreIT.java` (AC-001.5 duplicate in each source group; Edge 1)
**Dependencies:** Task 2
**Estimated size:** medium

---

## Task 5: Listen to the Chatbot and triage gap events

**Story:** STORY-001
**Feature:** kg-signal-listeners
**Description:** Per OD1-A, add the records `ChatbotKnowledgeGapEvent` (with `enum Source { WEB, JIRA_APP }`) and
`TriageKnowledgeGapEvent` exactly as their specs declare them (record only; tell Trần Hải Anh on the PR).
`ChatbotGapListener` and `TriageGapListener`: `@TransactionalEventListener(AFTER_COMMIT)`, map to `GapSignalInput`
(`CHATBOT_WEB` / `CHATBOT_JIRA_APP` from `source`, `ISSUE`), call `record` (which queues the grouping job itself after its commit; the listener queues nothing). IT publishes each event inside a
transaction that commits and one that rolls back, in two Workspaces.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/chatbot/answer/event/ChatbotKnowledgeGapEvent.java`, `backend/src/main/java/vn/tsolve/triage/event/TriageKnowledgeGapEvent.java`, `KG/service/impl/ChatbotGapListener.java`, `KG/service/impl/TriageGapListener.java`
- Test: `KGT/service/impl/GapListenersTest.java` (mapping: AC-001.1, AC-001.2 fields), `KGT/GapSignalListenersIT.java` (AC-001.1, AC-001.2, AC-001.3, AC-001.8; two Workspaces; Edge 1, 4, 5)
**Dependencies:** Task 4, OD1
**Estimated size:** medium

---

## Task 6: Group signals into topics on the worker

**Story:** STORY-002
**Feature:** kg-grouping
**Description:** `GapGroupJobHandler` (`knowledge-gap.group`) → `GapGroupingService.group(signalId)`: advisory lock,
skip grouped / missing (AC-002.5), nearest topic of the same Department or No Department, open and closed (AC-002.1),
join at ≥ threshold with count, last signal time and `avg(vector)` centre (AC-002.2), tie → created first (AC-002.4),
else new topic with `GapTitle` (119 code points + "…") (AC-002.3); failure rolls back and JobRunr retries
(AC-002.6); ungrouped signals never counted (AC-002.9). `GapGroupingRepository` holds the native pgvector SQL. The join
compares `similarity >= joinSimilarity - 1e-9`; fixtures use exact integer vectors ((1,0,…)·(4,3,…) = 0.8 joins,
(1,0,…)·(3,4,…) = 0.6 does not). `GapGroupJobHandler` catches any exception after the rollback and rethrows
`KnowledgeGapGroupingException("Knowledge gap grouping failed for signal <id> (<cause simple class>)")` with **no
cause**, so no text reaches JobRunr's stored failure. A closed topic only gets the join here; the reopen rule is
Task 12.
**Files:**
- Create: `KG/service/GapGroupingService.java`, `KG/service/impl/GapGroupingServiceImpl.java`, `KG/service/impl/GapGroupJobHandler.java`, `KG/service/impl/GapTitle.java`, `KG/repository/GapGroupingRepository.java`, `KG/exception/KnowledgeGapGroupingException.java`
- Test: `KGT/service/impl/GapTitleTest.java` (AC-002.3; Edge 11), `KGT/service/impl/GapGroupingServiceImplTest.java` (AC-002.5, AC-002.6), `KGT/service/impl/GapGroupJobHandlerTest.java` (a failure whose message holds the question text → the rethrown exception's message is only the id and class, `getCause()` is null; Edge 39), `KGT/GapGroupingIT.java` (real pgvector + JobRunr through `WorkerJobsDatabase`, two Workspaces: AC-002.1, AC-002.2 at exactly 0.8, AC-002.3, AC-002.4, AC-002.7 two concurrent groupings, AC-002.9; a failing job's recorded JobRunr failure text (message and stack trace in the Jobs database) holds the signal id and no question text (AC-002.6, Edge 39); Edge 5, 7–10, 12, 13, 40)
**Dependencies:** Task 4
**Estimated size:** medium

---

## Task 7: Scope, list and Departments endpoints

**Story:** STORY-003
**Feature:** kg-list-api
**Description:** `GapScopeResolver` → `GapScope` (`findProjects` PM rows, KM role, account id; OD2-A).
`KnowledgeGapQueryService.list` with the scope predicate (AC-003.2), filters with AND and `departmentId=none`
(AC-003.3), order and paging with the 30-day count and `size` cap (AC-003.4), `overdue` in the Workspace zone
(AC-003.6), assignee and Department names without N+1; `.departments` per OD6 (AC-003.7). `KnowledgeGapController`
list and departments, class `@PreAuthorize` (AC-003.8), `GapListQuery.parse` → 400 MSG06 (AC-003.10). Mapper.
**Files:**
- Create: `KG/controller/KnowledgeGapController.java`, `KG/service/KnowledgeGapQueryService.java`, `KG/service/impl/KnowledgeGapQueryServiceImpl.java`, `KG/service/impl/GapScopeResolver.java`, `KG/dto/GapScope.java`, `KG/dto/GapListQuery.java`, `KG/dto/KnowledgeGapResponse.java`, `KG/dto/GapDepartmentResponse.java`, `KG/dto/GapPersonResponse.java`, `KG/mapper/KnowledgeGapMapper.java`
- Modify: `KG/repository/KnowledgeGapTopicRepository.java` (list and count JPQL)
- Test: `KGT/service/impl/KnowledgeGapQueryServiceImplTest.java` (AC-003.1, AC-003.3, AC-003.6, AC-003.7; Edge 18), `KGT/controller/KnowledgeGapControllerTest.java` (`@WebMvcTest`: AC-003.8, AC-003.10, AC-003.4 size cap; Edge 15, 16), `KGT/KnowledgeGapListIT.java` (AC-003.2 PM / KM / assignee / Resolver / Admin, AC-003.4 order and paging)
**Dependencies:** Task 2, Task 3
**Estimated size:** medium

---

## Task 8: Knowledge gap detail

**Story:** STORY-003
**Feature:** kg-detail-api
**Description:** `KnowledgeGapQueryService.detail`: visible topic or 404 MSG04 for unknown, other scope and non-UUID
alike (AC-003.9); the 5 newest grouped examples with kind, time and Issue key; creation, closing time, closer name,
link, reopening time, previous link (AC-003.5); no asker field in any response (AC-003.11). Controller endpoint.
**Files:**
- Create: `KG/dto/KnowledgeGapDetailResponse.java`, `KG/dto/KnowledgeGapExampleResponse.java`, `KG/dto/KnowledgeGapLinkResponse.java`, `KG/exception/KnowledgeGapNotFoundException.java`
- Modify: `KG/controller/KnowledgeGapController.java`, `KG/service/KnowledgeGapQueryService.java`, `KG/service/impl/KnowledgeGapQueryServiceImpl.java`, `KG/mapper/KnowledgeGapMapper.java`
- Test: `KGT/service/impl/KnowledgeGapDetailTest.java` (AC-003.5), `KGT/KnowledgeGapDetailIT.java` (AC-003.9 three cases with the same body, AC-003.11 JSON has no asker field; Edge 14, 17)
**Dependencies:** Task 7
**Estimated size:** small

---

## Task 9: Assign a Knowledge gap and search assignees

**Story:** STORY-004
**Feature:** kg-assign
**Description:** `KnowledgeGapCommandService.assign` with the design's error order: MSG01 field (AC-004.5), 404 / 403
manager-only (AC-004.8), 409 `MSG_NEW_KG_2` (AC-004.7), `MSG_NEW_KG_1` past due date in the Workspace zone (AC-004.5),
`KnowledgeGapAssignees.isEligible` else 400 MSG06 (AC-004.6); store assignee, due date, assigner, time and return the
detail (AC-004.1); publish `KnowledgeGapAssignedEvent` with key `assign:<assignedAt>` only for a new assignee (AC-004.2,
AC-004.3). `assignees(q)` → port, limit 20 (AC-004.4). Topic loaded with the write lock.
**Files:**
- Create: `KG/service/KnowledgeGapCommandService.java`, `KG/service/impl/KnowledgeGapCommandServiceImpl.java`, `KG/dto/AssignKnowledgeGapRequest.java`, `KG/event/KnowledgeGapAssignedEvent.java`, `KG/exception/KnowledgeGapClosedException.java`
- Modify: `KG/controller/KnowledgeGapController.java`, `KG/service/KnowledgeGapQueryService.java`, `KG/service/impl/KnowledgeGapQueryServiceImpl.java`
- Test: `KGT/service/impl/KnowledgeGapAssignTest.java` (AC-004.1, AC-004.2 event, AC-004.3, AC-004.4, AC-004.5, AC-004.6, AC-004.7, AC-004.8; Edge 19–21), `KGT/controller/KnowledgeGapControllerTest.java` (MSG01 field, 403 for a Resolver)
**Dependencies:** Task 8
**Estimated size:** medium

---

## Task 10: Notification bridge for assigned and reopened Knowledge gaps

**Story:** STORY-004, STORY-006, STORY-008
**Feature:** kg-notifier
**Description:** `vn.tsolve.integration.KnowledgeGapNotifier`, shape of `UpdateAssignedNotifier`: `AFTER_COMMIT`,
`REQUIRES_NEW`, one `notify` per event — `KNOWLEDGE_GAP_ASSIGNED` "Due <date>" with the event's key (AC-004.2,
AC-008.2), `KNOWLEDGE_GAP_REOPENED` "Reopened after <n> new signals", `reopen:<time>` (AC-006.2); target
`KNOWLEDGE_GAP` with title and Department name as `projectName`; a failing `notify` logs one WARN with the gap id and
keeps the change (AC-004.9, AC-006.5). Adds `KnowledgeGapReopenedEvent`.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/integration/KnowledgeGapNotifier.java`, `KG/event/KnowledgeGapReopenedEvent.java`
- Test: `backend/src/test/java/vn/tsolve/integration/KnowledgeGapNotifierTest.java` (AC-004.2, AC-004.9, AC-006.2 arguments, AC-006.5; Edge 22), `KGT/KnowledgeGapNotifyIT.java` (assignment commits → one notification row in the assignee's Workspace; rollback → none)
**Dependencies:** Task 9
**Estimated size:** small

---

## Task 11: Close a Knowledge gap by linking knowledge

**Story:** STORY-005
**Feature:** kg-close
**Description:** `KnowledgeGapCommandService.close`: MSG01 field for a missing `linkType` / `linkId`; 404 / 403 for
neither assignee nor manager (AC-005.5); 409 `MSG_NEW_KG_2` when closed (AC-005.4); title from `GapSolutionLinks` or
`GapWikiLinks` for the caller, else 400 `MSG_NEW_KG_3` (AC-005.3); set `CLOSED`, time, closer, link; keep assignee, due
date, signals, centre (AC-005.1, AC-005.2); the only path to `CLOSED` (AC-005.6). Write lock against a concurrent
reopen.
**Files:**
- Create: `KG/dto/CloseKnowledgeGapRequest.java`
- Modify: `KG/controller/KnowledgeGapController.java`, `KG/service/KnowledgeGapCommandService.java`, `KG/service/impl/KnowledgeGapCommandServiceImpl.java`, `KG/entity/KnowledgeGapTopic.java`
- Test: `KGT/service/impl/KnowledgeGapCloseTest.java` (AC-005.1–AC-005.5; Edge 23, 25), `KGT/KnowledgeGapCloseIT.java` (AC-005.6: no other endpoint or method sets CLOSED; Edge 24 close vs reopen)
**Dependencies:** Task 9, OD7
**Estimated size:** medium

---

## Task 12: Reopen a closed Knowledge gap

**Story:** STORY-006
**Feature:** kg-reopen
**Description:** In `GapGroupingServiceImpl`, after a join to a `CLOSED` topic: the `reopenSignals` newest signals
after `closed_at`, at most `reopenDays` apart → `OPEN`, `reopened`, reopening time, link → previous link (AC-006.1);
Active assignee kept, due date cleared, `KnowledgeGapReopenedEvent` (AC-006.2); otherwise unassigned, no event
(AC-006.3); fewer → stays closed while counts rise (AC-006.4).
**Files:**
- Modify: `KG/service/impl/GapGroupingServiceImpl.java`, `KG/repository/GapGroupingRepository.java`, `KG/entity/KnowledgeGapTopic.java`
- Test: `KGT/service/impl/GapReopenRuleTest.java` (AC-006.1, AC-006.3, AC-006.4; Edge 26, 28), `KGT/GapReopenIT.java` (AC-006.2 notification row through the bridge, AC-006.5 notify failure keeps the reopen; Edge 24, 27)
**Dependencies:** Task 6, Task 10, Task 11
**Estimated size:** medium

---

## Task 13: Rename a Knowledge gap

**Story:** STORY-007
**Feature:** kg-rename
**Description:** `KnowledgeGapCommandService.rename`: trimmed 1–120 characters (MSG01 empty, MSG02 `max_length` 120)
(AC-007.2); manager only, 403 / 404 (AC-007.3); store and return the detail (AC-007.1); a later join keeps the title
(AC-007.4).
**Files:**
- Create: `KG/dto/RenameKnowledgeGapRequest.java`
- Modify: `KG/controller/KnowledgeGapController.java`, `KG/service/KnowledgeGapCommandService.java`, `KG/service/impl/KnowledgeGapCommandServiceImpl.java`
- Test: `KGT/service/impl/KnowledgeGapRenameTest.java` (AC-007.1, AC-007.3; Edge 29), `KGT/controller/KnowledgeGapControllerTest.java` (AC-007.2), `KGT/GapGroupingIT.java` (AC-007.4 case)
**Dependencies:** Task 9, Task 6
**Estimated size:** small

---

## Task 14: Move Knowledge gaps on a Project Manager hand-over

**Story:** STORY-008
**Feature:** kg-handover
**Description:** `GapHandoverListener` (`@EventListener ProjectHandedOver`) → `GapHandoverService.handOver`: new
assignee by full name, else email, then id; Department from `findProjects(recipient)` (AC-008.1); move the previous
PM's open topics of that Department, due dates kept, one `KnowledgeGapAssignedEvent` each with
`handover:<previous id>:<event time>` (AC-008.2); still managing another Project there → nothing (AC-008.3); no
recipient / no Department → WARN with the Project id (AC-008.4); replay moves nothing (AC-008.5); failure rolls back
all, ERROR with the Project id, not thrown (AC-008.6).
**Files:**
- Create: `KG/service/GapHandoverService.java`, `KG/service/impl/GapHandoverServiceImpl.java`, `KG/service/impl/GapHandoverListener.java`
- Test: `KGT/service/impl/GapHandoverServiceImplTest.java` (AC-008.1, AC-008.3, AC-008.4; Edge 31), `KGT/GapHandoverIT.java` (AC-008.2 with notification rows, AC-008.5 replay, AC-008.6 rollback; Edge 30, 32)
**Dependencies:** Task 10
**Estimated size:** medium

---

## Task 15: Open Knowledge gap count for the Dashboard

**Story:** STORY-009
**Feature:** kg-open-count
**Description:** `KnowledgeGapTopics.openCount(Set<UUID>)` and `KnowledgeGapTopicsImpl`: Departments given → open
topics of those (AC-009.1); empty → the whole Workspace incl. No Department (AC-009.2); null →
`IllegalArgumentException`, no Workspace → the tenant exception (AC-009.3); read-only, no access check (AC-009.4).
Tell the dashboard-audit owner (Trần Hải Anh) the bean is ready for AC-006.15.
**Files:**
- Create: `KG/service/KnowledgeGapTopics.java`, `KG/service/impl/KnowledgeGapTopicsImpl.java`
- Test: `KGT/service/impl/KnowledgeGapTopicsImplTest.java` (AC-009.3 null, AC-009.4), `KGT/KnowledgeGapTopicsIT.java` (AC-009.1, AC-009.2, AC-009.3 unbound; two Workspaces; Edge 33)
**Dependencies:** Task 2
**Estimated size:** small

---

## Task 16: Web — feature shell, route, menu, messages and mocks

**Story:** STORY-010
**Feature:** kg-web-shell
**Description:** New feature `F`: `index.ts`, `routes.ts` (`/knowledge-gaps`, `/knowledge-gaps/:gapId`, roles PM, TR,
KM, title "Knowledge gaps"), placeholder pages. Shared files with FE Lead review: `paths.ts` (`knowledgeGaps`,
`knowledgeGapDetail`, `issueAssistDetail`), menu entry "Knowledge gaps" for PM, TR, KM (AC-010.1),
`feature-routes.ts`, `route-table.test.tsx`, `src/mocks/handlers.ts`, `catalog.ts` `MSG_NEW_KG_1`–`MSG_NEW_KG_4` with
the spec's texts. Mock data and handlers for every endpoint with two Departments, No Department, closed, reopened and
overdue topics, and the errors of STORY-003 to STORY-007 (AC-010.10).
**Files:**
- Create: `F/index.ts`, `F/routes.ts`, `F/pages/KnowledgeGapsPage.tsx`, `F/pages/KnowledgeGapDetailPage.tsx`, `F/mocks/data.ts`, `F/mocks/state.ts`, `F/mocks/handlers.ts`, `F/mocks/handlers.test.ts`
- Modify: `frontend/src/shared/routing/paths.ts`, `frontend/src/app/layout/menu-config.ts`, `frontend/src/app/router/feature-routes.ts`, `frontend/src/app/router/route-table.test.tsx`, `frontend/src/mocks/handlers.ts`, `frontend/src/shared/messages/catalog.ts`
- Test: `F/mocks/handlers.test.ts` (AC-010.10), `frontend/src/app/layout/menu-config.test.ts` or the existing menu test (AC-010.1)
**Dependencies:** Task 1
**Estimated size:** medium

---

## Task 17: Web — Knowledge gaps list

**Story:** STORY-010
**Feature:** kg-web-list
**Description:** `KnowledgeGapsPage`: `KnowledgeGapFilters` (Open default / Closed / All, Assigned to me, Department
from `listKnowledgeGapDepartments`, "No Department"), `KnowledgeGapsTable` in the server's order with title, Department,
status + "Reopened", 30-day and total counts, last signal time, assignee, due date with overdue (AC-010.2); filters
reload from page 0 and live in the URL (AC-010.3); MSG06 with Try again, `MSG_NEW_KG_4` when empty (AC-010.8); text
only (AC-010.9). Hook `useKnowledgeGaps`.
**Files:**
- Create: `F/components/KnowledgeGapFilters.tsx`, `F/components/KnowledgeGapsTable.tsx`, `F/hooks/useKnowledgeGaps.ts`
- Modify: `F/pages/KnowledgeGapsPage.tsx`
- Test: `F/pages/KnowledgeGapsPage.test.tsx` (AC-010.2, AC-010.3, AC-010.8, AC-010.9; Edge 29, 35)
**Dependencies:** Task 16
**Estimated size:** medium

---

## Task 18: Web — Knowledge gap detail

**Story:** STORY-010
**Feature:** kg-web-detail
**Description:** `KnowledgeGapDetailPage`: the fields of AC-003.5, examples with kind and time, an Issue example's key
linking to `paths.issueAssistDetail(key)`, the link or previous link to `/tickets/<id>` or the Wiki document
(AC-010.4); 404 state for an unknown id; MSG06 with retry (AC-010.8); text only (AC-010.9).
**Files:**
- Modify: `F/pages/KnowledgeGapDetailPage.tsx`, `F/hooks/useKnowledgeGaps.ts`
- Test: `F/pages/KnowledgeGapDetailPage.test.tsx` (AC-010.4, AC-010.8, AC-010.9; Edge 35)
**Dependencies:** Task 16
**Estimated size:** small

---

## Task 19: Web — Assign and Rename dialogs

**Story:** STORY-010
**Feature:** kg-web-assign-rename
**Description:** `AssignKnowledgeGapModal`: assignee search (`searchKnowledgeGapAssignees`), required due date no
earlier than today (AC-010.5); `RenameKnowledgeGapModal`: 120-character limit (AC-010.5). Shown to PM / KM users
(design: assignee-only PMs get 403 MSG08). `useKnowledgeGapActions`: `handlesOwnErrors`, catalog message, input kept
(AC-010.7), Save disabled while pending, list and detail invalidated.
**Files:**
- Create: `F/components/AssignKnowledgeGapModal.tsx`, `F/components/RenameKnowledgeGapModal.tsx`, `F/hooks/useKnowledgeGapActions.ts`
- Modify: `F/pages/KnowledgeGapDetailPage.tsx`
- Test: `F/components/AssignKnowledgeGapModal.test.tsx` (AC-010.5, AC-010.7; Edge 21, 36), `F/components/RenameKnowledgeGapModal.test.tsx` (AC-010.5, AC-010.7)
**Dependencies:** Task 18
**Estimated size:** medium

---

## Task 20: Web — Close dialog

**Story:** STORY-010
**Feature:** kg-web-close
**Description:** `CloseKnowledgeGapModal` per OD4 (recommended C): search Solutions (`searchTickets`, PM / TR only)
and Wiki documents (`searchWikiDocuments`), or paste a T-Solve link; no way to submit without a chosen link
(AC-010.6); `MSG_NEW_KG_3` / `MSG_NEW_KG_2` / MSG08 shown with the input kept (AC-010.7). Shown to the assignee and
PM / KM users of an open topic.
**Files:**
- Create: `F/components/CloseKnowledgeGapModal.tsx`
- Modify: `F/pages/KnowledgeGapDetailPage.tsx`, `F/hooks/useKnowledgeGapActions.ts`, `F/mocks/handlers.ts` (search answers for the dialog)
- Test: `F/components/CloseKnowledgeGapModal.test.tsx` (AC-010.6, AC-010.7; Edge 36)
**Dependencies:** Task 18, OD4
**Estimated size:** medium

---

## Task 21: Web — run against the real API

**Story:** STORY-010, STORY-003
**Feature:** kg-web-live
**Description:** With the backend running (Tasks 2–15) and `VITE_API_MOCKING=false`: `npm run api:pull` leaves
`tsolve-api.yaml` unchanged (contract drift = fix the code, not the YAML), list / detail / assign / rename / close work
for a PM, a KM and an assignee in a seeded Workspace, and a second Workspace sees none of them. Record the evidence
(screenshots) in the session log. Fix drift in the feature or the backend.
**Files:**
- Modify: only files of this module where drift is found
- Test: frontend checks (`format:check`, `lint`, `typecheck`, `test`, `build`, `generate:api` no diff) and `mvn verify`
**Dependencies:** Tasks 1–20
**Estimated size:** small

---

## Task 22: Adapter — Knowledge gap assignees and Department names (identity)

**Story:** STORY-004, STORY-003
**Feature:** kg-adapter-identity
**Description:** Under OD8-A. `KnowledgeGapAssigneesAdapter implements KnowledgeGapAssignees` calls identity's own read
of Active Accounts holding PROJECT_MANAGER, TICKET_RESOLVER or KNOWLEDGE_MANAGER by name or email (identity AC-015.8,
exposed in identity's own package under identity's own name); `search(q, limit)` and `isEligible(id)` map it to
`AssigneeOption`. `KnowledgeGapDepartmentNamesAdapter implements GapDepartmentNames` calls identity's names read that
includes Deleted Departments (OD5-A). **Waits** for each identity read: neither exists on `main`, so each adapter is
written only when its read is merged; until then the port has no bean and keeps its default (`List.of()` / `false`;
`UserListService.departments()`). The identity plan does not implement the knowledge-gap port; it only exposes its read.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/integration/KnowledgeGapAssigneesAdapter.java`, `backend/src/main/java/vn/tsolve/integration/KnowledgeGapDepartmentNamesAdapter.java`
- Test: `backend/src/test/java/vn/tsolve/integration/KnowledgeGapAssigneesAdapterTest.java` (AC-004.4 limit and mapping, AC-004.6 eligibility), `backend/src/test/java/vn/tsolve/integration/KnowledgeGapDepartmentNamesAdapterTest.java` (Active and Deleted names, AC-003.1)
**Dependencies:** Task 3; identity's Account search read (AC-015.8) and Department names read (OD5-A)
**Estimated size:** small

---

## Task 23: Adapter — Solution links (ticket-repository)

**Story:** STORY-005
**Feature:** kg-adapter-solution-links
**Description:** Under OD8-A. `KnowledgeGapSolutionLinksAdapter implements GapSolutionLinks` calls ticket-repository's
own read from its Task 40 (`solution-uses`): the title of a Published Ticket the Account may open
(ticket-repository AC-014.6, AC-008.1), else empty. **Waits** for Task 40 to merge; until then `GapSolutionLinks` has
no bean and every Solution link answers `MSG_NEW_KG_3`. ticket-repository Task 40 no longer implements the
knowledge-gap port and drops its own `T/service/GapSolutionLinks.java` (Đặng Nhật Minh told, OD7).
**Update 11/12:** Task 40 merged (PR #514) with `SolutionUseServiceImpl implements GapSolutionLinks`, a module cycle
(BUG-444). This task moves the port to the adapter and leaves ticket-repository's read as
`SolutionUses.publishedTitle(accountId, ticketId)`, with the same rule (Published and openable only).
**Files:**
- Create: `backend/src/main/java/vn/tsolve/integration/KnowledgeGapSolutionLinksAdapter.java`
- Test: `backend/src/test/java/vn/tsolve/integration/KnowledgeGapSolutionLinksAdapterTest.java` (AC-005.1 title of an openable Published Solution, AC-005.3 empty for one the Account cannot open)
**Dependencies:** Task 3; ticket-repository Task 40
**Estimated size:** small

---

## Task 24: Adapter — Wiki page links (wiki)

**Story:** STORY-005
**Feature:** kg-adapter-wiki-links
**Description:** Under OD8-A. `KnowledgeGapWikiLinksAdapter implements GapWikiLinks` calls wiki's own read: the title
of a Wiki document the Account can view under AC-001.8's rule (wiki AC-001.13), else empty. That wiki
read is wiki Task 23, `WikiDocumentTitles.viewableTitle(accountId, documentId)` (KAN-552), built in the same PR.
The wiki plan does not implement the knowledge-gap port; it only exposes its read.
**Files:**
- Create: `backend/src/main/java/vn/tsolve/integration/KnowledgeGapWikiLinksAdapter.java`
- Test: `backend/src/test/java/vn/tsolve/integration/KnowledgeGapWikiLinksAdapterTest.java` (AC-005.1 title of a viewable document, AC-005.3 empty for one the Account cannot view)
- Modify: `backend/src/test/java/vn/tsolve/knowledgegap/GapPortsBootIT.java` (expects the adapter bean instead of no `GapWikiLinks` bean)
**Dependencies:** Task 3; wiki Task 23 (`WikiDocumentTitles`, AC-001.13)
**Estimated size:** small

---

## Task 25: "Knowledge Gaps" in title case (BUG-824, KAN-717)

**Story:** STORY-010
**Feature:** kg-title-case
**Description:** The menu entry, the screen title and the "Back to Knowledge Gaps" link follow fe-foundation AC-005.6.
Same PR as fe-foundation Task 16. The section "Knowledge gaps" of the Knowledge Dashboard stays: it is a section title.
**Files:**
- Modify: `frontend/src/app/layout/menu-config.ts`, `frontend/src/features/knowledge-gap/routes.ts`, `frontend/src/features/knowledge-gap/pages/KnowledgeGapDetailPage.tsx`
- Test: `frontend/src/app/layout/menu-config.test.ts`, `frontend/src/features/knowledge-gap/pages/{KnowledgeGapsPage,KnowledgeGapDetailPage}.test.tsx`
**Covers:** AC-010.1, AC-010.4
**Dependencies:** fe-foundation Task 16
**Estimated size:** small
