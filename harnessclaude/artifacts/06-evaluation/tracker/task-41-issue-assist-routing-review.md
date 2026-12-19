---
module: tracker
feature: issue-assist-routing
task: 41
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
iteration: 3
---

# Review: tracker — Task 41: Route a stored suggestion: Simple comment or Complex hand-over

## Summary
Independent evaluation of KAN-543 (PR #556, squash commit 99e295df on main) against `artifacts/03-modules/tracker/spec.md`. The edge rows come from `04-plans/tracker/iteration-3/design.md`. I judged from the spec, the diff, the tests and CI only. `IssueAssistRouting.route` replaces the direct MSG80 post. SIMPLE (or null classification with a suggestion) and not asked first → `IssueAssistPorts.postAutomaticComment`. COMPLEX ASSIST_OFF → outcome NO_SUGGESTION, no hand-over. BELOW_THRESHOLD → hand-over with NO_SUGGESTION. ASKED_BEFORE, RESTRICTED_SOURCE, POSSIBLE_DUPLICATE or an unknown reason → hand-over with HANDED_TO_PERSON. A row with an outcome or a comment is not routed again. A hand-over `JiraUnavailableException` fails the job for a retry. This matches AC-016.2 and edge row 120. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-016.1 (routing part) and AC-016.2 hold. ASSIST_OFF is checked before ASKED_BEFORE |
| Completeness | pass | IssueAssistRoutingTest (14) covers every branch: `handsEveryOtherComplexIssueToAResolverWithItsOutcome_AC_016_2_E120`, `recordsNoSuggestionWithoutAHandOverWhenAssistIsOff_AC_016_2`, `failsTheJobWhenTheHandOverCannotReachJira_AC_011_6`, `doesNothingForARowAlreadyRoutedOrCommented_AC_012_4` |
| Correctness | pass | CI green |
| Integration | pass | Uses the iteration-2 `IssueHandover` and `IssueAssistRecorder` unchanged. Triage's dismiss path reaches the same poster through `IssueAssistPorts` |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-016`:
```
trace tracker (STORY-016): 6/6 acceptance criteria have a test
  ✓ AC-016.1  AssistIssuePropertyTest, AutomaticCommentPosterImplTest, AutomaticCommentTextTest, IssueAssistRoutingTest
  ✓ AC-016.2  IssueAssistRoutingTest, SuggestionJobServiceImplTest
  ✓ AC-016.3  AnswerTokensTest, AssistIssuePropertyTest, AutomaticCommentPosterImplTest, IssueAssistRecorderImplTest, SuggestionResultRepositoryIT
  ✓ AC-016.4  AutomaticCommentPosterImplTest, CountdownReminderTest
  ✓ AC-016.5  AutomaticCommentPosterImplTest
  ✓ AC-016.6  AutomaticCommentPosterImplTest
```
Ids in tests but not in the spec (outside these tasks): AC-001.72, AC-002.13, AC-002.16, AC-005.11, AC-010.13, AC-022.5, AC-022.7.

## Issues
None.

## Assumptions made
- Test evidence is the CI of PR #556 (the project rule forbids a local Maven build). The code of these files is the same on the evaluated checkout as in 99e295df.
- Coverage: the spec sets no threshold. CI publishes none, so none is reported here. The developer's commit message claims 98% instruction and 100% branch unit coverage of the changed lines; I did not verify this. Open judgment call: is that acceptable without a measured report?
- Task 46 (web answer page) is out of scope. The page parts of AC-017.3 and AC-017.4 ("the answer page SHALL show …") are judged only as far as the API supports them.

## Test Report
CI run 49369981732: every backend job passed (unit 5003/0, IT shards 37 + 31 + 438 + 1067 / 0 failures, spotless clean), and frontend and gitleaks passed. See `task-41-issue-assist-routing-test-report.md`.
