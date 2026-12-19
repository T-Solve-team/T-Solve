---
module: tracker
feature: reporter-email
task: 40
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
iteration: 3
---

# Review: tracker — Task 40: Store the Reporter's email; ReportedIssues for triage

## Summary
Independent evaluation of KAN-543 (PR #556, squash commit 99e295df on main) against `artifacts/03-modules/tracker/spec.md`. The edge rows come from `04-plans/tracker/iteration-3/design.md`. I judged from the spec, the diff, the tests and CI only. `JiraClient.userEmail` reads `GET /rest/api/3/user?accountId=` (`emailAddress`; blank, 403 or 404 → empty; 5xx → `JiraUnavailableException`). `ReporterEmailReader` runs before search only while `reporter_email` is null. It never throws, and it logs only the issue key and the outcome or exception class, never the email (AC-011.12, E122). `ReportedIssuesAdapter` in `vn.tsolve.integration` implements triage's `ReportedIssues` through the tracker's `IssueReporters` service: a case-insensitive match, empty for a blank email. The `read:email-address:jira` scope is already on main (manifest line 92), so no manifest change was needed. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-011.12 holds, including every failure path. The email is stored once (`storeReporterEmail … where reporter_email is null`) |
| Completeness | pass | ReporterEmailReaderTest (5), JiraClientUserEmailTest (8), ReportedIssuesAdapterTest (2), SuggestionJobServiceImplTest (email read before search / not again), and IT `storesTheReporterEmailOnceAndDefaultsAskedBeforeToFalse_AC_011_12` and `findsTheIssueKeysOfAReporterEmailIgnoringCase_AC_011_12` |
| Correctness | pass | CI green. The account id is passed as a URI template variable (encoded) |
| Integration | pass | The adapter goes through the `tracker.service.IssueReporters` interface, not the repository (AGENTS rule 2); interface contract `ReportedIssues.issueKeysReportedBy(email)` as in the spec |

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
CI run 49369981732: every backend job passed (unit 5003/0, IT shards 37 + 31 + 438 + 1067 / 0 failures, spotless clean), and frontend and gitleaks passed. See `task-40-reporter-email-test-report.md`.
