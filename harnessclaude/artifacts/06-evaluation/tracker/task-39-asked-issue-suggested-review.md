---
module: tracker
feature: asked-issue-suggested
task: 39
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
iteration: 3
---

# Review: tracker — Task 39: Issues from Ask T-Solve are suggested too

## Summary
Independent evaluation of KAN-543 (PR #556, squash commit 99e295df on main) against `artifacts/03-modules/tracker/spec.md`. The edge rows come from `04-plans/tracker/iteration-3/design.md`. I judged from the spec, the diff, the tests and CI only. The early return for `tsolve-asked` in `IssueCreatedServiceImpl` is removed. The row is stored with `asked_before = true` and gets one suggestion job like any other issue. The job passes `askedBefore` true to `SuggestionSearch.suggest`, and routing never posts for such an issue, even when it is stored SIMPLE (AC-011.8, AC-016.2). `tsolve-chatbot` and unlabelled issues are unchanged. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-011.8 is met end to end: store, job, `askedBefore` passed, no Automatic comment, hand-over HANDED_TO_PERSON with cause COMPLEX_ASKED_BEFORE |
| Completeness | pass | `storesAnIssueCreatedFromAskTsolveWithTheFlagAndEnqueuesOneJob_AC_011_8`, `storesTheFlagFalseForAChatbotOrUnlabelledIssue_AC_011_8`, `passesAskedBeforeFromTheRow_AC_011_8`, `storesAnAskedIssueWithNoClassificationAsComplexAskedBefore_AC_011_8`, `neverPostsForAnIssueAskedFirstEvenWhenStoredSimple_AC_011_8`. The existing AC-003.x tests stay green |
| Correctness | pass | CI green |
| Integration | pass | jira-app's Ask T-Solve label is read as before. Triage receives `askedBefore` through the five-argument method |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-011`:
```
trace tracker (STORY-011): 12/12 acceptance criteria have a test
  ✓ AC-011.1  IssueCreatedServiceImplTest, SuggestionJobQueueSelectionTest, WorkerSuggestionJobQueueTest, JiraAppEventControllerTest, SuggestionResultRepositoryIT, …
  ✓ AC-011.2  IssueCreatedServiceImplTest, …
  ✓ AC-011.3  SuggestionJobHandlerTest, SuggestionJobServiceImplTest
  ✓ AC-011.4  SuggestionJobServiceImplTest, SuggestionResultRepositoryIT, …
  ✓ AC-011.5  IssueAssistRoutingTest, SuggestionJobServiceImplTest, SuggestionResultRepositoryIT
  ✓ AC-011.6  IssueAssistRoutingTest, SuggestionJobHandlerTest, SuggestionJobServiceImplTest
  ✓ AC-011.7  IssueAssistRoutingTest, SuggestionJobServiceImplTest, SuggestionResultRepositoryIT
  ✓ AC-011.8  IssueAssistRoutingTest, IssueCreatedServiceImplTest, SuggestionJobServiceImplTest
  ✓ AC-011.9  InProcessSuggestionJobQueueTest, SuggestionJobQueueSelectionTest
  ✓ AC-011.10 SuggestionJobQueueSelectionTest, WebSuggestionJobQueueTest
  ✓ AC-011.11 WebSuggestionJobQueueTest
  ✓ AC-011.12 ReporterEmailReaderTest, SuggestionJobServiceImplTest, JiraClientUserEmailTest, SuggestionResultRepositoryIT
```
Ids in tests but not in the spec (outside these tasks): AC-001.72, AC-002.13, AC-002.16, AC-005.11, AC-010.13, AC-022.5, AC-022.7.

## Issues
None.

## Assumptions made
- Test evidence is the CI of PR #556 (the project rule forbids a local Maven build). The code of these files is the same on the evaluated checkout as in 99e295df.
- Coverage: the spec sets no threshold. CI publishes none, so none is reported here. The developer's commit message claims 98% instruction and 100% branch unit coverage of the changed lines; I did not verify this. Open judgment call: is that acceptable without a measured report?
- Task 46 (web answer page) is out of scope. The page parts of AC-017.3 and AC-017.4 ("the answer page SHALL show …") are judged only as far as the API supports them.

## Test Report
CI run 49369981732: every backend job passed (unit 5003/0, IT shards 37 + 31 + 438 + 1067 / 0 failures, spotless clean), and frontend and gitleaks passed. See `task-39-asked-issue-suggested-test-report.md`.
