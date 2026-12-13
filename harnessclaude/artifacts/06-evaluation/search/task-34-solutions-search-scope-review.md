---
module: search
feature: solutions-search-scope
task: 34
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: search — Task 34: Search and suggestions by Solution scope, with Needs update

## Summary
Judged the code now on `chore/KAN-503-search-evaluate` (= `main` 03ec8469) against the current spec; code came in with
PR #462 (squash 8490dd9f). Search and suggestions rank only searchable tickets (status `PUBLISHED` or `NEEDS_UPDATE`,
Department `ACTIVE`, usable by Solution scope), with the new filters, the new result fields and the 400 rules. No Critical
or High finding; every covered criterion has a test. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `TicketRankingRepository.FILTERS` (:42-57): status in the two values, `d.status='ACTIVE'`, scope clause on `departmentIds` / `memberProjectIds`, then `departmentId`, `projectId`, `source`, `status`, `solutionScope`, `mine` (`NOT :mine OR t.writer_id = :writerId`, so no writer id gives no row), `resolvedFrom/To` (AC-007.3). Same FILTERS serve the semantic and the keyword path; the keyword path also matches description (AC-007.2). One copy per Solution by `DISTINCT ON` with the order of AC-007.1/007.2 and a matching `count(DISTINCT …)` (AC-007.1). `TicketSearchQuery.parse` (TicketSearchQuery.java:25-50): `status` other than `PUBLISHED`/`NEEDS_UPDATE`, bad `scope`/`source`/`mine`/UUID/paging give MSG06; blank q MSG01, over 200 MSG02, reversed dates MSG39, all before any embedding (AC-007.7). Result carries `status`, `solutionScope`, `ratingCount`, `helpfulRate`, `resolvedAt` at 00:00 Asia/Ho_Chi_Minh (`TicketSearchResultMapper`; AC-007.4, AC-007.5). `TicketSuggestionServiceImpl` ranks with `RankFilter.NONE`, top 5, logs `ISSUE_PANEL` (AC-009.1–009.3); the log failure is swallowed with the exception class name only (no text logged, AC-007.9). |
| Completeness | pass | STORY-007 and STORY-009: 14 criteria; 13 shown by trace, AC-007.5 shown "ambiguous" only because ticket-repository has the same id. The test exists: `TicketRankingRepositoryIT.returnsResolvedAtAsStartOfVietnamDayOrNull_AC_007_5` (:345). Not a gap in this module. |
| Correctness | pass | CI of PR #462 passed (backend unit, it-keycloak-a/b, it-other-a/b green); main CI green. The IT seeds PUBLISHED / NEEDS_UPDATE / Draft / Unpublished / deleted Department / PROJECT scope with and without membership, and checks both ranking paths for the combined project/scope/status/mine filter (`combinesProjectScopeStatusAndMineInBothRankingPaths_AC_007_3`). Empty `memberProjectIds` is exercised (TicketRankingRepositoryIT:367). |
| Integration | pass | The REST contract (`searchTickets` params, `TicketSearchResult` fields) matches the spec; `@PreAuthorize` keeps 403 for other roles (AC-007.8). The Search Log is written once for page 0 as before. `TicketRankingServiceImpl` is shared by search and suggestions, so the rule is the same (spec: "suggestions follow"). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace search STORY-007 STORY-009` — 13/14: AC-007.5 "ambiguous: TicketRankingRepositoryIT.java
(also ticket-repository) — another module's spec has the same id". This is the trace tool's module-path heuristic, not a
missing test; the test exists and its name ends in `_AC_007_5`. All other criteria have tests (AC-007.1/2
TicketRankingServiceImplTest; AC-007.3/7/8 TicketSearchControllerTest; AC-007.4 ExcerptsTest; AC-007.6 TicketSearchServiceImplTest,
SearchLogRepositoryIT; AC-009.1–009.5 suggestion tests). The ITs add `_AC_007_1/3/4` names (TicketRankingRepositoryIT).

## Issues
No blocking issue.
1. Info — the tool cannot tell the two modules apart for AC-007.5; adding `paths` to `module.md` of both modules, as the
   trace message says, would make `trace` exit clean. Process only.
2. Low — see the drift note in the Task 33 review: `FILTERS` is the SQL twin of `TicketListSpecs.visible`.

## Test Report
See `task-34-solutions-search-scope-test-report.md`. No Docker here; CI evidence used.

## Assumptions made
- AC-007.5 counts as covered (test exists, only trace output is ambiguous).
