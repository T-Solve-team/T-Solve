---
module: chatbot
feature: cite-retry
task: 29
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 3
currentIteration: 4
---

# Review: chatbot — Task 29: Ask once more when the answer cites no source

## Summary
Judged against the current spec and the current code on `chore/KAN-504-chatbot-evaluate` (origin/main `03ec8469`);
squash `b6fbd47b` (PR #333) only located the code. The retry of AC-005.5 is in
`ChatbotAnswerServiceImpl.answer` (lines ~233-250), `AnswerPrompt.retryMessages` and `Citations.answers()`. Later
tasks changed this code (marker-only reply, `NO_ANSWER`); the current behaviour still satisfies AC-005.3 and AC-005.5
as now worded. Web and Jira App questions share `answer(...)`, so both get the retry. No finding above Low.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | A first reply without a kept `[n]` marker gets one more `llm.chat` call with the same messages, the first reply as an ASSISTANT message and a USER reminder (`AnswerPrompt.retryMessages`). The retry runs through `callAi(..., deadline)`, so it shares `CHATBOT_ASK_TIMEOUT` and a failure becomes `AiUnavailableException` (503 MSG06, nothing stored). `NO_SOURCE` with empty text and no citations when the second reply cites nothing either. A reply that cites on the first call makes exactly one call. |
| Completeness | pass | AC-005.3 and AC-005.5 are the criteria of the task; both have tests (trace below). AC-014.1 (`cited` follows the stored text) is kept: sources are built after the retry, and a `NO_SOURCE` stores every source as not cited. |
| Correctness | pass | CI of PR #333 green (backend unit, it-other, it-keycloak a/b, spotless via `backend`); CI of main at `d9416c81` green. Edge cases tested: unknown `[9]`, `[01]`, `[ 1 ]`, `[0]`, `[n=1]`, `[100]` are not markers and take the retry; history turns with `[9]` are not sources. |
| Integration | pass | `AnswerPrompt.messages` is unchanged for the first call; `ChatbotAnswerResponse`, `AnswerSource` storage and the conversation `Turn` are untouched by the retry. The Jira App path (`askForProject`) reaches the same `answer(...)`. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace chatbot STORY-005` (run 2026-12-09):

```
  ✓ AC-005.3  AnswerPromptTest.java, ChatbotAnswerServiceImplTest.java
  ✓ AC-005.5  ChatbotAnswerServiceImplTest.java, CitationsTest.java
  (all 11 STORY-005 criteria have a test)
trace chatbot (STORY-005): 11/11 acceptance criteria have a test
```
`! ids in tests but not in the spec: AC-001.79` is an identity criterion cited in chatbot issue tests, not a finding.

Tests that name the task's criteria: `asksOnceMoreAndAnswersWithTheCitedSource_AC_005_5_BUG_246` (message list = first
messages + assistant first reply + user reminder; source cited only on the retry stored as cited),
`answersNoSourceWhenNoMarker_AC_005_5` (two calls, `NO_SOURCE`), `answersNoSourceWhenTheRetryAlsoCitesNone_AC_005_5_BUG_246`,
`callsTheChatModelOnceWhenTheFirstReplyCitesASource_AC_005_3_BUG_246`, `storesNothingWhenTheRetryFails_AC_005_7_BUG_246`.

## Issues
None blocking. Observations (no action required for pass):

1. Low — `ChatbotAnswerServiceImplTest` has no retry test through `askForProject` (Jira App path). The code is
   shared (`answer(...)`), so the risk is small; a one-line test would pin it.
2. Low — `AnswerPrompt.refuses` uses `reply.contains("NO_ANSWER")`. This is what AC-005.5 says ("contains"); a real
   answer that quotes an error code named `NO_ANSWER` would be refused. Accepted by the spec wording.

## Assumptions made
- Judged AC-005.5 as it reads now (with `NO_ANSWER` and marker-only rules from later tasks), as the brief asks, not
  as it read on 2026-11-25.
- Quality of the model's answers on real data (golden set) is out of scope; only code paths and tests were judged.

## Test Report
Not run locally (user rule). Verified on CI: see `task-29-cite-retry-test-report.md`.
