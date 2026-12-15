# Task 47: Record a reopen from Jira; expire tokens on Done

**Module:** tracker
**Assignee:** Đặng Tấn Bình (KAN-543)
**Status:** evaluating
**Iteration:** 3

---

## Session 2026-12-14

### Working on: issue-reopen-recorded
- `IssueStatusChanges` + `IssueStatusChangesImpl`: `movedIntoDone` → `AnswerTokens.expireAll`; `movedOutOfDone` →
  outcome SOLVED_AUTOMATICALLY / CLOSED_NO_RESPONSE, `closed_at` set, `at - closed_at ≤ Z` → REOPENED event (dedupe
  `reopened:<closed_at>`), then `finishReopen`: hand-over (REOPENED, `REOPENED_IN_JIRA`) and
  `IssueReopenedEvent(key, answer == SOLVED)` published in a transaction. Neither method throws.
- **Deviation:** the REOPENED event is recorded by the tracker itself before the hand-over (the hand-over's own
  HANDED_OVER event dedupes on its cause, which cannot carry `closed_at`). `finishReopen` runs only when that event
  exists, so the shared `AnswerFollowUpJob` (it now calls `finish` then `finishReopen`) never reopens an Issue
  whose follow-up was for an answer.
- Z: `tsolve.tracker.reopen-days: ${TRACKER_REOPEN_DAYS:7}` in `application.yml`, `TRACKER_REOPEN_DAYS=7` in
  `.env.example`; a negative value stops the start-up.
- jira-app `IssueUpdatedServiceImpl`: after recording the status, `movedIntoDone` on a real move into Done;
  `movedOutOfDone` when the issue is not Done and was recorded Done (no extra Jira read); errors logged only.
- Tests: `IssueStatusChangesImplTest` (new), `IssueUpdatedServiceImplTest` (+4).
- `sdd.ts trace tracker STORY-019`: 3/3.
- Tell Hải Anh (triage KAN-538): `IssueReopenedEvent` and `IssueClosedEvent.bestTicketId` are published now.
- Commit: default@330c36b7.

### Verification
- No local `mvn` (user, 14/12): left to the PR's GitHub CI.

### Blockers
none

### Next up
Task 46: answer-page — blocked on the fe-foundation PUBLIC route kind (Change Mode there first)
