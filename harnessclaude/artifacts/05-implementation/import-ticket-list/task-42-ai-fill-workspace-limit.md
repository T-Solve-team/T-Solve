# Session Log: Task 42 — ai-fill-workspace-limit

**Module:** import-ticket-list
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

## Session 2026-12-15

### Working on: ai-fill-workspace-limit (STORY-018, AC-018.17, AC-018.18)
- `AiFillServiceImpl.start` takes a PostgreSQL advisory lock before the preview lock, then rejects with `MSG_NEW_IMPORT_2` while
  another preview runs, or ends that run when it has made no progress for 1 hour.
- `MSG_NEW_IMPORT_2` is an error toast in the catalog; the AI fill bar shows it through the global handler (AC-019.4).
- `AiFillIT` mocks `AiFillJobQueue`, so a started run stays `RUNNING` after the commit.

### Verify
- Full backend `mvn verify`: 4940 unit tests pass; 1 of 1549 integration tests fails, `HttpMetricsLabelIT` (the open platform flake
  logged on this branch as BUG-492). `spotless:check` passes. This run also covers Task 41 and `ai` Task 11.
- Full frontend verify passes: 2380 tests; `generate:api` leaves no diff.
- The test of two starts at the same time fails without the advisory lock.

### Commit
- default@9cf30c7b

### Next up
- Task 43: MSG36 counts incomplete AI drafts.
