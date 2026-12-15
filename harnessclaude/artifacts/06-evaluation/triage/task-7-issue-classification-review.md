---
module: triage
feature: issue-classification
task: 7
verdict: fail
attempt: 1
date: 2026-12-15
reviewer: "OpenAI Codex gpt-6.3-astra"
iteration: 1
---

# Review: triage — Task 7: Issue classification, confidence and possible duplicates (KAN-538)

## Summary
A retry can make a closed issue eligible as a duplicate again. That violates T5 and AC-007.4 even though the SQL follows the older design and an integration test expects the reopening. This finding comes from the SQL and the test sequence. Docker was unavailable.

The classifier follows the December 8 T4 order, including ASKED_BEFORE immediately after ASSIST_OFF. This review covers the requested parts of STORY-005 and all of STORY-006 and STORY-007. Publication of the knowledge-gap event belongs to STORY-011. The event type and listener exist, but I found no publisher on this path and give no credit for that story.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | **AC-005.4** and **AC-005.7** pass. `SuggestionGenerator.java:92–117,172–181` takes the best scoped Ticket before considering Wiki, compares the raw score, merges eligible results in descending order with Tickets first on ties and keeps five. Without a qualifying Ticket there is no Wiki or chat call. **AC-005.11** and **AC-007.7** pass. `application.yml:161–162` and `TriageProperties.java:9–25` bind defaults 0.7 and 0.85 and reject invalid values. **AC-006.1** passes for the Ticket-only best id, scope and HALF_UP three-decimal confidence. **AC-006.2**, **AC-006.5** and **AC-006.6** pass for the conditional on/no-threshold fallback, early sanitized failure, and invalid override warning with project id only. **AC-006.3** and **AC-006.4** rely on the Published and scope predicates in `SolutionRetrievalRepository.java:39–51`, with database evidence pending CI. **AC-007.1**, **AC-007.6** and **AC-007.10** pass. Lines 151–169 apply ASSIST_OFF, ASKED_BEFORE, BELOW_THRESHOLD, RESTRICTED_SOURCE, POSSIBLE_DUPLICATE, then SIMPLE. Asked-before issues retain qualifying suggestions and duplicates. Below threshold they keep the higher-priority reason without chat. |
| Completeness | fail | **AC-007.2** passes for new keys. Changeset 088 defaults open and `SuggestionGenerator.java:139–148` writes before lookup. **AC-007.3** selects the nearest eligible row and applies an inclusive cutoff. **AC-007.4 fails** after a closed-key retry. The query excludes self, other Projects and rows still marked closed. **AC-007.5** handles both events, including publication outside a transaction. **AC-007.8** throws a fixed error without the database cause. **AC-007.9** replaces the vector under a unique key, with the extra reopen in Issue 1. E1–E4, E6 and E11 have unit checks. E5, E7 and E9 need CI. E8 and E10 split listener and database checks. E7 needs a corrected expectation. |
| Correctness | fail | All 32 targeted tests passed. The upsert changes lifecycle state independently of tracker events. The retry IT at lines 112–119 currently asserts that behavior. No new text exposure found in the warning or exception paths. Settings and storage failures omit their causes. The listener logs only the key and exception type. |
| Integration | fail | The tracker passes the issue key and asked-before flag outside a transaction (`SuggestionJobServiceImpl.java:86–93`). Model calls are outside repository transactions. Writes use REQUIRES_NEW and bound parameters. The listener applies committed events in a fresh transaction, but a later conflict update can undo the close. Search enforces scope, and Wiki restricts retrieval to published Company-wide documents. |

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

Trace found all 26 story IDs, including all 19 assigned here. The other seven STORY-005 criteria belong to suggestion generation. The retry assertion conflicts with T5 even though the ID is present. The AC-004.5 warning comes from a fe-foundation reference in `frontend/src/features/triage/pages/TriageHistoryPage.test.tsx:10`.

## Issues
1. **Critical · BUG-471 · AC-007.4, T5.** `backend/src/main/java/vn/tsolve/triage/repository/IssueEmbeddingRepository.java:25–26` unconditionally sets `is_open = TRUE` on conflict. Index A, close it, repeat the upsert for A, then look up an identical vector for B in the same Project. A can win the query at lines 35–39 without a reopen event. `backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java:112–119` explicitly expects that match. Design lines 477–478 specify the reset, but AC-007.9 requires replacement of the embedding and T5 excludes closed issues. Preserve the existing flag on conflict, keep the insert default, and change the IT to prove replacement and exclusion until an explicit reopen. Align the design with T5.

## Test Report
`mvn -q test -Dtest='SuggestionGeneratorTest,IssueStatusListenerTest'` · `mvn -q test -Dtest='TriagePropertiesTest'` in `backend/` exited 0. 32 passed (26 generator, 2 listener, 4 properties), 0 failures, 0 errors, 0 skipped. Only **AC-006.3, AC-007.4 and AC-007.9** trace exclusively to `IssueEmbeddingRepositoryIT` (four tests, not run). Their execution evidence rests on CI. The existing retry expectation cannot establish AC-007.4 after a retry. The broader `mvn -q test` run had 151 Docker setup errors outside triage, with all 102 triage-package cases passing. See the [test report](task-7-issue-classification-test-report.md).
