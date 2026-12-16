# Session Log: Task 35 — ai-fill-schema

**Module:** import-ticket-list
**Assignee:** Đặng Nhật Minh (with Claude Code)
**Status:** evaluating
**Iteration:** 1

## Session 2026-12-12

### Working on: ai-fill-schema (STORY-018)
- Changeset `084-ticket-import-ai-fill.sql`: `import_preview` gains `ai_fill_status` (check RUNNING/DONE/STOPPED),
  `ai_fill_done`, `ai_fill_total` (not null, default 0), `ai_fill_run_id` (unique index), `ai_fill_updated_at`;
  `import_preview_row` gains `ai_fill_status` (check DRAFTING/FAILED), `ai_drafted`, `opened` (not null, default false),
  `ai_checked`, `ai_findings` (jsonb, default `[]`). Existing rows get no AI mark. Rows already cascade with their preview
  (003), so AC-018.16 needs no new foreign key.
- Enums `AiFillStatus`, `AiFillRowStatus` in `ticket/entity`; record `ticket/dto/AiFinding` (kind, section, maskedExcerpt,
  label as strings, so the ticket entity does not depend on `ai` types; the job maps `ai` findings to it in Task 37).
- `ImportPreview`: `startAiFill(runId, total)`, `aiFillRowDone(now)`, `finishAiFill(status)`, `isAiFillRun`, `isAiFillRunning`, getters.
- `ImportPreviewRow`: `Sections` record, `isAiFillEligible`, `isDrafting`, `markDrafting`, `storeAiDraft` (AC-018.5 rule, limit
  `CsvRowValidator.SOLUTION_MAX_LENGTH`), `markAiFailed`, `clearDrafting`, `markOpened`, getters; `fillSolution` now clears
  the AI marks (AC-018.12).
- Deviations from the design:
  - `fillSolution` also clears a Drafting mark, so a row the PM saved during a run shows no "Drafting…" tag; the job still
    discards its draft (AC-018.7), which checks Needs Solution and Drafting.
  - The pick-up method (`aiFillTouched`) is left to Task 37, where the job uses it.
  - `AiFinding` does not store the `ai` finding `source` (never returned, no criterion uses it).

### Tests
- `ImportPreviewRowTest` (unit, 17): AC-018.1, AC-018.5, AC-018.6, AC-018.8, AC-018.10, AC-018.12, AC-018.13, AC-018.14.
- `AiFillIT` (Testcontainers, 3): AC-018.14 (state and marks stored, existing rows unmarked), AC-018.16 (deleted with the preview).
- `sdd.ts trace import-ticket-list STORY-018`: 9/16 — the rest (AC-018.2–4, 7, 9, 11, 15) belong to Tasks 36 and 37.

### Verify
- `mvn test -Dtest=ImportPreviewRowTest` + `AiFillIT` through `verify`: 17 + 3 passed.
- Full `FILE_STORAGE_ENDPOINT= mvn -Dapi.version=1.44 verify`: unit 4599/4599; IT 1455/1456. The one failure is
  `HttpMetricsLabelIT.labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1` (platform, not touched here); the class
  alone passes 5/5 twice. Logged as BUG-492 (order-dependent flake), not fixed here. Spotless passes.

### Commit
- default@26f44399 (code); BUG-492 in its own docs commit

### Next up
Task 36 — ai-fill-start-stop
