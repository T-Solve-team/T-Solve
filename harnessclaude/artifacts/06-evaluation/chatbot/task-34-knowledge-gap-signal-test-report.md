# Test report: chatbot — Task 34 knowledge-gap-signal

Date: 2026-12-12. Runner: harnessclaude-reviewer (subagent). Worktree: `T-Solve-eval`, branch
`chore/KAN-550-chatbot-dashboard-audit-evaluate` at `origin/main` `3fcd3df2`. The change under review is
`49f8576a..eabd728f` (PR #516, squash-merged). The touched main sources have not changed since `eabd728f`.
Maven 3.9.16.

| Run | Result |
|-----|--------|
| `cd backend && mvn test -Dtest=ChatbotAnswerServiceImplTest` (local) | **100 run, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS |
| `bun harnessclaude/hooks/sdd.ts trace chatbot STORY-018` | 6/6 acceptance criteria have a test (warning: `AC-001.79` is in tests but not in the spec; unrelated to this task) |
| `gh pr checks 516` (CI, run 48735992630) | all required checks pass (see below) |

## CI evidence (PR #516)

| Check | Result | Duration |
|-------|--------|----------|
| backend | pass | 5s |
| backend-tests (unit) | pass | 3m4s |
| backend-tests (it-keycloak-a) | pass | 3m27s |
| backend-tests (it-keycloak-b) | pass | 3m13s |
| backend-tests (it-other-a) | pass | 3m59s |
| backend-tests (it-other-b) | pass | 6m39s |
| changes | pass | 7s |
| frontend | pass | 4s |
| gitleaks | pass | 13s |
| pr-title | pass | 23s |
| frontend-checks, frontend-tests, infra | skipping (no changes in those paths) | — |

## Tests added or changed for this task

- `ChatbotAnswerServiceImplTest`:
  - `publishesOneEventForNoSource_AC_018_1`: web and Jira App, each with no source and with model `NO_ANSWER`.
    Checks the order save → flush → record → publish → commit.
  - `eventCarriesStoredFields_AC_018_2`
  - `departmentIdsArePublicIds_AC_018_3`: web and Jira App, each with a Department and with none.
  - `publishesNoEventForOtherOutcomes_AC_018_4`: GREETING, OFF_TOPIC, INJECTION, ANSWERED.
  - `publishesNoEventWhenEmbeddingFails_AC_018_4`
  - `publishesNoEventWhenConversationWriteFails_AC_018_4`
  - `ratesOnlyAJiraQuestionOfThatProjectWithoutPublishing_AC_012_7_AC_018_4`
  - `noQuestionOrVectorInLog_AC_018_6`
- `ChatbotKnowledgeGapIT` (new, Postgres):
  - `storesSignalThroughTheRealListenerAfterCommit_AC_018_1`
  - `keepsStoredAnswerAndResponseWhenAfterCommitListenerThrows_AC_018_5`
- `ChatbotAnswerTimeoutIT`: `rollsBackTheAnswerRowAndPublishesNothingOnTimeout_BUG_165_AC_018_4`
- `ChatbotConversationStoreIT` and `ConversationDatabaseITSupport`: wiring only (new mocks; scans the
  `knowledgegap.entity` package).

## Not run locally

The failsafe ITs (`ChatbotKnowledgeGapIT`, `ChatbotAnswerTimeoutIT`, `ChatbotConversationStoreIT`) need
Docker/Testcontainers. Their evidence is the green IT shards of PR #516 CI above. No full local `mvn verify` or
`spotless:check` was run; the CI `backend` and `backend-tests` jobs cover them.
