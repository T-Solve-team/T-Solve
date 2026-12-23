---
module: tracker
feature: suggestion-answer
task: 13
verdict: pass
attempt: 1
date: 2026-12-22
reviewer: Claude Code (inline review, for Anh Tran Hai)
iteration: 1
---

# Review: tracker — Task 13: Reporter answers the suggestion

## Summary
PR #623 (squash `0217b5c8`, KAN-353), judged against the current code and spec on `main` (`b990c283`). AC-010.3 to
AC-010.7 are implemented and tested. The panel and the answer page share one recording path, and only one answer can win.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-010.3: `answerFromPanel` compares the FIT account with the Reporter read from Jira before it looks up the suggestion; otherwise 403 MSG08. AC-010.4: no suggested solution, an earlier answer or a lost write gives 409 MSG06 and records nothing. AC-010.5: `canAnswerFromPanel` needs a posted comment, no answer and the Reporter; the panel service adds the question before the linked check. AC-010.6, AC-010.7: `record` runs the answer-page path and the endpoint returns MSG82 or MSG83 |
| Completeness | pass | AC-010.1 and AC-010.2 are marked replaced in the spec (STORY-017), so they need no test here. All other criteria are covered |
| Correctness | pass | `lockForAnswer` locks the unanswered, waiting row, `recordAnswer` is conditional and its count is checked (BUG-518). A panel answer expires both tokens in the same transaction. Jira calls run outside the transaction |
| Integration | pass | `POST /api/v1/jira-app/issues/{issueKey}/suggestion-answer` matches the interface contract. It requires the JIRA_APP role and accepts only `SOLVED` or `NOT_SOLVED`. A failed question lookup does not break the panel |

## Traceability
`sdd.ts trace tracker STORY-010`: AC-010.3 to AC-010.7 each have a test in `IssueAnswerServiceImplTest`. The command
reports 5/7 because it still counts the replaced AC-010.1 and AC-010.2. The controller tests are in
`JiraAppPanelAnswerTest`, outside this module's paths.

## Issues
None that breaks a criterion.

1. Informational, spec gap: AC-010.5 shows the question while there is a comment and no answer, whatever the issue's
   outcome or Jira status (`IssueAnswerServiceImpl.canAnswerFromPanel`). After T-Solve hands the issue over or the issue
   is Done, the Reporter can still see the question, and a click gives 409 MSG06. The code follows the spec. Suggested
   change: add "and the issue is waiting for the Reporter and not Done" to AC-010.5.
2. Informational, test depth: the lock is tested with mocks only. No integration test runs two answers in parallel.

## Test Report
See `task-13-suggestion-answer-test-report.md`.
