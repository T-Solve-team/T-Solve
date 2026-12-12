---
module: chatbot
feature: marker-only-answer
task: 30
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 3
currentIteration: 4
---

# Review: chatbot — Task 30 (iteration 3): Treat a marker-only answer as no answer

## Summary
Note: iteration 4 also has a Task 30 (`answer-quality-kan-492`); this file is the iteration-3 task. Judged against the
current spec and current code on `chore/KAN-504-chatbot-evaluate`; squash `136c7c12` (PR #336) only located the code.
`Citations.answers()` (`Citations.java`) says whether the text cites a kept source and has a letter or digit outside
its kept markers; `ChatbotAnswerServiceImpl.answer` takes the second call when it is false and answers `NO_SOURCE`
when the second reply is also not an answer. The reminder text asks for an answer in words. No finding above Low.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `[1]`, ` [1] `, `[1].`, `[1]\n[1]`, `[1][1]!` take the second call (`CitationsTest` and the service test). `NO_SOURCE` when the second reply is also marker-only, with every source stored `cited=false` (AC-014.1). `Citations.answers()` strips only valid markers (`MARKER`: one integer 1..99, not after a letter, digit or underscore), after unknown markers were already removed by `Citations.of`, so `[9]`, `[100]`, `[0]`, `args[1]` do not count as words or as a citation. A group `[1,2]` is rewritten first (AC-006.8), so it still counts as markers. Unicode letters count (`\p{L}`), so Vietnamese answers pass. |
| Completeness | pass | The only criterion, AC-005.5, has tests (trace below). The reminder carries "in words" (`CITATION_REMINDER`, `AnswerPrompt.java`), asserted by the service test. |
| Correctness | pass | CI of PR #336 green; CI of main at `d9416c81` green. `CitationsTest.answersOnlyWithAKeptMarkerAndALetterOrDigitOutsideMarkers_AC_005_5_BUG_364` covers 9 shapes, true and false. |
| Integration | pass | `answers()` is used for both the retry trigger and the final `answered` flag in `answer(...)`, so web and Jira App behave the same and `answerId`/title/sources storage is unchanged. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace chatbot STORY-005` (run 2026-12-09):

```
  ✓ AC-005.5  ChatbotAnswerServiceImplTest.java, CitationsTest.java
trace chatbot (STORY-005): 11/11 acceptance criteria have a test
```

Tests: `asksOnceMoreWhenTheReplyIsOnlyMarkers_AC_005_5_BUG_364` (5 first replies, asserts the retry carries the first
reply as assistant message and "in words"), `answersNoSourceWhenBothRepliesAreOnlyMarkers_AC_005_5_BUG_364` (also
checks `cited=false` stored), `CitationsTest.answersOnlyWith…_AC_005_5_BUG_364`.

## Issues
None blocking. Observation, Low: a text of only digits outside markers (for example `[1] 2`) counts as an answer,
because the spec says "letter or digit". This matches the spec; the test `"[1] 2FA|true"` pins the digit rule.

## Assumptions made
- Judged AC-005.5 as worded now (includes `NO_ANSWER`, added by the later Task 30); this task's behaviour is intact
  within it.
- Quality of real model answers (golden set) is out of scope.

## Test Report
Not run locally (user rule). Verified on CI: see `task-30-marker-only-answer-test-report.md`.
