---
module: chatbot
feature: issue-access-api
task: 32
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 4
currentIteration: 4
---

# Review: chatbot — Task 32: Issue access and the created issue on the backend (STORY-017)

## Summary
Squash `eaa66988` (PR #436, KAN-242), judged against the current code and spec. AC-017.1-017.4 and AC-004.9 are
implemented and each has a test that names it. No Critical or High finding. Tests were not run locally (user rule);
verified on CI.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `GET /api/v1/chatbot/issue-access` (`ChatbotIssueController.getChatbotIssueAccess`, `@PreAuthorize("isAuthenticated()")`, no role) returns `ChatbotIssueAccessResponse(jiraAccountMatched)` from `targets.linkedJiraAccountId(user.id()).isPresent()`, the same lookup as draft and create (AC-017.1). The service method is `@Transactional(readOnly = true)` and touches no AI, no Jira, no write (AC-017.2). `ChatbotConversationServiceImpl.get` adds `jiraIssue` (`fromSite(siteUrl, key)`, the AC-011.3 URL) only for an answer with `jira_issue_key`, and calls `JiraServiceAccount.current()` only when some answer has a key; empty `current()` gives no `jiraIssue` on any turn and the conversation still answers (AC-017.3, AC-017.4). `askChatbot` builds the response with the 6-arg constructor, so `jiraIssue` is null and left out by `@JsonInclude(NON_NULL)`. |
| Completeness | pass | 5/5 criteria (AC-017.1-017.4, AC-004.9) covered; contract and MSW handler (`jiraAccountMatched: true`) added. |
| Correctness | pass | Scope: the conversation read is per user (`findByIdAndUserId`), the access lookup takes `user.id()`, so no cross-user leak. 401 MSG07 comes from the security layer; the controller test without a user asserts 401 and `$.code` MSG07 and no service call. CI green. |
| Integration | pass | `ChatbotAnswer.jiraIssue` (optional) and `ChatbotIssueAccess` are in `tsolve-api.yaml` and the generated client; `ChatbotJiraIssueResponse` is reused for create and for the reopened turn. |

## Traceability
```
AC-017.1  ChatbotIssueServiceImplTest, ChatbotIssueControllerTest
AC-017.2  ChatbotIssueServiceImplTest, ChatbotIssueControllerTest
AC-017.3  ChatbotConversationServiceImplTest, ChatbotAnswerControllerTest
AC-017.4  ChatbotConversationServiceImplTest
trace chatbot (STORY-017): 4/4 (combined with STORY-016: 17/17)
AC-004.9: frontend/src/features/chatbot/mocks/handlers.test.ts (access handler answers jiraAccountMatched true)
note: "ids in tests but not in the spec: AC-001.79"
```

## Issues
No blocking issue. Non-blocking:
1. AC-004.9 belongs to STORY-004, so the STORY-017 trace does not list it; `handlers.test.ts` names it in three tests.
2. `ChatbotConversationServiceImpl.get` dereferences `current.get(message.getChatbotAnswerId())` without a null
   check; it relies on the `chat_message` -> `chatbot_answer` foreign key. Not new in this task.

## Test Report
Not run locally. Verified on CI: PR #436 all checks SUCCESS; main CI at `d9416c81` SUCCESS. See
`task-32-issue-access-api-test-report.md`.

## Assumptions made
- "No web session" (AC-017.2) is met by the standard authentication layer (401 MSG07), as for the other chatbot
  endpoints; I did not test the Jira App authentication path.
