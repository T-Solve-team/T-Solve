---
module: tracker
feature: answer-reason
task: 45
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
iteration: 3
---

# Review: tracker — Task 45: Answer API: the Not solved reason

## Summary
Independent evaluation of KAN-543 (PR #556, squash commit 99e295df on main) against `artifacts/03-modules/tracker/spec.md`. The edge rows come from `04-plans/tracker/iteration-3/design.md`. I judged from the spec, the diff, the tests and CI only. `POST /api/v1/issue-answers/{token}/reason` → 204. It works only for a used NOT_SOLVED token and only once: the 409 check runs before the work, and `markReasonGiven … where reason_at is null` inside the transaction handles two at once. The text is stripped, joined into one line, 1–500 chars, else 400 MSG01/MSG02. It is stored as ANSWERED with reason REPORTER_REASON and the text, then posted as `Reporter's reason (via T-Solve): "…"` in a plain ADF text node (customer-visible on JSM). Jira down → the reason is kept and the follow-up job posts it, never twice (prefix check). The text is never logged (`IssueAnswerReason.toString` hidden). This meets AC-017.3, AC-021.7 and E115/E116. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-017.3 (backend part) and AC-021.7 hold. The page itself is Task 46, out of scope |
| Completeness | pass | IssueAnswerReasonTest (8) and IssueAnswerControllerTest (reason 204/400) |
| Correctness | pass | CI green |
| Integration | pass | OpenAPI `addIssueAnswerReason` matches. The recorder's CHECK allows text only on ANSWERED |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-017`:
```
trace tracker (STORY-017): 6/6 acceptance criteria have a test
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

- Informational: the public-endpoint `@PreAuthorize` and missing-security-IT notes of Task 44 apply to this endpoint too.

## Assumptions made
- Test evidence is the CI of PR #556 (the project rule forbids a local Maven build). The code of these files is the same on the evaluated checkout as in 99e295df.
- Coverage: the spec sets no threshold. CI publishes none, so none is reported here. The developer's commit message claims 98% instruction and 100% branch unit coverage of the changed lines; I did not verify this. Open judgment call: is that acceptable without a measured report?
- Task 46 (web answer page) is out of scope. The page parts of AC-017.3 and AC-017.4 ("the answer page SHALL show …") are judged only as far as the API supports them.

## Test Report
CI run 49369981732: every backend job passed (unit 5003/0, IT shards 37 + 31 + 438 + 1067 / 0 failures, spotless clean), and frontend and gitleaks passed. See `task-45-answer-reason-test-report.md`.
