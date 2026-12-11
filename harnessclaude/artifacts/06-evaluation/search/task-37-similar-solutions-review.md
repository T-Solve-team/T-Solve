---
module: search
feature: similar-solutions
task: 37
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: search — Task 37: SimilarSolutions for ai

## Summary
Judged the code now on `chore/KAN-503-search-evaluate` (= `main` 03ec8469) against the current spec; code came with PR #462
(squash 8490dd9f). `SearchSimilarSolutions` is the only `SimilarSolutions` bean: it validates input, embeds the draft
outside any transaction, resolves the viewer's Visible scope, and returns the nearest searchable Solution. No Critical or
High finding, no tenant or scope leak. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `SearchSimilarSolutions.closest` (:37-52): null `viewerUserId` or `content` throws `IllegalArgumentException` before any embedding (AC-015.4); text from `EmbeddingText.of(summary, description, symptoms, rootCause, resolutionSteps, workaround)`, blank or null parts dropped, one per line (AC-015.1); `embeddings.embed` is called first, so `AiUnavailableException` propagates before any query (AC-015.3); `accounts.findActive` then `visibleScope::of`, empty scope or unknown account gives `Optional.empty` (AC-015.2); `closestVisible` (SolutionRetrievalRepository.java:75) filters searchable tickets by the same scope SQL as search and orders by cosine distance then ticket id, `LIMIT 1` (AC-015.1). |
| Completeness | pass | Trace 6/6. |
| Correctness | pass | `SearchSimilarSolutionsIT` covers the scope matrix across Solution scopes, the tie-break by ticket id and the single bean; `SearchSimilarSolutionsTest` covers empty results, text building, embedding failure before lookup, null arguments and the absence of `@Transactional` (reflection) (AC-015.5). CI of PR #462 passed. |
| Integration | pass | Implements `vn.tsolve.ai.service.SimilarSolutions`, returns `vn.tsolve.ai.dto.SimilarSolution(solutionId, title, similarity)`; the `ai` module needs no change (AC-015.6; it reads the port by `ObjectProvider`). Uses identity only through `AccountLookupService` (a `service/` interface). The class logs nothing, so no text of `content` or a Solution leaks (AC-015.5), and writes no Search Log. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace search STORY-015` — 6/6 acceptance criteria have a test:
AC-015.1 SearchSimilarSolutionsTest, SearchSimilarSolutionsIT · AC-015.2 to AC-015.5 SearchSimilarSolutionsTest ·
AC-015.6 SearchSimilarSolutionsIT.

## Issues
No blocking issue.
1. Info — the embedding call runs before the account lookup, so a call for an unknown viewer still costs one Ollama call
   before `Optional.empty`. AC-015.2 allows it and AC-015.3 needs the embedding first on failure; no change asked.

## Test Report
See `task-37-similar-solutions-test-report.md`. No Docker here; CI evidence used.

## Assumptions made
- No minimum similarity is applied: the spec asks for "the highest cosine similarity" and leaves the threshold to `ai`.
