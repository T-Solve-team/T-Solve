---
module: search
feature: retrieval-solution-scope
task: 36
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: search — Task 36: Retrieval by Solution scope

## Summary
Judged the code now on `chore/KAN-503-search-evaluate` (= `main` 03ec8469) against the current spec; code came with PR #462
(squash 8490dd9f). `SolutionRetrieval.nearest` serves Workspace Solutions (Published and Needs update, `ACTIVE` Department,
never scope `PROJECT`) with their `status`; `nearestInProjectDepartment` serves Department Solutions by Solution scope for
the Project given, Published only, and returns `solutionScope`. No Critical or High finding. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `SolutionRetrievalRepository.nearest` (:11-27): status in `PUBLISHED`/`NEEDS_UPDATE`, `d.status='ACTIVE'`, `t.solution_scope <> 'PROJECT'` (:24), similarity cut-off, order by distance then ticket id, `LIMIT :limit` (AC-010.1, AC-010.3). Row mapping returns `ticketId`, the five sections (blank to null for Symptoms, Workaround, Scope) and `status`; no title, Project, Department or writer (AC-010.2; `SolutionRetrievalImpl.nearest`). `nearestInProjectDepartment` (:29-52): inner join of the requested Project by `public_id` (unknown Project gives no row), `t.status = 'PUBLISHED'`, DEPARTMENT scope in the Project's Department, COMPANY anywhere, PROJECT only in that Project; returns `solution_scope` (AC-011.1–011.3). Both methods check the 1024-dimension vector, `minSimilarity` in 0..1 and `limit >= 1` before any query; `projectId == null` throws too (AC-010.5, AC-011.4). |
| Completeness | pass | Trace 10/10 for STORY-010 and STORY-011. |
| Correctness | pass | `SolutionRetrievalRepositoryIT` has separate cases for Needs update with status, Draft and PROJECT scope left out (`returnsNeedsUpdateWithStatusAndExcludesDraftAndProjectScope_AC_010_2_AC_010_3`), scope matrix for a given Project (`_AC_011_1`, `_AC_011_3`) and an unknown Project. CI of PR #462 passed. |
| Integration | pass | `RetrievedSolution.status` and `RetrievedTicketSolution.solutionScope` match the Interface Contracts; chatbot tests that build `RetrievedSolution` (`ChatbotAnswerServiceImplTest`, `CitationsTest`) were updated in the same PR and CI is green. The service takes no user, calls no `EmbeddingClient`, writes no Search Log (AC-010.4, AC-011.5; `SolutionRetrievalImplTest`). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace search STORY-010 STORY-011` — 10/10 acceptance criteria have a test:
AC-010.1 SolutionRetrievalRepositoryIT · AC-010.2 SolutionRetrievalImplTest, SolutionRetrievalRepositoryIT · AC-010.3
SolutionRetrievalRepositoryIT · AC-010.4 and AC-010.5 SolutionRetrievalImplTest · AC-011.1 and AC-011.3
SolutionRetrievalRepositoryIT · AC-011.2 SolutionRetrievalImplTest, SolutionRetrievalRepositoryIT · AC-011.4 and AC-011.5 SolutionRetrievalImplTest.

## Issues
No blocking issue. No finding of its own: the rules here are scope-by-Project, not by user, so no tenant or visibility leak is possible through a user argument.

## Test Report
See `task-36-retrieval-solution-scope-test-report.md`. No Docker here; CI evidence used.

## Assumptions made
- The status half of AC-010.2/010.3 was added by chatbot Task 31 (PR #432); judged as code stands now, where it is present.
