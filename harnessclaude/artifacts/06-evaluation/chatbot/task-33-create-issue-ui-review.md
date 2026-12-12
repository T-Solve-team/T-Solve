---
module: chatbot
feature: create-issue-ui
task: 33
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 4
currentIteration: 4
---

# Review: chatbot — Task 33: Create issue button and inline Jira issue form (STORY-016)

## Summary
PR #436 (squash `eaa66988`, KAN-242), judged against the current code and spec. AC-016.1-016.13 are implemented in
`useChatbotIssue.ts`, `CreateIssueCard.tsx`, `ChatAnswer.tsx`, `ConversationThread.tsx` and `KnowledgeChatbotPage.tsx`,
and each has a test that names it. No Critical or High finding. Tests were not run locally (user rule); verified on CI.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-016.1: one `useGetChatbotIssueAccess` for the page, shared by every answer. AC-016.2/016.3: `ChatAnswer` shows "Create issue" (NO_SOURCE, primary) or MSG145 (ANSWERED) when matched, MSG_NEW_CHATBOT_1 as one line when `false`, nothing for GREETING, OFF_TOPIC, INJECTION (the block is inside `canRate`). AC-016.4: a failed access query leaves `jiraAccountMatched` undefined, so neither button nor line; the global query handler shows nothing for queries and 401 goes to the MSG07 path. AC-016.5: button `loading`, card with MSG144, summary, description, Department select with `departmentId` preselected only if it is among the offered. AC-016.6: non-401/409 draft error shows MSG06, no form, button kept. AC-016.7: `rules.required`/`maxLength` (255, 10,000) and a required Department give MSG01/MSG02; "Create in Jira" disabled when `departments` is empty. AC-016.8: `createChatbotIssue` with the form values, form disabled while pending, on 201/200 the conversation cache gets `jiraIssue` and the card closes; the link opens in a new tab with `rel="noopener noreferrer"`. AC-016.9: MSG148/149/157 in an `Alert` inside the card with the content kept; field errors via `applyApiErrors`; other errors MSG06; 401 returns early to the global MSG07. AC-016.10: 409 on draft or create calls `markUnmatched` (closes the form, sets access to `false`), so every answer without a `jiraIssue` shows MSG_NEW_CHATBOT_1. AC-016.11: Cancel and Close call `close()` with no request. AC-016.12: `jiraIssue` is rendered before the matched check, so it wins whatever `jiraAccountMatched` is. AC-016.13: all text goes through React text nodes; no `dangerouslySetInnerHTML`. |
| Completeness | pass | 13/13 criteria have tests (`KnowledgeChatbotPage.issue.test.tsx`, `KnowledgeChatbotPage.issue-401.test.tsx`); MSG144, MSG145, MSG148, MSG149, MSG_NEW_CHATBOT_1 added to the catalog with a catalog test. |
| Correctness | pass | Double-submit and double-draft are guarded by `drafting` and `creating` refs; a stale draft response after Cancel or switching conversation is dropped through `draftGeneration`; the form is tied to its conversation (`openForm.conversationId === openId`). The created issue is written to the conversation cache after `cancelQueries`, so the confirmed link is not overwritten by an in-flight refetch; the server also returns it on reopen. CI green. |
| Integration | pass | Uses the Task 32 contract (`getChatbotIssueAccess`, `ChatbotAnswer.jiraIssue`) and the existing `draftChatbotIssue` and `createChatbotIssue` endpoints; MSW handlers mirror 201 then 200, 400 field errors and unlinked-account behaviour. |

## Traceability
```
AC-016.1   KnowledgeChatbotPage.issue.test.tsx
AC-016.2   KnowledgeChatbotPage.issue.test.tsx
AC-016.3   KnowledgeChatbotPage.issue.test.tsx
AC-016.4   KnowledgeChatbotPage.issue-401.test.tsx, KnowledgeChatbotPage.issue.test.tsx
AC-016.5   KnowledgeChatbotPage.issue.test.tsx
AC-016.6   KnowledgeChatbotPage.issue-401.test.tsx, KnowledgeChatbotPage.issue.test.tsx
AC-016.7   KnowledgeChatbotPage.issue.test.tsx (two tests)
AC-016.8   KnowledgeChatbotPage.issue.test.tsx (201 and 200)
AC-016.9   KnowledgeChatbotPage.issue-401.test.tsx, KnowledgeChatbotPage.issue.test.tsx
AC-016.10  KnowledgeChatbotPage.issue.test.tsx (draft 409 and create 409)
AC-016.11  KnowledgeChatbotPage.issue.test.tsx
AC-016.12  KnowledgeChatbotPage.issue.test.tsx
AC-016.13  KnowledgeChatbotPage.issue.test.tsx
trace chatbot (STORY-016): 13/13 acceptance criteria have a test (combined with STORY-017: 17/17)
```

## Issues
No blocking issue. Non-blocking:
1. `useChatbotIssue.ts` sets `staleTime: Infinity` on the access query, and the app keeps cache for 5 minutes
   (`gcTime`). Leaving `/chatbot` and returning within that time reuses the cached value without a new call, while
   AC-016.1 says the call happens when `/chatbot` is opened. A stale `jiraAccountMatched` can last that long; a 409
   corrects it on the next click. A 5xx on the access call is also retried once by the default `shouldRetry`, so the
   endpoint can be called twice on failure.
2. Starting a draft on a second answer while a card is open on the first replaces the first card and drops its
   unsent edits with no prompt (`startDraft` bumps `draftGeneration`; `openForm` is overwritten). The spec says
   nothing about this; the task text only says one form open at a time, and a test asserts it.

## Test Report
Not run locally. Verified on CI: PR #436 all checks SUCCESS (frontend-checks, frontend-tests 1-4/4); main CI at
`d9416c81` SUCCESS. See `task-33-create-issue-ui-test-report.md`.

## Assumptions made
- Read "closes the form" for a 409 on create (AC-016.10) as also discarding the form content, as the code does.
- Treated MSG144, MSG145, MSG148, MSG149 and MSG_NEW_CHATBOT_1 as provisional catalog texts (the catalog comment says
  so); the spec fixes the ids, not the wording.
- Treated non-blocking issue 1 as a note, not a fail: the cached value is corrected by the 409 path and the spec
  ("once ... for every answer shown on the page") reads naturally as once per page view.
