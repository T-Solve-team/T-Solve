# Task 43: Post the Automatic comment

**Module:** tracker
**Assignee:** Đặng Tấn Bình (KAN-543)
**Status:** evaluating
**Iteration:** 3

---

## Session 2026-12-14

### Working on: automatic-comment
- `AutomaticCommentPosterImpl` (the iteration-2 port, so triage's dismiss path now posts through
  `IssueAssistPorts`): row has id → nothing; no service account → nothing (logged, as the old MSG80 service);
  `tsolve.assist.commented` → adopt the comment found by prefix, store nothing else (AC-016.3, E117); else adopt a
  prefixed comment of a failed earlier run (E118) or issue tokens and post; then write `commented`, then one
  transaction: `markCommented` + recorder WAITING_FOR_REPORTER + COMMENTED (dedupe `commented`).
- Property read/write failures and Jira errors propagate (AC-016.5; the port's contract) — the job retries.
- `AutomaticCommentText` (WP18-5) on top of `Msg80.paragraphs(suggestion, reserved)`; MSG80's panel question is
  removed. `CommentRun` + `TicketTrackerClient.addLinkedComment` (ADF link marks); `addComment` and it share
  `postComment`.
- `AssistIssueProperty`: `State.commented` and `writeCommented` (merge, keeps `reminded`).
- **Deviation:** `SuggestionCommentService`, its impl and test are deleted (dead since Task 41; the poster replaces
  them).
- Tests: `AutomaticCommentPosterImplTest`, `AutomaticCommentTextTest`, `JiraClientLinkedCommentTest` (new),
  `Msg80Test` (no question).
- `sdd.ts trace tracker STORY-012 STORY-016`: 13/15 — AC-012.8, AC-012.9 "ambiguous" with the workspace module
  (same ids, module paths), as before this task.
- Commit: default@c83f7ec9.

### Verification
- No local `mvn` (user, 14/12): left to the PR's GitHub CI.

### Blockers
none

### Next up
Task 44: answer-open
