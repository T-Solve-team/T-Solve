---
module: tracker
feature: issue-reassign
task: 28
verdict: pass
attempt: 2
date: 2026-12-13
reviewer: harnessclaude-reviewer
iteration: 2
---

# Review: tracker — Task 28: A Project Manager reassigns the Resolver

## Summary
This is the final independent evaluation of iteration 2 (KAN-544) against the current code (origin/main 69b25102). It includes the later fixes #525 and #528–#534. The earlier per-PR verdicts were not copied: I re-read the code against spec.md and re-ran the tests. The endpoint and the service meet AC-021.3, AC-021.4 and AC-021.5. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `PUT /api/v1/issue-assist/{issueKey}/resolver` (IssueAssistResolverController.java:35-53) returns 204. `reassign` (IssueAssistActionsImpl.java:89-149) checks that the caller is a PM and the target is a Resolver of the Project before any Jira call (403 MSG08, nothing stored). It sets the Jira assignee and records REASSIGNED with the actor, the new and the previous Resolver. If Jira refuses, the new Resolver is still recorded, ACTION_FAILED is added and the PMs are told (AC-021.5, decided 11/12). A 503 returns 503 with nothing stored |
| Completeness | pass | Rows 74 and 75 and the 401 with no session are covered in IssueAssistResolverControllerTest |
| Correctness | pass | Every test of this task passes on the current code (see the test report); spotless is clean |
| Integration | pass | The spec's 'Exposed by this module' row exists (change log 2026-12-09); the OpenAPI path and the generated client `reassignIssueResolver` are present. generate:api was not re-run here (no node_modules in the worktree) |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-018 STORY-020 STORY-021`: **18/18 acceptance criteria have a test**. Spurious ids found in tests but not in the spec: AC-001.72, AC-002.13, AC-002.16, AC-010.13 (outside these tasks).

This task:
```
✓ AC-021.3 / AC-021.4  IssueAssistReassignTest, IssueAssistResolverControllerTest
✓ AC-021.5  IssueAssistReassignTest, IssueAssistResolverControllerTest
```

## Issues
280

## Assumptions made
- 204 on a Jira refusal is accepted under AC-021.5; the spec gives no error code for that case.
- I relied on the PR CI 'generate:api leaves no diff' check rather than re-running it locally.

## Test Report
Full tracker run on origin/main 69b25102: surefire 586/586 and failsafe 586/586 pass, spotless:check clean, IssueAssistNotificationBridgeTest 9/9. Details are in the test report. See `task-28-issue-reassign-test-report.md`.
