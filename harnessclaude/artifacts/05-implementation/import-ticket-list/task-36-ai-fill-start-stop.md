# Session Log: Task 36 — ai-fill-start-stop

**Module:** import-ticket-list
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** in-progress (code committed; integration tests and the full verify not run yet)
**Iteration:** 1

## Session 2026-12-12

### Working on: ai-fill-start-stop (STORY-018)
- `AiFillService` / `AiFillServiceImpl`: start (first 100 eligible rows Drafting, new run id, `RUNNING`) and stop (Drafting
  marks cleared, `STOPPED`), under the preview lock Confirm takes. 404 / 403 MSG08 / 409 MSG06 as AC-018.2, AC-018.3, AC-018.8.
- `AiFillJobQueue` (`ticket-import.ai-fill`): worker in this process, else `WebJobQueue`; called after the commit of start.
- `ImportController`: `POST /previews/{previewId}/ai-fill` and `.../ai-fill/stop`, both 202.
- Response: `aiFill`, `aiDraftedNotOpenedCount`, `aiFillEligibleCount`; the AI fields of the row list and the row detail.
- The row detail marks an AI-drafted row opened (AC-018.13). It takes the preview lock on previews without Solutions,
  because the entity update writes every column of the row and could otherwise undo a concurrent Fill solution.
- Added to the design: when the job cannot be queued after the commit, the run is set to `STOPPED` with a WARN line (preview
  id and error class), so it does not stay `RUNNING` with no job.
- BUG-449 (from Task 35) fixed: `solutionLength` counts code points.

### Verify
- Ticket unit tests: 613/613. `spotless:check` passes.
- **Not run:** `AiFillIT` (3 new tests on the real queries) and the full `mvn verify` — Docker was stopped at the user's request.

### Commit
- default@b9033757

### Next up
- Run `AiFillIT` and the full `mvn verify`, then set the feature to evaluating.
- Task 37: no handler for `ticket-import.ai-fill` exists until then. Its stuck-run sweep must also cover runs whose
  `ai_fill_updated_at` is still null (queued but never picked up).
