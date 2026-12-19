---
module: triage
feature: knowledge-gap-event
task: 13
verdict: pass
attempt: 1
date: 2026-12-17
reviewer: "harnessclaude-reviewer (Claude Opus 5.5)"
iteration: 1
---

# Review: triage — Task 13: Knowledge gap event for an issue without a suggestion (KAN-569)

## Summary

Squash commit `95262fc4` (PR #571) does what STORY-011 asks for. `SuggestionGenerator` now embeds the issue, retrieves the best Ticket, and then calls the new `IssueEmbeddingWriter.store`. That call runs in its own `REQUIRES_NEW` transaction. It upserts the `issue_embedding` row and publishes `TriageKnowledgeGapEvent` only in two cases: the row was newly inserted (`RETURNING (xmax = 0)`), and the Confidence is null or below the Project's threshold. Assist on or off makes no difference. The event's fields match AC-011.1 and AC-011.3. On a retry the upsert reports an update, so no second event is published (AC-011.2). The knowledge-gap `TriageGapListener` (AFTER_COMMIT) consumes the event unchanged. An integration test with the real listener shows that the row is committed and visible when the listener runs, and that it fires once across two calls. CI is green on every backend shard, including `spotless:check`. All 3 criteria trace to tests that name them. I found no critical or major issues. There are four minor notes below.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-011.1: an event is published when the Confidence is null (no hit) or below the threshold. This is tested at 0.7996 vs 0.8, with Assist off, and with no Department. No event at or above the threshold (tested at 0.6 = 0.6 and at 0.9). AC-011.2: no event when `upsert` returns false; the duplicate check still runs. AC-011.3: the record components are exactly issueKey, projectId, departmentIds, summary, issueVector and occurredAt. Reflection asserts this, so there is no description, Reporter or source. The legacy 3-argument `suggest` (no issue key) neither stores nor publishes. |
| Completeness | pass | 3/3 criteria of STORY-011 have tests named with their ids. The spec changelog of 2026-12-15 moves the event to the `issue_embedding` transaction, and the code follows that wording. |
| Correctness | pass | CI run 49564668695 at head `467e4f90`: unit 5052/0 failures, it-other-b 1074/0 (includes `IssueEmbeddingRepositoryIT` 7/0), it-other-a 443/0, it-keycloak-a 37/0, it-keycloak-b 31/0, plus gitleaks and spotless. The transaction is real. `store` is `@Transactional(REQUIRES_NEW)` and the repository's `upsert` joins it. The IT shows that an AFTER_COMMIT listener fired, and with `fallbackExecution=false` it fires only inside a transaction. A separate connection also saw the committed row. |
| Integration | pass | `TriageGapListener` (knowledge-gap AC-001.2, KG1) listens AFTER_COMMIT and maps every event field into `GapSignalInput`. The event record's shape did not change; only its Javadoc changed. The tracker port `SuggestionSearch` is unchanged. `departmentIds` reads `project`/`department` and writes nothing, which respects triage Non-Functional 4. |

## Traceability

```
  ✓ AC-011.1  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java
  ✓ AC-011.2  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java, backend/src/test/java/vn/tsolve/triage/repository/IssueEmbeddingRepositoryIT.java
  ✓ AC-011.3  backend/src/test/java/vn/tsolve/triage/service/impl/SuggestionGeneratorTest.java
  ! ids in tests but not in the spec: AC-004.5
trace triage (STORY-011): 3/3 acceptance criteria have a test
```

(The `AC-004.5` warning comes from an earlier triage test, not from this task.)

## Issues

None of these blocks the verdict.

1. **Minor: the cause is dropped and nothing is logged.** `backend/src/main/java/vn/tsolve/triage/service/impl/SuggestionGenerator.java:100-102`. Every non-AI `RuntimeException` becomes `IllegalStateException("Cannot generate issue suggestion")` with no cause and no log line. The old code wrapped only the settings read and the store. The new wrapper also hides failures from search, wiki and the LLM, so an operator sees the same message for every failure. Hiding the text and vector is right (Non-Functional 5, AC-007.8). Suggested fix: log the exception class name and the issue key, but not the message, before rethrowing.
2. **Minor: raw similarity vs rounded Confidence.** `SuggestionGenerator.java:116` vs `:132-134`. The gap decision and the classification use the raw similarity, but the stored Confidence is rounded to 3 decimals. A score of 0.7996 against a threshold of 0.8 is stored as Confidence 0.800, yet it is still treated as below the threshold, so an event is published. The test `AC_011_1_AC_011_3_...` pins this behaviour. The behaviour is internally consistent with AC-007 (see Assumptions). Suggested fix, only if the user wants it: compare the rounded value.
3. **Minor: a listener failure loses the signal.** `backend/src/main/java/vn/tsolve/triage/service/impl/IssueEmbeddingWriter.java:24-26` and `knowledgegap/service/impl/TriageGapListener.java:21-33`. The comment says a failed publication rolls back the insert so that a retry can report the gap. With an AFTER_COMMIT listener, `publishEvent` only registers a synchronization, and that registration is what the comment covers. If `GapSignalService.record` throws after the commit, Spring logs the error, the row stays, and a retry publishes nothing (AC-011.2). Delivery is therefore at most once. The knowledge-gap spec (KG10) gives listener-side storage to knowledge-gap, so this is not a triage defect. It is recorded here for visibility.
4. **Minor: `store` is package-private and `@Transactional`.** `IssueEmbeddingWriter.java:25-26`. This relies on Spring 6 class-based proxies, which intercept non-public methods. That works, and the IT proves it, but a future switch to interface proxies would silently drop the transaction. Suggested fix: make `store` public.

## Assumptions made

- **Threshold comparison uses raw similarity** (Issue 2). AC-011.1 says "Confidence is null or below its Project's threshold". I treated the Confidence as the raw cosine similarity for this check, the same as the existing AC-007 classification. Rounding is treated as presentation only. Open judgment call for the user: should a stored 0.800 against a threshold of 0.8 count as "not below"?
- **At-most-once delivery is acceptable** (Issue 3). I evaluated AC-011.1 and AC-011.2 at the point of publication in the triage transaction. Recovery from a failure inside the knowledge-gap listener is out of scope for triage. Open judgment call: should knowledge-gap or worker make it durable (for example an outbox), or is an occasional lost signal acceptable?
- **CI is the test evidence.** Per the project rule, I did not run Maven or Docker locally. I read the CI job logs and confirmed that the feature's test classes ran and passed.
- **Spec version.** I evaluated against the spec as amended on 2026-12-15 (KAN-569 changelog row), which moved the event into the `issue_embedding` transaction.

## Test Report

See `task-13-knowledge-gap-event-test-report.md`. Every backend shard passed on PR #571 head `467e4f90`: unit (5052 tests, `SuggestionGeneratorTest` 35), it-other-b (1074, `IssueEmbeddingRepositoryIT` 7), it-other-a (443), it-keycloak-a (37) and it-keycloak-b (31). `spotless:check` and gitleaks passed. Frontend and infra were skipped because nothing in them changed.
