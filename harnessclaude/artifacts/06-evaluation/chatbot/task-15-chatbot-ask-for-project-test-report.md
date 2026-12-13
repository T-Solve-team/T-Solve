# Test report: chatbot — Task 15 chatbot-ask-for-project

Date: 2026-12-09. Runner: harnessclaude-reviewer. Squash `ed3ea2d3` (PR #274).

No test was run locally (user rule: no Maven, no vitest). Tests were verified on CI: the PR's CI passed, and the CI of
main (`d9416c81`, run of 2026-12-09) is green.

| Check | Result |
|-------|--------|
| PR #274 CI | passed (given by the dispatcher) |
| main CI at `d9416c81` | success (`gh run list`) |
| `sdd.ts trace chatbot STORY-012` | **6/7**: AC-012.6 has no test |

Test files for this task: `ChatbotAnswerServiceImplTest` (`answersFromTheProjectsDepartmentAndStoresNoUser_AC_012_1_AC_012_2`,
`classifiesAJiraQuestionBeforeItsSearch_AC_012_1_...`, `givesALinkedAskerTheWikiTheyMayViewAndStillStoresNoUser_AC_012_1`,
`storesAWebQuestionWithItsUserAndNoProject_AC_012_2`, `refusesAnInactiveProjectBeforeAnyAiCall_AC_012_4`,
`ratesOnlyAJiraQuestionOfThatProject_AC_012_7`), `ChatbotRatingIT` (AC-012.3, .5, .7). Coverage not measured.

## Attempt 2 (2026-12-09)

Commit `20e76489` (tests only) adds two tests to `ChatbotAnswerServiceImplTest`:
`answers503AndStoresNothingForAProject_AC_012_6` (parameterized: embedding fails, chat fails) and
`logsNoContentForAProject_AC_012_6`. No test was run locally (user rule: no Maven, no vitest). The tests were judged by
reading; they are verified by the CI of the PR. The code under test is unchanged (squash `ed3ea2d3`, PR #274, CI passed).

| Check | Result |
|-------|--------|
| `sdd.ts trace chatbot STORY-012` | **7/7**: AC-012.6 now has a test |
| New tests, local run | not run (user rule) |
| New tests, CI | pending, to be read from the PR's CI |
| Question limits of AC-012.6 | `JiraAppQuestionControllerTest` (MSG01 l.146, MSG02 l.155, 1000 accepted l.163, 11 turns l.171) and `ChatbotQuestionRequestTest` |
