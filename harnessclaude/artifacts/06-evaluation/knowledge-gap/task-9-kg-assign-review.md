---
module: knowledge-gap
feature: kg-assign
task: 9
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 9: Assign a Knowledge gap and search assignees

PR 494, branch feat/KAN-552-knowledge-gap-assign, range `b66af297..8e9fd846`.

## Summary
`PUT /api/v1/knowledge-gaps/{gapId}/assignment` and `GET /api/v1/knowledge-gaps/assignees` match AC-004.1 to AC-004.8
and the design's command error order (MSG01 field, 404 MSG04, 403 MSG08, 409 MSG_NEW_KG_2, 400 MSG_NEW_KG_1, 400
MSG06). The topic is loaded with `findByIdForUpdate` (PESSIMISTIC_WRITE). The due date is compared with `today` in
`gapPorts.workspaceZone()`. The event is published only when the assignee changed, with key `assign:<now>`. Contract
operationIds, request schema (`assigneeId` uuid, `dueDate` date, both required), 200 body (`KnowledgeGapDetail`) and
status codes match `frontend/openapi/tsolve-api.yaml`. No blocking finding. Tests were not re-run, as the card says
(100 unit incl. KnowledgeGapAssignTest 19, KnowledgeGapControllerTest 30; 27 IT, all green).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-004.1 to .8 implemented (Stage 1 table). |
| Completeness | pass | Edge 19, 20, 21 cited in test names. AC-004.9 belongs to Task 10 (notifier), not this task. |
| Correctness | pass | Developer result green; read the tests against the spec. See issue 1 on mock-only coverage of the post-write detail. |
| Integration | pass | operationIds `assignKnowledgeGap`, `searchKnowledgeGapAssignees`; 400/401/403/404/409 declared; DTO matches YAML. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-004.1 store assignee, due date, assigner, time; return AC-003.5 detail | PASS | `KnowledgeGapCommandServiceImpl.assign` -> `topic.assign(assignee, due, scope.accountId(), now)`, `save`, `queryService.detail`; test `assignsOpenTopicWithWriteLock..._AC_004_1`, `replacesEarlierAssignment..._AC_004_1` |
| 2 | AC-004.2 event for a new assignee, key `assign:<time>`, title, Department name, due date | PASS | `!Objects.equals(previous, new)` -> `KnowledgeGapAssignedEvent(..., "assign:" + now)`; null name for No Department (matches design); tests `publishesAssignedEvent...` |
| 3 | AC-004.3 same assignee, new due date: stored, no event | PASS | same guard; tests `storesNewDueDateWithoutPublishing...`, `doubleSubmit..._Edge21` |
| 4 | AC-004.4 search, max 20, trimmed q | PASS | `assignees(q)`: trim, `searchAssignees(normalized, 20)`, defensive `subList(0,20)`. Case, status, role filter and ordering are the port's job (`KnowledgeGapAssignees`, Task 3) |
| 5 | AC-004.5 MSG01 field; past date 400 MSG_NEW_KG_1; nothing stored | PASS | `@Valid`+`@NotNull` and `validateAssignRequest`; `FieldMessageCodeException(..., "dueDate")`; today from workspace zone |
| 6 | AC-004.6 ineligible assignee 400 MSG06 | PASS | `gapPorts.isEligibleAssignee`; no bean -> false -> MSG06 (Edge 20) |
| 7 | AC-004.7 closed 409 MSG_NEW_KG_2 | PASS | `KnowledgeGapClosedException extends BusinessRuleException`; checked after 403, before date and assignee |
| 8 | AC-004.8 assignee-only or non-manager 403 MSG08; unseen 404 MSG04 | PASS | `canSee` -> 404, then `canManage` -> `AccessDeniedException("MSG08")` (same pattern as `DashboardScope`; handler gives 403 MSG08); Resolver blocked at method `@PreAuthorize` |

### Points the card asked about
- Error order: identical to design.md line 271-273.
- Write lock: `findByIdForUpdate` in the same `@Transactional` method; a second concurrent submit waits, then sees the same assignee and publishes nothing (Edge 21).
- 404 vs 403: 404 when `!canSee` (KM sees all; PM sees managed Departments or own assignment; Resolver own), 403 when visible but `!canManage`. A user with the PM role and no managed Department sees nothing, so gets 404.
- Roles: method `@PreAuthorize` PROJECT_MANAGER or KNOWLEDGE_MANAGER on the PUT; the class-level annotation (PM, Resolver, KM) covers the search endpoint, matching "a user" in AC-004.4.
- Due date: `now.atZone(workspaceZone()).toLocalDate()`, `isBefore(today)`; today itself is allowed.
- Event: published with `ApplicationEventPublisher` inside the transaction; the event Javadoc says to listen with `AFTER_COMMIT`. Task 10 owns the listener. A rollback after publish therefore sends nothing. Key `assign:` + `Instant.toString()` matches the spec text.
- Detail after the write: `queryService.detail` runs in the caller's transaction (`REQUIRED` joins; the class-level `readOnly = true` of the query service does not change a joined read-write transaction). `findVisibleById` is a JPQL query, so Hibernate auto-flushes the pending update first, and the entity it returns is the same managed instance, so the detail shows the new assignee and due date. Scope is re-resolved, which costs one extra membership lookup. Correct.
- Search limit 20 and MSG codes: as above. Logging: none added; nothing sensitive is logged (`KnowledgeGapAssignedEvent.toString` hides title and Department).

## Quality (Stage 2)
- Conventions: constructor injection, service interface plus impl, record DTOs, exception in module `exception` package, test names end with AC and Edge ids, `Clock` via `ObjectProvider`. OK.
- Security review (roles, personal data): no new finding. Role gate is server side; scope is checked per topic before any state check, so the 404/403/409 sequence leaks no more than the spec allows. The assignee search returns names and emails to any of the three roles, as the spec says; the port is expected to be Workspace-scoped (identity adapter, not in this PR).
- Integration: no `KnowledgeGapAssignees` bean exists yet, so in production every assignment answers 400 MSG06 and search returns `[]` until identity AC-015.8 ships (design line 210, Edge 20). Intended.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-004`: 8/9. AC-004.1 to AC-004.8 each have a test in
`KnowledgeGapAssignTest` (AC-004.4 and .6 also in `GapPortsTest`; AC-004.1, .4 to .8 also in `KnowledgeGapControllerTest`).
AC-004.9 has no test: the notifier is Task 10 (`KnowledgeGapNotifierTest`), so this is expected, not a finding for Task 9.

## Issues
Attempt 1 = pass. None blocks.

1. LOW — no integration test for assign. Task 9 lists only `KnowledgeGapAssignTest` and `KnowledgeGapControllerTest`
   (tasks.md line 188), so none was required. But the unit test mocks `queryService.detail`, so "detail sees the update
   and the write lock works against Postgres" is checked by reading, not by a test. Fix: add `KnowledgeGapAssignIT`
   (assign as PM, GET shows the new assignee; reassign; closed 409), or fold it into Task 10's `KnowledgeGapNotifyIT`.
2. LOW — `KnowledgeGapCommandServiceImpl.java:~99` the event key uses `now` from `Instant.now(clock)` with the platform's
   clock precision, while the DB column keeps microseconds; the key may differ from the stored `assignedAt` in the last
   digits. Unique and stable per call, so harmless to AC-004.2. Fix if wanted: `now.truncatedTo(ChronoUnit.MICROS)`
   before storing and keying.
3. LOW — `KnowledgeGapCommandServiceImpl.java:~108` `validateAssignRequest` duplicates the `@NotNull` checks that
   `@Valid` already does in the controller. Keeping it for direct service callers is fine; it is covered by the test.
4. INFO — no log line on assignment (AGENTS.md asks only for SLF4J use and no secrets). A DEBUG line with ids would help
   operations; optional.

## Test Report
Developer result taken from the card, not re-run: 100 unit (KnowledgeGapAssignTest 19, KnowledgeGapControllerTest 30),
27 IT, 0 failures. The reviewer ran `sdd.ts trace` (above) and read the diff, the tests and the YAML paths. Full
`mvn verify` and a springdoc-versus-YAML comparison were not re-run.

## Proposed status
`kg-assign` -> `passing`.
