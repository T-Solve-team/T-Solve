---
module: chatbot
feature: merge-title-paging
task: 26
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 3
currentIteration: 4
---

# Review: chatbot — Task 26: Merge of main: AI title stored, list paged by 10 (STORY-002, STORY-009, STORY-013)

## Summary
Squash `c5a67a9f` (PR #318). The current code does what AC-009.9, AC-013.1, AC-002.3, AC-002.16, AC-002.17 and
AC-001.6 say. Every criterion of STORY-002 and STORY-013 (28/28) and of AC-001.6 has a test.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Backend: `ChatbotAnswerServiceImpl.answer` sets `title` only when `history.isEmpty()`, collapsed to one line and cut to 60 code points (`title(...)` l.299-307); `ChatConversationServiceImpl.record` stores `title == null ? question : title` as `chat_session.title`, so a first question with no usable title keeps the trimmed question (AC-013.1). A follow-up, greeting or other category returns no title. Frontend: `useConversations` uses `useInfiniteQuery` with `PAGE_SIZE = 10`; `ConversationList` shows "Show more" while `hasNextPage`, loading state, hides at the end; a failed next page shows MSG06 and keeps the list (`loadMore`); an ask or a delete invalidates the list prefix so loaded pages reload (AC-002.16); one-line title span with a tooltip on hover and focus (AC-002.17). |
| Completeness | pass | All covered criteria have named tests (below). |
| Correctness | pass | The title is never logged (the classifier failure path returns null without a log); `chat_session.title` is `TEXT`, so a 1000-character question stored as a title does not overflow. The conversation reads are scoped by `user_id` (`findByIdAndUserId`, `findByUserIdOrderByStartedAtDescIdDesc`). |
| Integration | pass | `ChatbotAnswer` carries `chatSessionId` and `title`; the Jira App path passes `(saved, citations, title) -> null`, so it stores no conversation (AC-013.12). |

## Traceability
```
trace chatbot (STORY-001 AC-001.6): ✓ KnowledgeChatbotPage.conversations.test.tsx, KnowledgeChatbotPage.test.tsx
trace chatbot (STORY-002, STORY-013): 28/28 acceptance criteria have a test
  ✓ AC-002.2  ✓ AC-002.3  ✓ AC-002.16  ✓ AC-002.17  ✓ AC-013.1
trace chatbot (STORY-009): AC-009.9 ✓ ChatbotAnswerServiceImplTest, ClassifierPromptTest, QuestionClassifierTest
```
`! ids in tests but not in the spec: AC-001.79` is identity's id, cited in comments only.

## Issues
None blocking. Note (low): the task text says the changeset becomes `051-chatbot-chat-session`; it is now
`055-chatbot-chat-session.sql` after later merges. This is a plan drift, not a code defect.

## Test Report
Not run locally (user rule). Verified on CI: PR #318 passed; main CI at `d9416c81` is green.

## Assumptions made
- Judged AC-002.16 "fewer conversations than `totalElements`" as equivalent to `page.number + 1 < page.totalPages`
  (`getNextPageParam`), which is the same condition for a fixed page size.
