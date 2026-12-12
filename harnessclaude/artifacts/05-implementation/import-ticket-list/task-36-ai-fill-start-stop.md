# Session Log: Task 36 — ai-fill-start-stop

**Module:** import-ticket-list
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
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
- 2026-12-13: `AiFillIT` 6/6, with the 3 new tests on the real queries.
- 2026-12-13, full `mvn verify`: unit 4618/4618; integration 1452 of 1454, so the build fails on two classes outside this
  module. Both pass alone (11/11):
  - `HttpMetricsLabelIT` (our BUG-448): second full run in a row with the same failure.
  - `KeycloakFailurePlacementIT` (BUG-438): `mvn package` failed while Docker built the fake-google image.

### Commit
- default@b9033757

### Next up
- When `main` is merged into this branch, renumber what `main` has taken since: BUG-448 and BUG-449 (also in the test name
  `..._BUG_449` and in the Task 35 log), and changeset `080-ticket-import-ai-fill.sql` (`main` has `080-dashboard-read-model.sql`).
- Task 37: no handler for `ticket-import.ai-fill` exists until then. Its stuck-run sweep must also cover runs whose
  `ai_fill_updated_at` is still null (queued but never picked up).
