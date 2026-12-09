# Test report: ai — Task 9: batch-ai-fill (attempt 1, 2026-12-09)

No test was run locally (user rule: tests are verified on CI).

## Evidence
- PR #450, squash `a07d2f33`: CI passed (backend `unit` 2m49s, `it-keycloak-a/b`, `it-other-a/b` all pass; gitleaks, pr-title pass).
- `main` CI at `35c1ae83`: success.
- Later commits to `ai` main/test sources after a07d2f33: none.

## Tests for this task
- `DraftBatchTest` (Mockito `LlmClient` and `SensitiveDataScanner`, real `SolutionAiServiceImpl`): `AC_009_1_...` (order, caller thread, one call at a time), `AC_009_2_...`, `AC_009_3_...` (edge 39), `AC_009_4_...` (`inOrder` llm, scan, progress, then next issue), `AC_009_5_...` (edge 40), `AC_009_6_...` x2 (empty list; null list), `AC_009_7_...` x2 (LLM throws for every row; progress exception propagates).
- All `*Test`, run in the `unit` part without Docker.

## Coverage
Not measured (no local run). By reading, every branch of `draftBatch` is asserted: empty, null list, drafted, failed, progress true, progress false at row 1. Not asserted: stop at the last row (`nCopies(0)`), a null `progress` with a non-empty list.

## Traceability
7/7 criteria have a test (see the review).
