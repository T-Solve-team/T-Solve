---
module: chatbot
feature: chatbot-ask-for-project
task: 15
verdict: fail
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 4
---

# Review: chatbot — Task 15: Answer a question for a Jira project (STORY-012, KAN-294)

## Summary
Judged against the current code on `chore/KAN-504-chatbot-evaluate` (squash `ed3ea2d3`, PR #274). The behavior is
right: `askForProject` and `rateForProject` do what AC-012.1 to AC-012.7 ask, and the one `answer(...)` pipeline is
shared with the web path. One criterion the task covers has no test that names it: **AC-012.6** (`sdd.ts trace`
reports it MISSING). That fails the task under the evaluate rule. The code is not wrong; the fix is a test.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `ChatbotAnswerServiceImpl.askForProject` (l.215-238): inactive or unknown Project (and a null id, or no `ProjectAccess` bean) throws `ChatbotProjectNotActiveException` (403 MSG08) before any AI call (AC-012.4). Sources are `solutions.nearestInProjectDepartment` plus `wiki.nearestCompanyWide`, or `wiki.nearest(reader)` for a linked asker (AC-012.1). The row is `ChatbotAnswer.forProject`, no user, `JIRA_APP`, `project_id` (AC-012.2). `rateForProject` (l.240-248) goes through `updateProjectRating(answerId, projectId, ...)`, so only an own-Project `JIRA_APP` row changes, else `ChatbotAnswerNotFoundException` (404 MSG04) (AC-012.7). |
| Completeness | fail | AC-012.6 has no test (see Issues 1). AC-012.1, .2, .3, .4, .5, .7 have tests. |
| Correctness | pass | Tenant scope: the Jira path stores no user and the project filter is in the rating UPDATE; the web rate, prefill and create lookups are user and `WEB` scoped (`ChatbotRatingIT.keepsAJiraQuestionWithoutAUserAndRatesItOnlyForItsProject_AC_012_3_AC_012_5_AC_012_7`). A linked reader gets only what T-Solve user may view; an unlinked one gets Company-wide only. CI was green on the PR and on main. |
| Integration | pass | Called by `JiraAppQuestionServiceImpl` (l.171, l.224) inside `tenantScope.runIn(workspace, ...)`. History and question limits come from `ChatbotQuestionRequest` (1000 / 10 turns). |

## Traceability
```
trace chatbot (STORY-012)
  ✓ AC-012.1  ChatbotAnswerServiceImplTest
  ✓ AC-012.2  ChatbotAnswerServiceImplTest
  ✓ AC-012.3  ChatbotRatingIT
  ✓ AC-012.4  ChatbotAnswerServiceImplTest
  ✓ AC-012.5  ChatbotRatingIT
  ✗ AC-012.6  no test under this module's paths
  ✓ AC-012.7  ChatbotAnswerServiceImplTest, ChatbotRatingIT
  ! ids in tests but not in the spec: AC-001.79   (identity's id, cited in comments of two chatbot ITs; harmless)
6/7 acceptance criteria have a test
```

## Issues
1. **AC-012.6 has no test (MISSING).** Task 15 lists AC-012.6. The spec says `askForProject` applies AC-005.7 (503 MSG06
   on an AI failure or timeout, nothing stored), AC-005.8 (question limits) and AC-005.10 (no question, history, answer
   or sources in the log). The existing AC-005.7, AC-005.8 and AC-005.10 tests call `ask(...)` only; none calls
   `askForProject`. The Jira App tests (`JiraAppQuestionServiceImplTest` l.130-146, `JiraAppQuestionControllerTest` l.233)
   mock `ChatbotAnswerService`, so they do not exercise the chatbot code. No test in the repo cites `AC_012_6` for the
   chatbot (the other hits are in the identity, project and tracker modules, which have their own AC-012.6).
   Suggested fix, in `ChatbotAnswerServiceImplTest` using `projectService(project, true)`: one test that makes the
   embedding or chat fail and expects `AiUnavailableException` MSG06 with `verify(answers, never()).save(any())`;
   one that sends a 1001-character question or an 11-turn history to `askForProject` and expects the validation error
   (or covers it in `ChatbotQuestionRequestTest` with the `AC_012_6` name); one with `@ExtendWith(OutputCaptureExtension)`
   asserting the question and answer are absent from the log. Name each with `_AC_012_6`.

## Test Report
Not run locally (user rule). Verified on CI: PR #274 passed, and main CI at `d9416c81` is green. See
`task-15-chatbot-ask-for-project-test-report.md`.

## Assumptions made
- AC-012.6 is satisfied in code by the shared pipeline, but the evaluate rule fails a covered criterion without a named
  test, so this is a fail on traceability and not on behavior. A reopened pass needs only the tests above.
- Task text lists the Jira path as "unknown or inactive Project throws before any AI call"; `ProjectAccess` missing
  (null) is treated as inactive (fail closed). Judged acceptable.
