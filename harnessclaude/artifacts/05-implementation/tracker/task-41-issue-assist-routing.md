# Task 41: Route a stored suggestion: Simple comment or Complex hand-over

**Module:** tracker
**Assignee:** Đặng Tấn Bình (KAN-543)
**Status:** evaluating
**Iteration:** 3

---

## Session 2026-12-14

### Working on: issue-assist-routing
- `IssueAssistRouting.route(suggestionId)`: row already routed (outcome set) or commented → nothing; no suggestion
  and no classification → nothing; SIMPLE (or null with a suggestion, E121) and not asked first →
  `IssueAssistPorts.postAutomaticComment`; ASSIST_OFF → `recorder.record(NO_SUGGESTION)`, no hand-over;
  BELOW_THRESHOLD → `handOver(NO_SUGGESTION, COMPLEX_BELOW_THRESHOLD)` (outcome and event in one record, instead of
  the design's two steps); other reasons → `handOver(HANDED_TO_PERSON, COMPLEX_<REASON>)`.
- An issue asked first is never posted, even if stored SIMPLE; a stored ASSIST_OFF wins over asked first (triage T4).
  A Complex row with no reason hands over with cause `COMPLEX`.
- Job: `suggest` now returns whether it stored; the job routes every stored row (fresh or rerun), so the
  posting decision lives only in routing. The job no longer uses `SuggestionCommentService` (retired in Task 43).
- Until Task 43 registers `AutomaticCommentPoster`, a Simple issue gets no comment (logged) — the tasks ship in
  one PR.
- Tests: `IssueAssistRoutingTest` (new); `SuggestionJobServiceImplTest` moved from the comment mock to routing.
- Commit: default@47ba215e.

### Verification
- No local `mvn` (user, 14/12): left to the PR's GitHub CI.

### Blockers
none

### Next up
Task 42: answer-tokens
