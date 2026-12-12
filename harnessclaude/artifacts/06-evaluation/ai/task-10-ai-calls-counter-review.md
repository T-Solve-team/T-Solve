---
module: ai
feature: ai-calls-counter
task: 10
verdict: pass
attempt: 1
date: 2026-12-11
reviewer: harnessclaude-reviewer
iteration: 2  # the plan's iteration (iteration-2/tasks.md); progress.json currentIteration: 1
---

# Review: ai — Task 10: AI call counter for the platform dashboards

## Summary
Squash commit 62588a75 (PR #473, KAN-532) adds the counter `tsolve_ai_calls` (`tsolve_ai_calls_total` in Prometheus) to
`OllamaHttp.post(...)`. It increments in the `finally` block, once per call, with exactly the tags `workspace`
(`TenantMetrics.workspaceTag()`) and `status` (`success` or `failure`). `OllamaHttp.post` is the only path of
`OllamaLlmClient.chat` and `OllamaEmbeddingClient.embed`. Retries happen inside the call (`sendWithOneRetry`), so a
retried call counts once. The answer check runs inside `post` as the `parse` function, so a blank or malformed answer
counts as `failure`. A refused slot (`BusyException`) throws inside the `try` block, so it counts as `failure` and makes
no HTTP call. `TenantMetrics.workspaceTag()` gives `_none` when nothing is installed or bound, and when the site-name
lookup throws. Callers are wired in production by Spring (the actuator `MeterRegistry` bean;
`micrometer-registry-prometheus` is in `backend/pom.xml`). In tests the 3 direct constructors and `AiStartupTest` get a
registry. CI on PR #473 passes. The trace shows 10/10 STORY-003 criteria with a test. The review found no
blocking issue. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-003.9: one increment per `post`, in `finally` (OllamaHttp.java:134-143); `succeeded` is set only after `parse.apply` and the ok log line (:125-127). Every exception path (busy, transport after retry, 4xx, timeout, empty or unparsable answer, interruption) leaves `succeeded=false`, so it counts as `failure`. The workspace comes from `TenantMetrics.workspaceTag()`: `_none` when nothing is bound, otherwise the site name. AC-003.10: the builder adds only `Tags.of(workspaceTag)` and `status`. Operation, model and body are not tags. |
| Completeness | pass | AC-003.9 and AC-003.10 each have named tests. Design edge cases 42-45 are covered: 42 `AC_003_9_countsRetrySuccessOnce`, 43 `AC_003_9_countsRefusedSlotAsOneFailure` (asserts 1 HTTP request), 44 `AC_003_9_countsSuccessWithoutBoundWorkspace`, 45 `AC_003_10_usesOnlyWorkspaceAndStatusTags` (exact tag set with a bound Workspace whose id is a UUID; the body holds `SECRET-PROMPT-TEXT`). Non-Functional 3 holds: the bound Workspace is read only for the label, and nothing is stored. Non-Functional 2 holds: the log lines did not change. |
| Correctness | pass | PR #473 CI: backend unit, it-other-a/b and it-keycloak-a/b pass; frontend and infra were skipped (no changes there). Reviewer did not run Maven (team rule: verify through CI). The existing AC-003.3 tests were renamed and extended with counter assertions, and their request-count assertions are kept. |
| Integration | pass | The `workspace` tag key and `_none` value come from the shared `common/tenant/TenantMetrics` (platform WP-11), as the spec's "Required from other modules" row says. The name `tsolve_ai_calls` plus Prometheus naming gives `tsolve_ai_calls_total`, which the platform design queries. No other production class builds `OllamaHttp`. Spring contexts get the `MeterRegistry` from actuator, and the CI integration jobs start those contexts. |

## Traceability
```
  ✓ AC-003.1  backend/src/test/java/vn/tsolve/ai/client/AiStartupTest.java, backend/src/test/java/vn/tsolve/ai/client/OllamaHttpTest.java
  ✓ AC-003.2  backend/src/test/java/vn/tsolve/ai/client/OllamaHttpTest.java
  ✓ AC-003.3  backend/src/test/java/vn/tsolve/ai/client/OllamaHttpTest.java
  ✓ AC-003.4  backend/src/test/java/vn/tsolve/ai/client/OllamaHttpTest.java
  ✓ AC-003.5  backend/src/test/java/vn/tsolve/ai/client/OllamaHttpTest.java
  ✓ AC-003.6  backend/src/test/java/vn/tsolve/ai/client/OllamaEmbeddingClientTest.java, backend/src/test/java/vn/tsolve/ai/client/OllamaHttpTest.java, backend/src/test/java/vn/tsolve/ai/client/OllamaLlmClientTest.java
  ✓ AC-003.7  backend/src/test/java/vn/tsolve/ai/client/AiStartupTest.java
  ✓ AC-003.8  backend/src/test/java/vn/tsolve/ai/exception/AiUnavailableExceptionTest.java
  ✓ AC-003.9  backend/src/test/java/vn/tsolve/ai/client/OllamaHttpTest.java
  ✓ AC-003.10  backend/src/test/java/vn/tsolve/ai/client/OllamaHttpTest.java
trace ai (STORY-003): 10/10 acceptance criteria have a test
```

## Issues
No blocking issues. The items below are informational. None of them changes the verdict.

1. **Info, test gap:** `backend/src/test/java/vn/tsolve/ai/client/OllamaHttpTest.java`. No test proves that a failure inside `parse` is counted as `failure`. Such failures are a blank chat answer (AC-001.3) or a wrong number of vectors (AC-002.2). The same is true for a 4xx and a timeout. The code path is the same `succeeded=false` flag as the tested failures, so the risk is low. Suggested fix: add an `AC_003_9_...` case in which a `parse` that throws gives one `failure` and no `success`.
2. **Info, robustness:** `backend/src/main/java/vn/tsolve/ai/client/OllamaHttp.java:138-142`. The meter is registered in `finally`. If the registration throws, that exception replaces the call's result or its `AiUnavailableException`. An example is a meter with the same name and different tag keys, which Prometheus rejects. No such meter exists today, so this cannot happen now. Suggested fix, if wanted: wrap the increment so that a metric error can never fail an AI call. This matches the "a metric label must never fail the work" rule of `TenantMetrics`.
3. **Info, unrelated churn:** `backend/src/test/java/vn/tsolve/ai/client/OllamaLlmClientTest.java:73-94`. Two `verify` blocks were reformatted, with no behaviour change. This is most likely Spotless. It does no harm, but it is outside the task's scope.
4. **Info, cost:** `Counter.builder(...).register(...)` runs on every call. This is a registry map lookup, which is negligible next to an HTTP call to Ollama.

## Assumptions made
- **Empty embed list is not counted.** AC-003.9 says "WHEN a call of `LlmClient` or `EmbeddingClient` ends". `embed(List.of())` returns early without calling Ollama (AC-002.3) and adds nothing to the counter. I read the counter as a count of calls to the AI server: the STORY-003 title is "Calls to the AI server", and the design says "one place counts: `OllamaHttp.post`". So I treated this as compliant. The user may want to confirm that reading, or reword AC-003.9 to say "a call that reaches the AI server".
- **Async callers without a bound Workspace are labelled `_none`.** The label comes from the caller's thread when `post` ends. The spec defines `_none` for this case, so I treated it as compliant.
- **Tests not run locally.** The team rule is to verify through CI. The PR #473 CI result is the evidence for Correctness.
- **`iteration: 2`** follows the plan folder (`iteration-2/tasks.md`) even though `progress.json` `currentIteration` is 1.

## Test Report
See `task-10-ai-calls-counter-test-report.md`. Summary: PR #473 CI passed for backend unit and for it-other-a/b and it-keycloak-a/b. Frontend and infra jobs were skipped (no changes there). gitleaks and pr-title passed. The trace for STORY-003 shows 10/10. The reviewer did not run Maven locally.
