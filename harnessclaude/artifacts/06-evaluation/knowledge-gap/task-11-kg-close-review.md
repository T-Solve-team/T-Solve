---
module: knowledge-gap
feature: kg-close
task: 11
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 11: Close a Knowledge gap by linking knowledge

PR 496, branch feat/KAN-552-knowledge-gap-close, range `fad77053..HEAD` (code: `KnowledgeGapController.closeKnowledgeGap`,
`CloseKnowledgeGapRequest`, `KnowledgeGapCommandServiceImpl.close`, `KnowledgeGapTopic.close`; tests `KnowledgeGapCloseTest`,
`KnowledgeGapControllerTest`, `KnowledgeGapCloseIT`).

## Summary
`POST /api/v1/knowledge-gaps/{gapId}/close` (operationId `closeKnowledgeGap`) matches the contract in
`frontend/openapi/tsolve-api.yaml` (request `CloseKnowledgeGapRequest`, 200 `KnowledgeGapDetail`, 400/401/403/404/409).
The service validates the body, locks the topic row (`findByIdForUpdate`, PESSIMISTIC_WRITE), checks 404 then 403 then 409,
resolves the title through `GapSolutionLinks` / `GapWikiLinks` for the caller (400 `MSG_NEW_KG_3` on empty), and closes
through the one entity method `KnowledgeGapTopic.close`. No blocking finding. Tests were not re-run, as the card says
(KnowledgeGapCloseTest 13, KnowledgeGapControllerTest 33, KnowledgeGapCloseIT 3, KnowledgeGapDetailIT 6, ConventionGuardIT 9, green);
the worktree is clean after the PR head.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table below. |
| Completeness | pass | AC-005.1 to AC-005.6, Edge 23, 24, 25 each have a test. |
| Correctness | pass | Developer result green; tests read against spec. See issues 1 to 3. |
| Integration | pass | Uses `GapPorts` (fail-closed when no port bean), `GapScope.canClose`, `queryService.detail` for the AC-003.5 answer. Contract matches the OpenAPI path. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-005.1 assignee, PM or KM who sees the topic closes with SOLUTION or WIKI_PAGE; set CLOSED, time, closer, link (type, id, title); return as AC-003.5 | PASS | `close` in the service: `canClose` = assignee or `canManage`; `topic.close(type, id, title, scope.accountId(), now)`; returns `queryService.detail`. Tests `closesOpenTopicWithSolutionLinkByAssignee..._AC_005_1_AC_005_2`, `closesOpenTopicWithWikiPageLinkByProjectManagerAndKnowledgeManager...`, IT `closesTopicViaPostEndpoint..._Edge23_AC_005_1_AC_005_2`, controller `closesKnowledgeGapAndReturnsDetailForResolverAssignee_AC_005_1` |
| 2 | AC-005.2 keep assignee, due date, signals, centre | PASS | `KnowledgeGapTopic.close` touches only status, link fields, closedBy, closedAt; same tests as row 1 plus the IT compare DB columns |
| 3 | AC-005.3 missing `linkType` / `linkId` is 400 MSG01 with the field; unopenable id is 400 `MSG_NEW_KG_3`; nothing stored | PASS | `validateCloseRequest` (both missing gives two field errors; one gives `FieldMessageCodeException` with the field); `resolveLinkTitle` throws `MSG_NEW_KG_3` on `Optional.empty()`, field `linkId`. Unit `rejectsMissingLinkTypeOrLinkIdWith400Msg01BeforeLoadingTopic_Edge25_AC_005_3`, `rejectsUnopenable...MsgNewKg3WithoutReturningHiddenTitle_Edge23_AC_005_3`, `...FailsClosedWhenLinkPortsHaveNoBeans...` |
| 4 | AC-005.4 already closed is 409 `MSG_NEW_KG_2`, nothing stored | PASS | `KnowledgeGapClosedException` after the 404/403 checks, before the link lookup; unit `rejectsAlreadyClosedTopicWith409MsgNewKg2BeforeCheckingLink_Edge25_AC_005_4`, IT |
| 5 | AC-005.5 403 MSG08 for a caller who sees it but cannot close; 404 MSG04 when not seen | PASS | `canSee` false then `KnowledgeGapNotFoundException`; `canClose` false then `AccessDeniedException("MSG08")`. Unit `rejectsCallerNeitherAssigneeNorManager...403`, `rejectsOutOfScopeAndUnknownTopic...404`, non-UUID id is 404 |
| 6 | AC-005.6 no other way to close | PASS | `GapStatus.CLOSED` is assigned in one place, `KnowledgeGapTopic.close` (line 111); no setters (entity uses `assign` / `rename` / `close` / `reopen`); `grep` finds the only caller `commandService.close`. IT `offersNoOtherEndpointOrMethodToSetClosedStatus_AC_005_6` checks mappings, no setters, no method taking `GapStatus` |

### Points the card asked about
- Error order: body (400 MSG01) then gap id parse (404) then topic load, 404 (not seen), 403 (seen, cannot close), 409 (closed), 400 `MSG_NEW_KG_3`. Same order as `assign`. A caller who cannot close never learns whether the link is valid or whether the topic is closed.
- 404 vs 403: `canSee` is `KM || assignee || managed Department`; `canClose` is `assignee || (KM || PM of that Department)`. A PM of another Department gets 404; a PM who sees it only as a plain visible non-manager cannot exist, so 403 arises for a KM-less assignee-less viewer such as a PM-role holder who sees through `managedDepartmentIds` but not as a PM (edge covered by the 403 unit test).
- Write lock (Edge 24): `findByIdForUpdate` runs inside `@Transactional`; the IT (`serialisesConcurrentCloseAndReopenWithRowLock...`) uses two threads and waits on a real row-lock wait before releasing, and checks the end state is closed-with-link or reopened-with-previous-link.
- Title: taken from the port for the caller's account id (`scope.accountId()`), never from the request; the hidden title is not returned (Edge 23).
- Fields kept: yes, see row 2.
- Entity style: no setters; `close` validates every argument before mutating (the diff moved the null checks ahead of the assignments, so a failed call leaves the entity unchanged).
- IT container: `@Import(TwoTenantDatabases.class, ...)` reuses the shared test database (AGENTS.md section 8). OK.
- Logging: the new code logs nothing; no title, link or Department name reaches a log line.
- Test names end with AC and Edge ids.

## Quality (Stage 2)
- Conventions: constructor injection, `@Transactional` on the service method, `Optional` plus `switch` over the enum (exhaustive), `@ApiResponse` list on the controller matches the contract.
- Security review: not triggered as a new surface. Auth is by `GapScope`; `linkId` is a UUID and the title comes from a port that applies the caller's own visibility; no URL or HTML is accepted.
- Scout: the only new caller of `topic.close` is `close`; Task 12 (reopen) will touch the same row under the same lock (`findByIdForUpdate`), which Edge 24's IT already exercises.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-005`: 6/6 acceptance criteria have a test.

## Issues
Attempt 1 = pass. None blocks.

1. LOW — `KnowledgeGapCommandServiceImpl.java:~133` the port call (`resolveLinkTitle`) runs while the row lock is held, so a slow Solution or Wiki lookup holds the topic row against a concurrent signal join or reopen. Fix: acceptable at this scale; if the ports ever call out of process, resolve the title before taking the lock and re-check the topic state after it.
2. LOW — `KnowledgeGapCloseIT.java:~385` AC-005.6 asserts that `/close` is the only POST under `/api/v1/knowledge-gaps`; a later feature that adds a POST (for example a comment or hand-over trigger) breaks this test for a reason that is not a second close path. Fix: assert instead that no mapping other than `/close` accepts a body containing `status`, or relax to "no other mapping whose pattern or handler name mentions close/dismiss/status".
3. INFO — AC-005.3 says 400 MSG01 "with the field"; the unit and controller tests cover a missing `linkType` and a missing `linkId` but the explicit order when both are missing (two field errors, `linkId` first) is a choice the spec does not settle. Fix: none; recorded under assumptions.

## Test Report
Not re-run (card: KnowledgeGapCloseTest 13, KnowledgeGapControllerTest 33, KnowledgeGapCloseIT 3, KnowledgeGapDetailIT 6, ConventionGuardIT 9, all green; no code changed after). Test files were read against the spec.

## Assumptions made
- When both `linkType` and `linkId` are missing, the answer lists both fields (`linkId`, then `linkType`); the spec only says "with the field".
- 404 for a non-UUID `gapId`, as the other endpoints of the module.
