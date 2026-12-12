# Test report: ai — Task 10: ai-calls-counter

The reviewer did not run Maven locally. The team rule is to verify through GitHub CI on the PR. The code under review is
squash commit 62588a75 (PR #473) on `main`. Its main-side files (`OllamaHttp.java` and the `client` tests) have not
changed since that commit.

- PR #473 CI (`gh pr checks 473`, run 48756744063):
  - Passed: `backend-tests (unit)`, `backend-tests (it-other-a)`, `backend-tests (it-other-b)`,
    `backend-tests (it-keycloak-a)`, `backend-tests (it-keycloak-b)`, `backend`, `changes`, `frontend`, `gitleaks` and
    `pr-title`.
  - Skipped: `frontend-tests`, `frontend-checks` and `infra`, because the PR changed no frontend or infra files.
- `bun harnessclaude/hooks/sdd.ts trace ai STORY-003` (reviewer ran this): 10/10 criteria have a test. AC-003.9 and
  AC-003.10 are in `backend/src/test/java/vn/tsolve/ai/client/OllamaHttpTest.java`.

The reviewer read the tests in `OllamaHttpTest.java`. They use WireMock as Ollama and a real `SimpleMeterRegistry`, and
`TenantMetrics.reset()` runs after each test.
- New tests: `AC_003_9_countsSuccessWithoutBoundWorkspace` (`_none`, success),
  `AC_003_9_countsRefusedSlotAsOneFailure` (1 HTTP request, one failure and one success counter),
  `AC_003_10_usesOnlyWorkspaceAndStatusTags` (exact tags `workspace=bluefin` and `status=success`).
- Extended tests: `AC_003_9_countsRetrySuccessOnce` (5xx then ok gives one success) and
  `AC_003_9_countsExhaustedRetryAsOneFailure` (2 requests give one failure).
- Callers updated to pass a registry: `OllamaEmbeddingClientTest`, `OllamaLlmClientTest` and `AiStartupTest`.

Weak tests (review, issue 1): no counter assertion for a `parse` failure, a 4xx or a timeout.
Coverage numbers: not available (no local run).
Defects to log in docs/bug-log.md: none.
