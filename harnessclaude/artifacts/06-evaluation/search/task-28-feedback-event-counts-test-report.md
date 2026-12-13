# Test report: search — Task 28 feedback-event-counts (attempt 1)

Date: 2026-12-09 · Branch `chore/KAN-503-search-evaluate` (= origin/main 03ec8469) · Squash 1886def1 (PR #438)

## Executed here
- `bun harnessclaude/hooks/sdd.ts trace search STORY-014` → 5/5 acceptance criteria have a test.

## Not run locally (rule: no local tests; evidence is CI)
- Maven / Testcontainers (`TicketFeedbackEventIT`, `TicketFeedbackCountsIT`, `TicketFeedbackServiceImplTest`, `TicketFeedbackCountsImplTest`): no Docker in this environment, per the dispatch rules.

## CI evidence (tests verified on CI, not run locally)
- PR #438 CI passed (`mvn verify`: unit tests, Testcontainers ITs, spotless). Main CI is green at 03ec8469.

## Test inventory read
- `TicketFeedbackEventIT`: event only after commit, one per insert and replacement (AC-014.1); rollback discards event and row.
- `TicketFeedbackCountsIT`: strict `updated_at > since`, null = all, per-ticket isolation (AC-014.3); unknown public id and internal id give 0/0 (AC-014.4); no comment in the log (AC-014.5).
- `TicketFeedbackCountsImplTest`: null id throws, repository untouched (AC-014.4); the interface exposes only `since(UUID, Instant)` and `FeedbackCounts(helpful, notHelpful)` (AC-014.5).
- `TicketFeedbackServiceImplTest`: publish on success, none on rejection (AC-014.1, AC-014.2).

Coverage: not measured here.
