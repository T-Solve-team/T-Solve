# Test report: ai — Task 7: merge-candidate (attempt 1, 2026-12-09)

No test was run locally (user rule: tests are verified on CI).

## Evidence
- PR #450, squash `a07d2f33`: CI passed (backend `unit`, `it-keycloak-a/b`, `it-other-a/b` all pass; gitleaks, pr-title pass).
- `main` CI at `35c1ae83`: success. Search's `SearchSimilarSolutions` (implements the port) and its unit and IT tests are on main and green there.
- Later commits to `ai` main/test sources after a07d2f33: none.

## Tests for this task
- `MergeCandidateTest`: `AC_007_1_...` (threshold 0.9 and 0.8), `AC_007_2_...` (below threshold, no Solution, no bean), `AC_007_3_...` (WARN line exact text, no throwable), `AC_007_4_...` (null and two blank contents, `verifyNoInteractions`), `AC_007_6_...` (content untouched, `verifyNoMoreInteractions`, no log).
- `AiStartupTest`: `AC_007_5_...` invalid values (`abc`, `1.5`, `-0.1`, `NaN`, `Infinity`, empty) fail the context with `AI_MERGE_SIMILARITY must be a number from 0 to 1`; valid values (`0`, `0.85`, `1`) start with one `SolutionAiService` bean.
- All `*Test`, run in the `unit` part.

## Coverage
Not measured (no local run). Branches of `mergeCandidate` all asserted: blank content, no bean, port throws, below/at threshold, empty port result. Not asserted: null `Optional` from the port (review issue 2).

## Traceability
6/6 criteria have a test (see the review).
