# Session Log: Task 37 — ai-fill-job

**Module:** import-ticket-list
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

## Session 2026-12-13

### Working on: ai-fill-job (STORY-018)
- `AiFillJobHandler` (`ticket-import.ai-fill`, record id = run id): picks the run up, sends the Drafting rows by row number to
  `SolutionAiService.draftBatch` (Jira comments oldest first), stores each draft in its own transaction under the preview lock,
  and ends the run `DONE`. A stopped, replaced or deleted run answers stop at the next row.
- A second delivery of a run already picked up, or any error, ends it `STOPPED` with a WARN line: preview id and error class
  only. No exception leaves the handler, because a failed insert can quote the row and JobRunr would store it.
- A discarded draft (AC-018.7) still adds 1 to done, as the design says, so the progress reaches the total. A Removed row does
  not make the run incomplete; its Drafting mark is cleared when the run ends.
- `AiFillService.stopStuckRuns()`, called by the daily `PreviewCleanupJob` in each Workspace: runs with no progress for 1 hour
  and runs no job picked up. The second kind has no start time, so a run queued just when the cleanup runs (01:00) is stopped
  too; the Project Manager starts it again.
- BUG-490 found and fixed: Save as draft during a run could set an ended run back to `RUNNING`. `ImportPreview` is now
  `@DynamicUpdate`. The test fails without the fix (`RUNNING` instead of `DONE`).
- AC-018.15: tests on Confirm, Finish and publish of one AI-drafted row; no code change was needed.

### Verify
- Ticket unit tests 634/634; `AiFillIT` 10/10.
- Full `mvn verify`: unit 4639/4639; integration 1462 of 1463. The build fails only on `HttpMetricsLabelIT` (our BUG-492, third
  full run in a row). `spotless:check` passes.

### Commit
- default@595f7eea

### Next up
- Task 38: AI fill bar on the Import Preview (web).
