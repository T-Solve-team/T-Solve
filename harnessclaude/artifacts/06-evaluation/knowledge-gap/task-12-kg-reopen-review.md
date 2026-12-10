---
module: knowledge-gap
feature: kg-reopen
task: 12
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 12: Reopen a closed Knowledge gap

PR 500, branch feat/KAN-552-knowledge-gap-reopen, range `0de0c43b..HEAD` (code: `GapGroupingServiceImpl.reopenIfNeeded`,
`GapGroupingRepository.findRecentSignalTimesAfterClose` / `countSignalsAfterClose`, `KnowledgeGapTopic.reopen`; tests
`GapReopenRuleTest`, `GapReopenIT`, `GapGroupingServiceImplTest`).

## Summary
After a signal joins a topic, `reopenIfNeeded` locks the topic row (`findByIdForUpdate`), returns when the topic is not
`CLOSED`, reads the `reopenSignals` newest `occurredAt` values strictly after `closed_at`, and reopens when there are
that many and `newest - oldest <= reopenDays x 24 h`. It reopens through the one entity method `KnowledgeGapTopic.reopen`,
keeps the assignee only when `AccountDirectory.findById` says Active, and publishes `KnowledgeGapReopenedEvent` only in
that case. The rule matches the design and AC-006.1 to AC-006.5. No blocking finding. Tests were not re-run, as the card
says (180 knowledge-gap unit incl. GapReopenRuleTest 10, GapReopenIT 5, GapGroupingIT 9, KnowledgeGapCloseIT 3,
KnowledgeGapNotifyIT 4, ConventionGuardIT 9, green); `git status` is clean at head `b9454070` and the two commits since
`0de0c43b` change no file after the card's result.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table below. |
| Completeness | pass | AC-006.1 to AC-006.6 and Edge 24, 26, 27, 28 each have a test. |
| Correctness | pass | Developer result green; tests read against the spec. See issues 1 to 3. |
| Integration | pass | Uses the Task 10 event and `KnowledgeGapNotifier` (AFTER_COMMIT, own transaction, failure logged by class name only); `AccountDirectory` and `GapPorts` through `ObjectProvider`. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-006.1 join to a closed topic, `reopenSignals` newest signals after closing within `reopenDays` -> OPEN, reopened time, link -> previous link, link cleared | PASS | `reopenIfNeeded`; `topic.reopen` sets OPEN, `reopenedAt`, previous link from link, clears link and `closedAt/closedBy`. Unit `reopensClosedTopicAtExactReopenDaysBoundaryAndMovesLinkToPreviousLink_AC_006_1`, `respectsConfiguredReopenSignalsAndReopenDaysSettings_AC_006_1`, `skipsReopenCheckWhenJoinedTopicIsAlreadyOpen_AC_006_1`, IT `..._AC_006_2` (real PostgreSQL) |
| 2 | AC-006.2 Active assignee kept, due date cleared, notify after commit, "Reopened after <n> new signals", key `reopen:<time>` | PASS | `isActiveAssignee` -> `keepAssignee`; `reopen` clears `dueDate` always, keeps assignee fields; event only inside `if (keepAssignee)`; `KnowledgeGapNotifier.sendReopened` builds text and key. IT `reopensClosedTopicWithActiveAssigneeAndStoresNotificationRowThroughBridge_AC_006_2` |
| 3 | AC-006.3 no assignee or not Active -> unassigned, no due date, no notify | PASS | `keepAssignee` false for null id, missing bean, unknown account, inactive account; `reopen(…, false)` clears assignee, assignedBy, assignedAt, due date. Unit `leavesUnassigned...`, `unassignsUnknownAssignee...`, IT `unassignsDeactivatedAssignee...` |
| 4 | AC-006.4 fewer than N signals in window -> stays closed, counts rise | PASS | early `return` before `reopen`; `updateTopicAfterJoin` already ran. Unit `keepsTopicClosedWhileCountsRiseWhenFewer...`, `...ExceedReopenDaysWindow...` |
| 5 | AC-006.5 notify failure keeps the reopen | PASS | listener is AFTER_COMMIT in a new transaction with `catch RuntimeException`; IT `keepsReopenedTopicCommittedWhenNotificationFailsThroughBridge_AC_006_5` |
| 6 | AC-006.6 settings validated | PASS | Task 2, `KnowledgeGapPropertiesTest` (trace); unchanged here |

### Points the card asked about
- Which signals count: only `occurredAt > closed_at` (strict, JPQL), so a signal at the exact closing time or before never counts; newest first, `PageRequest.of(0, reopenSignals)` = the N newest. Matches the design and AC-006.1. Edge 26 runs against real PostgreSQL in the IT (a pre-close signal is seeded and ignored).
- Spacing: `Duration.between(oldest, newest)` of the N-th newest and the newest; `compareTo(maxSpan) > 0` returns, so exactly `reopenDays x 24 h` reopens (inclusive, as "at most"). `Duration.ofDays` is 24 h, no calendar-day drift. Boundary test exists.
- Time basis: `occurredAt` (signal time), not `receivedAt`; the "reopening time" is `Instant.now(clock)`.
- State changes: as in rows 1 to 3. `closedAt` and `closedBy` are cleared too (needed so a second close and reopen cycle works; Edge 27 IT checks `previous_link` = latest link and `reopened_at` = latest).
- Event: published once, only when the assignee is kept, key `reopen:<reopenedAt>`; a second join finds status OPEN and returns, so no second event. The event is published inside the transaction and delivered after commit.
- Concurrency (Edge 24): `updateTopicAfterJoin` (native UPDATE) and then `findByIdForUpdate` take the row lock; `close` uses the same lock. Grouping takes the advisory lock first, then the row; close takes only the row, so no lock cycle. IT `serialisesConcurrentCloseAndGroupingReopenWithRowLock...` waits for a real row-lock wait and checks closed-with-link or reopened-with-previous-link. The topic entity is loaded after the native updates, so the JPA UPDATE writes fresh `signal_count` / `last_signal_at`; `centre` is not mapped, so it is not overwritten.
- Grouping behaviour unchanged: the diff of `GapGroupingServiceImplTest` adds mocks, the new constructor arguments, an `openTopic` helper and one stub (`topics.findByIdForUpdate`) for the join test. No assertion was removed or loosened. `GapGroupingIT` (9) is green.
- Entity style: no setters; `reopen` checks state and the null argument before the first mutation (diff moved `requireNonNull` ahead of the assignments); unit test `entityReopenRejectsOpenTopicAndNullTimestampWithoutMutatingState_AC_006_1`.
- IT container: `@Import(TwoTenantDatabases.class, …)`, the shared test database (AGENTS.md section 8). OK.
- Logging: the new code logs nothing. The event `toString` omits title and department.
- Test names end with AC or Edge ids.

## Quality (Stage 2)
- Conventions: constructor injection, `@Transactional` on `group`, native SQL kept in the repository, JPQL read queries with named parameters, `Pageable` for the limit, no field injection.
- Security review: not triggered. No new endpoint, role check, upload or URL; the assignee is looked up through `AccountDirectory`.
- Scout: the only caller of `topic.reopen` is `reopenIfNeeded`; `group` has one more collaborator set (tests construct it by hand and were updated).

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-006`: 6/6 acceptance criteria have a test.

## Issues
Attempt 1 = pass. None blocks.

1. LOW — `GapGroupingServiceImpl.java:~99` `reopenIfNeeded` loads the topic with `findByIdForUpdate` on every join, including joins to an OPEN topic (the common case). The row is already locked by `updateTopicAfterJoin`, so no extra wait, but it is one more SELECT per signal. Fix: acceptable at this scale; if grouping volume grows, have the join UPDATE return the status (`RETURNING status`) and load the entity only for CLOSED.
2. LOW — `GapReopenRuleTest` stubs `findRecentSignalTimesAfterClose`, so the unit tests do not prove the strict `>` and the ordering; only `GapReopenIT` does (pre-close signal ignored). No test seeds a signal exactly at `closed_at`. Fix: add one IT row with `occurredAt = closedAt` that must not count.
3. INFO — when `AccountDirectory` has no bean, the assignee is treated as not Active (unassigned, no event). Fail-closed and not reachable in the running app; recorded under assumptions.

## Test Report
Not re-run (card: unit 180 incl. GapReopenRuleTest 10, GapReopenIT 5, GapGroupingIT 9, KnowledgeGapCloseIT 3, KnowledgeGapNotifyIT 4, ConventionGuardIT 9, all green; no code changed after). Test files were read against the spec; `sdd.ts trace` run fresh.

## Assumptions made
- `<n>` is the count of signals with `occurredAt > closed_at` (design: "Decided in planning").
- A missing `AccountDirectory` bean counts as "not Active".
- `closed_at` and `closed_by` are cleared on reopen; the spec does not say, and nothing reads them while the topic is OPEN.
- Proposed feature status: `passing` (the card did not ask to change it).
