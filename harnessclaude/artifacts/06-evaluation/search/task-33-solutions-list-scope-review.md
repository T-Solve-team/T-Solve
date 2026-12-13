---
module: search
feature: solutions-list-scope
task: 33
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: search — Task 33: Ticket List and Feedback by Solution scope and version chain

## Summary
Judged the code now on `chore/KAN-503-search-evaluate` (= `main` at 03ec8469) against the current spec. Task code came
in with PR #461 (squash 94347910). The Ticket List shows Published and Needs update Solutions by Solution scope, and
tickets in other statuses only when the user wrote them or manages their Project; the Department must be `ACTIVE`.
The chain rule drops a ticket when a higher visible version exists and runs before the request filters. Feedback is
accepted only on a `PUBLISHED` ticket the user may use. Every covered criterion has a test; no Critical or High finding.
Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `TicketListSpecs.visible` (TicketListSpecs.java:20-44) = Department `ACTIVE` AND ((status in PUBLISHED/NEEDS_UPDATE AND usable by `solutionScope`: COMPANY / DEPARTMENT in `departmentIds` / PROJECT in `memberProjectIds`) OR (other status AND (`writerId` match OR Project in `managedProjectIds`))) — AC-006.1, AC-012.7. `latestVisibleVersion` (:46-58) is a `NOT EXISTS` of a same-`sourceTicketId` row with higher `version` that also satisfies `visible`; `TicketListServiceImpl.list` ANDs it before `filters` — AC-006.13, AC-006.14. Filters `projectId`, `scope`, `mine=true` (no writer id gives an empty page), `status`, `source`, keyword incl. description (AC-006.4). Bad `projectId`/`scope`/`mine` values give 400 MSG06 (`TicketListServiceImpl.list`; AC-006.9). Feedback: `TicketFeedbackServiceImpl.give` (:41-43) requires `PUBLISHED`, Department `ACTIVE`, `isUsable`; otherwise `NotFoundException("MSG04")` (AC-008.1, AC-008.3). |
| Completeness | pass | All 19 criteria of STORY-006 and STORY-008 have a test (trace 19/19). Rows carry `solutionScope`, `helpfulRate`, `ratingCount` (`SearchTicket` subselect, `TicketSummaryResponse`; AC-006.5). |
| Correctness | pass | CI of PR #461 passed; main CI green at 03ec8469. Tests assert real behaviour: `TicketListVersionChainIT` checks the total count with page size 1, that a status filter does not bring back v1 when a hidden-by-filter v2 exists, and that a chain with no visible version gives no row. Empty `IN` sets work in native and Criteria paths (ITs run with `Set.of()` scopes). |
| Integration | pass | Contract `TicketSummary` fields and the `getTickets` parameters match the spec; `TicketListController` keeps `@PreAuthorize` for TICKET_RESOLVER / PROJECT_MANAGER (AC-006.8). Feedback still publishes `TicketFeedbackChangedEvent` after the upsert only (STORY-014 unaffected). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace search STORY-006 STORY-008` — 19/19 acceptance criteria have a test.
AC-006.1 TicketListServiceImplTest, TicketListRepositoryIT · AC-006.4 TicketListServiceImplTest, TicketListRepositoryIT ·
AC-006.5 TicketSummaryMapperTest, TicketListControllerTest, TicketListRepositoryIT · AC-006.9 TicketListServiceImplTest,
TicketListControllerTest · AC-006.13 and AC-006.14 TicketListVersionChainIT · AC-008.1 and AC-008.3
TicketFeedbackServiceImplTest, TicketFeedbackControllerTest, TicketFeedbackRepositoryIT. No MISSING.

## Issues
No blocking issue. Observations for the developer:
1. Low — the "usable by Solution scope" rule now lives in four places: `TicketListSpecs.visible`
   (TicketListSpecs.java:24), `TicketRankingRepository.FILTERS` (:42), `SolutionRetrievalRepository.closestVisible`
   (:75) and `TicketFeedbackServiceImpl.isUsable` (:52). Each has a "keep in sync" comment and the design accepted this
   (Key Decisions, "Usable rule"). A cross-check test (same fixture through all four) would catch drift; not required by the spec.

## Test Report
See `task-33-solutions-list-scope-test-report.md`. No Docker here, so Maven/Testcontainers not run; CI evidence used.

## Assumptions made
- Chain key is `source_ticket_id` (design, "Version chain"; one Ticket ID per chain, ticket-repository D45); the spec says
  "linked by `replaces`", and the design treats both as the same set. Accepted as the design states it.
- Trace and CI evidence stand in for a local Maven run (no Docker).
