---
module: chatbot
feature: knowledge-gap-signal
task: 34
verdict: pass
attempt: 1
date: 2026-12-12
reviewer: harnessclaude-reviewer (subagent)
iteration: 4
---

# Review: chatbot — Task 34: Publish the Knowledge gap signal for a NO_SOURCE answer (STORY-018, KAN-550)

Scope: `default` repo `49f8576a..eabd728f` (squash-merged PR #516). Reviewed on the worktree at `origin/main`
(`3fcd3df2`); the touched main sources have not changed since `eabd728f`. Checked against chatbot spec STORY-018
(AC-018.1–AC-018.6, AC-018.3 as changed on 2026-12-11), Requirement 4, and the `ChatbotKnowledgeGapEvent` Interface
Contract. Edge cases taken from design "Knowledge gap signal (change of 2026-12-11)".

## Summary
The code meets STORY-018. Both `NO_SOURCE` paths of `ChatbotAnswerServiceImpl.answer` (no source kept; the model
declined or cited nothing) pass a `GapSignal(vector, departmentId supplier)` to `save(...)`. Every other outcome passes
`null`. `save` publishes one `ChatbotKnowledgeGapEvent` inside its `TransactionTemplate`, after `answers.flush()` and
`turn.record(...)` (`ChatbotAnswerServiceImpl.java:390-401`). So `knowledge-gap`'s AFTER_COMMIT `ChatbotGapListener`
gets the event only when the row commits. A timeout or a failed conversation write rolls the row back, and no event
is published or delivered.

The event fields come from the stored entity: `answerId`, the trimmed `question`, `projectId` (null on the web),
`source` from `chatbot_answer.source` (`WEB` / `JIRA_APP`), and `occurredAt`. `occurredAt` is `created_at`, read back
by `@Generated(INSERT)` after the flush. The vector is the one embedded for retrieval. `departmentIds` holds Department
`public_id`s, never the numeric `department.id`. On the web it comes from `UserDetailService.getDetail(...).department()`
(`d.public_id`, `UserListRepository.ACCOUNT_COLUMNS`). On the Jira App path it comes from the new
`ProjectService.findDepartmentPublicId`, which reads `ProjectLinkRepository.readProject` (`d.public_id`). If there is
no Department, the list is `List.of()`. The lookup is lazy (a `Supplier`), so it runs only for `NO_SOURCE`.

The event's `toString` prints only `answerId` and `source`, and the change adds no log line. A rating does not touch
the publisher. The IT shows that a throwing AFTER_COMMIT listener leaves the stored row, the chat message and the
`200` response unchanged. It also shows that the real listener stores a `knowledge_gap_signal` row with the Department
`public_id`, the question, a 1024-dim vector and `occurred_at = created_at`.

Two low findings and no blocking ones. The web Department lookup reuses a heavy read that can fail the ask (Issue 1).
The service now requires two more beans (Issue 2).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-018.1–018.6 hold on `ask` (web) and `askForProject` (Jira App); one event per stored `NO_SOURCE` row, none otherwise |
| Completeness | pass | trace 6/6; every AC of STORY-018 has a named unit test and/or IT; the design's edge cases (both NO_SOURCE paths, timeout rollback, conversation-write rollback, rating, no Department) are tested |
| Correctness | pass | `ChatbotAnswerServiceImplTest` 100/100 locally; PR #516 CI green incl. all 4 IT shards and the unit shard |
| Integration | pass | Event shape matches the Interface Contract and the existing `ChatbotGapListener` consumer; the IT wires the real `ChatbotGapListener` + `GapSignalServiceImpl` against Postgres. New `ProjectService.findDepartmentPublicId` is read-only and Workspace-bound |

## Traceability
```
✓ AC-018.1  backend/src/test/java/vn/tsolve/chatbot/answer/service/impl/ChatbotAnswerServiceImplTest.java, backend/src/test/java/vn/tsolve/chatbot/conversation/ChatbotKnowledgeGapIT.java
✓ AC-018.2  backend/src/test/java/vn/tsolve/chatbot/answer/service/impl/ChatbotAnswerServiceImplTest.java
✓ AC-018.3  backend/src/test/java/vn/tsolve/chatbot/answer/service/impl/ChatbotAnswerServiceImplTest.java
✓ AC-018.4  backend/src/test/java/vn/tsolve/chatbot/answer/service/impl/ChatbotAnswerServiceImplTest.java, backend/src/test/java/vn/tsolve/chatbot/ChatbotAnswerTimeoutIT.java
✓ AC-018.5  backend/src/test/java/vn/tsolve/chatbot/conversation/ChatbotKnowledgeGapIT.java
✓ AC-018.6  backend/src/test/java/vn/tsolve/chatbot/answer/service/impl/ChatbotAnswerServiceImplTest.java
  ! ids in tests but not in the spec: AC-001.79
trace chatbot (STORY-018): 6/6 acceptance criteria have a test
```
The `AC-001.79` warning comes from a test outside this change. It does not affect STORY-018.

## Issues
1. **low — AC-018.3 / AC-018.5 spirit — the web Department lookup uses a heavy admin read that can fail the ask.**
   `backend/src/main/java/vn/tsolve/chatbot/answer/service/impl/ChatbotAnswerServiceImpl.java:201` calls
   `users.getDetail(user.id(), user)`. That runs the account and roles query, resolver projects, projects and managed
   spaces (`UserDetailServiceImpl.java:32-41`) inside the answer's storing transaction, only to read
   `department().departmentId()`. It throws `NotFoundException("MSG04")` when the account row is missing.
   *Failure scenario:* the asker's `app_user` row is gone, or one of the extra queries fails. The `NO_SOURCE` row is
   then rolled back, and the user gets an error in place of MSG109, because the signal's input made the answer fail.
   AC-018.5 protects only against a listener failure after commit, so this is not a spec breach. It is still a new
   way for a valid ask to fail, and it adds per-ask latency on every `NO_SOURCE`.
   *Fix (optional):* add a narrow read-only `identity` method that returns the asker's Department `public_id` (one
   query). Or resolve `departmentIds` defensively (catch and use `List.of()`) so the signal can never fail the answer.

2. **low — wiring — `ChatbotAnswerServiceImpl` now requires `UserDetailService` and `ProjectService` beans.**
   `ChatbotAnswerServiceImpl.java:102-104`. The constructor still takes `ProjectAccess` as an `ObjectProvider`, so
   that a context without the ticket module can answer web questions (BUG-320). The two new dependencies are
   mandatory, which reintroduces that coupling for slim contexts. Several ITs had to add mocks
   (`ChatbotAnswerTimeoutIT`, `ChatbotConversationStoreIT`). In the full application both beans exist, so there is
   no production impact. *Fix (optional):* take them as `ObjectProvider` and skip the lookup (`List.of()`) when
   absent, or accept the coupling and note it.

## Assumptions made
- AC-018.6 ("the backend SHALL write neither the question nor the vector … to the application log"): I judged it for
  the code this task adds (the publisher and the event `toString`). The listener-side failure path belongs to the
  `knowledge-gap` module (`GapSignalServiceImpl.record`, which deliberately does not log the exception). I did not
  verify whether Hibernate or PgJDBC driver logging (for example a constraint error's "Failing row contains …"
  detail) could print the question there. **Open judgment call:** should the chatbot reviewer own that path, or
  should it be checked in the `knowledge-gap` evaluation?
- AC-018.4 "a 400": request validation runs before the service, so no service code can publish. I relied on the
  existing validation tests and did not add one for this task.
- Integration-test evidence: Docker/Testcontainers were not run locally. `ChatbotKnowledgeGapIT`,
  `ChatbotAnswerTimeoutIT` and `ChatbotConversationStoreIT` are taken as passing from PR #516's CI (all
  `backend-tests` IT shards green), as the dispatcher instructed.
- Issues 1 and 2 are rated low, not blocking. Whether Issue 1 should be fixed before the module is completed is the
  user's call.

## Test Report
See `task-34-knowledge-gap-signal-test-report.md`.
