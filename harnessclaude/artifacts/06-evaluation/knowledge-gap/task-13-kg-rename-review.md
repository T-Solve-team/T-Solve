---
module: knowledge-gap
feature: kg-rename
task: 13
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 13: Rename a Knowledge gap

PR 498, branch feat/KAN-552-knowledge-gap-rename, range `66c80587..HEAD -- backend` (code: `KnowledgeGapController.renameKnowledgeGap`,
`RenameKnowledgeGapRequest`, `KnowledgeGapCommandServiceImpl.rename`, `KnowledgeGapTopic.rename`; tests `KnowledgeGapRenameTest`,
`KnowledgeGapControllerTest`, `GapGroupingIT`).

## Summary
`PUT /api/v1/knowledge-gaps/{gapId}/title` (operationId `renameKnowledgeGap`) matches the contract in `frontend/openapi/tsolve-api.yaml`
(request `RenameKnowledgeGapRequest`, 200 `KnowledgeGapDetail`, 400/401/403/404, no 409). The service validates and trims the title,
locks the topic row (`findByIdForUpdate`), answers 404 when the caller does not see the topic and 403 when they see it but do not manage
it, renames through the one entity method `KnowledgeGapTopic.rename`, and returns `queryService.detail`. The grouping job never writes
`title` on a join (`updateTopicAfterJoin` sets only count, last signal time and centre), so a manual title survives. No blocking finding.
Tests were not re-run, as the card says (KnowledgeGapRenameTest 13, KnowledgeGapControllerTest 38, 141 knowledge-gap unit, GapGroupingIT 10,
KnowledgeGapCloseIT 3, ConventionGuardIT 9, green); the worktree is clean at HEAD.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table below. |
| Completeness | pass | AC-007.1 to AC-007.4 and Edge 29 each have a test. |
| Correctness | pass | Developer result green; tests read against the spec. See issues 1 to 3. |
| Integration | pass | `GapScope.canSee` / `canManage`, `queryService.detail` for the AC-003.5 answer; contract matches the OpenAPI path; `@ApiResponse` list matches. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-007.1 PM or KM who sees the topic (not only as assignee) renames with 1 to 120 chars after trim; store trimmed, return AC-003.5 | PASS | `rename` in the service: `canSee` then `canManage` (KM, or PM of the topic's Department; a topic with no Department is manageable by KM only); `topic.rename(trimmed)` then `topics.save`; returns `queryService.detail`. Tests `renamesOpenTopicWithTrimmedTitleUsingWriteLockAndReturnsDetail_AC_007_1`, `renamesClosedAndNoDepartmentTopicsByKnowledgeManagerAndAccepts120CharsAfterTrim_AC_007_1`, controller `renamesKnowledgeGapWithTrimmedTitleAndReturnsDetail_Edge29_AC_007_1` |
| 2 | AC-007.2 empty after trim is 400 MSG01; over 120 is 400 MSG02 with `max_length` 120; nothing stored | PASS | Two layers: `@NotBlank` / `@Size(max = 120)` on the DTO (record strips before validation), and `validateRenameRequest` in the service (MSG01 with `field_name` = title; MSG02 with `max_length` 120), both run before the topic is loaded. The entity `rename` repeats the checks and throws before mutating. Tests: controller `rejectsEmptyOrBlankTitleWith400Msg01_Edge29_AC_007_2` (null, missing, empty, spaces), `rejectsTitleLongerThan120...Msg02AndMaxLength120_Edge29_AC_007_2` (121 chars, and 121 with surrounding spaces), unit `rejectsNullEmptyAndWhitespaceOnlyTitlesWith400Msg01BeforeLoadingTopic...`, `rejectsTitleLongerThan120CharactersAfterTrim...`, `entityRenameTrimsAndRejects...WithoutMutatingTitle` |
| 3 | AC-007.3 assignee-only or unseen caller gets 403 MSG08 / 404 MSG04, nothing stored | PASS | Not seen: `KnowledgeGapNotFoundException` (404 MSG04, also for a non-UUID id). Seen but not managing (assignee-only PM, a Ticket Resolver assignee): `AccessDeniedException("MSG08")`. A caller without PM or KM role: 403 from `@PreAuthorize`, same as `assign`. Tests `rejectsProjectManagerSeeingTopicOnlyAsAssigneeWith403Msg08_AC_007_3`, `rejectsTicketResolverAssignedToTopicWith403Msg08_AC_007_3`, `rejectsOutOfScopeAndUnknownTopicWith404Msg04_AC_007_3`, `rejectsNonUuidGapIdWith404Msg04...`, controller `answers403Msg08WhenTicketResolverCallsRename_AC_007_3`, `mapsRenameServiceErrorsToContractStatusesAndCodes_AC_007_2_AC_007_3` |
| 4 | AC-007.4 a signal that later joins a renamed topic keeps the stored title | PASS | `GapGroupingRepository.updateTopicAfterJoin` (the only update on the topic row in grouping) does not touch `title`; `title` is set only at creation by `createTopicFromSignal`. IT `keepsStoredTitleWhenLaterSignalJoinsRenamedTopic_AC_007_4` renames an open topic, joins a second signal, asserts the title, `signal_count` 2 and `last_signal_at`; repeats for a closed topic |

### Points the card asked about
- GapGroupingIT change: purely additive (one new test, two imports, one `@Autowired` repository). No existing test, assertion, or fixture changed or removed, so nothing is weakened. The new test drives the real job handler against the real database.
- Trimming: `String.strip()` in the DTO constructor, the service and the entity; the stored value is the trimmed one. Length is `String.length()` (UTF-16 units), see issue 2.
- 404 vs 403: `canSee` false gives 404 first; then `canManage` false gives 403 MSG08. Same order as `assign`.
- Closed topic: spec has no rule against renaming a closed topic; the code allows it and a test covers it (`renamesClosedAndNoDepartmentTopics...`). Matches the contract (no 409 on this path).
- Write lock: `findByIdForUpdate` inside `@Transactional`, as `assign` and `close`; the unit test asserts it. Grouping's join update takes the same row lock, so rename and join serialise.
- Entity style: `rename` is the only mutator, no setter added; arguments validated before assignment.
- Logging: the new code logs nothing; the title (user text) does not reach a log line.
- Test names end with AC and Edge ids; `sdd.ts trace` is 4/4 for STORY-007.

## Quality (Stage 2)
- Conventions (`backend/AGENTS.md`): constructor injection, `@Transactional` on the service method, record DTO, `@PreAuthorize` with `Roles` constants, `@Operation` with the contract operationId, `@ApiResponse` list for 400/401/403/404, `@Schema(format = "uuid")` on the path variable. OK.
- Security review: not triggered as a new surface. Auth is by role plus `GapScope`; the title is stored and returned as plain text (Edge 29 test `storesHtmlLikeTitleLiterallyAsText` and the controller test with a script title); no URL or HTML is interpreted.
- Scout: callers of `KnowledgeGapTopic.rename` are the new service method and the new IT only. The pre-existing `rename` had no length check; the added `IllegalArgumentException` is reachable only if a caller skips the service, which none does.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-007`: 4/4 acceptance criteria have a test (AC-007.1 to AC-007.3 in `KnowledgeGapRenameTest` and `KnowledgeGapControllerTest`, AC-007.4 in `GapGroupingIT`).

## Issues
Attempt 1 = pass. None blocks.

1. LOW — `GapGroupingIT.java` (`keepsStoredTitleWhenLaterSignalJoinsRenamedTopic_AC_007_4`) renames through the entity and repository, not through `commandService.rename`. It proves grouping does not overwrite a stored title, which is what AC-007.4 asks, but it does not cover the whole path (rename call then join). Fix: acceptable; optionally call `commandService.rename` with a PM/KM user so the test follows the real path.
2. LOW — `KnowledgeGapTopic.MAX_TITLE_LENGTH` check and `validateRenameRequest` use `String.length()` (UTF-16 units), so a title of 120 characters that includes emoji counts above 120 and is refused with MSG02 earlier than the user expects; the column counts code points. Fix: none needed for the safe direction; if product wants "characters" as the user sees them, count code points in the DTO, service and entity together.
3. INFO — the title is trimmed and length-checked in three places (DTO constructor and annotations, service, entity). Redundant but each guards a different caller; the service check is what yields the field-level MSG01 / MSG02 for a direct call. Fix: none.

## Test Report
Not re-run (card: KnowledgeGapRenameTest 13, KnowledgeGapControllerTest 38, 141 knowledge-gap unit, GapGroupingIT 10, KnowledgeGapCloseIT 3, ConventionGuardIT 9, all green; `git status` clean, no code changed after). Test files and the full backend diff were read against the spec.

## Assumptions made
- Renaming a closed topic is allowed: AC-007.1 does not exclude it and the contract has no 409 for this path.
- A caller without the PM or KM role gets 403 from `@PreAuthorize` before the topic is looked up, as for `assign` (design "Manages a topic": 403 MSG08).
