# Task 7 — Issue classification

## 2026-12-15 · KAN-538 · STORY-007

### BUG-471 — A retry reopened a closed issue

The conflict update reset `is_open`. An isolated in-memory SQLite check of the repository's upsert, with the vector
cast and timestamp adapted, returned one eligible row after a close and retry. It returned zero after the fix.
New rows still default to open. Only the status listener changes the flag after insertion.

`IssueEmbeddingRepositoryIT.AC_007_4_AC_007_5_retryKeepsIssueClosedUntilReopened_BUG_471` checks that a closed
issue stays excluded after retry and matches the replacement vector after an explicit reopen. The IT compiled.
PostgreSQL and pgvector execution awaits Docker in CI.

### Verification

- `mvn spotless:apply` and `mvn spotless:check` passed for the nine affected Java files.
- `mvn -q test -Dtest='vn.tsolve.triage.**.*Test,TriagePropertiesTest'` passed 111 tests with zero failures, errors or skips.
- `bun harnessclaude/hooks/sdd.ts trace triage STORY-007 STORY-012` found tests for 13/13 criteria. The existing
  AC-004.5 warning refers to fe-foundation in a frontend test comment.
