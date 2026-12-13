---
module: search
feature: feedback-event-counts
task: 28
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: search — Task 28: Feedback event and counts for ticket-review

## Summary
Judged against the current code on `chore/KAN-503-search-evaluate` (squash 1886def1, PR #438). `TicketFeedbackServiceImpl.give` publishes `TicketFeedbackChangedEvent(ticket.getPublicId())` after the upsert and only on the success path (the NotFound for a missing, non-Published, inactive-Department or non-usable ticket is thrown before the upsert). `TicketFeedbackCountsImpl.since` runs one filtered-count query joined on `ticket.public_id`, rejects a null `ticketId` before touching the repository, and returns zero for an unknown ticket. No Feedback text is logged and the interface takes no user and returns no comment. All five criteria have named tests. Backend tests were not run here (no Docker); the PR CI run passed and main CI is green at 03ec8469.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-014.1: event published inside the `@Transactional` `give` after `feedback.upsert(...)`, carrying `public_id`; delivery after commit is proven by `TicketFeedbackEventIT` (listener `AFTER_COMMIT` sees nothing inside the transaction, one event per insert and per replacement, none on rollback). AC-014.2: all rejections throw before the upsert/publish (`TicketFeedbackServiceImpl.java` `give`). AC-014.3: `TicketFeedbackRepository.countByTicketPublicIdSince` uses `count(*) FILTER` for HELPFUL / NOT_HELPFUL, `t.public_id = :ticketId`, `updated_at > :since` or all when `since` is null (IT checks the strict boundary). AC-014.4: null id throws `IllegalArgumentException` with no repository call (unit test); unknown id and an internal id give 0/0 (IT). AC-014.5: `since(UUID, Instant)` returns `FeedbackCounts(long helpful, long notHelpful)`, no logger in the class. |
| Completeness | pass | 5/5 criteria traced to tests. Interface and record match the spec's Interface Contracts (`vn.tsolve.search.feedback.event`, `.service`). |
| Correctness | pass | Query is a single statement; the `CAST(:since AS timestamptz) IS NULL` guard avoids the untyped-null parameter problem; upsert sets `updated_at = now()` so a replaced Feedback counts as updated. CI green. |
| Integration | pass | Event record and `TicketFeedbackCounts` are the ports `ticket-review` D-R4 names. No listener exists yet on the `ticket-review` side; that is outside this task. |

## Traceability
```
  ✓ AC-014.1  backend/src/test/java/vn/tsolve/search/feedback/service/impl/TicketFeedbackServiceImplTest.java, backend/src/test/java/vn/tsolve/search/feedback/TicketFeedbackEventIT.java
  ✓ AC-014.2  backend/src/test/java/vn/tsolve/search/feedback/service/impl/TicketFeedbackServiceImplTest.java
  ✓ AC-014.3  backend/src/test/java/vn/tsolve/search/feedback/TicketFeedbackCountsIT.java
  ✓ AC-014.4  backend/src/test/java/vn/tsolve/search/feedback/service/impl/TicketFeedbackCountsImplTest.java, backend/src/test/java/vn/tsolve/search/feedback/TicketFeedbackCountsIT.java
  ✓ AC-014.5  backend/src/test/java/vn/tsolve/search/feedback/service/impl/TicketFeedbackCountsImplTest.java, backend/src/test/java/vn/tsolve/search/feedback/TicketFeedbackCountsIT.java
trace search (STORY-014): 5/5 acceptance criteria have a test
```

## Issues
None blocking.
- Note (Low, no action): the AC-014.5 "logs no Feedback text" test only checks captured output for the seeded comment; the real guarantee is that `TicketFeedbackCountsImpl` has no logger. Acceptable.

### Assumptions made
- "Delivered to listeners only after the transaction commits" (AC-014.1) is satisfied by publishing through `ApplicationEventPublisher` inside the transaction and by the event's contract that consumers use `@TransactionalEventListener(AFTER_COMMIT)`; the IT proves that behaviour with such a listener. A consumer that used a plain `@EventListener` would receive it before commit, which the spec leaves to the listener.

## Test Report
See `task-28-feedback-event-counts-test-report.md`. Backend: CI evidence only (PR #438 green, main green at 03ec8469).
