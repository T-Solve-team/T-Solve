# Test report: chatbot — Task 29 cite-retry

Date: 2026-12-09. Runner: harnessclaude-reviewer. **No tests were run locally** (user rule: no Maven, no vitest).
Tests were verified on CI.

| Evidence | Result |
|----------|--------|
| PR #333 (squash `b6fbd47b`) `gh pr checks 333` | backend pass, backend-tests (unit) pass, (it-other) pass, (it-keycloak-a) pass, (it-keycloak-b) pass, gitleaks pass, pr-title pass; frontend jobs skipped (no frontend change) |
| CI on main, head `d9416c81` (`gh run list --branch main`) | CI success |
| `bun harnessclaude/hooks/sdd.ts trace chatbot STORY-005` | 11/11 criteria have a test |

Tests for the task: `ChatbotAnswerServiceImplTest` (`asksOnceMoreAndAnswersWithTheCitedSource_AC_005_5_BUG_246`,
`answersNoSourceWhenNoMarker_AC_005_5`, `answersNoSourceWhenTheRetryAlsoCitesNone_AC_005_5_BUG_246`,
`callsTheChatModelOnceWhenTheFirstReplyCitesASource_AC_005_3_BUG_246`, `storesNothingWhenTheRetryFails_AC_005_7_BUG_246`).
Coverage figures were not collected.
