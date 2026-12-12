---
module: ai
feature: draft-on-resolve
task: 6
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: ai — Task 6: Draft on resolve with the no-draft outcomes

## Summary
PASS. `SolutionAiServiceImpl.draftOnResolve` (SolutionAiServiceImpl.java:139-148) is a null check followed by an exhaustive `switch` on `ResolveOutcome`: `RESOLVED_BY_PERSON` returns `Optional.of(draft(issue))` (fallback draft included, so AC-006.4 follows from AC-004.3), the other three outcomes return `Optional.empty()` before anything else runs (no LLM call, no log line), and a null outcome throws `IllegalArgumentException("outcome")` first. The enum has exactly the four values of the spec's Interface Contracts. All 4 criteria have a test named with the AC id that asserts the behaviour, edge cases 28 and 29 included. No finding blocks.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-006.1 returns the `draft(issue)` result; AC-006.2 three outcomes give empty with no call; AC-006.3 null outcome is rejected before drafting; AC-006.4 an LLM failure gives the fallback draft inside the `Optional`. The `switch` has no `default`, so a fifth enum value fails compilation instead of silently drafting. |
| Completeness | pass | 4/4 criteria traced. Edge cases 28 (CONFIRMED_DUPLICATE) and 29 (RESOLVED_BY_PERSON with LLM throwing) have a test. |
| Correctness | pass | Tests verified on CI (PR #450, squash a07d2f33: backend `unit`, `it-keycloak-a/b`, `it-other-a/b` all green; main CI green on 35c1ae83). Nothing was run locally, by rule. |
| Integration | pass | Signature `Optional<SolutionDraft> draftOnResolve(IssueContent, ResolveOutcome)` and the `ResolveOutcome` enum match the spec. The method stores nothing and calls nothing outside `LlmClient`. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ai STORY-006`:
```
  ✓ AC-006.1  backend/src/test/java/vn/tsolve/ai/service/impl/DraftOnResolveTest.java
  ✓ AC-006.2  backend/src/test/java/vn/tsolve/ai/service/impl/DraftOnResolveTest.java
  ✓ AC-006.3  backend/src/test/java/vn/tsolve/ai/service/impl/DraftOnResolveTest.java
  ✓ AC-006.4  backend/src/test/java/vn/tsolve/ai/service/impl/DraftOnResolveTest.java
trace ai (STORY-006): 4/4 acceptance criteria have a test
```

## Issues
No blocking issue. Non-blocking:

1. SolutionAiServiceImpl.java:139-148, info: `draftOnResolve(null, RESOLVED_BY_PERSON)` throws a `NullPointerException` from `draft()` (`Objects.requireNonNull(issue)`), while `draftOnResolve(null, SOLVED_AUTOMATICALLY)` returns empty. The spec is silent on a missing issue; it is a caller error and not an AI failure, so AC-006.4 is not broken. Fix only if the owner wants a uniform contract.
2. DraftOnResolveTest.java:81-88, info: the helper writes `org.springframework.beans.factory.support.StaticListableBeanFactory` and `vn.tsolve.ai.service.SimilarSolutions` fully qualified; imports would do.
3. DraftOnResolveTest.java:49-57, info (good): AC-006.2 also asserts the captured output is unchanged, which pins "no call, no log".

Defects to log in docs/bug-log.md: none.

## Assumptions made
- A missing `issue` is outside the criteria (see issue 1); not judged.

## Test Report
Verified on CI, not locally (user rule). See `task-6-draft-on-resolve-test-report.md`.
