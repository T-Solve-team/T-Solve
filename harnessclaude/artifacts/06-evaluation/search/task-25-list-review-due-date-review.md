---
module: search
feature: list-review-due-date
task: 25
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 1
currentIteration: 2
---

# Review: search — Task 25: Ticket List review due date

## Summary
PR #342 (squash eb4e9b4c) makes the Ticket List return `reviewDueDate`. The current code matches AC-006.7: `SearchTicket` reads `review_due_date` only while the ticket is `PENDING_REVIEW` or `CHANGES_REQUESTED`, the mapper returns its start in Asia/Ho_Chi_Minh, and the `reviewDueDate` sort key sorts by it, then by the id tie-breaker. Every layer has a test named with AC-006.7 and BUG-401. Verdict pass. Maven was not run (no Docker); CI of PR #342 passed and main CI is green at 03ec8469.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `SearchTicket.java:23-24`: `case when t.status in ('PENDING_REVIEW','CHANGES_REQUESTED') then t.review_due_date end`, so null in any other status and null without a date. `TicketSummaryMapper.startOfDay` returns `date.atStartOfDay(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant()` and null for null. This is the same conversion the Review Queue uses (`TicketReviewReadServiceImpl.dueAt`, `REVIEW_ZONE`), so both screens show the same moment. `TicketListServiceImpl` `SORT_KEYS` maps `reviewDueDate` to `reviewDueDate` (`:46-47`); the old `continue` skip is gone; the `id desc` tie-breaker is always appended (`:129`). |
| Completeness | pass | Value, status gating and sort all implemented. |
| Correctness | pass | `TicketSummaryMapperTest.mapsTheReviewDueDateToItsStartInVietnam_AC_006_7_BUG_401` (2026-11-26 becomes `2026-11-25T17:00:00Z`); `TicketListServiceImplTest.sortsByReviewDueDateThenId_AC_006_7_BUG_401` plus the parameterised sort cases; `TicketListRepositoryIT.returnsAndSortsTheReviewDueDateOnlyWhileInReview_AC_006_7_BUG_401` (a Published ticket keeps the column but returns null; order `HR-1, HR-3, IT-2, IT-1`). CI passed. |
| Integration | pass | Contract field `reviewDueDate` (Instant) already existed in `TicketSummaryResponse`; only the value changed. The new column is read inside the existing `@Subselect` with `@Synchronize({"ticket",…})`, so no extra query and no N+1. Visibility rules are untouched. |

## Traceability
Output of `bun harnessclaude/hooks/sdd.ts trace search STORY-006`:
```
✓ AC-006.7  …/list/service/impl/TicketListServiceImplTest.java, …/list/mapper/TicketSummaryMapperTest.java, …/list/controller/TicketListControllerTest.java
trace search (STORY-006): 14/14 acceptance criteria have a test
```

## Issues
None blocking. Non-blocking:
1. The IT's ascending order puts null `reviewDueDate` rows last (`IT-2, IT-1`). That is PostgreSQL's default for `ASC` and not stated in AC-006.7 ("sort by that value, then by the tie-breaker"). With `desc`, PostgreSQL puts nulls first, so a Project Manager sorting descending sees non-review rows before the dated ones. The spec is silent; see assumptions. No test covers the `desc` direction against the database.

## Assumptions made
- The spec does not say where null `reviewDueDate` rows sort. I treated the database default (nulls last on ascending, first on descending) as acceptable and did not fail on it. If the product wants nulls always last, the spec needs a line and the sort needs `NULLS LAST`.
- Since the redesign, the Ticket List shows only searchable Solutions (Published, Needs update), so `reviewDueDate` is mostly null there today. AC-006.7 still states the rule, and the code follows it, so I judged the code against the spec as written.

## Test Report
See `task-25-list-review-due-date-test-report.md`. Not run locally (Testcontainers); CI evidence only.
