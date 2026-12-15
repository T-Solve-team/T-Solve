# Test Report: triage — Task 7: issue-classification

**Date:** 2026-12-15

**Attempt:** 2

**Commands:** `mvn -q test -Dtest='SuggestionGeneratorTest,IssueStatusListenerTest,TriagePropertiesTest'` in `backend/` · `bun harnessclaude/hooks/sdd.ts trace triage STORY-005 STORY-006 STORY-007` at the project root

## Results
- Total: 32 · Passed: 32 · Failed: 0 · Errors: 0 · Skipped: 0 · Duration: 5.896 s (sum of Surefire suite times).
- Maven exited 0. The selected suites ran 26 generator, 2 listener and 4 configuration cases.
- Typecheck: Maven compilation passed. Lint: Spotless was outside this run because it reads Git history (`backend/pom.xml:239`).

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Traced criteria | 26/26 across the three stories, 19/19 assigned | A named behavior test for every assigned criterion |
| Line and branch coverage | Unmeasured in the targeted test phase | No numeric target specified |

Docker was unavailable. No `*IT` ran locally. **AC-006.3, AC-007.4 and AC-007.9** have only `IssueEmbeddingRepositoryIT` coverage in triage. Their verdict rests on CI (`it-other-b`, `.github/workflows/ci.yml:189–191`). AC-006.4 also needs CI for actual cross-Project exclusion. Its unit test covers classification of a PROJECT hit. AC-007.2, AC-007.3 and AC-007.5 split unit and database evidence.

The five tests in `IssueEmbeddingRepositoryIT.java` cover replacement and self-exclusion (112), BUG-471 (127), nearest eligible issue (145), lifecycle and missing keys (161), and Published status and Project scope (178). Related suites include search’s `SolutionRetrievalRepositoryIT` and Wiki’s `WikiAccessIT`, `WikiIndexIT` and `WikiTrashIT`.

## Acceptance Criteria → Tests
`bun harnessclaude/hooks/sdd.ts trace triage STORY-005 STORY-006 STORY-007` exited 0.

```
  ✓ AC-005.3  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.4  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.5  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.6  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.7  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.8  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.11  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java, backend/src/test/java/vn/tsolve/common/config/TriagePropertiesTest.java
  ✓ AC-005.12  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.13  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-005.14  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-006.1  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-006.2  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-006.3  backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java
  ✓ AC-006.4  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java
  ✓ AC-006.5  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-006.6  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-007.1  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-007.2  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java
  ✓ AC-007.3  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java
  ✓ AC-007.4  backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java
  ✓ AC-007.5  backend/src/test/java/vn/tsolve/triage/service/impl/IssueStatusListenerTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java
  ✓ AC-007.6  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-007.7  backend/src/test/java/vn/tsolve/common/config/TriagePropertiesTest.java
  ✓ AC-007.8  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ✓ AC-007.9  backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java
  ✓ AC-007.10  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-005, STORY-006, STORY-007): 26/26 acceptance criteria have a test
```

The trace includes seven other STORY-005 criteria. All 19 assigned criteria have behavior tests. No MISSING finding. The AC-004.5 warning refers to fe-foundation in `frontend/src/features/triage/pages/TriageHistoryPage.test.tsx:10` and falls outside this review.

- `SuggestionGeneratorTest.java:76–152,155–265,282–308` covers E1–E4 and E6, the default provider, threshold boundaries, sanitized failures, operation order, T4 priority, duplicate retention and the combined source cap.
- `IssueStatusListenerTest.java:26–46` checks E8 and E10 for fallback delivery and failure isolation. The committed transition and absent-row cases require the IT. E5, E7 and E9 are database cases.
- `TriagePropertiesTest.java:11–55` checks both defaults, inclusive bounds and invalid startup values including E11.

## Failures
No failures or errors in the selected suites.

## Notes
An additional in-memory Node SQLite check used the repository’s upsert, state update and visibility predicate with scalar stand-ins. It confirmed one row, exclusion after close and retry, the replacement value after reopen, and self and other-Project exclusion. This is separate from the 32 tests. Only CI can confirm the actual `AC_007_4_AC_007_5_retryKeepsIssueClosedUntilReopened_BUG_471` flow with pgvector and Spring.

The startup binding warnings, invalid override warnings and listener warning match the negative tests. The JVM also reported standard classpath and agent-loading warnings.

No individual test exceeded five seconds. The local run covered the requested backend classes only. The full suite and JaCoCo verify profile were outside this run. CI results were not inspected.
