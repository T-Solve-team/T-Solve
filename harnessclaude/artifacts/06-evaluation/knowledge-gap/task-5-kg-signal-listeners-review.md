---
module: knowledge-gap
feature: kg-signal-listeners
task: 5
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 5: Listen to the Chatbot and triage gap events

Range: `4ec49b01..a5e88f00` (PR #487), backend only (4 main files, 2 test files).

## Summary
The two records match the chatbot and triage specs field for field, in the declared packages. Both listeners are
`AFTER_COMMIT`, map the kinds correctly and call only `GapSignalService.record` (the queueing stays in `record`, once).
Rollback stores nothing and queues nothing, in both Workspaces. No CRITICAL finding. Four low or informational findings.
Verdict: MERGE (pass).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-001.1: `ChatbotGapListener.java:21-36` maps WEB to `CHATBOT_WEB`, JIRA_APP to `CHATBOT_JIRA_APP`, `answerId` to the source reference, `question` to text, `queryVector`, Departments, `projectId`, `occurredAt`. AC-001.2: `TriageGapListener.java:21-33` maps `ISSUE`, `issueKey`, `summary`, `issueVector`. First-Department rule stays in `GapSignalInput.firstDepartmentId` (AC-001.4). AC-001.3: one job per stored signal, queued by `record` after its REQUIRES_NEW commit; the IT asserts the row is visible from a second connection when `enqueueFromRequest` runs. AC-001.8: `AFTER_COMMIT` (unit test reads the annotation; IT rolls back by `setRollbackOnly` and by exception). |
| Completeness | pass | All of Task 5: both records (OD1-A, no publishing code, nothing else in `chatbot/` or `triage/`), both listeners, `GapListenersTest`, `GapSignalListenersIT`. Edge rows 1, 4 and 5 each have a named test. |
| Correctness | pass | Spotless clean. Reviewer re-run: `GapListenersTest` 6, 0 failures; `GapSignalListenersIT` 5 and `GapSignalStoreIT` 4, 0 failures (9 IT). The one ERROR line in the log is the expected `GapSignalStoreIT` failure path and names only kind and Workspace id. |
| Integration | pass | See the checks below. |

## Checks asked for
- **Record shape (spec vs code).** `ChatbotKnowledgeGapEvent(UUID answerId, String question, float[] queryVector, List<UUID> departmentIds, UUID projectId, Source source, Instant occurredAt)` with `enum Source { WEB, JIRA_APP }`, package `vn.tsolve.chatbot.answer.event`, equals chatbot spec lines 868-877. `TriageKnowledgeGapEvent(String issueKey, UUID projectId, List<UUID> departmentIds, String summary, float[] issueVector, Instant occurredAt)`, package `vn.tsolve.triage.event`, equals knowledge-gap spec lines 398-406. Names, types, order and packages exact. Only difference: the `toString` override (finding 1).
- **Only `record`, no double queueing.** Listeners hold only `GapSignalService`; no `GapJobQueue`, no repository. The Edge 1 IT counts exactly 2 `enqueueFromRequest` calls for 4 published events (2 replays ignored) and exactly 1 per signal id.
- **Rollback (Edge 4, AC-001.8).** Chatbot and triage events, each in ACME and BETA, rolled back both ways; `verifyNoInteractions(workerJobs)` and zero rows in both databases. The test is not vacuous: a synchronous listener would commit through REQUIRES_NEW and leave rows, and the commit tests prove the same wiring does store.
- **Two Workspaces (Edge 5).** Same `answerId` and same issue key in ACME and BETA each give their own row with their own text and kind in their own database; own-only refs are absent from the other; the queued Workspace order is ACME x3, BETA x3. The job payload is the signal id only (`enqueueFromRequest(type, signalId)`).
- **No question text in a log.** The listeners do not log. `record` logs only kind and Workspace id (`GapSignalServiceImpl.java:49-52, 86`, exception object not passed). Both records and `GapSignalInput` override `toString` to omit text and vector. No log capture in the Task 5 tests: Edge 6 is assigned to T4/T6, accepted.
- **Module boundary.** `rg knowledgegap backend/src/main/java/vn/tsolve/chatbot backend/src/main/java/vn/tsolve/triage` finds nothing. `knowledgegap` imports only the two `event` packages, as the specs declare them (an `event` sub-package is outside the `service/` and `dto/` rule of AGENTS.md section 1 but is the contract the specs name; user-approved by OD1-A). No ArchUnit rule exists in the repo to extend.
- **Test names.** Every method ends with its id: `_AC_001_1`, `_AC_001_2`, `_AC_001_8`, `_AC_001_9`, `_AC_001_1_AC_001_3`, `_AC_001_2_AC_001_3`, `_Edge4_AC_001_8`, `_Edge5_AC_001_1_AC_001_2`, `_Edge1_AC_001_5`.
- **AGENTS.md.** Constructor injection, no Lombok, no wildcard imports, no `System.out`, `*IT` for the after-commit behaviour, mirrored test packages: followed.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-001`: 9/9 acceptance criteria have a test (AC-001.1, .2, .8 now covered by `GapListenersTest` and `GapSignalListenersIT`).

## Issues
CRITICAL: none.

Informational (do not block):
1. **Low, EXTRA.** `ChatbotKnowledgeGapEvent.java:25-28`, `TriageKnowledgeGapEvent.java:20-23` — a `toString` override that the specs' declared records do not have, in files owned by Trần Hải Anh; OD1-A says "exactly as the specs declare them". It does serve chatbot AC-018.6 (no question in a log) and is harmless. Fix: keep, and name it in the PR note to Trần Hải Anh (or add it to the two specs' record blocks) so the publisher PRs do not drop it.
2. **Low.** `ChatbotGapListener.java:23`, `TriageGapListener.java:23` and `GapListenersTest.java:95-112` (`mapsChatbotEventWithNullSourceOrAnswerIdWithoutThrowing_AC_001_1`, plus the `on(null)` line in the triage test, line 115) — Spring never delivers a null event; the null-source and null-`answerId` handling is invented behaviour that no AC states (a null source yields a null kind that `record` rejects with the WARN). Fix: drop the guards and that test, or keep and accept; no AC depends on it.
3. **Low.** `GapListenersTest.java:161-190` — `omitsTextAndVectorFromEventToStringWithNoAskerField_AC_001_9` checks component names against a term list and `toString`; AC-001.9 is about the stored row, which `KnowledgeGapSchemaIT` already covers. The label is generous but the test is harmless. Fix: cite chatbot AC-018.2 / AC-018.6 in the name's text, or leave.
4. **Info.** Both listeners use plain `@TransactionalEventListener(AFTER_COMMIT)`, so an event published with no active transaction is dropped without a trace (Spring default `fallbackExecution=false`). The specs require publishing inside the storing transaction, so this is correct; say it in the PR note so the publisher PRs always publish inside `@Transactional`.

## Test Report
See `task-5-kg-signal-listeners-test-report.md`. Proposed status: `kg-signal-listeners` -> `passing` (the card did not ask the reviewer to change it).
