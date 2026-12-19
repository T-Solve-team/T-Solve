---
module: tracker
feature: issue-answer-storage
task: 37
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
iteration: 3
---

# Review: tracker — Task 37: Answer and reporter storage

## Summary
Independent evaluation of KAN-543 (PR #556, squash commit 99e295df on main) against `artifacts/03-modules/tracker/spec.md`. The edge rows come from `04-plans/tracker/iteration-3/design.md`. I judged from the spec, the diff, the tests and CI only. Changeset 087 (renumbered from the planned 084) adds `asked_before`, `reporter_email`, `best_ticket_scope`, `answered_at` and `reason_at` to `suggestion_result`, the lower-case email index, and `issue_answer_token`. That table holds a SHA-256 hash only, a unique hash, one pair per suggestion, kind CHECK SOLVED/NOT_SOLVED, and ON DELETE CASCADE. `SuggestionResult` maps the new columns read-only. `IssueAnswerToken` changes `used_at`/`expired_at` only through conditional updates. `SuggestionResultRepository` gains conditional updates for the answer (`reporter_answer is null`), the reason (`reason_at is null`) and the email (`reporter_email is null`). `AnswerKind` maps Solved/Not solved to the YES/NO values that dashboard-audit and triage already read. This matches the storage parts of AC-011.8, AC-011.12, AC-017.1–017.5. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Columns, table, constraints and conditional updates match the stored shape the spec needs (AC-011.12 email, AC-017.5 hashes only, AC-017.1/017.2 answer and time, AC-017.3 one reason). The changeset keeps stored YES/NO answers (`changeset087KeepsStoredYesAndNoAnswersAndAddsTheNewColumns_AC_017_1`) |
| Completeness | pass | Every criterion of STORY-011 and STORY-017 has a test (trace 18/18). The storage-specific tests: IssueAnswerTokenRepositoryIT (5) and the 087 cases of SuggestionResultRepositoryIT |
| Correctness | pass | CI green (unit 5003/0, ITs 1573/0, spotless clean). No CRITICAL finding in this task's code |
| Integration | pass | `reporter_answer` stays YES/NO, so dashboard-audit DA4 and triage `SuggestionResultRecord` are unaffected. ReviewStorageIT leaves 087 out of its pre-UUID schema as it does 075 |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-017 STORY-011`:
```
trace tracker (STORY-017, STORY-011): 18/18 acceptance criteria have a test
  ✓ AC-011.1 … AC-011.12 (12/12; AC-011.4/011.5/011.7/011.12 in SuggestionJobServiceImplTest and SuggestionResultRepositoryIT)
  ✓ AC-017.1  IssueAnswerServiceImplTest, IssueAnswerControllerTest, SuggestionResultRepositoryIT
  ✓ AC-017.2  IssueAnswerServiceImplTest
  ✓ AC-017.3  IssueAnswerReasonTest, IssueAnswerControllerTest, SuggestionResultRepositoryIT
  ✓ AC-017.4  IssueAnswerServiceImplTest, IssueAnswerControllerTest, SuggestionResultRepositoryIT
  ✓ AC-017.5  AnswerTokensTest, IssueAnswerServiceImplTest, IssueAnswerControllerTest, IssueAnswerTokenRepositoryIT
  ✓ AC-017.6  IssueAnswerServiceImplTest
```
Ids in tests but not in the spec (outside these tasks): AC-001.72, AC-002.13, AC-002.16, AC-005.11, AC-010.13, AC-022.5, AC-022.7.

## Issues
None blocking.

- Informational: the race in edge row 109 is in the claim logic of Task 42 (see the Task 42 review), not in these conditional updates.

## Assumptions made
- Test evidence is the CI of PR #556 (the project rule forbids a local Maven build). The code of these files is the same on the evaluated checkout as in 99e295df.
- Coverage: the spec sets no threshold. CI publishes none, so none is reported here. The developer's commit message claims 98% instruction and 100% branch unit coverage of the changed lines; I did not verify this. Open judgment call: is that acceptable without a measured report?
- Task 46 (web answer page) is out of scope. The page parts of AC-017.3 and AC-017.4 ("the answer page SHALL show …") are judged only as far as the API supports them.

## Test Report
CI run 49369981732: every backend job passed (unit 5003/0, IT shards 37 + 31 + 438 + 1067 / 0 failures, spotless clean), and frontend and gitleaks passed. See `task-37-issue-answer-storage-test-report.md`.
