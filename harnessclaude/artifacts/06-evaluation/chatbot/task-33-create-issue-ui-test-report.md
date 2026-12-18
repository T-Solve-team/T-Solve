# Test report: chatbot — Task 33 create-issue-ui

Date: 2026-12-09. Runner: harnessclaude-reviewer. **No tests were run locally** (user rule: no vitest). Tests were
verified on CI.

| Source | Result |
|--------|--------|
| PR #436 CI (squash `eaa66988`) | all checks SUCCESS: frontend-checks, frontend-tests 1-4/4, backend-tests, gitleaks, pr-title, frontend, backend |
| main CI at `d9416c81` | CI SUCCESS, CD staging SUCCESS |
| `sdd.ts trace chatbot STORY-016 STORY-017` | 13/13 criteria of STORY-016 have a test (17/17 with STORY-017) |

Tests that cover the task: `KnowledgeChatbotPage.issue.test.tsx` (AC-016.1-016.13, 617 lines added) and
`KnowledgeChatbotPage.issue-401.test.tsx` (AC-016.4, .6, .9: a 401 shows MSG07 and no MSG06), `mocks/handlers.test.ts`,
and the catalog test for the new MSG ids. `npm run generate:api` leaves no diff and `format:check`, `lint`, `typecheck`
and `build` are part of the `frontend-checks` job, which passed.
