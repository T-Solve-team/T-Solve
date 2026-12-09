---
module: chatbot
feature: answer-quality-kan-492
task: 30
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 4
currentIteration: 4
---

# Review: chatbot — Task 30 (iteration 4): Off-topic follow-ups, duplicate tickets and NO_ANSWER (KAN-492)

## Summary
Judged against the current spec and current code on `chore/KAN-504-chatbot-evaluate`; squash `b25a8678` (PR #384)
only located the code. Five changes, each traced to current code: `ClassifierPrompt` (AC-009.2), `AnswerPrompt` and
`ChatbotAnswerServiceImpl` (`NO_ANSWER`, AC-005.3 and AC-005.5), `ChatbotRetrieval` (dedupe and 3x fetch, AC-005.2),
`ChatAnswer.tsx` (AC-001.7). No CRITICAL or High finding; two Low observations.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-009.2: `ClassifierPrompt.SYSTEM` counts "a question about the chatbot itself or what it can do" as OFF_TOPIC, says "Decide the category from the new message", uses earlier turns only for references, keeps follow-ups as QUESTION, and has examples. AC-005.3: `AnswerPrompt.SYSTEM` asks for `NO_ANSWER` and for every word, the first one too, in the question's language. AC-005.5: a first reply containing `NO_ANSWER` is `NO_SOURCE` with no second call (even with markers); a second reply containing it is `NO_SOURCE` even with markers; the reminder repeats the `NO_ANSWER` rule. `answered = !noAnswer && cited.answers()`, and the stored sources are `cited=false` on `NO_SOURCE` (AC-014.1). AC-005.2: both retrieval paths (`ask`, `askForProject`) fetch `sourceLimit * TICKET_CANDIDATES` (3x) tickets; `rankSources` sorts by similarity (tickets first on a tie), skips a ticket whose key (Root cause + Resolution steps, lower case, whitespace collapsed) was kept, stops at the limit, then numbers 1..n. Symptoms and scope stay out of the key, digits stay in ("HTTP 401" vs "HTTP 500" stay two). Wiki passages are not deduped and not over-fetched, as the spec says. AC-001.7: `ChatAnswer.tsx` drops spaces and tabs before a `[n]` marker before splitting. |
| Completeness | pass | All five criteria have tests that name them (trace below). Prompt-only criteria (AC-009.2, language rule of AC-005.3) are tested by asserting the prompt text, which is all that can be unit-tested; the bug log (BUG-420, BUG-423) says so openly. |
| Correctness | pass | CI of PR #384 green (backend unit, it-other a/b, it-keycloak a/b, frontend-checks, frontend-tests 1-4/4); CI of main at `d9416c81` green. The tests were updated for the 15 = 3 x 5 fetch (and 9 for limit 3) in the service tests and project path tests, so a regression to the old limit would fail. |
| Integration | pass | `RagEvalRunner` calls `retrieval.rank(tickets, passages, k)` with its own `k` fetch, so the offline measurement now applies the same dedupe as production without a contract change. `SolutionRetrieval.nearest` takes any `limit >= 1`, so the 3x fetch is valid. Tenant/Department scope is decided inside `nearest` / `nearestInProjectDepartment` / `wiki.nearest`; the dedupe only drops rows from an already authorised set, so no scope leak. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace chatbot STORY-001 STORY-005 STORY-009` (run 2026-12-09):

```
  ✓ AC-001.7  KnowledgeChatbotPage.conversations.test.tsx, KnowledgeChatbotPage.test.tsx
  ✓ AC-005.2  ChatbotRetrievalTest.java, ChatbotAnswerServiceImplTest.java
  ✓ AC-005.3  AnswerPromptTest.java, ChatbotAnswerServiceImplTest.java
  ✓ AC-005.5  ChatbotAnswerServiceImplTest.java, CitationsTest.java
  ✓ AC-009.2  ChatbotAnswerServiceImplTest.java, ClassifierPromptTest.java, QuestionClassifierTest.java
trace chatbot (STORY-001, STORY-005, STORY-009): 37/37 acceptance criteria have a test
```

Task tests: `ChatbotRetrievalTest` (3 tests: keeps the most similar of equal Solutions with whitespace and case
differences; keeps tickets whose cause differs by a code; fills the limit with other sources after merging),
`AnswerPromptTest.asksForTheQuestionLanguageInEveryWordAndNoAnswer_AC_005_3_BUG_421_BUG_423`,
`ChatbotAnswerServiceImplTest.answersNoSourceWithoutRetryWhenTheModelRefuses_AC_005_5_BUG_421` (3 replies, one call),
`answersNoSourceWhenTheRetryRefusesWhileCiting_AC_005_5_BUG_421`, `ClassifierPromptTest.judgesCategoryFromNewMessageNotHistory_AC_009_2_BUG_420`,
`KnowledgeChatbotPage.test.tsx` "AC-001.7 ... joined to the word before them (BUG-424)". Each bug (BUG-420..424) has a
test named with its id and a "Fixed" row in `docs/bug-log.md`.

## Issues
None blocking. Observations:

1. Low — `ChatAnswer.tsx:76` `.replace(/[ \t]+(?=\[\d+\])/g, '')` matches any `[digits]`, but the backend marker is
   only `[1]`..`[99]` not after a letter or digit. A literal `[0]`, `[01]` or `[100]` kept as text in an answer
   (the backend keeps them, `CitationsTest`) already rendered as a disabled chip before this change and now also loses
   the space before it. Cosmetic; align the pattern with the backend's if it ever shows up.
2. Low — `ChatbotRetrievalTest` calls only `rank`; `rankProject` (Jira App) shares `rankSources`, so the behaviour is
   the same, but no test pins it. The service tests do pin the 15-ticket fetch for `askForProject`.

## Assumptions made
- "Same Root cause and Resolution steps" is read as the spec's own definition (lower case, spaces collapsed), so
  punctuation differences ("Token expired." vs "Token expired") are two Solutions; the spec does not ask for more.
- Whether the live model really classifies "làm toán được ko" as OFF_TOPIC or answers in the question's language is
  model quality on real data and was not judged (out of scope).
- The classifier `title` / `query` contract (AC-009.9) is unchanged by this task and was not re-reviewed.

## Test Report
Not run locally (user rule). Verified on CI: see `task-30-answer-quality-kan-492-test-report.md`.
