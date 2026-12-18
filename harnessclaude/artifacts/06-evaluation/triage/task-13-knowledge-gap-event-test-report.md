# Test Report: triage — Task 13: Knowledge gap event (KAN-569)

- Code under review: squash commit `95262fc4` on `main` (PR #571, head `467e4f90`). The triage and knowledge-gap main sources are unchanged between `95262fc4` and the current `main` (`6fd631fb`).
- Evidence: GitHub Actions run 49564668695 for PR #571 at head `467e4f90`. Maven and Docker were not run locally (project rule: CI is the test evidence).
- Date: 2026-12-17

## CI jobs

| Job | Result | Tests | Notes |
|-----|--------|-------|-------|
| backend-tests (unit) | pass | 5052 run, 0 failures, 0 errors, 0 skipped | `SuggestionGeneratorTest`: 35 run, 0 failures; `spotless:check` ran; BUILD SUCCESS |
| backend-tests (it-other-b) | pass | 1074 run, 0 failures | `IssueEmbeddingRepositoryIT`: 7 run, 0 failures (Testcontainers PostgreSQL + pgvector) |
| backend-tests (it-other-a) | pass | 443 run, 0 failures | worker, review, wiki, platform ITs |
| backend-tests (it-keycloak-a) | pass | 37 run, 0 failures | |
| backend-tests (it-keycloak-b) | pass | 31 run, 0 failures | |
| backend (gate) | pass | | |
| gitleaks | pass | | |
| pr-title | pass | | |
| frontend-checks, frontend-tests, infra | skipped | | No frontend or infra change |

## Feature tests

`backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java` (unit):
- `AC_011_1_AC_011_3_publishesOnlySummaryAndGapMetadataBelowProjectThreshold`
- `AC_011_1_publishesWithNoHitAndNoDepartment`
- `AC_011_1_skipsGapAtOrAboveProjectThreshold` (0.6 equal, 0.9 above)
- `AC_011_1_publishesBelowThresholdEvenWithAssistOff`
- `AC_011_2_retryStillChecksDuplicatesWithoutPublishing`
- `AC_011_1_legacyCallDoesNotStoreOrPublish`
- `AC_011_1_AC_007_8_publicationFailureHidesIssueAndVector`
- `AC_011_1_retrievalFailureHidesVectorAndLeavesNoRowForRetry`
- updated `AC_007_1_AC_011_1_assistOffWinsButStillStoresAndComputesBothScores`, `AC_007_8_noDuplicateCheckOrPrivateTextOnStoreFailure`

`backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java` (integration, real Spring context and PostgreSQL):
- `AC_011_1_AC_011_2_listenerSeesCommittedEmbeddingOnceAcrossRetries` — the real `TriageGapListener` (AFTER_COMMIT) calls a mocked `GapSignalService`; a separate connection sees the committed `issue_embedding` row at listener time; a second `suggest` for the same key publishes nothing.
- `AC_011_1_readsDepartmentPublicIdOrAnEmptyList`
- `AC_011_2_AC_007_2_AC_007_9_E7_retryReplacesVectorInOneOpenRowWithoutSelfMatch` — `upsert` returns true on insert, false on conflict update.

## Traceability

`bun harnessclaude/hooks/sdd.ts trace triage STORY-011`:

```
  ✓ AC-011.1  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java
  ✓ AC-011.2  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java
  ✓ AC-011.3  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-011): 3/3 acceptance criteria have a test
```

The `AC-004.5` warning is from an older triage test, not from this task.

## Coverage

No coverage report is published by CI; coverage is judged by the tests above, which exercise every branch of `IssueEmbeddingWriter.store` (inserted and gap, inserted and no gap, updated) and the new failure paths of `SuggestionGenerator.suggest`.
