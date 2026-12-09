---
module: ai
feature: merge-candidate
task: 7
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: ai — Task 7: Merge suggestion through SimilarSolutions

## Summary
PASS. `mergeCandidate` (SolutionAiServiceImpl.java:150-169) returns empty for all-blank content before touching the port (AC-007.4), asks `closest` once, applies `>= mergeSimilarity` (AC-007.1, AC-007.2, exactly 0.9 qualifies, edge 31), catches every `RuntimeException` from the port and logs only `op=merge outcome=failure error=<SimpleName>` with no throwable attached (AC-007.3), and has only `ObjectProvider<SimilarSolutions>`, `LlmClient` and the scanner as collaborators, so it cannot merge, link or save (AC-007.6). The constructor parses `AI_MERGE_SIMILARITY`, and a non-number, NaN, Infinity or a value outside 0-1 throws `IllegalStateException` naming the variable, which fails the context (AC-007.5, tested through `ApplicationContextRunner`). Search's real `SearchSimilarSolutions` is on main and implements the port, so the `ObjectProvider` finds it in the running app. 6/6 criteria have a named test. Findings are low.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | One `closest` call (verified with `verify(...)` in the tests); suggestion carries id, title, similarity of the returned Solution; below threshold, empty `Optional` and a thrown port failure both give empty; no bean gives empty with no log (edge 30). |
| Completeness | pass | 6/6 criteria traced; edges 30-33 each have a test (edge 32 only with `IllegalArgumentException`, see issue 3). `# AI_MERGE_SIMILARITY=0.9` is in `.env.example`. |
| Correctness | pass | Tests verified on CI (PR #450 all backend parts green; main CI green on 35c1ae83). Not run locally, by rule. |
| Integration | pass | `mergeCandidate(UUID, SolutionContent)`, `SimilarSolutions.closest(UUID, SolutionContent)`, `SimilarSolution` and `MergeSuggestion` match the spec's contracts. `SearchSimilarSolutions` (search module) implements the port and itself scopes to what the viewer may see (`visibleScope`), so `ai` leaks nothing across Departments; `ai` only forwards `viewerUserId`. A null `viewerUserId` makes search throw `IllegalArgumentException`, which `ai` turns into an empty result plus the WARN line. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ai STORY-007`:
```
  ✓ AC-007.1  backend/src/test/java/vn/tsolve/ai/service/impl/MergeCandidateTest.java
  ✓ AC-007.2  backend/src/test/java/vn/tsolve/ai/service/impl/MergeCandidateTest.java
  ✓ AC-007.3  backend/src/test/java/vn/tsolve/ai/service/impl/MergeCandidateTest.java
  ✓ AC-007.4  backend/src/test/java/vn/tsolve/ai/service/impl/MergeCandidateTest.java
  ✓ AC-007.5  backend/src/test/java/vn/tsolve/ai/client/AiStartupTest.java
  ✓ AC-007.6  backend/src/test/java/vn/tsolve/ai/service/impl/MergeCandidateTest.java
trace ai (STORY-007): 6/6 acceptance criteria have a test
```

## Issues
No blocking issue. Non-blocking:

1. SolutionAiServiceImpl.java:250-261, low: `Double.parseDouble` also accepts `0.5f`, `1d` and hex floats such as `0x1p-1`, so `AI_MERGE_SIMILARITY=0.5f` starts the backend, though it is not "a number from 0 to 1" in the usual sense. `AiStartupTest.java` pins `abc`, `1.5`, `-0.1`, `NaN`, `Infinity`, empty but not these. Impact is nil (the value is still a number in range). Fix if wanted: a `^\d*\.?\d+$`-style check before parsing, plus a test row.
2. SolutionAiServiceImpl.java:160-167, low: the `try` covers only the `closest` call. A port that returns `null` instead of an `Optional` (a contract breach) throws an NPE at `closest.filter(...)`, outside the `try`, so AC-007.3's "without throwing" would not hold. `SearchSimilarSolutions` never does this. Fix: move the `filter/map` into the `try`, or treat null as empty.
3. MergeCandidateTest.java:103-112, low (weak test): edge 32 names `AiUnavailableException` and `IllegalArgumentException`; the test throws only the second. Same `catch (RuntimeException)` path, so no behaviour gap. Fix: parameterise over both.
4. SolutionAiServiceImpl.java:155-158, info: spec "Required from other modules" (spec.md:285-286) still says "Until it exists, a stand-in returns no Solution", while design decision Q5 chose no stand-in class (an absent bean gives empty). Behaviour is identical for callers; the spec sentence is stale. Recorded under Assumptions.
5. MergeCandidateTest.java:93, info: the test method name `AC_007_2_returnsEmptyWithoutLoggingWhenSearchBeanIsAbsent` carries the edge-30 case under AC-007.2; fine for the trace.

Defects to log in docs/bug-log.md: none.

## Assumptions made
- Treated the design Q5 decision (no stand-in; absent bean = empty, nothing logged) as satisfying the spec's "stand-in returns no Solution" (issue 4). The spec text could be reworded; not a failure.
- Treated the lenient `Double.parseDouble` forms as acceptable (issue 1).

## Test Report
Verified on CI, not locally (user rule). See `task-7-merge-candidate-test-report.md`.
