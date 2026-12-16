---
module: triage
feature: issue-classification
task: 7
verdict: pass
attempt: 2
date: 2026-12-15
reviewer: "OpenAI Codex gpt-6.3-astra"
iteration: 1
---

# Review: triage — Task 7: Confidence, classification and Possible duplicates (KAN-538)

## Summary
BUG-471 is resolved in the reviewed SQL from `39860991`. A retry replaces the embedding while preserving a recorded close. The new regression requires an explicit reopen before another issue can match that row. PostgreSQL execution still rests on CI.

This verdict covers AC-005.4, AC-005.7, AC-005.11, STORY-006 and STORY-007. The December 8 T4 order governs ASKED_BEFORE. STORY-011 event publication and tracker comment delivery are separate responsibilities.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | **AC-005.4, AC-005.7** pass. `SuggestionGenerator.java:92–117,172–181` gates Wiki and chat on a qualifying Ticket, merges sources by descending similarity, puts Tickets first on ties and caps the result at five. **AC-006.1** passes. The best Ticket supplies the id, scope and confidence. The raw score decides eligibility before HALF_UP rounding to three decimals. **AC-006.2, AC-006.5, AC-006.6** pass. `StandInAssistSettings.java:11–22` supplies on and no override when needed. `SuggestionGenerator.java:120–137` fails safely before embedding on a settings error and warns with only the Project id for invalid overrides. Null silently uses the default. **AC-006.3, AC-006.4** pass by inspection, subject to CI. `SolutionRetrievalRepository.java:39–51` restricts results to Published Tickets within T2 scope, including the exact Project for PROJECT. |
| Completeness | pass | **AC-005.11, AC-007.7** pass. `application.yml:161–162` and `TriageProperties.java:9–25` bind 0.7 and 0.85 and reject invalid settings. **AC-007.1, AC-007.6, AC-007.10** pass. `SuggestionGenerator.java:96–117,151–169` checks ASSIST_OFF, ASKED_BEFORE, BELOW_THRESHOLD, RESTRICTED_SOURCE and POSSIBLE_DUPLICATE in that order, then returns SIMPLE. Duplicate lookup precedes every reason. Asked-before issues retain eligible suggestions. A low score suppresses the suggestion without displacing an earlier reason. E1–E11 all have tests, with database cases identified below. |
| Correctness | pass | **AC-007.2, AC-007.3** pass. `SuggestionGenerator.java:139–144` writes before lookup and accepts equality at the duplicate threshold. Changeset 088 defaults new rows to open. **AC-007.4, AC-007.9** pass by inspection, subject to CI. `IssueEmbeddingRepository.java:20–46` updates the vector, Project and timestamp on key conflict, preserving `is_open`. The nearest query excludes self, closed rows and other Projects. `IssueEmbeddingRepositoryIT.java:111–157` checks one-row replacement, exclusion through retry, explicit reopen and ranking. **AC-007.8** passes. Indexing errors throw a fixed message without a database cause and stop retrieval. |
| Integration | pass | **AC-007.5** passes. `IssueStatusListener.java:20–38` handles close and reopen after commit or on publication without a transaction. `IssueEmbeddingRepository.java:49–54` writes in a fresh transaction. A missing key is harmless and listener failure logs only key and exception type. SQL uses bound parameters. `SuggestionJobServiceImpl.java:86–93` passes the key and Ask flag. Model calls occur outside repository transactions. `AccessRepository.java:62–67,173–175` applies the Wiki publication, Company-wide and score filters. No sensitive text logging found in the reviewed paths. |

## Traceability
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

## Issues
No open findings. BUG-471’s original conflict update at `backend/src/main/java/vn/tsolve/triage/repository/IssueEmbeddingRepository.java:25–26` now leaves lifecycle changes to the listener, consistent with `design.md:477–484`.

## Test Report
`mvn -q test -Dtest='SuggestionGeneratorTest,IssueStatusListenerTest,TriagePropertiesTest'` in `backend/` exited 0. 32 passed (26 generator, 2 listener and 4 configuration), 0 failures, 0 errors, 0 skipped. Docker was unavailable. **AC-006.3, AC-007.4 and AC-007.9** rely exclusively on `IssueEmbeddingRepositoryIT` in CI. The local scalar SQL check does not exercise pgvector or Spring event delivery. See the [test report](task-7-issue-classification-test-report.md).
