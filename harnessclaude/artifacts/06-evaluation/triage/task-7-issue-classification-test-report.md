# Test Report: triage — Task 7: issue-classification

**Date:** 2026-12-15

**Commands:** `mvn -q test -Dtest='SuggestionGeneratorTest,IssueStatusListenerTest'` · `mvn -q test -Dtest='TriagePropertiesTest'` · `mvn -q test` (backend) · `bun harnessclaude/hooks/sdd.ts trace triage STORY-005 STORY-006 STORY-007` (root)

## Results
- Total: 32 · Passed: 32 · Failed: 0 · Errors: 0 · Skipped: 0 · Duration: 69.514 s (sum of targeted Surefire suite times).
- 32 passed (26 generator, 2 listener, 4 properties). Targeted Maven exit 0.
- Typecheck: Maven compilation passed. Spotless was omitted because its ratchet uses Git (`pom.xml:239`).
- The separate `mvn -q test` run exited 1 after 405.46 s. Surefire reported 5,026 tests, 4,875 passed, 0 assertion failures, 151 errors and 0 skipped. All 102 cases in `vn.tsolve.triage` and the four common configuration cases passed. The totals overlap the targeted run.

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Traced criteria | 26/26 across the stories, 19/19 in scope | Every criterion has a behavior test |
| Line and branch coverage | Unmeasured. The JaCoCo profile reports at verify and was not run. | No numeric threshold specified |

Docker was unavailable. No Failsafe `*IT` classes ran. Only **AC-006.3, AC-007.4 and AC-007.9** trace exclusively to `IssueEmbeddingRepositoryIT` (four tests, not run). Their execution evidence rests on CI. The existing retry expectation cannot establish AC-007.4 after a retry.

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

Trace found all 26 story IDs, including all 19 assigned here. The other seven STORY-005 criteria belong to suggestion generation. The retry assertion conflicts with T5 even though the ID is present. The AC-004.5 warning comes from a fe-foundation reference in `frontend/src/features/triage/pages/TriageHistoryPage.test.tsx:10`.

- `SuggestionGeneratorTest` checks the raw 0.6996 boundary, Wiki-only rejection, settings failure before embedding, fallback warnings, source order and cap, T4 priority, duplicate cutoff, write-before-query order and sanitized errors. `TriagePropertiesTest` exercises both thresholds with real Spring binding.
- `IssueEmbeddingRepositoryIT:112–125` covers AC-007.2 and AC-007.9 (E7), including an incorrect reopen expectation. Lines 128–141 cover AC-007.3 and AC-007.4 (E9). Lines 144–158 cover AC-007.5 after commit and missing keys (E8, E10). Lines 161–187 cover AC-006.3 and AC-006.4 (E5).
- AC-006.4 has a unit test for the PROJECT reason. Only database tests prove that another Project's Ticket is excluded. The SQL parts of AC-007.2, AC-007.3 and AC-007.5 also await CI. `IssueStatusListenerTest` checks fallback event delivery and failure isolation. Search's `SolutionRetrievalRepositoryIT` separately exercises Published status and scope. The triage ITs are assigned to `it-other-b` by `.github/workflows/ci.yml:189–191`. No CI result was assumed.

## Failures
No targeted failures. The wider run reported `Could not find a valid Docker environment` and subsequent Testcontainers initialization or cached Spring context errors. These 13 classes use Docker even though Surefire selects them as `*Test`. Run them in a Docker-enabled CI environment. None of these errors establishes a defect in this feature.

| Affected classes | Setup errors by class |
|---|---|
| `SecurityConfigCsrfOrderTest`, `DevSessionWhoAmITest` | 1, 1 |
| `LogoutControllerTest`, `OperatorSessionTest`, `RoleChangeTest` | 13, 18, 4 |
| `SessionAsyncDispatchTest`, `SessionEndedEventTest`, `SessionRedisDownTest` | 1, 4, 3 |
| `WebSessionFilterTest`, `WorkspaceBindingTest` | 36, 9 |
| `OperatorSignInTest`, `SessionCreationTest`, `SessionReplacedEventTest` | 38, 15, 8 |

## Notes
The classpath scan `isTheOnlySuggestionSearch_AC_005_14` took 61.717 s. The bind failures and warning messages were expected by the invalid-setting and listener tests.

The review uses the checked-out source and the supplied feature scope. No Git operation or independent CI lookup was performed.
