# Session Log: Task 44 — ai-fill-limit-until-job-ends

**Module:** import-ticket-list
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

## Session 2026-12-16

### Working on: ai-fill-limit-until-job-ends (STORY-018, AC-018.17, AC-018.18 as reworded)
- Table `ai_fill_job` (changeset 089): a row per job that has not ended. `start` inserts it, the job touches it per stored row and
  deletes it last, also after an error. No foreign key: the preview can be gone before the job ends.
- `start` rejects while a row is left, and removes a row idle for 1 hour under the lock of its preview.
- `MSG_NEW_IMPORT_2` has its new text.

### Verify
- Full backend `mvn verify`: 5134 unit tests pass; 1 of 1605 integration tests fails, `HttpMetricsLabelIT` (BUG-492, open platform
  flake). `spotless:check` run separately passes.
- Full frontend verify passes: 2387 tests; `generate:api` leaves no diff.

### Commit
- default@6b30d962

### Next up
- KAN-571 (`ai`): keep one AI slot free for short calls while batches run.
