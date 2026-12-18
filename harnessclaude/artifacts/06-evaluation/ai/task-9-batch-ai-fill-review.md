---
module: ai
feature: batch-ai-fill
task: 9
verdict: pass
attempt: 1
date: 2026-12-09
reviewer: harnessclaude-reviewer
iteration: 2
currentIteration: 2
---

# Review: ai — Task 9: Batch AI fill for Import

## Summary
PASS. `draftBatch` (SolutionAiServiceImpl.java:171-194) is a plain loop on the caller's thread: per issue it calls `draft`, then `scanner.scan` only when `isAiDraft` is true (`DRAFTED` with sections and scan) or builds `FAILED` with null sections and scan (no fallback draft kept), appends the result, then calls `progress.onIssueDone(position, done, total, result)` before the next issue; a `false` fills the rest with `NOT_RUN` and breaks, so no further LLM call is made; an empty list returns empty without touching `progress`; an AI failure cannot throw because `draft` and `scan` never do. All 7 criteria have a named test with exact assertions, edges 39 and 40 included. The `BatchProgress` interface carries the `draft` parameter of the 2026-12-07 spec change. No finding blocks.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-009.1 sequential, same thread, results in input order; AC-009.2 `DRAFTED` plus `scanner.scan(sections)`; AC-009.3 `FAILED`, no sections, no scan, loop goes on; AC-009.4 progress called after the scan and before the next LLM call (Mockito `inOrder`), with position, done, total and the row's `BatchDraft`; AC-009.5 stop gives `NOT_RUN` for the rest and one LLM call only; AC-009.6 empty list, no call; AC-009.7 LLM throwing for all rows gives three `FAILED`. |
| Completeness | pass | 7/7 criteria traced; edges 39 (row 2 of 3 fails) and 40 (stop after row 1) have tests. Nothing is stored or cached; the batch keeps no state between calls. |
| Correctness | pass | Tests verified on CI (PR #450 backend parts all green; main CI green on 35c1ae83). Not run locally, by rule. |
| Integration | pass | `draftBatch(List<IssueContent>, BatchProgress)`, `BatchProgress.onIssueDone(int, int, int, BatchDraft)` returning `false` to stop, and `BatchDraft(status, sections, scan)` with `DRAFTED/FAILED/NOT_RUN` match the spec's Interface Contracts. The scanner is injected as the `SensitiveDataScanner` interface (real bean in `AiStartupTest`, stub in the unit tests). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ai STORY-009`:
```
  ✓ AC-009.1  backend/src/test/java/vn/tsolve/ai/service/impl/DraftBatchTest.java
  ✓ AC-009.2  backend/src/test/java/vn/tsolve/ai/service/impl/DraftBatchTest.java
  ✓ AC-009.3  backend/src/test/java/vn/tsolve/ai/service/impl/DraftBatchTest.java
  ✓ AC-009.4  backend/src/test/java/vn/tsolve/ai/service/impl/DraftBatchTest.java
  ✓ AC-009.5  backend/src/test/java/vn/tsolve/ai/service/impl/DraftBatchTest.java
  ✓ AC-009.6  backend/src/test/java/vn/tsolve/ai/service/impl/DraftBatchTest.java
  ✓ AC-009.7  backend/src/test/java/vn/tsolve/ai/service/impl/DraftBatchTest.java
trace ai (STORY-009): 7/7 acceptance criteria have a test
```

## Issues
No blocking issue. Non-blocking:

1. SolutionAiServiceImpl.java:186-188 and BatchProgress.java:6-8, info, judgement call: AC-009.4 says "the issue's position" without a base. The code and Javadoc use a zero-based index (`position = results.size()` before the add) and `done = position + 1`; the tests pin `onIssueDone(0, 1, 3, ...)`. This is consistent with a list index, but the `import-ticket-list` owner must know it (a one-based reading would be off by one). Fix: one line in the spec, or tell the owner in the hand-over of Task 9.
2. SolutionAiServiceImpl.java:179-188, info: a `null` element in `issues` makes `draft` throw an NPE and a `null` `progress` throws an NPE on the first row; the empty list with a null `progress` returns empty. Both are caller errors, not AI failures, so AC-009.7 holds. `AC_009_7_propagatesProgressExceptionsAndStopsTheBatch` pins that a failure of the caller's own `progress` (for example a failed store) propagates and ends the batch; the already-reported rows were handed to `progress`, which matches the "store each result at once" purpose.
3. DraftBatchTest.java: `AC_009_6_rejectsNullIssuesWithoutContactingCollaborators` is filed under AC-009.6, but a null list is not the "empty list" of the criterion; the code's `IllegalArgumentException("issues")` is not in the spec. Harmless extra.
4. SolutionAiServiceImpl.java:180-183, info: a drafted result whose five sections are all empty (the model found nothing) is still `DRAFTED` with an empty scan and `aiChecked` true, which is what AC-009.2 says (the draft is an AI draft, AC-004.1 allows empty sections).

Defects to log in docs/bug-log.md: none.

## Assumptions made
- Position is zero-based (issue 1); not a failure.
- A null list is a caller error with `IllegalArgumentException` (issue 3); the spec does not cover it.

## Test Report
Verified on CI, not locally (user rule). See `task-9-batch-ai-fill-test-report.md`.
