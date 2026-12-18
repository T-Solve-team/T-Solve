# Task 45: Answer API: the Not solved reason

**Module:** tracker
**Assignee:** Đặng Tấn Bình (KAN-543)
**Status:** evaluating
**Iteration:** 3

---

## Session 2026-12-14

### Working on: answer-reason
- `POST /api/v1/issue-answers/{token}/reason` `{text}` → 204 (OpenAPI + generated client).
- `IssueAnswerServiceImpl.reason`: token must be NOT_SOLVED and already used (else 409), `reason_at` null (else
  409); `oneLine`: strip, newlines → one space, 1..500 else 400 MSG01/MSG02; one transaction:
  `markReasonGiven` + ANSWERED (`REPORTER_REASON`, text, actor REPORTER, dedupe `reporter-reason`); then the comment
  `Reporter's reason (via T-Solve): "<text>"`, customer-visible on `service_desk`.
- Posting is idempotent without a new column: a comment with the prefix found by `findComment` is never posted again;
  `finish` (the follow-up job) posts a stored reason still missing (text read back from the timeline).
- Jira unavailable → reason kept, follow-up queued; Jira refuses → logged with the status only.
- Tests: `IssueAnswerReasonTest` (new), `IssueAnswerControllerTest` (+3).
- Commit: default@123a495a.

### Verification
- No local `mvn` (user, 14/12): left to the PR's GitHub CI. `npm run generate:api` regenerated the client.

### Blockers
none

### Next up
Task 47: issue-reopen-recorded (Task 46 waits for the fe-foundation PUBLIC route kind)
