# Task 42: Answer tokens and links

**Module:** tracker
**Assignee:** Đặng Tấn Bình (KAN-543)
**Status:** evaluating
**Iteration:** 3

---

## Session 2026-12-14

### Working on: answer-tokens
- `AnswerTokens`: `issue` (two 32-byte `SecureRandom` tokens, base64url no padding, SHA-256 hex stored, one
  transaction; deletes a leftover pair first, refuses when the row already has a comment), `find` (malformed → empty
  without a repository call), `claim` (conditional claim + sibling expired, one transaction), `expireAll`.
  `Issued.toString()` hides the raw tokens; exception messages carry only the suggestion id (E113).
- `AnswerLinkBuilder`: `TSOLVE_SITE_ORIGIN_TEMPLATE` + the bound Workspace's site name (catalog `findById`), as
  jira-app's `WorkspaceSiteOrigin`; missing template → `IllegalStateException`, logged once (E119).
- Clock: `Clock.systemUTC()` inside `AnswerTokens` (the only `Clock` bean is ticket-repository's Vietnam-time
  one); `claim`/`expireAll` take `now` from the caller.
- Tests: `AnswerTokensTest`, `AnswerLinkBuilderTest`.
- Commit: default@94550d88.

### Verification
- No local `mvn` (user, 14/12): left to the PR's GitHub CI.

### Blockers
none

### Next up
Task 43: automatic-comment
