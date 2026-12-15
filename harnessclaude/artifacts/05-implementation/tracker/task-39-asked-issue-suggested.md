# Task 39: Issues from Ask T-Solve are suggested too

**Module:** tracker
**Assignee:** Đặng Tấn Bình (KAN-543)
**Status:** evaluating
**Iteration:** 3

---

## Session 2026-12-14

### Working on: asked-issue-suggested
- `IssueCreatedServiceImpl`: the early return for `tsolve-asked` is gone; the row is stored with
  `asked_before = true` (new `SuggestionResult` constructor) and the job is queued like any other (AC-011.8).
- The user asked why an issue asked first is searched at all (14/12); answer: no AI reply is posted, the search only
  feeds the hand-over to a Resolver, duplicate detection, the Knowledge gap signal and jira-app's "Asked T-Solve
  first" (KAN-554, reads ASKED_BEFORE). The user chose to keep the spec.
- **Deviation (order fix, user 14/12):** until triage's KAN-538 Task 7, the job stores a suggestion with no
  classification for an issue asked first as COMPLEX / ASKED_BEFORE (not SIMPLE), and posts a comment only for a
  SIMPLE issue not asked first — also on a rerun of a stored suggestion. Without this, Task 39 before Task 41 would
  have posted MSG80 on issues from Ask T-Solve.
- `HttpMetricsLabelIT` (platform): comment only — the label no longer skips the database.
- Tests: `IssueCreatedServiceImplTest` (old "stores nothing" test replaced, +1),
  `SuggestionJobServiceImplTest` (+3).
- Commit: default@9759310c.

### Verification
- No local `mvn` (user, 14/12): left to the PR's GitHub CI.

### Blockers
none

### Next up
Task 40: reporter-email
