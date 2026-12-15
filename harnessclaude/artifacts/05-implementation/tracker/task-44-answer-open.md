# Task 44: Answer API: open a link

**Module:** tracker
**Assignee:** Đặng Tấn Bình (KAN-543)
**Status:** evaluating
**Iteration:** 3

---

## Session 2026-12-14

### Working on: answer-open
- `POST /api/v1/issue-answers/{token}` → `IssueAnswerView {issueKey, summary, answer, recorded, reasonAllowed}`
  (OpenAPI tag `issue-assist`; `npm run generate:api` run, generated client committed).
- `SecurityConfig`: POST on `/api/v1/issue-answers/*` and `/api/v1/issue-answers/*/reason` permitted and CSRF-ignored
  in the existing chain (**deviation**: not a separate stateless chain — the session filter only reads a cookie).
  The Workspace comes from the host (`TenantResolverFilter`), so another Workspace's token is 404 (E114).
- `IssueAnswerServiceImpl.answer`: design steps 1–6. The ANSWERED event (reason = the kind, actor REPORTER) is
  stored with the claim and the answer in one transaction; `finish` (also the follow-up job's entry) closes after
  Solved (`markSolvedAutomatically` + CLOSED + `IssueClosedEvent` in one transaction) or hands over after Not
  solved. Close failure: ACTION_FAILED (`SOLVED_NO_DONE_TRANSITION` / `SOLVED_CLOSE_REFUSED`, new texts in
  `IssueAssistReasons`), hand-over `SOLVED_CLOSE_FAILED`, Project Managers told (AC-017.6).
- `AnswerFollowUpQueue` (worker JobRunr, else web job queue, never throws) + `AnswerFollowUpJob`
  (`tracker.answer-follow-up`).
- `IssueAnswerException`: 404 / 503 / 409 MSG06, 400 MSG01/MSG02; no token in any message.
- **Deviation:** the security check is in `IssueAnswerControllerTest` (`@WebMvcTest` with `SecurityConfig`) instead of
  a separate `IssueAnswerSecurityIT`.
- `sdd.ts trace tracker STORY-017`: 6/6.
- Commit: default@5552fe56.

### Verification
- No local `mvn` (user, 14/12): left to the PR's GitHub CI. `npm run generate:api` regenerated the client.

### Blockers
none

### Next up
Task 45: answer-reason
