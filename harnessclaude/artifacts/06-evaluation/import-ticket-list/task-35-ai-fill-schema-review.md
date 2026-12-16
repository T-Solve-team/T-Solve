---
module: import-ticket-list
feature: ai-fill-schema
task: 35
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 35: AI fill schema and entity rules

## Summary
Commit `26f44399` (repo `default`), judged as the code stands at HEAD `5c24a6d5`, with `main` (`cc84f99e`) merged in.

Changeset 084 adds the AI fill columns to `import_preview` and `import_preview_row`, and the entities hold every state change. It was renumbered from 080 when `main` was merged; no other changeset uses 084 and the master file includes it once. No critical issue. **Verdict pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `storeAiDraft` trims, stores empty as null, and makes the row Valid only with Root cause, Resolution steps and at most 10,000 characters (`ImportPreviewRow.java:210-224`). Saving a Solution clears every AI mark (`:175-186,245-250`). |
| Completeness | pass | AC-018.5 (row rule), AC-018.12, AC-018.13 and AC-018.16 have tests that check them. |
| Correctness | pass | The limit counts code points, as Fill solution does (BUG-493, with its test). Rollback statements are present. |
| Integration | pass | New columns are nullable or have defaults, so existing rows stay valid (`AiFillIT.existingRowsGetNoAiMarks`). No applied changeset is edited. `Ticket` gets no AI column (AC-018.15). |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace import-ticket-list STORY-018 STORY-019` → `24/24 acceptance criteria have a test`. The tests of this task's criteria were opened and read:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-018.5 | `ImportPreviewRowTest:63,86,98,110`: trimmed sections, Valid only when complete, over-long and partial drafts stay Needs Solution, limit in characters | PASS |
| AC-018.6 | `ImportPreviewRowTest:123`: Failed mark, still Needs Solution, no Solution | PASS |
| AC-018.12 | `ImportPreviewRowTest:145,159`: draft mark, findings, `aiChecked` and the Failed mark are cleared | PASS |
| AC-018.13 | `ImportPreviewRowTest:169,179`: only an AI-drafted row becomes opened | PASS |
| AC-018.14 (storage) | `AiFillIT.storesTheAiFillStateAndTheRowMarks`, `existingRowsGetNoAiMarks`: values read back from PostgreSQL | PASS |
| AC-018.16 | `AiFillIT.deletingThePreviewDeletesItsAiFillStateAndFindings`: preview and rows are gone | PASS |

## Issues
CRITICAL (blocks pass): none.

Informational (does not block):
1. [Info] The design and the code differ on the finding source. `design.md` ("Response", AC-018.14) says the `source` of a finding is stored but not returned. `AiFinding` (`backend/src/main/java/vn/tsolve/ticket/dto/AiFinding.java:7`) has no source, so it is not stored. The spec does not ask for it. Fix: correct the design line.

## Assumptions made
- "Characters" in AC-018.5 means Unicode code points, as Fill solution already counts them.
- The failing `HttpMetricsLabelIT` does not count against this task: it also fails on `origin/main` without these features (see the test report).

## Test Report
See `task-35-ai-fill-schema-test-report.md`. Frontend checks all exit 0 (2375/2375 tests). Backend `mvn verify` exits 1 on one test outside this module, `HttpMetricsLabelIT` (BUG-492, open); 4928/4928 unit tests and 1544/1545 integration tests pass.
