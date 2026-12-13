---
module: triage
feature: suggestion-wrong-mark
task: 8
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: triage — Task 8: Mark a suggestion wrong (backend, KAN-540)

## Summary
Reviewed squash commit `63e6137e` (PR #468), range `63e6137e^..63e6137e`, and the same files on current `main` (`2a667571`). After #468, Task 9 changed `IssueAssistController` (it added the list, detail and duplicate endpoints). The wrong-mark endpoint and its service call are unchanged. No later PR touched `WrongMarkServiceImpl`, `SuggestionWrongMarkRepository`, `SuggestionWrongMarksImpl` or changeset 074.

`POST /api/v1/issue-assist/{issueKey}/wrong-mark` meets AC-008.1–008.6:
- It stores one row per distinct `TICKET` source (by `public_id`), all with the same `marked_at`, and ignores Wiki sources.
- It publishes one `SuggestionMarkedWrongEvent` per Ticket, inside the transaction. ticket-review handles the event with `AFTER_COMMIT`, so a rolled-back mark sends no signal.
- It refuses a second mark with 409 MSG06, both before the write and on a unique-key race.
- It refuses with 400 MSG01/MSG02 and 403 MSG08 as specified.
- `SuggestionWrongMarksImpl` replaces the ticket-review stand-in, which is deleted. An IT checks that the injected port is triage's.

BUG-437 (ticket-review passes the internal `ticket_id`, but marks store `public_id`) was found and fixed in the same PR, and an IT names it.

The trace shows 7/7 criteria with a test. CI on PR #468 passed (15 checks SUCCESS, 1 skipped), and `main` CI is green after #511. I found no Critical or High issue. Four findings remain, all Low or Nit; none blocks this task.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | **AC-008.1:** `WrongMarkServiceImpl.mark` checks the input, then the result row, then `ProjectRoles.isResolver`, then the suggestion, then an earlier mark. It then inserts one row per distinct Ticket UUID of `sources_used` (issue key, ticket id, account, reason, text, `clock.instant()`), and the controller returns 201. **AC-008.2:** one event per Ticket, after the inserts. **AC-008.3:** `distinctResolvers` runs `SELECT DISTINCT marked_by … marked_at >= :since` and accepts the internal id or the public id. **AC-008.4:** `markedBy` returns 409 MSG06 before any write; a `DuplicateKeyException` from a concurrent request also gives 409 MSG06 and rolls the transaction back. **AC-008.5:** a null result or no Ticket source gives 409 MSG06; an unknown or missing reason, or OTHER with a blank text, gives 400 MSG01; text over 500 gives 400 MSG02. **AC-008.6:** a caller who is not an ACTIVE `MEMBER` of the Project (`ProjectRoles.isResolver`, T6 as reworded on 08/12) gets 403 MSG08 and nothing is stored; a Project Manager gets the same (E13, IT). |
| Completeness | pass | All six backend criteria are implemented and traced. AC-008.7 is Task 10's (issue-assist-screen) and is already traced to `IssueAssistPage.test.tsx`. E13–E16 are covered by tests that name them. E17 holds by design: the publish happens inside the `@Transactional` method and ticket-review's listener is `AFTER_COMMIT`. ticket-review's `NeedsUpdateSignalIT` proves this with a `SuggestionMarkedWrongEvent`; no triage test names E17 (Issue 3). The contract-first step was followed: `markSuggestionWrong` is in `tsolve-api.yaml` and the client is regenerated. |
| Correctness | pass | Per the team rule, nothing was run locally. CI on PR #468 passed: 15 checks SUCCESS, 1 skipped (backend unit + IT parts with `mvn verify` and Spotless; frontend format, lint, typecheck, test, build and generate:api diff). `main` CI is green after #511. Trace: 7/7. |
| Integration | pass | `SuggestionMarkedWrongEvent(UUID ticketId)` and `SuggestionWrongMarks` are ticket-review's types, used as published; no cycle (review does not import triage). The event carries the Ticket `public_id` and the port accepts either id, so both callers of ticket-review's check work (BUG-437 IT). `ProjectRoles` is identity's service interface. Task 9's `canMarkWrong` (`IssueAssistServiceImpl:160`) uses the same conditions as the endpoint (Resolver, non-null solution, ≥1 Ticket UUID, no own mark), so the frontend never offers an action the backend refuses. The frontend `WrongMarkDialog` limits the text to 500, matching the contract `maxLength: 500`. |

## Traceability

```
  ✓ AC-008.1  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.2  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java
  ✓ AC-008.3  backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.4  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.5  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java
  ✓ AC-008.6  backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java, backend/src/test/java/vn/tsolve/triage/controller/IssueAssistControllerTest.java, backend/src/test/java/vn/tsolve/triage/repository/SuggestionWrongMarkRepositoryIT.java
  ✓ AC-008.7  frontend/src/features/triage/pages/IssueAssistPage.test.tsx
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-008): 7/7 acceptance criteria have a test
```

The `AC-004.5` warning comes from `backend/src/test/java/vn/tsolve/ai/service/impl/SolutionAiServiceImplTest.java`. That file is another module's test and is not part of this task.

## Issues

No blocking issue. Non-blocking findings:

1. `backend/src/main/java/vn/tsolve/triage/service/impl/WrongMarkServiceImpl.java:63` — **Low** — `text.length() > MAX_TEXT` counts UTF-16 units, not characters. AC-008.5 says "more than 500 characters", and the column is `VARCHAR(500)`, which PostgreSQL counts in characters. So a text of 300 emoji (300 characters, 600 units) is wrongly refused with MSG02. This is the same class of bug that KAN-552 (#522) just fixed in knowledge-gap. Nothing overflows: the backend check is stricter than the database. **Fix:** compare `text.codePointCount(0, text.length()) > MAX_TEXT`, and add a test with 500 supplementary characters (accepted) and 501 (MSG02). Log it in `docs/bug-log.md` if it is fixed as a bug.
2. `backend/src/main/java/vn/tsolve/triage/service/impl/WrongMarkServiceImpl.java:68-70` — **Low** — Any signed-in account can tell whether a `suggestion_result` row exists for an issue key: an unknown key gives 404 MSG04, and an existing key in a Project where the caller is not a Resolver gives 403 MSG08. That is the order the design gives. What it leaks is limited to "issue key X exists in this Workspace". **Fix (optional):** answer 403 for an unknown key too, or check the Resolver rule before the 404 wherever a Project can be found. This needs a design decision (see Assumptions).
3. `backend/src/test/java/vn/tsolve/triage/` — **Low** — No triage test names E17 (rolled-back mark → no signal), and AC-008.2 is traced only to a unit test with a mocked publisher. The behaviour does hold: the publish is inside the `@Transactional` `mark`, ticket-review's listener is `AFTER_COMMIT`, and `review/NeedsUpdateSignalIT` covers it with `SuggestionMarkedWrongEvent`. **Fix (optional):** in `SuggestionWrongMarkRepositoryIT`, register an `AFTER_COMMIT` probe for `SuggestionMarkedWrongEvent`. Assert two events after a successful mark and none after a refused second mark (`..._AC_008_2_E17`).
4. `backend/src/test/java/vn/tsolve/triage/service/impl/WrongMarkServiceImplTest.java:89` — **Nit** — `org.mockito.Mockito.times(2)` is fully qualified, while the other Mockito helpers are statically imported. Task 4's review flagged the same nit. **Fix:** `import static org.mockito.Mockito.times;`.

### Assumptions made
- **"No suggestion" vs "no result" (AC-008.5).** The spec says that an issue with no suggestion gets 409 MSG06. The code gives 409 when a `suggestion_result` row exists without a suggested solution or without a Ticket source. It gives **404 MSG04** when there is no row at all, as the design and the contract state. I read "no row" as an unknown issue, not as "an issue with no suggestion". On that reading, 404 is the generic not-found answer and not a deviation. **Open judgment call:** should the spec say this explicitly, or should an unknown key also answer 409 (or 403, see Issue 2)?
- **Resolver rule (T6, AC-008.6).** The design still describes "TICKET_RESOLVER Role + any membership row + ACTIVE Project/Department". The spec was reworded on 2026-12-08 to `ProjectRoles.isResolver`. That service is an ACTIVE account with a `MEMBER` row and no Role or Project-status check. I judged against the spec, which the code follows. The design's STORY-008 bullet is stale, but that is a design note, not a code issue.
- **Stand-in removal (AC-008.3).** The design says the stand-in becomes `@ConditionalOnMissingBean`. The PR deleted `StandInSuggestionWrongMarks` instead, and ticket-review's test now uses a lambda. "Replace the stand-in" is satisfied either way, and deleting it is simpler.
- **Validation in the service, not Bean Validation on `WrongMarkRequest`.** AGENTS §3 asks for Bean Validation on request DTOs. I accepted service checks here, because the design fixes the check order and the codes (MSG01 before MSG02, all before 404/403), and `@Valid` would not give that order.
- **Tests as evidence.** At the dispatcher's instruction (team rule: verify through CI), I did not run Maven or npm locally. I accepted the CI result of PR #468 and of `main` after #511 as the test run.
- **PII.** The reason text is stored and read back only to the Project's Resolvers (Task 9). It is never logged and never sent to an AI service, so no masking applies.

## Test Report
See `task-8-suggestion-wrong-mark-test-report.md`. CI on PR #468 passed: 15 checks SUCCESS, 1 skipped. `main` CI is green after #511. Trace: 7/7 (AC-008.1–008.7). No coverage tool is configured.
