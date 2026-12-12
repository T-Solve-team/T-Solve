---
module: chatbot
feature: classify-outcome-schema
task: 13
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 3
currentIteration: 4
---

# Review: chatbot — Task 13: New outcomes in the schema and the contract (STORY-009, AC-009.8)

## Summary
Squash `da13f8ec` (PR #275). The current code satisfies AC-009.8: changeset `046-chatbot-answer-outcomes` widens the
check to the five outcomes and has a `--rollback` to the two-value check; the Java `Outcome` enum, the OpenAPI enum
`ChatbotAnswerOutcome` and the generated TypeScript enum carry all five. AC-009.8 has a test.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `046-chatbot-answer-outcomes.sql`: drops and re-adds `ck_chatbot_answer_outcome` with `ANSWERED, NO_SOURCE, GREETING, OFF_TOPIC, INJECTION`; `--rollback` restores `('ANSWERED','NO_SOURCE')`. |
| Completeness | pass | Contract `ChatbotAnswerOutcome` enum (`tsolve-api.yaml` l.6461-6463) and `frontend/src/shared/api/generated/model/chatbotAnswerOutcome.ts` list all five. Edge case Q9 (rollback fails while new-outcome rows exist) is noted in the changeset comment as the design says. |
| Correctness | pass | `ChatbotSchemaIT`: `acceptsClassifiedOutcomes_AC_009_8`, `rejectsUnknownOutcome_AC_009_8`, `rollsBackToTwoOutcomes_AC_009_8` (rolls back, rejects GREETING, accepts NO_SOURCE, re-applies, accepts INJECTION). |
| Integration | pass | The classified outcomes are used by `ChatbotAnswerServiceImpl.answer` and the conversation store reads them with `Outcome.valueOf`. |

## Traceability
```
trace chatbot (STORY-009)
  ✓ AC-009.1 ... AC-009.9 (all nine have a test; AC-009.8: ChatbotSchemaIT)
trace chatbot (STORY-009): 9/9 acceptance criteria have a test
```

## Issues
None blocking. Note (low): `rollsBackToTwoOutcomes_AC_009_8` pins the last three changesets by id
(`046`, `050`, `056`), so the next changeset added after 056 will fail it until the list is updated. It has already
been updated once. Suggested: roll back to the id of changeset 046 instead of a count.

## Test Report
Not run locally (user rule). Verified on CI: PR #275 passed; main CI at `d9416c81` is green.

## Assumptions made
- The task text names the file `046-...` and the current file is still `046-...`; changesets 047 to 059 exist now, so
  the number 046 is no longer the last one. Judged the order in the master file, not the number.
