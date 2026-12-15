---
module: triage
feature: issue-assist-panel-service
task: 12
verdict: fail
attempt: 1
date: 2026-12-15
reviewer: "OpenAI Codex gpt-6.3-astra"
iteration: 1
---

# Review: triage — Task 12: Issue Assist panel service (triage portion of KAN-554)

## Summary
The triage portion associated with `cc84f99e` (PR #550) supplies the read-only projection for KAN-554 part 1. Task 12 explicitly defers actions to later parts. The approved triage spec still requires the full STORY-012 contract. Even within part 1, a hidden or missing result can surface as a transaction failure, and the prior Ask flag can be lost. The Jira App implementation is outside this verdict.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | **AC-012.1 MISSING in part.** The Spring bean exposes a principal-based lookup and a detail path. The projection includes the first COMMENTED time, comment id, confidence, a Ticket id only if present among visible Ticket sources, and a reason-derived flag. It omits the full AC-009.4 detail, both account-specific flags and the actions. **AC-012.2 MISSING in part.** The lookup delegates to web visibility, but the empty-result path is unsafe across the two transaction proxies. Action checks and refusal mapping are absent. **AC-012.3 passes.** `IssueAssistPanelImpl.java:58–59` encodes one UTF-8 path segment. The test checks both space and slash. |
| Completeness | fail | The iteration plan at `tasks.md:289–311` scopes the actions to later parts and calls for an account-id lookup. The interface takes a TSolveUser, with no account lookup in the bean. KAN-554 part 1 does not revise triage spec lines 187–189. The reduced contract and its tests cannot close the full story. |
| Correctness | fail | Four panel and 17 shared service tests passed. `IssueAssistPanelImplTest.java:43–54` constructs the implementation directly with a mock, bypassing transaction advice. Lines 57–93 exercise visible and restricted sources, optional comment data and encoding. There is no disagreement case between the stored Ask flag and classification. |
| Integration | fail | The web service enforces visibility before the second record read. Only a matching visible TICKET can expose its id, and the absent SourceTicketAccess provider defaults to no openable Tickets. No sensitive logging appears in the panel bean. The outer read transaction and the unchecked web 404 conflict. The current interface also cannot serve a consumer written against the specified account-id contract. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace triage STORY-012` exited 0.

```
  ✓ AC-012.1  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java
  ✓ AC-012.2  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java
  ✓ AC-012.3  backend/src/test/java/vn/tsolve/triage/service/impl/IssueAssistPanelImplTest.java
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-012): 3/3 acceptance criteria have a test
```

All three IDs occur in the panel test. AC-012.1 and AC-012.2 have only partial behavior checks. No test invokes the account-id contract, verifies the full result and both flags, or exercises panel actions and their refusals. The AC-004.5 warning comes from a fe-foundation reference in `frontend/src/features/triage/pages/TriageHistoryPage.test.tsx:10`.

## Issues
1. **Critical · BUG-473 · AC-012.2.** `backend/src/main/java/vn/tsolve/triage/service/impl/IssueAssistPanelImpl.java:34–42` catches `NotFoundException` inside a read-only transaction. `IssueAssistServiceImpl.java:143–148` joins it and throws the unchecked exception for a missing or invisible key. The inner Spring interceptor marks the shared transaction rollback-only before the catch. Completion can throw `UnexpectedRollbackException` instead of delivering `Optional.empty()`. The separate `orElseThrow()` also fails if the row disappears between reads. Extract a shared visibility lookup that returns an Optional and builds the projection from the same row. Translate absence to 404 only at the web boundary. Test missing and hidden keys through Spring proxies with no surrounding test transaction.
2. **Critical · BUG-472 · MISSING AC-012.1 and AC-012.2 behavior.** `backend/src/main/java/vn/tsolve/triage/service/IssueAssistPanel.java:8–14` and `triage/dto/PanelDetail.java:12–13` omit `detail(issueKey, accountId)`, the AC-009.4 result, `duplicateOpen`, `markedWrong`, `confirmDuplicate`, `dismissDuplicate`, `markWrong` and `wrongReasons`. No panel action applies the specified Resolver, duplicate, mark, validation or refusal rules. Load the active account by id (check `DirectoryAccount.active()` explicitly) and implement the lookup and full result, reuse the web checks at `IssueAssistServiceImpl.java:182–211` and `WrongMarkServiceImpl.java:53–89` and preserve status and message code in `IssueAssistRefusedException`. Add panel behavior tests for each operation and refusal. If parts 2 and 3 remain deferred, formally split the triage spec before evaluating part 1 as complete.
3. **Medium · BUG-474 · part 1 mapping.** `backend/src/main/java/vn/tsolve/triage/service/impl/IssueAssistPanelImpl.java:54` infers `askedFirst` from the winning reason. T4 gives ASSIST_OFF precedence even when `asked_before` is true. Changeset `087-tracker-issue-answers.sql:9` supplies the flag required by Task 12. Map it read-only and test a true flag with ASSIST_OFF.

## Test Report
`mvn -q test -Dtest='IssueAssistPanelImplTest,IssueAssistServiceImplTest'` in `backend/` exited 0. 21 passed (4 panel, 17 shared web service), 0 failures, 0 errors, 0 skipped. All 10 `IssueAssistControllerTest` regression cases also passed in the wider run. No AC is IT-only. There is no panel IT. `IssueAssistQueryIT` covers underlying web visibility and `SuggestionWrongMarkRepositoryIT` covers web mark persistence. Neither exercises the panel transaction or its missing actions. The broader `mvn -q test` run had 151 Docker setup errors outside triage, with all 102 triage-package cases passing. See the [test report](task-12-issue-assist-panel-service-test-report.md).
