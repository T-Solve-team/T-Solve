---
module: tracker
feature: suggestion-search-shape
task: 38
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
iteration: 3
---

# Review: tracker — Task 38: The suggestion job stores the new shape

## Summary
Independent evaluation of KAN-543 (PR #556, squash commit 99e295df on main) against `artifacts/03-modules/tracker/spec.md`. The edge rows come from `04-plans/tracker/iteration-3/design.md`. I judged from the spec, the diff, the tests and CI only. `IssueSuggestion` gains the TP1 fields and keeps the two-argument constructor. The new enums `SuggestionClassification` and `ComplexReason` and the record `PossibleDuplicate` are added. `SuggestionSearch` gains a default five-argument `suggest` that calls the old one. The job calls it with the issue key and `asked_before`. `fillSuggestion` stores the sources, the solution, Confidence, best Ticket id/scope, classification, reason and duplicate key/similarity, and only while neither a suggestion nor a classification is stored (AC-011.4, AC-011.7). A classification with no solution is stored (AC-011.5). A null classification with a solution is SIMPLE (E121), or COMPLEX/ASKED_BEFORE for an asked-first issue. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-011.3/011.4/011.5/011.7 hold: `SuggestionJobServiceImpl.suggest` stores every field and changes no other column. The rerun path routes a stored row without asking search (`doesNotAskSearchAgainWhenAClassificationIsStored_AC_011_7`). `IssueClosedEvent.bestTicketId` is filled from the stored `best_ticket_id` (Task 44) |
| Completeness | pass | STORY-011 12/12. The new-shape tests are `storesEveryFieldOfTheNewShapeAndRoutesIt_AC_011_4_AC_016_2`, `storesAClassificationWithNoSuggestionAndRoutesIt_AC_011_5_AC_016_2`, `storesTheSourcesAndTheSuggestedSolutionAsSimpleWithNoClassification_AC_011_4_E121`, `theDefaultFiveArgumentSuggestCallsTheOldOne_AC_011_8`, and IT `storesEveryFieldOfTheNewShapeOnce_AC_011_4_AC_011_7` |
| Correctness | pass | CI green. Confidence and similarity are rounded to NUMERIC(4,3) |
| Integration | pass | No triage file edited. The default method keeps triage's current `SuggestionSearch` implementation compiling (TP1) |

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
CI run 49369981732: every backend job passed (unit 5003/0, IT shards 37 + 31 + 438 + 1067 / 0 failures, spotless clean), and frontend and gitleaks passed. See `task-38-suggestion-search-shape-test-report.md`.
