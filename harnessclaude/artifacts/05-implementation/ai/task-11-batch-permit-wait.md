# Session Log: Task 11 — batch-permit-wait

**Module:** ai
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating

## Session 2026-12-15

### Working on: batch-permit-wait (STORY-009, AC-009.8; STORY-003, AC-003.5)
- `LlmClient.chatInBatch` and `SensitiveDataScanner.scanInBatch`, used only by `draftBatch`, wait up to
  `AI_BATCH_PERMIT_WAIT` (default 5 min) for a slot. Both are default methods, so the stubs of other modules still compile.
- Side effect: a stopped run can hold its worker thread until the current row ends, now up to 5 minutes per AI call when AI is busy.

### Verify
- 230 unit tests of `ai` and AI fill pass; `spotless:check` passes. The wait test fails with the old 1-second rule.
- Full `mvn verify` (run with import-ticket-list Task 42): only the known `HttpMetricsLabelIT` flake fails.

### Commit
- default@8b689209

### Next up
- Tell Trần Hải Anh (module owner) about AC-009.8 and AC-003.5.
