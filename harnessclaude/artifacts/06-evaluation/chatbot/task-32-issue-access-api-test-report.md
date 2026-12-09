# Test report: chatbot — Task 32 issue-access-api

Date: 2026-12-09. Runner: harnessclaude-reviewer. **No tests were run locally** (user rule). Tests were verified on CI.

| Source | Result |
|--------|--------|
| PR #436 CI (squash `eaa66988`) | all checks SUCCESS: frontend-checks, frontend-tests 1-4/4, backend-tests (unit, it-keycloak-a/b, it-other-a/b), gitleaks, pr-title, frontend, backend |
| main CI at `d9416c81` | CI SUCCESS, CD staging SUCCESS |
| `sdd.ts trace chatbot STORY-017` | 4/4 criteria have a test |

Tests that cover the task: `ChatbotIssueControllerTest` (AC-017.1, AC-017.2: 200 for any role, 401 MSG07 without a
session), `ChatbotIssueServiceImplTest` (AC-017.1, AC-017.2: only the link lookup, no AI, Jira or answer access),
`ChatbotConversationServiceImplTest` (AC-017.3, AC-017.4: readable and unreadable Jira site, `jiraIssue` key and URL,
none on an answer without a key), `ChatbotAnswerControllerTest` (AC-017.3: `askChatbot` answer has no `jiraIssue`),
`mocks/handlers.test.ts` (AC-004.9).
