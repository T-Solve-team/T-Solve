# Task 38: The suggestion job stores the new shape

**Module:** tracker
**Assignee:** Đặng Tấn Bình (KAN-543)
**Status:** evaluating
**Iteration:** 3

---

## Session 2026-12-14

### Working on: suggestion-search-shape
- `IssueSuggestion` gains confidence, bestTicketId, bestTicketScope, classification, complexReason,
  possibleDuplicate; the two-argument constructor stays for triage's `SuggestionGenerator`. New
  `SuggestionClassification`, `ComplexReason`, `PossibleDuplicate`.
- `SuggestionSearch`: default five-argument `suggest` → the three-argument one (no triage file edited).
- `SuggestionResultRepository.fillSuggestion` writes every field, only while neither a suggestion nor a
  classification is stored; the old three-argument form is a default method (existing ITs unchanged).
- Job: passes issue key and `asked_before`; a null classification with a suggestion is stored as `SIMPLE` (E121,
  logged at INFO); a COMPLEX classification with no suggestion is stored and posts nothing (AC-011.5); a row that
  already has a classification but no suggestion is not searched again (AC-011.7).
- Decimal columns are rounded to three places (`NUMERIC(4,3)`).
- Posting still goes through `SuggestionCommentService` for a stored suggestion; Task 41 replaces it with routing.
- Tests: `SuggestionJobServiceImplTest` (moved to the five-argument call and the full fill; +6),
  `SuggestionResultRepositoryIT` (+2).
- Commit: default@e3857f0e.

### Verification
- No local `mvn` (user, 14/12): left to the PR's GitHub CI.

### Blockers
none

### Next up
Task 39: asked-issue-suggested
