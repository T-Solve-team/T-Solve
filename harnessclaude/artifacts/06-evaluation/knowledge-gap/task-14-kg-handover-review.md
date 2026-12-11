---
module: knowledge-gap
feature: kg-handover
task: 14
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 14: Move Knowledge gaps on a Project Manager hand-over

PR 502, branch feat/KAN-552-knowledge-gap-handover, range `0de0c43b..HEAD` (code: `GapHandoverListener`, `GapHandoverService`,
`GapHandoverServiceImpl`, `KnowledgeGapTopicRepository.findByDepartmentIdAndAssigneeIdAndStatusForUpdate`; tests
`GapHandoverServiceImplTest`, `GapHandoverIT`).

## Summary
`GapHandoverListener` (`@EventListener` on identity's `ProjectHandedOver`) calls `GapHandoverService.handOver`, one
`@Transactional` method. The event is published by identity after its run commits and "outside a transaction"
(`ProjectHandedOver` javadoc), so the service opens its own transaction and commits before the AFTER_COMMIT
`KnowledgeGapNotifier` runs. The dependency direction is knowledge-gap -> identity DTO/`AccountDirectory` and
`common.session` lookup, the same as the other knowledge-gap listeners; identity does not know knowledge-gap. No blocking
finding. Tests were not re-run, as the card says (GapHandoverServiceImplTest 7, GapHandoverIT 4, KnowledgeGapNotifyIT,
ConventionGuardIT green, 177 knowledge-gap unit tests); the worktree is clean at the PR head.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table below. |
| Completeness | pass | AC-008.1 to AC-008.6, Edge 30, 31, 32 each have a test. |
| Correctness | pass | Developer result green; tests read against spec. See issues 1 to 4. |
| Integration | pass | Uses `AccountDirectory.findByIds`, `ProjectMembershipLookup.findProjects`, `KnowledgeGapAssignedEvent` through the existing `KnowledgeGapNotifier`. No contract change. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-008.1 Department = `departmentId` of the Project in a recipient's `findProjects`; new assignee first by full name, else email, then id | PASS | `sortRecipients` / `sortKey` (full name, else email, case-insensitive, nulls last, then `UUID`); `findProjectMembership` walks recipients in that order. Unit `choosesRecipientFirstByFullNameAndDepartmentFromRecipientProjects_AC_008_1`, `fallsBackToEmailWhenFullNameBlankAndBreaksTiesById_AC_008_1` |
| 2 | AC-008.2 no other Project of the Department managed: move every open topic of the Department assigned to the previous PM, due date kept, one `notify` per topic with key `handover:<prev>:<time>` | PASS | Repository query filters Department + assignee + `OPEN` (closed topics stay); `moveAssignee` leaves `dueDate` untouched; one `KnowledgeGapAssignedEvent` per topic with `eventKey = "handover:" + previous + ":" + time`; `KnowledgeGapNotifier.sendAssigned` calls `notify` (type `KNOWLEDGE_GAP_ASSIGNED`). Unit `movesOpenTopicsKeepingDueDatesAndPublishesHandoverEvents_AC_008_2`; IT `movesOpenTopicsOfDepartmentKeepsDueDatesAndStoresNotificationRows_AC_008_2` checks DB rows and `notification` rows |
| 3 | AC-008.3 previous PM still manages another Project of the Department: no move | PASS | `stillManagesAnotherProjectInDepartment` (role `PROJECT_MANAGER`, same Department, other project id). Unit and IT `..._Edge31_AC_008_3` |
| 4 | AC-008.4 no recipient or no Department: no move, one WARN naming only the Project id | PASS | Two `log.warn` branches with only `projectId`. Unit `logsSingleWarnWithOnlyProjectId...` (two tests) |
| 5 | AC-008.5 replay: no second move, no second notification | PASS | Second run finds no open topic of the previous PM, so returns before any event. IT `movesNothingAndSendsNoSecondNotificationWhenEventIsReplayed_Edge30_AC_008_5`. See issue 1 for the limit of this approach |
| 6 | AC-008.6 failure: roll back all moves, one ERROR with the Project id only, no throw | PASS | Service is `@Transactional` (rolls back on the runtime exception); listener catches `RuntimeException`, logs `event.projectId()` only and never the exception object. IT `rollsBackAllMovesLogsSingleError...Edge32_AC_008_6` installs a DB trigger that fails the 3rd update, then checks all 3 topics unchanged, no notification row, one ERROR with no title, department, account name or email, no throwable |

### Points the card asked about
- Trigger: `ProjectHandedOver` from identity, after the reconciliation run commits (publisher javadoc), sync `@EventListener`, consumed outside a transaction. Not AFTER_COMMIT on the listener side, which is right: a `@TransactionalEventListener` would find no transaction to wait for. The design's "listen sync, one transaction in the service" is what the code does. The notification itself goes AFTER_COMMIT of the service transaction through `KnowledgeGapNotifier`.
- Which gaps move: OPEN only, in the event's Department, assigned to the previous PM. Closed topics stay (query `status = OPEN`; `moveAssignee` also refuses a closed topic).
- Fields that change: `assigneeId`, `assignedBy` (set to null: no human assigner), `assignedAt` (event time). `dueDate`, status, signals, title, Department are kept.
- Locking: `PESSIMISTIC_WRITE`, ordered by id, same lock mode as `findByIdForUpdate` used by assign, close and reopen; the lock is taken inside the service transaction.
- Notification: through `KnowledgeGapNotifier.onKnowledgeGapAssigned` with the hand-over key; per-topic, AFTER_COMMIT, new transaction, a failure there logs a WARN with the gap UUID and does not undo the move (AC-004.9 shape).
- IT container: `@Import(TwoTenantDatabases.class, ...)` reuses the shared test database (AGENTS.md section 8). OK.
- Logging: WARN and ERROR carry only the Project id; the ERROR passes no exception to SLF4J.
- Conventions: constructor injection, `@Transactional` on the service method, `ObjectProvider<Clock>`, no setters on the entity (`moveAssignee` validates before mutating). Test names end in AC and Edge ids.

## Quality (Stage 2)
- Scout: new callers of `moveAssignee` = `handOver` only. The topic row is touched by assign, close, reopen and signal join under the same lock family.
- Security review: not triggered; no new endpoint, no user input, no URL or HTML. The event comes from an in-process publisher.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-008`: 6/6 acceptance criteria have a test.

## Issues
Attempt 1 = pass. None blocks.

1. LOW — `GapHandoverServiceImpl.java:~95` AC-008.5 idempotency rests on state ("the previous PM has no open topic left"), not on the event key. If identity retries the same event on a later run (javadoc: "next committed run") after the previous PM was given new open topics of that Department, they move then. Fix: acceptable at this scale; if it matters, record `handover:<prev>:<time>` as processed (for example skip when a `KNOWLEDGE_GAP_ASSIGNED` notification with that key already exists, or a small processed-event table).
2. LOW — `GapHandoverServiceImpl.java:~68` `event.projectId() == null` can not be true in practice and logs "project null" under the "department not found" text; `previousAccountId == null` and `previousAccountId == newAssignee` return without any log. Fix: drop the null-project branch (or fold it into the Department WARN); optionally a DEBUG line with the Project id for the silent returns.
3. LOW — `KnowledgeGapTopic.java:~146` `moveAssignee` sets `assignedBy = null`, `assignedAt = event time`. The spec says only "assign ... keeping each due date". The detail API must tolerate a null `assignedBy` (column is `NULL`, and reopen already clears it), so this is consistent; recorded under assumptions.
4. INFO — `GapHandoverListener.java:30` catches `RuntimeException` and swallows it, so identity's retry (ProjectHandoverNotifier's contract: a propagated failure keeps the hand-over pending) never re-runs the move after a failure. This is what AC-008.6 says ("not throw to identity"), so it is correct; the failed move is retried only by an operator or the next hand-over.

## Test Report
Not re-run (card: GapHandoverServiceImplTest 7, GapHandoverIT 4, KnowledgeGapNotifyIT, ConventionGuardIT, 177 knowledge-gap unit tests, all green; no code changed after). Test files were read against the spec. `sdd.ts trace` run above.

## Assumptions made
- A move sets `assignedBy` to null and `assignedAt` to the event time (spec silent on both).
- When two recipients tie on name, the lower UUID wins (AC-008.1 "then by id").
- When the event has no `time`, the clock's now is used for the key and `assignedAt`.
