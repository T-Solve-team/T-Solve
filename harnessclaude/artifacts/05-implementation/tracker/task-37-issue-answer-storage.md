# Task 37: Answer and reporter storage

**Module:** tracker
**Assignee:** Đặng Tấn Bình (KAN-543)
**Status:** evaluating
**Iteration:** 3

---

## Session 2026-12-14

### Working on: issue-answer-storage
- Changeset `087-tracker-issue-answers.sql` (the plan's 084; 084 is skipped on `main` and 085/086 are taken, so
  the next free number). Included after 086 in `db.changelog-master.xml`.
- `issue_answer_token` key is `issue_answer_token_id`, not the design's `token_id`: tenant-table convention
  (platform AC-001.20, AC-001.23; `ConventionGuardIT`).
- `token_hash` is `VARCHAR(64)`, not `CHAR(64)`: Hibernate `ddl-auto: validate` maps a `String` to varchar; the hash
  is always 64 hex chars, so nothing changes in behaviour.
- `SuggestionResult` maps `reporter_answer`, `asked_before`, `reporter_email`, `best_ticket_scope`, `answered_at`,
  `reason_at` read-only. `AnswerKind` (SOLVED = `YES`, NOT_SOLVED = `NO`) is the one mapping to the stored values.
- `SuggestionResultRepository`: `recordAnswer`, `markReasonGiven`, `storeReporterEmail` (each only while null).
- `IssueAnswerTokenRepository`: `findByTokenHash`, `findBySuggestionId`, `claim`, `expireSiblings`,
  `expireAllUnused`, `deleteBySuggestion`.
- Tests: `IssueAnswerTokenRepositoryIT` (new), `SuggestionResultRepositoryIT` (+4: the 087 upgrade keeps YES/NO,
  answer once, reason once, email once).
- Commit: default@fa79229.

### Verification
- No local `mvn` (user, 14/12: the GitHub CI of the PR runs compile, tests and `spotless:check`; Docker is not
  running on this machine, so the ITs could not run here anyway).
- `bun harnessclaude/hooks/sdd.ts trace tracker STORY-017`: 4/6 — AC-017.2 and AC-017.6 are tested in Task 44.

### Blockers
none

### Next up
Task 38: suggestion-search-shape
