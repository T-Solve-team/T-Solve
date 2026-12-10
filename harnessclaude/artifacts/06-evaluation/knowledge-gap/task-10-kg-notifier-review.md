---
module: knowledge-gap
feature: kg-notifier
task: 10
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 10: Notification bridge for assigned and reopened Knowledge gaps

PR 495, branch feat/KAN-552-knowledge-gap-notifier, range `ef689300..HEAD` (code: `KnowledgeGapNotifier`,
`KnowledgeGapReopenedEvent`, `KnowledgeGapNotifierTest`, `KnowledgeGapNotifyIT`).

## Summary
`KnowledgeGapNotifier` bridges `KnowledgeGapAssignedEvent` and the new `KnowledgeGapReopenedEvent` to
`NotificationService.notify`. Shape equals `UpdateAssignedNotifier`: `@TransactionalEventListener(AFTER_COMMIT)`,
a `TransactionTemplate` with `PROPAGATION_REQUIRES_NEW`, a caught `RuntimeException` logged at WARN with the gap UUID and
the exception class name only. Types, target, texts and event keys match AC-004.2, AC-006.2 and AC-008.2. No blocking
finding. Tests were not re-run, as the card says (KnowledgeGapNotifierTest 7, KnowledgeGapNotifyIT 4, ConventionGuardIT 9, green).
One thing to know: nothing publishes `KnowledgeGapReopenedEvent` yet; that is Task 12 (kg-reopen), as tasks.md plans.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Stage 1 table below. |
| Completeness | pass | AC-004.2, AC-004.9, AC-006.2, AC-006.5, AC-008.2, Edge 22 each have a test. Publishers for reopen and hand-over belong to later tasks. |
| Correctness | pass | Developer result green; tests read against the spec. See issues 1 and 2. |
| Integration | pass | Uses existing `NotificationType.KNOWLEDGE_GAP_*`, `NotificationTargetType.KNOWLEDGE_GAP`; recipient row lands in the Workspace bound by the publisher's tenant context (IT proves ACME has the row, BETA with the same Account UUID has none). |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-004.2 notify after commit: assignee, `KNOWLEDGE_GAP_ASSIGNED`, target KNOWLEDGE_GAP (id, title, Department name as `projectName`), text "Due <date>", key `assign:<time>` | PASS | `KnowledgeGapNotifier.sendAssigned` (key is the event's own `eventKey`, set by the command service as `assign:<now>`); `targetOf` maps null/blank Department to null `projectName`; tests `notifiesAssigneeWithKnowledgeGapTargetAndDueDate_AC_004_2` (text "Due 2026-12-20"), `...NullProjectName..._AC_004_2`, IT `storesOneNotificationRowInAssigneeWorkspaceWhenAssignmentCommits_AC_004_2` |
| 2 | AC-004.2 not stored on rollback | PASS | IT `storesNoNotificationRowWhenAssignmentTransactionRollsBack_AC_004_2` |
| 3 | AC-004.9 / Edge 22 notify throws: assignment kept, answer as AC-004.1, WARN with gap id | PASS | catch in `onKnowledgeGapAssigned`; unit `logsSingleWarnWithGapIdOnlyAndSwallowsNotifyFailureOnAssign_Edge22_AC_004_9` (rollback of the inner tx, one WARN, no title, Department, email or message, no stack trace); IT `keepsCommittedAssignmentWhenNotificationFails_Edge22_AC_004_9` (blank title makes `notify` throw; assignee and due date stay in DB, 200 body) |
| 4 | AC-006.2 reopen: assignee, `KNOWLEDGE_GAP_REOPENED`, same target, text "Reopened after <n> new signals", key `reopen:<reopening time>` | PASS | `sendReopened`; unit `notifiesAssigneeWithKnowledgeGapTargetAndReopenKey_AC_006_2`, `...NullProjectNameWhenNoDepartmentTopicReopens_AC_006_2`; IT `storesReopenedNotificationOnlyAfterCommitAndNeverOnRollback_AC_006_2` checks all row columns |
| 5 | AC-006.5 notify fails: topic stays reopened | PASS (unit only) | `onKnowledgeGapReopened` catch; unit `logsSingleWarnWithGapIdOnlyAndSwallowsNotifyFailureOnReopen_AC_006_5`. No publisher yet, so "stays reopened" cannot be shown end to end (Task 12's `GapReopenIT`) |
| 6 | AC-008.2 hand-over: notify as AC-004.2 with key `handover:<prev id>:<time>` | PASS | The notifier forwards `eventKey` unchanged; unit `preservesHandoverEventKeyWhenNotifyingAssignee_AC_008_2`. The hand-over publisher (kg-handover) is a later task |

### Points the card asked about
- Shape vs `UpdateAssignedNotifier`: same listener phase, REQUIRES_NEW template, WARN with only the id (plus exception simple name, no message, no throwable). Matches.
- Texts: "Due " + `LocalDate.toString()` gives ISO `yyyy-MM-dd`. The spec says only "Due <due date>" and does not fix a format; ISO is the project's date form elsewhere (assumption below). A null due date gives a null text (hand-over keeps due dates, so this is defensive only).
- Event keys: assigned from the event (`assign:<time>` or `handover:...`); reopened `"reopen:" + reopenedAt` (`Instant.toString`), as AC-006.2.
- Target fields: type KNOWLEDGE_GAP, id = gap UUID, title, `key` null, `jiraIssueKey` null, `projectName` = Department name, null for No Department. Title over 255 chars is truncated by `NotificationServiceImpl`, so no extra work here.
- Recipient: `Set.of(assigneeId)`; the Workspace is the one bound when the event was published (the tenant context of the request). The IT checks the row is in tenant A and not in tenant B.
- Logging: gap UUID and exception class only. `KnowledgeGapAssignedEvent.toString` and the new `KnowledgeGapReopenedEvent.toString` leave out title and Department name. No personal data.
- IT container: `@Import(TwoTenantDatabases.class, ...)` reuses the shared test database; it does not start its own container (AGENTS.md section 8). OK.
- Test names end with AC and Edge ids, as the convention asks.

## Quality (Stage 2)
- Conventions: constructor injection, `@Component` in `integration` package like its siblings, record event in module `event` package, no field injection. OK.
- Security review: not triggered (no new endpoint or auth change; the event carries an assignee id and title that already pass through the notification port, which checks visibility per its own spec).
- Scout: the only new callers are the two listeners; `KnowledgeGapCommandServiceImpl` already publishes `KnowledgeGapAssignedEvent` (Task 9), now consumed.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-004 STORY-006 STORY-008`: 13/21 overall. Task 10's criteria
AC-004.2, AC-004.9, AC-006.2, AC-006.5, AC-008.2 are all covered (✓). The uncovered ones (AC-006.1, .3, .4, AC-008.1, .3
to .6) belong to the reopen rule and hand-over tasks, not Task 10.

## Issues
Attempt 1 = pass. None blocks.

1. LOW — `KnowledgeGapNotifyIT.java` AC-006.5 has only a unit test; the IT reopen test publishes a hand-built event and
   covers AC-006.2 only. Fix: add the "notify fails, topic stays reopened" case to Task 12's `GapReopenIT` (tasks.md line 239 already lists it).
2. LOW — `KnowledgeGapNotifier.java:~60` the "Due <date>" format is ISO and not named in the spec. Fix: add the format to
   AC-004.2 at the next spec edit, or confirm ISO with the user; no code change needed meanwhile.
3. INFO — `KnowledgeGapNotifier.java:~66` `"reopen:" + event.reopenedAt()` builds the key in the notifier, while the assigned
   key is built by the publisher. Harmless and matches the event record (no key field); keep both keys built in one place when Task 12 lands if you prefer symmetry.

## Test Report
Not re-run (card: KnowledgeGapNotifierTest 7, KnowledgeGapNotifyIT 4, ConventionGuardIT 9, all green; no code changed
after). Test files were read against the spec.

## Assumptions made
- "Due <due date>" rendered as ISO `yyyy-MM-dd` (spec silent on the format).
