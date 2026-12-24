# Task 50: Publish "issue closed" and "issue reopened" for every move into or out of Done

**Module:** tracker
**Assignee:** Đặng Nhật Minh (KAN-587)
**Status:** evaluating
**Iteration:** 3

---

## Session 2026-12-22

### Working on: jira-done-events
- Spec: AC-019.6 changed, AC-019.7 new (approved 19/12 as `9d234b8a`; brought onto `main` and re-approved 22/12).
- `IssueStatusChangesImpl`: `movedIntoDone` always publishes `IssueClosedEvent(key, CLOSED_IN_JIRA, null)`, also with no
  suggestion row or after a failed token expiry; `movedOutOfDone` publishes `IssueReopenedEvent(key, false)` when
  AC-019.2 does not apply. Both in a transaction; a publish failure is logged and never reaches the webhook.
- `IssueOutcome.CLOSED_IN_JIRA` is an event value only. Triage's `outcomeFilter` refuses it (400 MSG06, triage
  AC-009.6), as a quick change on `IssueAssistServiceImpl` and its test.
- Listeners unchanged: triage's update is idempotent, ticket-repository counts only SOLVED_AUTOMATICALLY.
- Commit: default@33fe061a.
- Code written by Codex, reviewed by Claude.
- `sdd.ts trace tracker STORY-019`: 4/4.

### Verification
- `mvn spotless:apply` run locally. Tests are left to the PR's GitHub CI.

### Blockers
none
