---
module: search
feature: collapse-duplicate-solutions
task: 24
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 1
currentIteration: 2
---

# Review: search — Task 24: One result per Solution

## Summary
PR #343 (squash 05cd71fb) makes `TicketRankingRepository.semantic` and `keyword` return one ticket per Solution. The current code in `backend/src/main/java/vn/tsolve/search/query/repository/TicketRankingRepository.java` still has the change, with the later Solution-scope visibility filter added around it. It matches AC-007.1 and AC-007.2. Suggestions (AC-009.1) go through the same repository. Verdict pass. I did not run the integration tests (no Docker); CI of PR #343 passed and main CI is green at 03ec8469.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `SELECT DISTINCT ON (t.symptoms, t.root_cause, t.resolution_steps, t.workaround, t.scope)` (`:20-21`) inside a subquery ordered by the Solution columns first, then the ranking order (`:78-79`, `:104-105`), keeps the first copy in the ranking order. `DISTINCT ON` expressions match the leftmost `ORDER BY` items, as Postgres requires. The outer query re-sorts by `distance, internal_id` (semantic) or `resolvedDate DESC NULLS LAST, internal_id DESC` (keyword), which are the orders of AC-007.1 and AC-007.2. NULL sections compare equal under `DISTINCT`, so a missing Workaround does not hide a duplicate. Filters (visibility, similarity, keyword) run in the same subquery, so the surviving copy is one the caller may see. |
| Completeness | pass | Count query counts `SELECT DISTINCT <5 columns>` under the same `FILTERS`, `SIMILARITY` and `KEYWORD` (`:80-81`, `:106`), so `Total N` matches the rows. Both ranking paths covered. |
| Correctness | pass | `TicketRankingRepositoryIT` has `showsOneTicketPerSolutionAndCountsIt_AC_007_1_BUG_372` (total 3, page 1 `BEST, WEAKER`, page 2 `UNDATED`) and `keywordFallbackShowsOneTicketPerSolution_AC_007_2_BUG_372` (total 5, order `NO-VECTOR, LOW, WEAKER, TIED, UNDATED`; `TIED` survives because it has the higher id under `ticket_id DESC`). Both agree with the spec's "first copy in this order". CI passed. |
| Integration | pass | The suggestion path (AC-009.1) uses the same repository methods, so it follows. Response shape (`RankedRow`) is unchanged. No tenant leak: the visibility `WHERE` runs before `DISTINCT ON`. |

## Traceability
Output of `bun harnessclaude/hooks/sdd.ts trace search STORY-007 STORY-009`:
```
✓ AC-007.1  …/query/service/impl/TicketRankingServiceImplTest.java
✓ AC-007.2  …/query/service/impl/TicketRankingServiceImplTest.java
✓ AC-007.3 … AC-007.4, AC-007.6 … AC-007.9, AC-009.1 … AC-009.5
✗ AC-007.5  ambiguous: …/TicketRankingRepositoryIT.java (also ticket-repository)
trace search (STORY-007, STORY-009): 13/14 acceptance criteria have a test
```
The task covers AC-007.1 and AC-007.2 only; both have tests. The AC-007.5 mark is a trace tooling ambiguity (another module's spec has the same id; the test `returnsResolvedAtAsStartOfVietnamDayOrNull_AC_007_5` exists in the IT). It is not covered by this task.

## Issues
None blocking. Non-blocking:
1. `TicketRankingRepositoryIT` makes duplicates by changing only `root_cause`. No test varies `symptoms`, `resolution_steps`, `workaround` or `scope` alone, and none checks NULL-equals-NULL for a missing Workaround. A regression that dropped one of the five columns from `SOLUTION` would pass. Suggested fix: one parameterised test that changes each column in turn.
2. No test applies the collapse to the suggestions endpoint end to end (`TicketSuggestionServiceImplTest` is a unit test). The behaviour follows from the shared repository, so the risk is low.
3. `DISTINCT ON` over five long text columns sorts on text; fine for the current data size, and the `ponytail:` comment above the queries already notes no index exists. Revisit if the table grows.

## Assumptions made
- "Scope" in the AC (identical Symptoms, Root cause, Resolution steps, Workaround and Scope) is the legacy `t.scope` text field (a Solution section), not `t.solution_scope` (visibility). The code does the same. Two copies with the same five sections but different `solution_scope` collapse to the first one the caller may see.
- I judged the current code, which has the Solution-scope visibility clause from the redesign; the collapse still sits after that filter.

## Test Report
See `task-24-collapse-duplicate-solutions-test-report.md`. Not run locally (Testcontainers); CI evidence only.
