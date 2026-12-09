# Test report: chatbot — Task 30 (iteration 3) marker-only-answer

Date: 2026-12-09. Runner: harnessclaude-reviewer. **No tests were run locally** (user rule: no Maven, no vitest).
Tests were verified on CI.

| Evidence | Result |
|----------|--------|
| PR #336 (squash `136c7c12`) `gh pr checks 336` | backend pass, backend-tests (unit) pass, (it-other) pass, (it-keycloak-a) pass, (it-keycloak-b) pass, gitleaks pass, pr-title pass; frontend jobs skipped (no frontend change) |
| CI on main, head `d9416c81` | CI success |
| `bun harnessclaude/hooks/sdd.ts trace chatbot STORY-005` | 11/11 criteria have a test |

Tests for the task: `CitationsTest.answersOnlyWithAKeptMarkerAndALetterOrDigitOutsideMarkers_AC_005_5_BUG_364`,
`ChatbotAnswerServiceImplTest.asksOnceMoreWhenTheReplyIsOnlyMarkers_AC_005_5_BUG_364`,
`answersNoSourceWhenBothRepliesAreOnlyMarkers_AC_005_5_BUG_364`. Coverage figures were not collected.
