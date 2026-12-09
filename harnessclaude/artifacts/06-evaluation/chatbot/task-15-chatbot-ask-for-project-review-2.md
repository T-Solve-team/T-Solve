---
module: chatbot
feature: chatbot-ask-for-project
task: 15
verdict: pass
attempt: 2
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 4
---

# Review: chatbot — Task 15: Answer a question for a Jira project (STORY-012, KAN-294)

## Summary
Attempt 1 failed on one point: AC-012.6 had no test. Commit `20e76489` (tests only, on `chore/KAN-504-chatbot-evaluate`)
adds two tests in `ChatbotAnswerServiceImplTest` that name `AC_012_6`. `sdd.ts trace` now reports 7/7. The code is
unchanged and was already judged correct in attempt 1 (squash `ed3ea2d3`, PR #274, CI green). The new tests were read, not
run (user rule); they are checked by the CI of the PR. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Unchanged from attempt 1: `ChatbotAnswerServiceImpl.askForProject` (l.215-237) refuses an inactive or unknown Project before any AI call (AC-012.4), stores a `JIRA_APP` row with no user (AC-012.1, .2), and shares the one `answer(...)` pipeline with the web path, so AC-005.7 and AC-005.10 apply as AC-012.6 asks. |
| Completeness | pass | All 7 criteria of STORY-012 have a test; AC-012.6 is covered by the new tests plus the Jira App controller tests (see Traceability). |
| Correctness | pass | New tests read: they use `projectService(project, true)`, the same mocks and `setUp` stubs as the web AC-005.7 / AC-009.5 tests, and assert real behavior (see Issues, none blocking). Evidence of a green run is the PR CI. |
| Integration | pass | `JiraAppQuestionServiceImpl` calls `askForProject` inside the tenant scope; the Jira controller validates the request before it. |

## Traceability
```
trace chatbot (STORY-012)
  ✓ AC-012.1  ChatbotAnswerServiceImplTest
  ✓ AC-012.2  ChatbotAnswerServiceImplTest
  ✓ AC-012.3  ChatbotRatingIT
  ✓ AC-012.4  ChatbotAnswerServiceImplTest
  ✓ AC-012.5  ChatbotRatingIT
  ✓ AC-012.6  ChatbotAnswerServiceImplTest
  ✓ AC-012.7  ChatbotAnswerServiceImplTest, ChatbotRatingIT
  ! ids in tests but not in the spec: AC-001.79   (identity's id cited in comments; harmless)
7/7 acceptance criteria have a test
```

## AC-012.6, part by part
1. **503 MSG06 on an AI failure, nothing stored.** `ChatbotAnswerServiceImplTest.answers503AndStoresNothingForAProject_AC_012_6`
   (l.931-957), parameterized: the embedding fails, or the answer chat fails. Both expect `AiUnavailableException`, message
   `MSG06`, status 503, and `verifyNoInteractions(answers)`. When the embedding fails it also checks no retrieval and no
   answer chat ran. It mirrors the web `answers503AndStoresNothing_AC_005_7` (l.718). Pass.
2. **Nothing in the log.** `logsNoContentForAProject_AC_012_6` (l.959-996) runs a full `askForProject` with a question, a
   history turn (question and answer), a ticket symptom, a wiki title and a wiki passage, all marked `private-...`, and
   asserts none appears in `CapturedOutput` (class has `@ExtendWith(OutputCaptureExtension)`). It also checks the answer
   text and 2 citations, so the pipeline really ran. Same method as `neverLogsQuery_AC_009_5`. Pass.
3. **Question limits.** Judged as the dispatcher asked. The Jira path reads the question through `JiraAppQuestionRequest`
   (`@NotBlank` MSG01, `@Size(max = 1000)` MSG02, `@Size(max = 10)` on history), validated with `@Valid` in
   `JiraAppQuestionController` (l.53) before `JiraAppQuestionService` and before `askForProject`. `JiraAppQuestionControllerTest`
   covers blank/missing question MSG01 (l.146), 1001 characters MSG02 (l.155), exactly 1000 accepted (l.163), 11 turns MSG02
   (l.171), each with `verifyNoInteractions(questions)`. `toChatbotQuestion()` then builds `ChatbotQuestionRequest`, whose
   constructor re-checks history size and turn lengths (`ChatbotQuestionRequestTest`). So the limits are enforced at the
   boundary that actually receives a Jira question, and that is the right place to test them. AC-012.6 says the limits
   apply "as for a web question" (AC-005.8: 400, no AI call, nothing stored); the controller tests prove 400 and no call
   past the controller. Accepted as satisfying the limits part.

## Issues
No blocking issue. Notes, none a fail:
1. Those controller tests are named `AC_010_3` / `AC_010_5`, not `AC_012_6`, so the trace tool does not tie the limits
   half to AC-012.6. The `AC_012_6` name sits on the two chatbot tests, which is enough for trace. A cosmetic fix would
   be to cite AC-012.6 in the test name or comment; not required.
2. `ChatbotAnswerServiceImplTest` l.931 has a comment that says the limits are covered by the controller tests. That is
   accurate and helps the next reader.
3. The new tests have not been run on CI yet (commit is local to the branch). The pass depends on the PR CI going green.
   If CI fails on either test, this verdict must be reopened.

## Test Report
Not run locally (user rule). Verified on CI: PR #274 passed and main CI is green for the code; the two new tests are to
be verified by the PR's CI. See `task-15-chatbot-ask-for-project-test-report.md`.

## Assumptions made
- The question-limits part of AC-012.6 is satisfied by the Jira controller's validation and its tests (as the dispatcher
  proposed), rather than by a limits test that calls `askForProject` directly. Reason: `askForProject` receives an
  already-validated `ChatbotQuestionRequest`; the 1000/10 limits live on the request types, not in the service.
- The two new tests are judged by reading only; no compile or run was possible here.
- A missing `ProjectAccess` (null) is treated as inactive (fail closed), as in attempt 1.

## Open judgment calls
- Limits half of AC-012.6 judged covered by `JiraAppQuestionControllerTest` (MSG01, MSG02). If the user wants a test named
  `AC_012_6` for the limits, add one citing the name; this does not change the verdict.
